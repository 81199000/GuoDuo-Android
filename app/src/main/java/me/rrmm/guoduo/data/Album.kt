package me.rrmm.guoduo.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** 把下载好的原文件存进手机相册的「果多」相簿，不重新压缩。安卓 9 及以下要先有存储权限 */
object Album {
    val needsPermission get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    /** 看文件头认格式：抖音的图可能是 WebP，视频可能是 MOV 外壳，后缀不对有的相册打不开 */
    private fun type(f: File, video: Boolean): Pair<String, String> {
        val b = ByteArray(12)
        val n = f.inputStream().use { it.read(b) }
        fun at(i: Int, s: String) = n >= i + s.length && String(b, i, s.length, Charsets.ISO_8859_1) == s
        return when {
            video -> if (at(8, "qt  ")) "video/quicktime" to "mov" else "video/mp4" to "mp4"
            at(8, "WEBP") -> "image/webp" to "webp"
            at(1, "PNG") -> "image/png" to "png"
            at(4, "ftyphei") || at(4, "ftypmif1") -> "image/heic" to "heic"
            else -> "image/jpeg" to "jpg"
        }
    }

    private fun copy(f: File, o: OutputStream, alive: () -> Unit) = f.inputStream().use { i ->
        val buf = ByteArray(256 * 1024)
        while (true) { alive(); val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n) }
    }

    fun save(context: Context, f: File, video: Boolean, title: String, alive: () -> Unit) {
        val (mime, ext) = type(f, video)
        val name = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "-").trim(' ', '.').take(40).ifEmpty { "壁纸" }
        val dir = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES)
        try {
            if (needsPermission) {
                @Suppress("DEPRECATION") val d = File(Environment.getExternalStoragePublicDirectory(dir), "果多").apply { mkdirs() }
                var out = File(d, "$name.$ext"); var k = 1
                while (out.exists()) out = File(d, "$name (${k++}).$ext")
                try { out.outputStream().use { copy(f, it, alive) } } catch (e: Throwable) { out.delete(); throw e }
                MediaScannerConnection.scanFile(context, arrayOf(out.path), arrayOf(mime), null)
                return
            }
            val r = context.contentResolver
            val at = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$ext"); put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/果多"); put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val u = r.insert(at, v) ?: throw IOException("insert")
            try {
                (r.openOutputStream(u) ?: throw IOException("open")).use { copy(f, it, alive) }
                r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) { r.delete(u, null, null); throw e }
        } catch (_: IOException) { throw TvFailure("相册没存进去，看看手机空间够不够再试") }
        catch (_: SecurityException) { throw TvFailure("没有存储权限，到系统设置里允许果多访问存储") }
    }
}
