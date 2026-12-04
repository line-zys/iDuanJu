package app.iduanju.download

import android.net.Uri
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGEpisode
import app.iduanju.core.hongguo.HGSeriesDetail
import app.iduanju.ui.player.MediaKind
import app.iduanju.ui.player.Playable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 下载索引（filesDir/downloads/index.json）。只做「记录 + 查询」，调度与落盘在 DownloadScheduler/DownloadEngine。
 * 写盘用临时文件 + rename，避免杀进程留下半截 JSON。
 */
object DownloadStore {
    private val lock = Any()
    private val state = MutableStateFlow<List<DlEpisode>>(emptyList())
    val items: StateFlow<List<DlEpisode>> = state
    private var loaded = false

    private val ctx get() = IdjApp.instance.applicationContext

    private fun indexFile(): File = File(ctx.filesDir, "downloads/index.json")

    fun warm() {
        synchronized(lock) { ensureLoadedLocked() }
    }

    fun all(): List<DlEpisode> {
        warm()
        return state.value
    }

    fun find(seriesId: String, ep: Int): DlEpisode? = all().firstOrNull { it.seriesId == seriesId && it.ep == ep }

    fun findKey(key: String): DlEpisode? = all().firstOrNull { it.key == key }

    fun series(): List<DlSeries> {
        val groups = all().groupBy { it.seriesId }
        return groups.mapNotNull { (sid, eps) ->
            val first = eps.firstOrNull() ?: return@mapNotNull null
            DlSeries(sid, first.seriesTitle.ifBlank { sid }, first.cover, eps.sortedBy { it.ep })
        }.sortedByDescending { s -> s.episodes.maxOf { it.updatedAt } }
    }

    fun series(seriesId: String): DlSeries? = series().firstOrNull { it.seriesId == seriesId }

    fun upsert(item: DlEpisode) = mutate { list ->
        val i = list.indexOfFirst { it.key == item.key }
        if (i >= 0) list[i] = item else list.add(item)
    }

    fun remove(key: String) = mutate { list -> list.removeAll { it.key == key } }

    fun removeSeries(seriesId: String) = mutate { list -> list.removeAll { it.seriesId == seriesId } }

    fun clearFailed() = mutate { list -> list.removeAll { it.status == DlStatus.FAILED } }

    private inline fun mutate(block: (MutableList<DlEpisode>) -> Unit) {
        synchronized(lock) {
            ensureLoadedLocked()
            val list = state.value.toMutableList()
            block(list)
            state.value = list
            persistLocked(list)
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val f = indexFile()
        if (!f.isFile) return
        val parsed = runCatching {
            val text = f.readText()
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { i -> runCatching { DlEpisode.fromJson(arr.getJSONObject(i)) }.getOrNull() }
        }.getOrDefault(emptyList())
        state.value = parsed.sortedBy { it.ep }
    }

    private fun persistLocked(list: List<DlEpisode>) {
        runCatching {
            val f = indexFile()
            f.parentFile?.mkdirs()
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(JSONObject().put("v", 1).put("items", arr).toString())
            if (!tmp.renameTo(f)) {
                f.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    /** 播放器入口：本地已完成的集直接给 [Playable]，content:// 与 file 路径都受支持。 */
    fun localPlayable(seriesId: String, ep: Int): Playable? {
        val item = find(seriesId, ep)?.takeIf { it.completed } ?: return null
        val uri = item.localUri?.takeIf { it.isNotBlank() } ?: return null
        val hls = item.kind == "hls"
        return Playable(
            uri = uri,
            quality = item.quality,
            codec = "",
            encrypted = false,
            hls = hls,
            kind = if (hls) MediaKind.Hls else MediaKind.Progressive,
        )
    }

    /** 离线模式下的详情：用索引里的元数据拼一个 HGSeriesDetail，完全不打网络。 */
    fun localDetail(seriesId: String): HGSeriesDetail? {
        val eps = all().filter { it.seriesId == seriesId }.sortedBy { it.ep }
        if (eps.isEmpty()) return null
        val first = eps.first()
        return HGSeriesDetail(
            seriesId = seriesId,
            title = first.seriesTitle.ifBlank { "本地缓存" },
            cover = first.cover,
            desc = "离线模式：仅展示本机已缓存的剧集。",
            totalEps = eps.maxOf { it.ep },
            episodes = eps.map { e ->
                HGEpisode(
                    ep = e.ep,
                    vid = e.vid,
                    duration = (e.durationMs / 1000L).toInt(),
                    title = "第${e.ep}集" + if (e.completed) " · 已缓存" else " · 未缓存",
                )
            },
            source = "本地缓存",
        )
    }

    /**
     * content:// 播放失败时的兜底：把单文件复制进应用私有目录，返回 file 版 Playable。
     * 本地 m3u8（kind = "hls"）依赖相邻分片，不做复制。
     */
    fun copyLocalFallback(seriesId: String, ep: Int): Playable? {
        val item = find(seriesId, ep)?.takeIf { it.completed } ?: return null
        if (item.kind == "hls") return null
        val uri = item.localUri?.takeIf { it.startsWith("content://") } ?: return null
        return runCatching {
            val dir = File(ctx.filesDir, "downloads/fallback").apply { mkdirs() }
            val stamp = Integer.toHexString(seriesId.hashCode())
            val f = File(dir, "ep_${stamp}_$ep.mp4")
            if (!f.isFile || f.length() == 0L) {
                ctx.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                    f.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                } ?: return null
            }
            Playable(
                uri = f.absolutePath,
                quality = item.quality,
                codec = "",
                encrypted = false,
                hls = false,
                kind = MediaKind.Progressive,
            )
        }.getOrNull()
    }

    /** 删除一集：先删本地媒体（MediaStore 行 / 公共文件），再删索引。 */
    fun deleteLocalFile(item: DlEpisode): Boolean {
        val raw = item.localUri ?: return false
        return runCatching {
            val uri = Uri.parse(raw)
            when (uri.scheme?.lowercase()) {
                "content" -> {
                    ctx.contentResolver.delete(uri, null, null)
                    true
                }
                else -> File(uri.path ?: return false).delete()
            }
        }.getOrDefault(false)
    }

    /** 离线浏览用：有缓存记录的剧集 id 列表。 */
    fun cachedSeriesIds(): List<String> = series().map { it.seriesId }

    /** 播放器的文件白名单：公共媒体库、SAF 授权目录、私有兜底目录都算本地可信。 */
    fun isLocalUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "content") return true
        val path = uri.path ?: return false
        val app = runCatching { ctx.packageName }.getOrDefault("app.iduanju")
        return path.contains("/Movies/${DownloadRoots.PUBLIC_FOLDER}/") ||
            path.contains("/${app}/files/downloads/") ||
            path.contains("/cache/idj-dl/")
    }
}
