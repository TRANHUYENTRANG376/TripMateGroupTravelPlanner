package vn.udn.ute.tripmate.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * Lưu tệp người dùng tự mở lại được, không cần quyền bộ nhớ:
 * Android 10+ ghi vào Downloads/Pictures qua MediaStore; Android 8-9 ghi vào thư mục riêng của app
 * (Android/data/.../files) vì ghi thư mục chung ở các bản đó cần WRITE_EXTERNAL_STORAGE.
 * Tệp chia sẻ (ACTION_SEND) đặt ở cache/exports hoặc cache/shared và đưa ra qua FileProvider.
 */
object MediaExport {
    const val MIME_PDF = "application/pdf"
    const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val MIME_CSV = "text/csv"
    const val MIME_PNG = "image/png"
    private const val SUB_DIR = "TripMate"

    /** Ghi vào Downloads/TripMate (hoặc Pictures/TripMate nếu là ảnh). Trả Uri đã lưu, null nếu lỗi. */
    fun saveToPublic(
        context: Context,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): Uri? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val image = mime.startsWith("image/")
                val collection =
                    if (image) {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    }
                val base = if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
                val values =
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "$base/$SUB_DIR")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                val resolver = context.contentResolver
                val uri = resolver.insert(collection, values) ?: return null
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dirType = if (mime.startsWith("image/")) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
                val dir = context.getExternalFilesDir(dirType)?.resolve(SUB_DIR)?.apply { mkdirs() } ?: return null
                val file = dir.resolve(fileName).apply { writeBytes(bytes) }
                shareUri(context, file)
            }
        } catch (_: Exception) {
            null
        }

    /** Ghi tệp tạm trong cache/{dir} và trả Uri FileProvider để chia sẻ. */
    fun cacheForShare(
        context: Context,
        dir: String,
        fileName: String,
        bytes: ByteArray,
    ): Uri {
        val folder = context.cacheDir.resolve(dir).apply { mkdirs() }
        val file = folder.resolve(fileName).apply { writeBytes(bytes) }
        return shareUri(context, file)
    }

    fun shareUri(
        context: Context,
        file: File,
    ): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Tên tệp an toàn: bỏ ký tự cấm trong tên tệp, giữ chữ tiếng Việt. */
    fun safeName(raw: String): String =
        raw
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
            .take(MAX_NAME)
            .ifEmpty { "TripMate" }

    private const val MAX_NAME = 60
}
