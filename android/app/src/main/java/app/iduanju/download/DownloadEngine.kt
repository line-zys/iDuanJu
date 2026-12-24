package app.iduanju.download

import android.content.Context
import android.media.MediaMetadataRetriever
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGEpisode
import app.iduanju.core.hongguo.HGStream
import app.iduanju.core.hongguo.HGStreamKind
import app.iduanju.ui.player.CencFile
import app.iduanju.ui.player.EpisodeCache
import app.iduanju.ui.player.MediaKind
import app.iduanju.ui.player.MediaKinds
import app.iduanju.ui.player.PlayerHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 下载内核：一次只负责一集 —— 解析取流 → 按容器分派（MP4 / HLS / CENC）→ 落到公共媒体目录。
 * 断点续传统一落 `cacheDir/idj-dl/<key>.part`；地址带时效，HTTP 403/404 会重新解析一次再续传。
 */
object DownloadEngine {
    data class Progress(val fraction: Float, val bytes: Long, val speed: Long)

    private const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    private const val CHUNK = 64 * 1024

    /** 加密流「连续多久没有新字节」视为卡死（不同于总时长：大文件慢慢下是正常的）。 */
    private const val CENC_STALL_MS = 90_000L

    suspend fun run(ctx: Context, item: DlEpisode, onProgress: (Progress) -> Unit): DlEpisode =
        withContext(Dispatchers.IO) {
            val stream = pickStream(item, force = false)
            val kind = decideKind(stream)
            val out = when (kind) {
                HGStreamKind.mp4Cenc -> downloadCenc(ctx, item, stream, onProgress)
                // 回退只在「分片全都到手、只是封不成 MP4」时发生，由 downloadHls 内部判断；
                // 这里不再吞异常——分片没下完就退成本地播放列表会把半集标成已完成。
                HGStreamKind.hls -> downloadHls(ctx, item, stream, onProgress)
                HGStreamKind.mp4Clear -> downloadProgressive(ctx, item, stream, onProgress)
            }
            item.copy(
                status = DlStatus.DONE,
                progress = 1f,
                speed = 0,
                sizeBytes = out.size,
                localUri = out.uri,
                kind = out.kind,
                // 入队时按默认 mp4 猜的文件名可能是错的（直链可能是 flv/ts，HLS 也可能回退成本地播放列表），
                // 以真正落盘的容器为准覆盖一次。
                fileName = DownloadRoots.episodeFileName(item.ep, if (out.kind == "hls") "m3u8" else out.kind),
                quality = stream.quality?.takeIf { it.isNotBlank() }
                    ?: stream.height.takeIf { it > 0 }?.let { "${it}p" },
                durationMs = out.durationMs,
                root = out.root,
                error = null,
                updatedAt = System.currentTimeMillis(),
            )
        }

    // ── 取流 ─────────────────────────────────────────────────────────────────────────────────────────────

    private suspend fun pickStream(item: DlEpisode, force: Boolean): HGStream {
        val resolved = EpisodeCache.resolve(HGEpisode(item.ep, item.vid), force).await()
        if (resolved.streams.isEmpty()) throw IOException(resolved.err ?: "该集没有可用播放地址")
        // 不预先剔除加密流：红果等源的 1080p 往往就是 CENC，先按画质挑，明文只作为同画质的次要偏好。
        val pref = runCatching { IdjApp.instance.settings.downloadQuality }.getOrDefault("1080p")
        val picked = pickByQuality(resolved.streams, pref)
        android.util.Log.i(
            "IDJ-DL",
            "pick ep=${item.ep} pref=$pref -> quality=${picked.quality} ${picked.width}x${picked.height} " +
                "kind=${picked.kind} bitrate=${picked.bitrate} candidates=" +
                resolved.streams.joinToString(",") { "${it.quality}/${it.width}x${it.height}/${it.kind}" },
        )
        return picked
    }

    /**
     * 下载画质：先按分辨率/名称精确命中（1080p），同画质时明文优先于 CENC；
     * 没有目标就取不高于目标里最高的，再没有就取全量最高——任何片源都不会因为「没有 1080」失败。
     */
    private fun pickByQuality(streams: List<HGStream>, pref: String): HGStream {
        if (streams.isEmpty()) throw IOException("该集没有可用播放地址")
        val target = if (pref == "best") 0 else pref.removeSuffix("p").toIntOrNull() ?: 1080
        data class Cand(val s: HGStream, val h: Int, val clear: Boolean)
        val all = streams.map { s ->
            Cand(s, s.height.takeIf { it > 0 } ?: qualityHeight(s).takeIf { it > 0 } ?: bitrateHeight(s), s.kind != HGStreamKind.mp4Cenc)
        }.sortedWith(
            compareByDescending<Cand> { it.h }
                .thenByDescending { it.clear }
                .thenByDescending { it.s.bitrate }
        )
        if (target <= 0) return all.first().s
        val exact = all.filter { it.h > 0 && kotlin.math.abs(it.h - target) <= 120 }
        if (exact.isNotEmpty()) return exact.first().s
        val byName = all.firstOrNull { c ->
            val hay = (c.s.quality.orEmpty() + " " + c.s.streamId).lowercase()
            hay.contains(target.toString())
        }
        if (byName != null) return byName.s
        val below = all.filter { it.h in 1 until target }
        if (below.isNotEmpty()) return below.first().s
        return all.first().s
    }

    /** quality 形如 "1080p" / "蓝光1080"；streamId 里也常带分辨率。 */
    private fun qualityHeight(s: HGStream): Int {
        val hay = (s.quality.orEmpty() + " " + s.streamId).lowercase()
        return Regex("(\\d{3,4})").find(hay)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun bitrateHeight(s: HGStream): Int = when {
        s.bitrate >= 6_000_000 -> 2160
        s.bitrate >= 3_000_000 -> 1440
        s.bitrate >= 1_500_000 -> 1080
        s.bitrate >= 800_000 -> 720
        s.bitrate >= 400_000 -> 540
        else -> 0
    }

    private fun decideKind(s: HGStream): HGStreamKind {
        if (s.kind == HGStreamKind.mp4Cenc && s.key.isNotEmpty()) return HGStreamKind.mp4Cenc
        val guess = runCatching { MediaKinds.guess(s.url, s.format, s.kind) }.getOrNull()
        return if (guess == MediaKind.Hls) HGStreamKind.hls else HGStreamKind.mp4Clear
    }

    private fun localStream(item: DlEpisode): HGStream {
        val resolved = runCatching {
            val d = EpisodeCache.peekResolved(HGEpisode(item.ep, item.vid))
            d?.streams?.firstOrNull()
        }.getOrNull()
        return resolved ?: HGStream(streamId = "local", quality = item.quality, url = "")
    }

    // ── 直链 MP4 / FLV / TS ────────────────────────────────────────────────────────────────────────────

    private suspend fun downloadProgressive(
        ctx: Context,
        item: DlEpisode,
        stream: HGStream,
        onProgress: (Progress) -> Unit,
    ): Quad {
        val part = File(ctx.cacheDir, "idj-dl/${tag(item)}.part").apply { parentFile?.mkdirs() }
        var source = stream
        var attempt = 0
        while (true) {
            try {
                fetchInto(ctx, source, part, item, onProgress)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 地址过期：重新解析一次，已下好的字节继续用。
                if (attempt++ < 1 && isExpired(e)) {
                    source = pickStream(item, force = true)
                    continue
                }
                throw e
            }
        }
        val duration = readDuration(ctx, part.absolutePath)
        // 直链不一定是 MP4：FLV/TS/MKV 直接按 video/mp4 存进去，播放器会当成坏文件。
        val (mime, ext) = containerOf(source)
        val sink = DownloadRoots.openSink(
            ctx,
            item.seriesTitle,
            DownloadRoots.episodeFileName(item.ep, ext),
            mime,
            IdjApp.instance.settings.downloadTreeUri.takeIf { it.isNotBlank() },
        )
        try {
            sink.writeFrom(part)
            sink.finish()
        } catch (e: Exception) {
            sink.abort()
            throw e
        }
        val size = part.length()
        part.delete()
        return Quad(sink.uri.toString(), part.absolutePath, size, ext, sink.root, duration)
    }

    /** 直链容器：先看 URL 后缀，再看 format 提示，默认 mp4。返回 (mime, 扩展名)。 */
    private fun containerOf(s: HGStream): Pair<String, String> {
        // 只看路径后缀和 format，不做「整个 URL 里包含 mov」这种判断：
        // 那样 /movie/123.mp4 会被认成 quicktime。
        val ext = s.url.substringBefore('?').substringBefore('#').lowercase().substringAfterLast('.', "")
        val fmt = s.format.orEmpty().lowercase()
        return when {
            ext == "flv" || fmt.contains("flv") -> "video/x-flv" to "flv"
            ext == "webm" || fmt.contains("webm") -> "video/webm" to "webm"
            ext == "mkv" || fmt.contains("mkv") || fmt.contains("matroska") -> "video/x-matroska" to "mkv"
            ext == "ts" || fmt.contains("mpegts") -> "video/mp2t" to "ts"
            ext == "m4a" || fmt.contains("m4a") -> "audio/mp4" to "m4a"
            ext == "mp3" || fmt.contains("mp3") -> "audio/mpeg" to "mp3"
            ext == "mov" || fmt == "mov" -> "video/quicktime" to "mov"
            else -> "video/mp4" to "mp4"
        }
    }

    private suspend fun fetchInto(ctx: Context, stream: HGStream, part: File, item: DlEpisode, onProgress: (Progress) -> Unit) {
        val client = PlayerHttp.client(true)
        val headers = PlayerHttp.safe(stream.headers)
        var offset = if (part.isFile) part.length() else 0L
        val builder = Request.Builder().url(stream.url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (headers.keys.none { it.equals("user-agent", true) }) builder.header("User-Agent", UA)
        if (offset > 0) builder.header("Range", "bytes=$offset-")
        val call = client.newCall(builder.build())
        // 协程取消（暂停/删除）时主动断掉阻塞中的 socket，否则会把当前这一集读完才停。
        val canceller = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("下载失败 HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("下载失败：响应为空")
                val append = resp.code == 206
                if (!append) offset = 0L
                val total = when {
                    append -> contentRangeTotal(resp.header("Content-Range")) ?: (offset + body.contentLength())
                    else -> body.contentLength().takeIf { it > 0 } ?: stream.size.toLong()
                }
                var written = offset
                var lastTick = 0L
                var lastBytes = written
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(CHUNK)
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            written += n
                            val now = System.currentTimeMillis()
                            if (now - lastTick >= 320) {
                                val speed = if (lastTick == 0L) 0L else ((written - lastBytes) * 1000 / (now - lastTick))
                                lastTick = now
                                lastBytes = written
                                val fraction = if (total > 0) (written.toFloat() / total).coerceIn(0f, 0.99f) else 0f
                                onProgress(Progress(fraction, written, speed))
                            }
                        }
                    }
                }
                if (total > 0 && written < total) throw IOException("下载中断：$written/$total")
            }
        } finally {
            canceller.dispose()
        }
    }

    // ── HLS ──────────────────────────────────────────────────────────────────────────────────────────

    private class Seg(val url: String, val range: Long, val length: Long, val key: KeyInfo?)
    private class KeyInfo(val method: String, val uri: String, val iv: ByteArray?)

    private suspend fun downloadHls(
        ctx: Context,
        item: DlEpisode,
        stream: HGStream,
        onProgress: (Progress) -> Unit,
    ): Quad {
        val base = URI(stream.url)
        // 插件源可能把整条播放列表直接内联（hlsManifest），而它给的那个 url 在下载器这边取不到；
        // 有内联就用内联，别再打网络。
        val inlinePlaylist = stream.hlsManifest?.takeIf { it.isNotBlank() }
        val master = inlinePlaylist ?: fetchText(stream)
        var mediaText = master
        var mediaUrl = stream.url
        if (master.contains("#EXT-X-STREAM-INF")) {
            val pref = runCatching { IdjApp.instance.settings.downloadQuality }.getOrDefault("1080p")
            val variant = pickVariant(master, base, pref)
            android.util.Log.i("IDJ-DL", "hls ep=${item.ep} target=$pref picked=${variant ?: "none"}")
            if (!variant.isNullOrBlank()) {
                mediaUrl = variant
                mediaText = fetchText(stream, mediaUrl)
            }
        }
        // 缓存目录带上变体 URL 的哈希：换画质/换 CDN 后不会把不同清晰度的分片混拼成一集。
        val dir = File(ctx.cacheDir, "idj-dl/${tag(item)}-${md5(mediaUrl).take(8)}").apply { mkdirs() }
        val (segs, seq) = parseMedia(mediaText, mediaUrl)
        if (segs.isEmpty()) throw IOException("播放列表没有分片")

        // 一条播放列表里 key 可以中途更换（甚至换 IV），所以按 URI 缓存、按分片各自解密。
        // 插件源还可能把 key 直接内联在 stream.key（32 位 hex）：那种地址在下载器这边取不到，
        // 优先用内联 key，取不到再回落到 playlist 里的 URI。
        // 只认「声明自己是 HLS 的流」或「插件内联了播放列表的流」：前者和播放器侧
        // EpisodeCache.localPlaylist 的 hasHlsKey 判断一致；后者是因为插件既然内联了 key，
        // 就必然也内联了 manifest（key 的 URI 在下载器这边取不到）。不这么卡的话，
        // 一条 32 位 hex 的 CENC key 落到 URL 恰好像 m3u8 的普通流上，会被当成 AES key 解出乱码。
        val inlineKey = stream.key
            .takeIf { (stream.kind == HGStreamKind.hls || inlinePlaylist != null) && it.length == 32 }
            ?.let { hex(it) }?.takeIf { it.size == 16 }
        val keyCache = HashMap<String, ByteArray>()
        fun keyFor(k: KeyInfo?): ByteArray? {
            if (k == null || !k.method.equals("AES-128", true)) return null
            if (inlineKey != null) return inlineKey
            return keyCache.getOrPut(k.uri) { fetchKey(stream, k.uri) }
        }
        // 只支持明文与 AES-128：SAMPLE-AES 等分片解不开，落盘就是一堆密文。
        // 放在下载循环之前失败，避免白下几十个分片再报错。
        segs.firstOrNull { it.key != null && !it.key.method.equals("AES-128", true) }?.let { seg ->
            throw IOException("不支持的加密方式（${seg.key?.method ?: "未知"}）")
        }

        var done = 0
        var lastTick = 0L
        var lastBytes = 0L
        var bytes = 0L
        val pieces = ArrayList<File>(segs.size)
        for ((i, seg) in segs.withIndex()) {
            val f = File(dir, "seg_%05d.ts".format(i))
            pieces.add(f)
            // 分片先写 .part，只有完整落盘才 rename 成正式名；所以「正式文件存在且非空」就等于「这段下完了」。
            // 旧写法要求 f.length() == seg.length，而普通播放列表里 seg.length 恒为 0，续传永远命中不了。
            if (f.isFile && f.length() > 0 && (seg.length <= 0 || f.length() == seg.length)) {
                done++
                bytes += f.length()
                continue
            }
            val tmp = File(dir, f.name + ".part")
            fetchTo(stream, seg, tmp)
            bytes += tmp.length()
            val key = keyFor(seg.key)
            if (key != null) {
                // IV 缺省时按规范用「媒体序号 + 分片下标」当 IV，逐片不同。
                decrypt(tmp, f, key, seg.key?.iv, seq + i)
            } else if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
            done++
            val now = System.currentTimeMillis()
            val speed = if (lastTick == 0L) 0L else ((bytes - lastBytes) * 1000 / (now - lastTick))
            lastTick = now
            lastBytes = bytes
            onProgress(Progress((done.toFloat() / segs.size) * 0.95f, bytes, speed))
        }

        // 首选：重封装成单个 MP4，第三方播放器直接可播。
        val merged = File(dir, "merged.mp4")
        val ok = runCatching { HlsRemuxer.remux(pieces, merged) }.getOrDefault(false)
        if (ok && merged.isFile && merged.length() > 0) {
            val sink = DownloadRoots.openSink(
                ctx, item.seriesTitle, DownloadRoots.episodeFileName(item.ep), "video/mp4",
                IdjApp.instance.settings.downloadTreeUri.takeIf { it.isNotBlank() },
            )
            try {
                sink.writeFrom(merged)
                sink.finish()
            } catch (e: Exception) {
                sink.abort()
                throw e
            }
            val size = merged.length()
            val duration = readDuration(ctx, merged.absolutePath)
            dir.deleteRecursively()
            return Quad(sink.uri.toString(), merged.absolutePath, size, "mp4", sink.root, duration)
        }
        // 分片已经全部到手、只是封不成 MP4（fMP4 / 编码不认识）：退成本地播放列表。
        android.util.Log.w("IDJ-DL", "remux failed ep=${item.ep}, falling back to local m3u8")
        return hlsPlaylistFallback(ctx, item, dir, segs, seq, onProgress)
    }

    /** 封装失败时退成本地 m3u8（私有目录，只保证本 App 离线播放）。调用前必须确认分片已全部落盘。 */
    private fun hlsPlaylistFallback(
        ctx: Context,
        item: DlEpisode,
        cacheDir: File,
        segs: List<Seg>,
        seq: Long,
        onProgress: (Progress) -> Unit,
    ): Quad {
        // 只认本次播放列表里的这些下标：缓存目录是按集复用的，上一轮的旧分片可能比这次多，
        // 用总数比较会误报「不完整」。
        val segments = segs.indices.map { File(cacheDir, "seg_%05d.ts".format(it)) }
        val missing = segments.count { !it.isFile || it.length() <= 0 }
        if (missing > 0) throw IOException("分片不完整（缺 $missing/${segs.size}），请重试")
        val dir = File(ctx.filesDir, "downloads/hls/${tag(item)}").apply { mkdirs() }
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        segments.forEach { it.copyTo(File(dir, it.name), overwrite = true) }

        // 落盘的分片在 downloadHls 里已经逐片解密过了，这里绝不能再标 AES：
        // 标了就会二次解密，得到一堆乱码。整条播放列表统一声明未加密即可。
        val lines = StringBuilder()
        lines.appendLine("#EXTM3U")
        lines.appendLine("#EXT-X-VERSION:3")
        lines.appendLine("#EXT-X-TARGETDURATION:10")
        lines.appendLine("#EXT-X-MEDIA-SEQUENCE:$seq")
        lines.appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
        lines.appendLine("#EXT-X-KEY:METHOD=NONE")
        for (i in segs.indices) {
            lines.appendLine("seg_%05d.ts".format(i))
        }
        lines.appendLine("#EXT-X-ENDLIST")
        File(dir, "index.m3u8").writeText(lines.toString())
        cacheDir.deleteRecursively()
        val total = dir.listFiles()?.sumOf { it.length() } ?: 0L
        onProgress(Progress(1f, total, 0))
        val index = File(dir, "index.m3u8")
        return Quad(index.absolutePath, index.absolutePath, total, "hls", DownloadRoots.ROOT_PRIVATE)
    }

    /** master playlist 按目标分辨率选变体；没有目标就取最高分辨率 / 最高带宽。 */
    private fun pickVariant(text: String, base: URI, pref: String): String? {
        data class Variant(val url: String, val h: Int, val bw: Long)
        val lines = text.lines().map { it.trim() }
        val list = ArrayList<Variant>()
        for ((i, l) in lines.withIndex()) {
            if (!l.uppercase().startsWith("#EXT-X-STREAM-INF")) continue
            val h = Regex("RESOLUTION=\\d+x(\\d+)", RegexOption.IGNORE_CASE)
                .find(l)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val u = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            list.add(Variant(resolve(base, u), h, bw))
        }
        if (list.isEmpty()) return null
        val target = if (pref == "best") 0 else pref.removeSuffix("p").toIntOrNull() ?: 1080
        if (target <= 0) return (list.maxByOrNull { it.h } ?: list.maxByOrNull { it.bw })?.url
        list.filter { it.h in (target - 120)..(target + 120) }.maxByOrNull { it.h }?.let { return it.url }
        list.filter { it.h in 1 until target }.maxByOrNull { it.h }?.let { return it.url }
        return (list.maxByOrNull { it.h } ?: list.maxByOrNull { it.bw })?.url
    }

    private fun parseMedia(text: String, baseUrl: String): Pair<List<Seg>, Long> {
        val base = URI(baseUrl)
        val segs = ArrayList<Seg>()
        // #EXT-X-KEY 是「从这行开始一直生效」的状态，不是全局单值：换 key 后必须逐片记下来。
        var key: KeyInfo? = null
        var seq = 0L
        var pendingRange = -1L
        var pendingLen = 0L
        var lastEnd = -1L
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = line.substringAfter(':')
                    val method = attr(attrs, "METHOD") ?: ""
                    val uri = attr(attrs, "URI") ?: ""
                    val ivHex = attr(attrs, "IV")?.removePrefix("0x")?.removePrefix("0X")
                    val iv = ivHex?.let { hex(it) }
                    key = if (method.equals("NONE", true)) null else KeyInfo(method, resolve(base, uri), iv)
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val v = line.substringAfter(':')
                    pendingLen = v.substringBefore('@').trim().toLongOrNull() ?: 0L
                    pendingRange = v.substringAfter('@', "").trim().toLongOrNull() ?: -1L
                }
                line.startsWith("#") -> Unit
                else -> {
                    val url = resolve(base, line)
                    // 省略 @offset 时按规范接在上一个分片的结尾。
                    val start = when {
                        pendingRange >= 0 -> pendingRange
                        pendingLen > 0 && lastEnd >= 0 -> lastEnd
                        else -> 0L
                    }
                    segs.add(Seg(url, start, pendingLen, key))
                    if (pendingLen > 0) lastEnd = start + pendingLen
                    pendingRange = -1L
                    pendingLen = 0L
                }
            }
        }
        return segs to seq
    }

    private fun attr(s: String, name: String): String? {
        val m = Regex("$name\\s*=\\s*\"([^\"]*)\"").find(s) ?: return null
        return m.groupValues.getOrNull(1)
    }

    private fun resolve(base: URI, ref: String): String = runCatching { base.resolve(URI(ref.replace(" ", "%20"))).toString() }.getOrDefault(ref)

    private fun fetchText(stream: HGStream, url: String = stream.url): String {
        val b = Request.Builder().url(url)
        PlayerHttp.safe(stream.headers).forEach { (k, v) -> b.header(k, v) }
        if (stream.headers.keys.none { it.equals("user-agent", true) }) b.header("User-Agent", UA)
        PlayerHttp.client(true).newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("播放列表 HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: throw IOException("播放列表为空")
            return String(bytes, Charsets.UTF_8)
        }
    }

    private fun fetchKey(stream: HGStream, url: String): ByteArray {
        val b = Request.Builder().url(url)
        PlayerHttp.safe(stream.headers).forEach { (k, v) -> b.header(k, v) }
        PlayerHttp.client(true).newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("解密 key HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: throw IOException("解密 key 为空")
            if (bytes.size != 16) throw IOException("解密 key 长度异常")
            return bytes
        }
    }

    private suspend fun fetchTo(stream: HGStream, seg: Seg, dest: File) {
        val b = Request.Builder().url(seg.url)
        PlayerHttp.safe(stream.headers).forEach { (k, v) -> b.header(k, v) }
        if (seg.length > 0) b.header("Range", "bytes=${seg.range}-${seg.range + seg.length - 1}")
        val call = PlayerHttp.client(true).newCall(b.build())
        val canceller = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("分片 HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("分片为空")
                // 服务器忽略 Range 返回 200 时，只有当「返回长度 != 期望长度」才算错：
                // BYTERANGE 覆盖整个文件（0 起、长度等于文件大小）返回 200 在语义上是正确的。
                if (seg.length > 0 && resp.code != 206) {
                    val len = body.contentLength()
                    if (len < 0 || len != seg.length) {
                        throw IOException("分片不支持范围请求（HTTP ${resp.code}，长度 $len ≠ ${seg.length}）")
                    }
                }
                body.byteStream().use { src -> dest.outputStream().use { out -> src.copyTo(out, CHUNK) } }
            }
        } finally {
            canceller.dispose()
        }
    }

    private fun decrypt(src: File, dest: File, key: ByteArray, iv: ByteArray?, sequence: Long) {
        val spec = SecretKeySpec(key, "AES")
        val ivBytes = iv ?: ByteArray(16).also { b -> var s = sequence; for (i in 15 downTo 0) { b[i] = (s and 0xff).toByte(); s = s shr 8 } }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, spec, IvParameterSpec(ivBytes))
        val plain = runCatching { cipher.doFinal(src.readBytes()) }.getOrElse {
            // 有些切片不补 padding，退回 NoPadding 并手工裁掉尾部。
            val c2 = Cipher.getInstance("AES/CBC/NoPadding")
            c2.init(Cipher.DECRYPT_MODE, spec, IvParameterSpec(ivBytes))
            c2.doFinal(src.readBytes())
        }
        dest.writeBytes(plain)
        src.delete()
    }

    // ── CENC（红果加密流）：复用播放器的分段解密内核 ───────────────────────────────────────────────────

    private suspend fun downloadCenc(
        ctx: Context,
        item: DlEpisode,
        stream: HGStream,
        onProgress: (Progress) -> Unit,
    ): Quad {
        val id = tag(item)
        val dir = File(ctx.cacheDir, "idj-dl/cenc").apply { mkdirs() }
        val target = File(dir, "$id.mp4")
        val urls = listOfNotNull(stream.url, stream.backupURL?.takeIf { it.isNotBlank() && it != stream.url })
        // 不复用播放器的 CencStore：它会对非焦点文件 relax()（把预取额度清零），
        // 也会按 MAX_OPEN 淘汰 readers==0 的条目，下载任务会因此永久卡在「未完成」。
        val file = CencFile(id, urls, PlayerHttp.safe(stream.headers), stream.key, target) {}
        try {
            file.prefetch(Long.MAX_VALUE)
            val declared = stream.size.toLong().takeIf { it > 0 } ?: 0L
            var lastBytes = -1L
            var lastAt = 0L
            var stalledSince = System.currentTimeMillis()
            while (!file.complete && !file.isFailed && !file.isClosed) {
                currentCoroutineContext().ensureActive()
                // 进度必须读 CencFile 自己记的已落盘字节：下载期间数据写在 part 上，
                // target.length() 在整个过程中恒为 0（只有 finish() 的 rename 才生成它）。
                val got = file.downloadedBytes
                if (got != lastBytes) {
                    val now = System.currentTimeMillis()
                    val expected = declared.takeIf { it > 0 } ?: file.totalBytes
                    val speed = if (lastAt > 0L && now > lastAt) (got - lastBytes) * 1000 / (now - lastAt) else 0L
                    val fraction = if (expected > 0) {
                        (got.toFloat() / expected).coerceIn(0f, 0.99f)
                    } else {
                        (0.05f + got.toFloat() / (8f * 1024 * 1024) * 0.45f).coerceIn(0f, 0.5f)
                    }
                    lastBytes = got
                    lastAt = now
                    stalledSince = now
                    onProgress(Progress(fraction, got, speed.coerceAtLeast(0L)))
                } else if (System.currentTimeMillis() - stalledSince > CENC_STALL_MS) {
                    throw IOException("加密流下载停滞（已下载 ${DownloadRoots.formatBytes(got)}）")
                }
                delay(400)
            }
            if (!file.complete) throw IOException("加密流下载失败")
        } catch (e: Throwable) {
            // 暂停/删除/失败：只停传，不删 part（删除任务时的清理由 DownloadStore 负责）。
            file.halt()
            throw e
        }
        val sink = DownloadRoots.openSink(
            ctx, item.seriesTitle, DownloadRoots.episodeFileName(item.ep), "video/mp4",
            IdjApp.instance.settings.downloadTreeUri.takeIf { it.isNotBlank() },
        )
        try {
            sink.writeFrom(target)
            sink.finish()
        } catch (e: Exception) {
            sink.abort()
            throw e
        }
        val size = target.length()
        val duration = readDuration(ctx, target.absolutePath)
        target.delete()
        return Quad(sink.uri.toString(), target.absolutePath, size, "mp4", sink.root, duration)
    }

    // ── 工具 ─────────────────────────────────────────────────────────────────────────────────────────

    private data class Quad(
        val uri: String,
        val path: String,
        val size: Long,
        val kind: String,
        val root: String,
        val durationMs: Long = 0L,
    )

    /** 一集下载中间产物的目录前缀。清理时必须用同一个函数，否则会漏删（见 DownloadStore.deleteCacheArtifacts）。 */
    internal fun tag(item: DlEpisode): String = md5("${item.seriesId}|${item.ep}|${item.vid}").take(16)

    private fun md5(s: String): String = MessageDigest.getInstance("MD5")
        .digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun hex(s: String): ByteArray? = runCatching {
        ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }.getOrNull()

    private fun contentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        return header.substringAfterLast('/').trim().toLongOrNull()
    }

    private fun isExpired(e: Exception): Boolean {
        val msg = e.message.orEmpty()
        return msg.contains("403") || msg.contains("404") || msg.contains("410") || msg.contains("401")
    }

    private fun readDuration(ctx: Context, path: String): Long = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(path)
            (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "0").toLongOrNull() ?: 0L
        } finally {
            runCatching { r.release() }
        }
    }.getOrDefault(0L)
}
