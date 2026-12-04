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
    fun remux(pieces: List<File>, out: File): Boolean {
        if (pieces.isEmpty()) return false
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        val trackMap = LinkedHashMap<Int, Int>()
        val lastPts = HashMap<Int, Long>()
        var shiftUs = 0L
        val buffer = ByteBuffer.allocateDirect(8 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        return try {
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
                        while (true) {
                            val size = extractor.readSampleData(buffer, 0)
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
            out.isFile && out.length() > 0
        } catch (e: Exception) {
            runCatching { out.delete() }
            false
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
