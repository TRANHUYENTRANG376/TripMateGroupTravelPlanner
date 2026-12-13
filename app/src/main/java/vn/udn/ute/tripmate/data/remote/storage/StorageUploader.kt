package vn.udn.ute.tripmate.data.remote.storage

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.utils.Constants

/** URL tải xuống của ảnh đầy đủ và bản thu nhỏ (danh sách dùng thumbUrl, màn chi tiết dùng url). */
data class UploadedImage(val url: String, val thumbUrl: String)

/**
 * Nén ảnh rồi tải lên Cloud Storage (DAC_TA_V7 Mục 2.1 data/remote/storage, 2.3 quy tắc 6, 12.5):
 * sửa hướng theo EXIF; JPEG chất lượng 80; cạnh dài tối đa 1600 px; kèm bản thu nhỏ 400 px;
 * mỗi tệp dưới 5 MB (khớp storage.rules). Cần mạng: Avatar tải lên trước, rồi mới lưu URL (Mục 12.2).
 *
 * Đường dẫn Storage lấy từ FirestorePaths.avatarStoragePath / tripStoragePath, không có đuôi tệp;
 * lớp này thêm ".jpg" và "_thumb.jpg".
 */
class StorageUploader(
    private val contentResolver: ContentResolver,
    private val storage: FirebaseStorage
) {

    suspend fun uploadImage(source: Uri, storagePathWithoutExtension: String): UploadedImage {
        val (full, thumb) = withContext(Dispatchers.Default) {
            val bitmap = decodeOriented(source, FULL_MAX_EDGE_PX)
            try {
                val fullBytes = compress(bitmap, FULL_MAX_EDGE_PX)
                val thumbBytes = compress(bitmap, THUMB_MAX_EDGE_PX)
                fullBytes to thumbBytes
            } finally {
                bitmap.recycle()
            }
        }
        if (full.size >= MAX_BYTES || thumb.size >= MAX_BYTES) {
            throw IOException("Ảnh sau khi nén vẫn lớn hơn 5 MB")
        }
        val url = upload("$storagePathWithoutExtension.jpg", full)
        val thumbUrl = upload("${storagePathWithoutExtension}_thumb.jpg", thumb)
        return UploadedImage(url, thumbUrl)
    }

    private suspend fun upload(path: String, bytes: ByteArray): String {
        val ref = storage.reference.child(path)
        val metadata = StorageMetadata.Builder().setContentType(JPEG_MIME).build()
        val task = ref.putBytes(bytes, metadata)
        try {
            withTimeout(Constants.NETWORK_TIMEOUT_MS) { task.await() }
        } catch (e: TimeoutCancellationException) {
            task.cancel() // hết giờ thì hủy hẳn việc tải lên
            throw e
        }
        return withTimeout(Constants.NETWORK_TIMEOUT_MS) { ref.downloadUrl.await().toString() }
    }

    /** Giải mã có giảm mẫu (tránh OutOfMemory) rồi xoay theo EXIF. */
    private fun decodeOriented(source: Uri, maxEdge: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(source).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Không đọc được ảnh")

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = openStream(source).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Không đọc được ảnh")

        val orientation = openStream(source).use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return decoded
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun compress(bitmap: Bitmap, maxEdge: Int): ByteArray {
        val longEdge = maxOf(bitmap.width, bitmap.height)
        val scaled = if (longEdge > maxEdge) {
            val ratio = maxEdge.toFloat() / longEdge
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        return try {
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun openStream(source: Uri) =
        contentResolver.openInputStream(source) ?: throw IOException("Không mở được ảnh")

    private companion object {
        const val FULL_MAX_EDGE_PX = 1600
        const val THUMB_MAX_EDGE_PX = 400
        const val JPEG_QUALITY = 80
        const val MAX_BYTES = 5 * 1024 * 1024
        const val JPEG_MIME = "image/jpeg"
    }
}
