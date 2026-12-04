package app.iduanju.download

import android.content.Context
import app.iduanju.IdjApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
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
    private val lastTick = HashMap<String, Long>()
    private val gate = Gate()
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
            DownloadStore.upsert(item.copy(status = DlStatus.QUEUED, error = null, speed = 0, updatedAt = System.currentTimeMillis()))
        }
        pump()
    }

    fun pause(key: String) {
        synchronized(lock) { jobs[key]?.cancel() }
        DownloadStore.findKey(key)?.let { DownloadStore.upsert(it.copy(status = DlStatus.PAUSED, speed = 0)) }
        NotificationCenter.refresh()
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
        NotificationCenter.refresh()
    }

    fun remove(key: String) {
        synchronized(lock) { jobs[key]?.cancel() }
        DownloadStore.findKey(key)?.let { runCatching { DownloadStore.deleteLocalFile(it) } }
        DownloadStore.remove(key)
        NotificationCenter.refresh()
    }

    /** 多选删除：停止任务 → 删本地媒体 → 删索引，全部删空后卡片自然消失。 */
    fun removeSelected(keys: Collection<String>) {
        keys.forEach { key ->
            synchronized(lock) { jobs[key]?.cancel() }
            DownloadStore.findKey(key)?.let { item ->
                runCatching { DownloadStore.deleteLocalFile(item) }
                DownloadStore.remove(key)
            }
        }
        NotificationCenter.refresh()
    }

    fun removeSeries(seriesId: String) {
        DownloadStore.series(seriesId)?.episodes?.forEach { remove(it.key) }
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
            val active = synchronized(lock) { jobs[item.key]?.isActive == true }
            if (active) continue
            if (synchronized(lock) { jobs.size } >= limit) break
            start(item)
        }
        NotificationCenter.refresh()
    }

    private fun start(task: DlEpisode) {
        val key = task.key
        synchronized(lock) {
            if (jobs[key]?.isActive == true) return
            jobs[key] = scope.launch {
                gate.acquire()
                try {
                    mark(key) { it.copy(status = DlStatus.RUNNING, error = null) }
                    NotificationCenter.refresh()
                    val current = DownloadStore.findKey(key) ?: task
                    val result = DownloadEngine.run(IdjApp.instance, current) { p ->
                        val now = System.currentTimeMillis()
                        val last = lastTick[key] ?: 0L
                        if (now - last >= 900L || p.fraction >= 1f) {
                            lastTick[key] = now
                            mark(key) {
                                it.copy(
                                    progress = p.fraction.coerceIn(0f, 1f),
                                    sizeBytes = p.bytes,
                                    speed = p.speed,
                                )
                            }
                            NotificationCenter.refresh()
                        }
                    }
                    mark(key) {
                        result.copy(
                            status = DlStatus.DONE,
                            progress = 1f,
                            speed = 0,
                            error = null,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                } catch (e: CancellationException) {
                    mark(key) { if (it.status == DlStatus.DONE) it else it.copy(status = DlStatus.PAUSED, speed = 0) }
                    throw e
                } catch (e: Exception) {
                    mark(key) {
                        it.copy(
                            status = DlStatus.FAILED,
                            speed = 0,
                            error = friendly(e),
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                } finally {
                    gate.release()
                    synchronized(lock) { jobs.remove(key) }
                    lastTick.remove(key)
                    NotificationCenter.refresh()
                    pump()
                }
            }
        }
    }

    private fun mark(key: String, block: (DlEpisode) -> DlEpisode) {
        val cur = DownloadStore.findKey(key) ?: return
        DownloadStore.upsert(block(cur))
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
        private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

        fun setLimit(n: Int) {
            synchronized(lock) {
                limit = n.coerceAtLeast(1)
                while (active < limit && waiters.isNotEmpty()) {
                    active++
                    waiters.removeFirst().complete(Unit)
                }
            }
        }

        suspend fun acquire() {
            val wait: CompletableDeferred<Unit>? = synchronized(lock) {
                if (active < limit) {
                    active++
                    null
                } else {
                    CompletableDeferred<Unit>().also { waiters.addLast(it) }
                }
            }
            wait?.await()
        }

        fun release() {
            synchronized(lock) {
                active = (active - 1).coerceAtLeast(0)
                if (active < limit && waiters.isNotEmpty()) {
                    active++
                    waiters.removeFirst().complete(Unit)
                }
            }
        }
    }
}
