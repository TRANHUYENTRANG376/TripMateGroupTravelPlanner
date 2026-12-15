package vn.udn.ute.tripmate.utils

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Ảnh đại diện lưu trong Firestore avatars/{uid} (gói Spark, không có Storage): cắt vuông giữa ảnh,
 * thu về 256x256, nén JPEG giảm dần chất lượng đến khi không quá ~60 KB rồi mã hóa base64.
 * users.avatarUrl giữ tham chiếu "firestore:avatars/{uid}?v={phiên bản}" để Coil biết tải lại khi đổi ảnh.
 */
object AvatarImage {
    const val SIZE_PX = 256
    const val MAX_BYTES = 60 * 1024
    const val SCHEME_PREFIX = "firestore:avatars/"
    private val QUALITIES = listOf(90, 80, 70, 60, 50, 40, 30)
    private val REF = Regex("^firestore:avatars/([A-Za-z0-9_-]{1,128})(\\?v=\\d+)?$")

    fun ref(
        uid: String,
        version: Long,
    ): String = "$SCHEME_PREFIX$uid?v=$version"

    /** uid trong tham chiếu "firestore:avatars/{uid}?v=..", null nếu không phải tham chiếu ảnh Firestore. */
    fun uidOf(ref: String?): String? = ref?.let { REF.matchEntire(it)?.groupValues?.get(1) }

    /** Chất lượng JPEG cao nhất cho ra ảnh không quá maxBytes; hết mức thì dùng bản nhỏ nhất. */
    fun fitUnder(
        maxBytes: Int,
        compress: (quality: Int) -> ByteArray,
    ): ByteArray {
        var last = ByteArray(0)
        for (q in QUALITIES) {
            last = compress(q)
            if (last.size <= maxBytes) return last
        }
        return last
    }

    /** Hình vuông lớn nhất ở giữa ảnh (left, top, cạnh). */
    fun centerSquare(
        width: Int,
        height: Int,
    ): Triple<Int, Int, Int> {
        val side = minOf(width, height)
        return Triple((width - side) / 2, (height - side) / 2, side)
    }

    /** Đọc ảnh từ Uri (thư viện hoặc tệp ảnh chụp), trả base64 JPEG; null nếu không đọc được. */
    fun encode(
        resolver: ContentResolver,
        uri: Uri,
    ): String? {
        val source = decode(resolver, uri) ?: return null
        val (left, top, side) = centerSquare(source.width, source.height)
        val square = Bitmap.createBitmap(source, left, top, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIZE_PX, SIZE_PX, true)
        val bytes =
            fitUnder(MAX_BYTES) { q ->
                ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                    out.toByteArray()
                }
            }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decode(
        resolver: ContentResolver,
        uri: Uri,
    ): Bitmap? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // ImageDecoder tự xoay theo EXIF; giới hạn kích thước giải mã để không tốn bộ nhớ.
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                    val shortSide = minOf(info.size.width, info.size.height)
                    if (shortSide > DECODE_SIDE) {
                        val ratio = DECODE_SIDE.toFloat() / shortSide
                        decoder.setTargetSize((info.size.width * ratio).toInt(), (info.size.height * ratio).toInt())
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
        } catch (_: Exception) {
            null
        }

    private const val DECODE_SIDE = 1024
}
