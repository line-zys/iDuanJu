package app.iduanju.data

import android.util.Log
import app.iduanju.IdjApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 红果云端历史只回 seriesId 时，后台补剧名/封面：并发 3、单条 25s、最多 40 条、总预算 4 分钟。
 * 成功后写回 LibraryStore 并持久化，UI 立刻刷新；查不到的保留 displayTitle 占位，绝不裸露数字 ID。
 */
object HistoryMetaEnricher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    fun enrichAsync(items: List<WatchProgress>) {
        if (items.isEmpty()) return
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            try {
                withTimeoutOrNull(240_000L) { run(items) }
            } catch (e: Exception) {
                Log.w("IDJ-HIST", "enrich aborted", e)
            } finally {
                running.set(false)
            }
        }
    }

    private suspend fun run(items: List<WatchProgress>) {
        val missing = items
            .filter { it.title.isBlank() || looksLikeSeriesId(it.title) || it.cover.isBlank() }
            .distinctBy { it.seriesId }
            .take(40)
        if (missing.isEmpty()) return
        Log.i("IDJ-HIST", "start missing=${missing.size}/${items.size}")
        var ok = 0
        for (chunk in missing.chunked(3)) {
            val batch = coroutineScope {
                chunk.map { p ->
                    async {
                        p.seriesId to withTimeoutOrNull(25_000L) {
                            runCatching { Catalog.load(p.seriesId) }.getOrNull()
                        }
                    }
                }.awaitAll()
            }
            for ((sid, detail) in batch) {
                val t = detail?.title?.trim().orEmpty()
                if (t.isEmpty() || looksLikeSeriesId(t)) continue
                val cover = detail?.cover?.trim().orEmpty()
                withContext(Dispatchers.Main) {
                    IdjApp.instance.library.updateHistoryMeta(sid, t, cover)
                }
                ok++
            }
            Log.i("IDJ-HIST", "batch ok=$ok/${missing.size}")
        }
        Log.i("IDJ-HIST", "finished ok=$ok")
    }
}
