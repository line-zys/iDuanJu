package app.iduanju.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * 把 HLS 的 TS 分片重封装成单个 MP4（H.264/H.265 + AAC 常见情况），这样第三方播放器也能识别。
 * 不转码；遇到 fMP4（.m4s）或解封装器不认的分片就返回 false，由调用方回退成本地 m3u8。
 */
object HlsRemuxer {
    /** 起始缓冲区 1MB，遇到大关键帧再翻倍——之前固定 8MB direct，10 并发就是 80MB 常驻。 */
    private const val INITIAL_BUFFER = 1 * 1024 * 1024
    private const val MAX_BUFFER = 32 * 1024 * 1024

    fun remux(pieces: List<File>, out: File): Boolean {
        if (pieces.isEmpty()) return false
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        var wroteSomething = false
        val trackMap = LinkedHashMap<Int, Int>()
        val lastPts = HashMap<Int, Long>()
        var shiftUs = 0L
        var buffer = ByteBuffer.allocateDirect(INITIAL_BUFFER)
        val info = MediaCodec.BufferInfo()
        var ok = false
        try {
            for (piece in pieces) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(piece.absolutePath)
                    if (!started) {
                        for (i in 0 until extractor.trackCount) {
                            val format: MediaFormat = extractor.getTrackFormat(i)
                            val mime = runCatching { format.getString(MediaFormat.KEY_MIME) }.getOrNull() ?: continue
                            if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                            trackMap[i] = muxer.addTrack(format)
                        }
                        if (trackMap.isEmpty()) return false
                        muxer.start()
                        started = true
                    }
                    if (trackMap.isEmpty()) return false
                    var segmentEnd = shiftUs
                    for ((srcIdx, dstIdx) in trackMap) {
                        if (srcIdx >= extractor.trackCount) continue
                        extractor.selectTrack(srcIdx)
                        // 关键：extractor 的采样游标是全局的。上一轨读完就停在文件尾，
                        // 直接 selectTrack 下一轨会立刻读到 -1，声音整段丢掉。
                        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        while (true) {
                            var size = runCatching { extractor.readSampleData(buffer, 0) }.getOrElse { -1 }
                            if (size < 0 && buffer.capacity() < MAX_BUFFER) {
                                // 单个采样比缓冲区大：翻倍后重试。
                                buffer = ByteBuffer.allocateDirect(minOf(buffer.capacity() * 2, MAX_BUFFER))
                                size = runCatching { extractor.readSampleData(buffer, 0) }.getOrElse { -1 }
                            }
                            if (size < 0) break
                            val pts = extractor.sampleTime + shiftUs
                            val minPts = (lastPts[dstIdx] ?: Long.MIN_VALUE) + 1
                            info.presentationTimeUs = maxOf(pts, minPts)
                            info.size = size
                            info.offset = 0
                            info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                            muxer.writeSampleData(dstIdx, buffer, info)
                            wroteSomething = true
                            lastPts[dstIdx] = info.presentationTimeUs
                            segmentEnd = maxOf(segmentEnd, info.presentationTimeUs + 1_000)
                            extractor.advance()
                        }
                        extractor.unselectTrack(srcIdx)
                    }
                    shiftUs = segmentEnd
                } finally {
                    runCatching { extractor.release() }
                }
            }
            ok = wroteSomething && out.isFile && out.length() > 0
        } catch (e: Exception) {
            ok = false
        } finally {
            // stop() 失败意味着 moov / 索引没写完整：这种文件长度 > 0 也放不出来。
            val stopped = if (started) runCatching { muxer.stop() }.isSuccess else false
            runCatching { muxer.release() }
            if (!ok || !stopped) {
                ok = false
                runCatching { out.delete() }
            }
        }
        return ok
    }
}
