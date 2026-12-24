package app.iduanju.download

import android.content.Context
import app.iduanju.IdjApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 下载调度器：全剧集共用一个并发闸门（1/6/8/10 动态生效），进度写回 [DownloadStore]，
 * 前台服务只负责「别被系统杀掉 + 通知栏进度」。
 */
object DownloadScheduler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val jobs = HashMap<String, Job>()
    /**
     * 每一轮任务的「轮次令牌」。暂停/重启都会换一个新的，旧协程收尾时靠它判断
     * 自己还有没有资格写状态、能不能把 jobs 里的条目摘掉。
     */
    private val rounds = HashMap<String, Any>()
    private val lastTick = HashMap<String, Long>()
    private val gate = Gate()

    /** 已占住并发名额、还没结束的任务数。不能用 jobs.size：取消中的协程还没从表里摘掉。 */
    private var launched = 0
    private var lastFlush = 0L
    private var attached = false

    fun attach(ctx: Context) {
        synchronized(lock) {
            if (attached) return
            attached = true
        }
        DownloadStore.warm()
        gate.setLimit(IdjApp.instance.settings.downloadConcurrency)
        // 上次进程被杀时留下的 RUNNING 统一按暂停处理，等用户继续。
        DownloadStore.all().filter { it.status == DlStatus.RUNNING || it.status == DlStatus.QUEUED }
            .forEach { DownloadStore.upsert(it.copy(status = DlStatus.PAUSED, speed = 0)) }
    }

    fun setConcurrency(n: Int) {
        gate.setLimit(n)
        pump()
    }

    fun enqueue(items: List<DlEpisode>) {
        items.forEach { item ->
            if (item.completed) return@forEach
            // 已经在跑的任务不能被重新入队覆盖成 QUEUED：会把状态写乱，还会让 jobs 里那个协程
            // 跑完把 DONE 写回去时和用户的新请求打架。
            val active = synchronized(lock) { jobs[item.key]?.isActive == true }
            if (active) return@forEach
            DownloadStore.upsert(item.copy(status = DlStatus.QUEUED, error = null, speed = 0, updatedAt = System.currentTimeMillis()))
        }
        pump()
    }

    fun pause(key: String) {
        synchronized(lock) { jobs[key]?.cancel() }
        DownloadStore.findKey(key)?.let { DownloadStore.upsert(it.copy(status = DlStatus.PAUSED, speed = 0)) }
        NotificationCenter.refreshNow()
    }

    fun pauseAll() {
        DownloadStore.all().filter { it.status == DlStatus.RUNNING || it.status == DlStatus.QUEUED }.forEach { pause(it.key) }
    }

    fun resume(key: String) {
        val item = DownloadStore.findKey(key) ?: return
        if (item.completed) return
        DownloadStore.upsert(item.copy(status = DlStatus.QUEUED, error = null))
        pump()
    }

    fun resumeAll() {
        DownloadStore.all().filter { !it.completed }.forEach {
            DownloadStore.upsert(it.copy(status = DlStatus.QUEUED, error = null))
        }
        pump()
    }

    fun retry(key: String) {
        DownloadStore.findKey(key)?.let {
            DownloadStore.upsert(it.copy(status = DlStatus.QUEUED, progress = 0f, error = null))
        }
        pump()
    }

    fun clearFailed() {
        DownloadStore.clearFailed()
        NotificationCenter.refreshNow()
    }

    fun remove(key: String) {
        removeSelected(listOf(key))
    }

    /** 多选删除：停止任务 → 删本地媒体 → 删索引，全部删空后卡片自然消失。 */
    fun removeSelected(keys: Collection<String>) {
        if (keys.isEmpty()) return
        // 先取快照，并在取消的同时摘掉该任务的调度表条目：任务整条删除后不再需要它。
        // 只删键、不「换一代」——换成新令牌会让旧协程收尾时判不出自己那一代，jobs 条目永久残留。
        val items = keys.mapNotNull { key ->
            val item = DownloadStore.findKey(key)
            synchronized(lock) {
                jobs[key]?.cancel()
                rounds.remove(key)
                jobs.remove(key)
            }
            item
        }
        NotificationCenter.refreshNow()
        // 删文件是磁盘操作，放到 IO 线程；两个方法对外签名保持不变。
        scope.launch {
            items.forEach { item ->
                runCatching { DownloadStore.deleteLocalFile(item) }
                DownloadStore.remove(item.key)
                runCatching { DownloadStore.deleteCacheArtifacts(item) }
            }
            DownloadStore.flush()
            NotificationCenter.refreshNow()
        }
    }

    fun removeSeries(seriesId: String) {
        val keys = DownloadStore.series(seriesId)?.episodes?.map { it.key }.orEmpty()
        removeSelected(keys)
    }

    fun isRunning(): Boolean = DownloadStore.all().any { it.status == DlStatus.RUNNING }

    fun runningSpeed(): Long = DownloadStore.all().sumOf { it.speed }

    fun runningCount(): Int = DownloadStore.all().count { it.status == DlStatus.RUNNING || it.status == DlStatus.QUEUED }

    private fun pump() {
        val limit = IdjApp.instance.settings.downloadConcurrency
        gate.setLimit(limit)
        val queued = DownloadStore.all()
            .filter { it.status == DlStatus.QUEUED }
            .sortedBy { it.updatedAt }
        for (item in queued) {
            val skip = synchronized(lock) {
                jobs[item.key]?.isActive == true || launched >= limit
            }
            if (skip) continue
            start(item)
        }
        NotificationCenter.refresh()
    }

    private fun start(task: DlEpisode) {
        val key = task.key
        synchronized(lock) {
            if (jobs[key]?.isActive == true) return
            launched++
            // 暂停后立刻恢复时，旧协程可能还在收尾，而 jobs[key] 已经被新协程覆盖。
            // 用代号判断 finally 里该不该把自己摘掉，否则会把新协程从表里误删，
            // 之后这个任务就再也暂停/删除不掉了。
            val round = Any()
            rounds[key] = round
            // 用 LAZY 起：协程体可能在本行赋值完成前就被调度到别的线程，
            // 那样它的 finally 会在 jobs[key] 写进去之前执行，把一个已完成的任务留在表里。
            val job = scope.launch(start = CoroutineStart.LAZY) {
                // acquire 必须放在 try 里面：在闸门前被取消时（用户暂停一个排队中的任务）
                // 如果跳过 finally，launched 就永远减不回去，并发名额会被永久吃掉。
                var held = false
                try {
                    gate.acquire()
                    held = true
                    markIf(key, round) { it.copy(status = DlStatus.RUNNING, error = null) }
                    NotificationCenter.refreshNow()
                    val current = DownloadStore.findKey(key) ?: task
                    val result = DownloadEngine.run(IdjApp.instance, current) { p ->
                        val now = System.currentTimeMillis()
                        val last = lastTick[key] ?: 0L
                        if (now - last >= 900L || p.fraction >= 1f) {
                            lastTick[key] = now
                            // 进度只改内存：900ms 一次就整份重写 index.json，集数一多就是纯写放大。
                            markProgress(key) {
                                it.copy(
                                    progress = p.fraction.coerceIn(0f, 1f),
                                    sizeBytes = p.bytes,
                                    speed = p.speed,
                                )
                            }
                            flushProgress(now)
                            NotificationCenter.refresh()
                        }
                    }
                    markIf(key, round) {
                        result.copy(
                            status = DlStatus.DONE,
                            progress = 1f,
                            speed = 0,
                            error = null,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                    // 下载途中被删除：状态已经写不回索引，成品文件必须在这里清掉，
                    // 否则会变成媒体库里存在、App 内看不到也删不掉的孤儿。
                    if (DownloadStore.findKey(key) == null) {
                        runCatching { DownloadStore.deleteLocalFile(result) }
                    }
                } catch (e: CancellationException) {
                    // 只在还是自己那一代时才写状态：暂停后马上恢复时，新一轮已经把状态改成 QUEUED，
                    // 旧协程收尾再写一次 PAUSED 会让任务卡住不动。
                    markIf(key, round) { if (it.status == DlStatus.DONE) it else it.copy(status = DlStatus.PAUSED, speed = 0) }
                    throw e
                } catch (e: Exception) {
                    markIf(key, round) {
                        it.copy(
                            status = DlStatus.FAILED,
                            speed = 0,
                            error = friendly(e),
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                } finally {
                    if (held) gate.release()
                    synchronized(lock) {
                        // 只有当 jobs[key] 仍指向自己这个协程时才清理，避免覆盖新一轮的条目。
                        if (rounds[key] === round) {
                            rounds.remove(key)
                            jobs.remove(key)
                        }
                        launched = (launched - 1).coerceAtLeast(0)
                    }
                    lastTick.remove(key)
                    // 索引里已经没有这条（用户点了删除）：中间产物也不该留着。
                    // 仍在索引里的（暂停 / 失败）保留断点，下次可以接着下。
                    if (DownloadStore.findKey(key) == null) {
                        runCatching { DownloadStore.deleteCacheArtifacts(task) }
                    }
                    DownloadStore.flush()
                    NotificationCenter.refreshNow()
                    pump()
                }
            }
            jobs[key] = job
            job.start()
        }
    }

    private fun mark(key: String, block: (DlEpisode) -> DlEpisode) {
        val cur = DownloadStore.findKey(key) ?: return
        DownloadStore.upsert(block(cur))
    }

    /** 只在 [round] 仍是该任务当前那一轮时才写状态，避免旧协程的收尾覆盖新一轮。 */
    private fun markIf(key: String, round: Any, block: (DlEpisode) -> DlEpisode) {
        if (synchronized(lock) { rounds[key] } !== round) return
        mark(key, block)
    }

    /** 进度 tick：只写内存，落盘由 [flushProgress] 每 3 秒补一次。 */
    private fun markProgress(key: String, block: (DlEpisode) -> DlEpisode) {
        val cur = DownloadStore.findKey(key) ?: return
        DownloadStore.upsertProgress(block(cur))
    }

    private fun flushProgress(now: Long) {
        if (now - lastFlush < 3_000L) return
        lastFlush = now
        DownloadStore.flush()
    }

    private fun friendly(e: Exception): String {
        val m = e.message.orEmpty()
        return when {
            m.contains("403") -> "来源拒绝访问（403），地址可能已过期"
            m.contains("404") -> "文件不存在（404）"
            m.contains("timeout", true) -> "连接超时"
            m.isBlank() -> "下载失败：${e.javaClass.simpleName}"
            else -> m.take(120)
        }
    }

    /** 可扩展的动态并发闸门：limit 变大时立刻唤醒等待者，变小时让在跑的自然结束。 */
    private class Gate {
        private val lock = Any()
        private var limit = 6
        private var active = 0

        /** 等待者连同「是否已经拿到名额」的标记，取消时要靠它判断名额要不要退回。 */
        private class Waiter(val deferred: CompletableDeferred<Unit>) {
            var granted = false
        }

        private val waiters = ArrayDeque<Waiter>()

        fun setLimit(n: Int) {
            synchronized(lock) {
                limit = n.coerceAtLeast(1)
                grantLocked()
            }
        }

        suspend fun acquire() {
            val waiter: Waiter? = synchronized(lock) {
                if (active < limit) {
                    active++
                    null
                } else {
                    Waiter(CompletableDeferred()).also { waiters.addLast(it) }
                }
            }
            if (waiter == null) return
            try {
                waiter.deferred.await()
            } catch (e: CancellationException) {
                // 排队时被暂停/删除：名额可能已经被 grantLocked 发出去了，必须退回来，
                // 否则每取消一个排队任务就永久少一个并发位（并发 1 时整个队列直接卡死）。
                synchronized(lock) {
                    waiters.removeAll { it === waiter }
                    if (waiter.granted) {
                        active = (active - 1).coerceAtLeast(0)
                        grantLocked()
                    }
                }
                throw e
            }
        }

        fun release() {
            synchronized(lock) {
                active = (active - 1).coerceAtLeast(0)
                grantLocked()
            }
        }

        private fun grantLocked() {
            while (active < limit && waiters.isNotEmpty()) {
                val w = waiters.removeFirst()
                active++
                w.granted = true
                w.deferred.complete(Unit)
            }
        }
    }
}
