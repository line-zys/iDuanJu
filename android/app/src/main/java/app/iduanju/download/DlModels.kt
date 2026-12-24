package app.iduanju.download

import org.json.JSONObject

/** 单集下载状态。RUNNING 不落盘：进程重启后统一回落到 PAUSED。 */
enum class DlStatus { QUEUED, RUNNING, PAUSED, DONE, FAILED }

/**
 * 一集离线缓存。索引只记录「文件在哪、多大、什么容器」，播放时据此构造 [app.iduanju.ui.player.Playable]。
 * 默认落到系统公共媒体目录，第三方播放器可直接看到；[kind] = "hls" 表示无法封装成 MP4、只能本地播放列表。
 */
data class DlEpisode(
    val seriesId: String,
    val ep: Int,
    val vid: String,
    val seriesTitle: String,
    val cover: String = "",
    var fileName: String = "",
    var status: DlStatus = DlStatus.QUEUED,
    var progress: Float = 0f,
    var speed: Long = 0L,
    var sizeBytes: Long = 0L,
    var localUri: String? = null,
    var kind: String = "mp4",
    var quality: String? = null,
    var durationMs: Long = 0L,
    var error: String? = null,
    var root: String = "public",
    /** 下载时整剧的集数；离线详情页靠它还原「全 N 集」，0 = 未知。 */
    var totalEps: Int = 0,
    var updatedAt: Long = System.currentTimeMillis(),
) {
    val key: String get() = key(seriesId, ep)
    val completed: Boolean get() = status == DlStatus.DONE && !localUri.isNullOrEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("seriesId", seriesId)
        put("ep", ep)
        put("vid", vid)
        put("seriesTitle", seriesTitle)
        put("cover", cover)
        put("fileName", fileName)
        put("status", if (status == DlStatus.RUNNING) DlStatus.PAUSED.name else status.name)
        put("progress", progress.toDouble())
        put("sizeBytes", sizeBytes)
        put("localUri", localUri ?: "")
        put("kind", kind)
        put("quality", quality ?: "")
        put("durationMs", durationMs)
        put("error", error ?: "")
        put("root", root)
        put("totalEps", totalEps)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun key(seriesId: String, ep: Int): String = "$seriesId#$ep"

        fun fromJson(o: JSONObject): DlEpisode {
            val raw = runCatching { DlStatus.valueOf(o.optString("status", DlStatus.PAUSED.name)) }.getOrDefault(DlStatus.PAUSED)
            return DlEpisode(
                seriesId = o.optString("seriesId"),
                ep = o.optInt("ep"),
                vid = o.optString("vid"),
                seriesTitle = o.optString("seriesTitle"),
                cover = o.optString("cover"),
                fileName = o.optString("fileName"),
                status = if (raw == DlStatus.RUNNING) DlStatus.PAUSED else raw,
                progress = o.optDouble("progress", 0.0).toFloat(),
                sizeBytes = o.optLong("sizeBytes"),
                localUri = o.optString("localUri").takeIf { it.isNotEmpty() },
                kind = o.optString("kind", "mp4"),
                quality = o.optString("quality").takeIf { it.isNotEmpty() },
                durationMs = o.optLong("durationMs"),
                error = o.optString("error").takeIf { it.isNotEmpty() },
                root = o.optString("root", "public"),
                totalEps = o.optInt("totalEps"),
                updatedAt = o.optLong("updatedAt"),
            )
        }
    }
}

/** 按剧集聚合的卡片模型：下载中 / 已完成两个 Tab 都用它。 */
data class DlSeries(
    val seriesId: String,
    val title: String,
    val cover: String,
    val episodes: List<DlEpisode>,
) {
    val total: Int get() = episodes.size
    val completed: Int get() = episodes.count { it.completed }
    val failed: Int get() = episodes.count { it.status == DlStatus.FAILED }
    val active: Boolean get() = episodes.any { it.status == DlStatus.RUNNING || it.status == DlStatus.QUEUED }
    val bytes: Long get() = episodes.sumOf { it.sizeBytes }
    val speed: Long get() = episodes.sumOf { it.speed }
    val progress: Float
        get() = if (total == 0) 0f
        else (episodes.sumOf { if (it.completed) 1.0 else it.progress.coerceIn(0f, 1f).toDouble() } / total).toFloat()
    /** 已完成 Tab 的「已下载集数」按真实落盘集算，暂停/失败的不算。 */
    val doneEpisodes: List<DlEpisode> get() = episodes.filter { it.completed }.sortedBy { it.ep }
}
