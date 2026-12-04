package app.iduanju.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 下载落地位置。默认走系统公共媒体目录（Android 10+ MediaStore / 10 以下公共 Movies + 媒体扫描），
 * 这样 MX Player / VLC / 系统相册都能直接扫到；用户用 SAF 选过目录时走 DocumentFile，失败自动回落公共目录。
 */
object DownloadRoots {
    const val PUBLIC_FOLDER = "iDuanJu"
    const val ROOT_PUBLIC = "public"
    const val ROOT_SAF = "saf"
    const val ROOT_PRIVATE = "private"

    fun sanitize(name: String): String = name
        .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_")
        .trim()
        .trimStart('.')
        .ifEmpty { "未命名" }
        .take(60)

    fun episodeFileName(ep: Int, mime: String = "video/mp4"): String {
        val ext = if (mime.contains("mpegurl")) "m3u8" else "mp4"
        return "第%03d集.%s".format(ep, ext)
    }

    /** 一次下载的可写目标：finish() 之后才让它出现在媒体库里（IS_PENDING=0 或 scanFile）。 */
    class Sink internal constructor(
        val uri: Uri,
        val displayPath: String,
        val root: String,
        private val stream: OutputStream,
        private val onFinish: () -> Unit,
        private val onAbort: () -> Unit,
    ) {
        private var closed = false

        fun writeFrom(file: File) {
            file.inputStream().use { copy(it) }
        }

        fun copy(input: InputStream) {
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                stream.write(buf, 0, n)
            }
        }

        fun finish() {
            if (closed) return
            closed = true
            runCatching { stream.flush() }
            runCatching { stream.close() }
            onFinish()
        }

        fun abort() {
            if (closed) return
            closed = true
            runCatching { stream.close() }
            onAbort()
        }
    }

    fun openSink(ctx: Context, seriesTitle: String, fileName: String, mime: String, treeUri: String?): Sink {
        if (!treeUri.isNullOrBlank()) {
            runCatching { safSink(ctx, treeUri, seriesTitle, fileName, mime) }.getOrNull()?.let { return it }
        }
        return if (Build.VERSION.SDK_INT >= 29) mediaStoreSink(ctx, seriesTitle, fileName, mime)
        else legacySink(ctx, seriesTitle, fileName, mime)
    }

    /** 应用私有目录的最后兜底：公共目录与 SAF 都不可写时仍然能下载，只是第三方播放器看不到。 */
    fun privateSink(ctx: Context, seriesTitle: String, fileName: String): Sink {
        val dir = File(ctx.filesDir, "downloads/private/${sanitize(seriesTitle)}").apply { mkdirs() }
        val f = File(dir, fileName)
        return Sink(Uri.fromFile(f), f.absolutePath, ROOT_PRIVATE, FileOutputStream(f), {}, { runCatching { f.delete() } })
    }

    private fun mediaStoreSink(ctx: Context, seriesTitle: String, fileName: String, mime: String): Sink {
        val resolver = ctx.contentResolver
        val relPath = "${Environment.DIRECTORY_MOVIES}/$PUBLIC_FOLDER/${sanitize(seriesTitle)}/"
        runCatching {
            resolver.delete(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                "${MediaStore.Video.Media.DISPLAY_NAME}=? AND ${MediaStore.Video.Media.RELATIVE_PATH}=?",
                arrayOf(fileName, relPath),
            )
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            put(MediaStore.Video.Media.RELATIVE_PATH, relPath)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法在系统媒体库创建文件")
        val out = resolver.openOutputStream(uri) ?: run {
            runCatching { resolver.delete(uri, null, null) }
            throw IOException("无法写入系统媒体库")
        }
        return Sink(
            uri = uri,
            displayPath = "内部存储/Movies/$PUBLIC_FOLDER/${sanitize(seriesTitle)}/$fileName",
            root = ROOT_PUBLIC,
            stream = out,
            onFinish = {
                runCatching {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                }
            },
            onAbort = { runCatching { resolver.delete(uri, null, null) } },
        )
    }

    @Suppress("DEPRECATION")
    private fun legacySink(ctx: Context, seriesTitle: String, fileName: String, mime: String): Sink {
        val base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val dir = File(File(base, PUBLIC_FOLDER), sanitize(seriesTitle))
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建公共下载目录")
        val f = File(dir, fileName)
        val out = FileOutputStream(f)
        return Sink(
            uri = Uri.fromFile(f),
            displayPath = f.absolutePath,
            root = ROOT_PUBLIC,
            stream = out,
            onFinish = {
                runCatching { MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime), null) }
            },
            onAbort = { runCatching { f.delete() } },
        )
    }

    private fun safSink(ctx: Context, treeUri: String, seriesTitle: String, fileName: String, mime: String): Sink? {
        val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))?.takeIf { it.canWrite() } ?: return null
        var dir = tree
        for (seg in sanitize(seriesTitle).split('/')) {
            if (seg.isBlank()) continue
            dir = dir.findFile(seg) ?: dir.createDirectory(seg) ?: return null
        }
        dir.findFile(fileName)?.delete()
        val doc = dir.createFile(mime, fileName) ?: return null
        val out = ctx.contentResolver.openOutputStream(doc.uri) ?: run {
            runCatching { doc.delete() }
            return null
        }
        return Sink(
            uri = doc.uri,
            displayPath = doc.uri.toString(),
            root = ROOT_SAF,
            stream = out,
            onFinish = {},
            onAbort = { runCatching { doc.delete() } },
        )
    }

    fun displayPath(ctx: Context, treeUri: String?): String {
        if (!treeUri.isNullOrBlank()) {
            val name = runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))?.name }.getOrNull()
            return "自定义目录 · ${name ?: "已授权目录"}"
        }
        return "内部存储/Movies/$PUBLIC_FOLDER"
    }

    @Suppress("DEPRECATION")
    fun freeBytes(ctx: Context, treeUri: String?): Long = runCatching {
        val path = if (treeUri.isNullOrBlank()) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).absolutePath
        } else {
            Environment.getExternalStorageDirectory().absolutePath
        }
        StatFs(path).availableBytes
    }.getOrDefault(0L)

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
        else -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    }
}
