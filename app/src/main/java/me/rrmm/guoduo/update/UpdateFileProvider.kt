package me.rrmm.guoduo.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * 只把「更新下载目录」里的 .apk 以只读方式交给系统安装器（不能直接给 file:// 地址）。
 * 路径只认下载目录下的单层文件名，防目录穿越。做法同果多 TV 的 UpdateFileProvider。
 */
class UpdateFileProvider : ContentProvider() {
    companion object {
        private const val AUTHORITY_SUFFIX = ".updates"
        private const val MIME_APK = "application/vnd.android.package-archive"

        fun uriFor(c: Context, f: File): Uri =
            Uri.Builder().scheme("content").authority(c.packageName + AUTHORITY_SUFFIX).appendPath(f.name).build()

        /** 只认下载目录下的单层 .apk 文件名；其它（含目录穿越）一律 null */
        fun safeFile(dir: File, name: String?): File? {
            if (name.isNullOrEmpty() || name.contains('/') || name.contains('\\') || name.contains("..") || !name.endsWith(".apk")) return null
            return File(dir, name).takeIf { it.isFile }
        }
    }

    private fun resolve(uri: Uri): File {
        val c = context ?: throw FileNotFoundException()
        return safeFile(Updater.dir(c), uri.lastPathSegment) ?: throw FileNotFoundException()
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
        try {
            val f = resolve(uri)
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(f.name, f.length())) }
        } catch (_: FileNotFoundException) { null }

    override fun getType(uri: Uri): String = MIME_APK
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
