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

    /** 有只改了内存、还没写盘的状态（进度 tick）。 */
    private var dirty = false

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

    /** 只更新内存里的进度/速度，写盘交给 [flush]（900ms 一次的 tick 不该重写整份索引）。 */
    fun upsertProgress(item: DlEpisode) = mutate(persist = false) { list ->
        val i = list.indexOfFirst { it.key == item.key }
        if (i >= 0) list[i] = item else list.add(item)
    }

    fun remove(key: String) = mutate { list -> list.removeAll { it.key == key } }

    fun removeSeries(seriesId: String) = mutate { list -> list.removeAll { it.seriesId == seriesId } }

    fun clearFailed() = mutate { list -> list.removeAll { it.status == DlStatus.FAILED } }

    private fun mutate(block: (MutableList<DlEpisode>) -> Unit) = mutate(persist = true, block = block)

    private fun mutate(persist: Boolean, block: (MutableList<DlEpisode>) -> Unit) {
        synchronized(lock) {
            ensureLoadedLocked()
            val list = state.value.toMutableList()
            block(list)
            state.value = list
            if (persist) {
                persistLocked(list)
                dirty = false
            } else {
                dirty = true
            }
        }
    }

    /** 进度类更新只改内存，避免 900ms 一次的整份索引重写；有未落盘改动时由 [flush] 补写。 */
    fun flush() {
        synchronized(lock) {
            if (!dirty) return
            ensureLoadedLocked()
            persistLocked(state.value)
            dirty = false
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val f = indexFile()
        if (!f.isFile) return
        val text = runCatching { f.readText() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return
        val parsed = runCatching { parseIndex(text) }.getOrElse {
            // 读不出来就别让它被下一次写入覆盖掉：留一份坏文件给用户/后续版本排查。
            runCatching { f.copyTo(File(f.parentFile, f.name + ".bad"), overwrite = true) }
            emptyList()
        }
        state.value = parsed.sortedBy { it.ep }
    }

    /** 兼容两种历史格式：`{"v":1,"items":[...]}` 与裸数组。 */
    private fun parseIndex(text: String): List<DlEpisode> {
        val t = text.trim()
        val arr = if (t.startsWith("[")) {
            JSONArray(t)
        } else {
            JSONObject(t).optJSONArray("items") ?: JSONArray()
        }
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { DlEpisode.fromJson(arr.getJSONObject(i)) }.getOrNull()
        }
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

    /**
     * 离线模式下的详情：用索引里的元数据拼一个 HGSeriesDetail，完全不打网络。
     * 只下过第 80 集时 [HGSeriesDetail.totalEps] 不能用 maxOf(ep)，否则详情页会凭空多出 1~79 集；
     * 这里按「下载时记下的整剧集数」兜底，没有就退成已缓存集数。
     */
    fun localDetail(seriesId: String): HGSeriesDetail? {
        val eps = all().filter { it.seriesId == seriesId }.sortedBy { it.ep }
        if (eps.isEmpty()) return null
        val first = eps.first()
        val total = eps.mapNotNull { it.totalEps.takeIf { n -> n > 0 } }.maxOrNull() ?: eps.size
        return HGSeriesDetail(
            seriesId = seriesId,
            title = first.seriesTitle.ifBlank { "本地缓存" },
            cover = first.cover,
            desc = "离线模式：仅展示本机已缓存的剧集。",
            totalEps = maxOf(total, eps.size),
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
                else -> {
                    val f = File(uri.path ?: return false)
                    // 回退成本地播放列表的那一集，分片都在 index.m3u8 的兄弟目录里：
                    // 只删索引文件会留下几十个分片，删了等于没删。
                    // `?.` 让表达式带上 Boolean? 类型，必须补 `?: false` 否则整个 when 推成 Boolean?。
                    if (f.parentFile?.parentFile?.name == "hls") f.parentFile?.deleteRecursively() ?: false else f.delete()
                }
            }
        }.getOrDefault(false)
    }

    /** 离线浏览用：有缓存记录的剧集 id 列表。 */
    fun cachedSeriesIds(): List<String> = series().map { it.seriesId }

    /**
     * 清理一集的下载中间产物。
     *
     * [keepResumable] = true（暂停 / 失败 / 重试）：保留 `.part` 与 cenc 的临时文件，下次能续传。
     * [keepResumable] = false（用户删除任务）：连 cenc 子目录、分片目录、本地播放列表、
     *   播放兜底副本一起删干净。
     *
     * 路径统一由 [DownloadEngine.tag] 生成，避免写入与清理两处字符串各自演化导致漏删。
     */
    fun deleteCacheArtifacts(item: DlEpisode, keepResumable: Boolean = false) {
        val tag = DownloadEngine.tag(item)
        val base = File(ctx.cacheDir, "idj-dl")
        // cenc 的产物在子目录里：cenc/<tag>.mp4 与 cenc/<tag>.mp4.<id>.part
        runCatching {
            File(base, "cenc").listFiles()
                ?.filter { it.name.startsWith("$tag.") }
                ?.forEach { if (!keepResumable || !it.name.endsWith(".part")) it.delete() }
        }
        runCatching {
            base.listFiles()
                ?.filter { it.isFile && it.name.startsWith(tag) }
                ?.forEach { if (!keepResumable && it.name.endsWith(".part")) it.delete() }
        }
        if (keepResumable) return
        runCatching {
            base.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith(tag) }
                ?.forEach { it.deleteRecursively() }
        }
        runCatching { File(ctx.filesDir, "downloads/hls/$tag").deleteRecursively() }
        runCatching {
            val stamp = Integer.toHexString(item.seriesId.hashCode())
            File(ctx.filesDir, "downloads/fallback/ep_${stamp}_${item.ep}.mp4").delete()
        }
    }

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
