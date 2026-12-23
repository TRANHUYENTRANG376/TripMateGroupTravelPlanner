package vn.udn.ute.tripmate.ui.member

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Sinh và đọc mã QR dùng chung cho VietQR (Dư nợ) và Mã QR mời (Hiền, H-03, H-05). */
internal object QrCodes {
    private val TRIP_CODE_IN_TEXT = Regex("TRIP-[0-9A-Z]{4}")

    /** Ma trận ZXing -> Bitmap bằng một lần setPixels. Nền trắng, chấm đen để máy quét đọc được cả ở Dark Mode. */
    fun bitmap(
        content: String,
        sizePx: Int,
    ): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            val offset = y * matrix.width
            for (x in 0 until matrix.width) pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }

    const val JOIN_LINK_PREFIX = "tripmate://join?code="

    /** Nội dung QR mời: liên kết mở app (có chứa mã, máy quét nào cũng đọc được mã từ liên kết). */
    fun inviteContent(tripCode: String): String = JOIN_LINK_PREFIX + tripCode

    /** Mã QR mời chứa đúng tripCode; chấp nhận cả chuỗi có chứa mã (ví dụ liên kết). Không thấy mã thì null. */
    fun tripCodeFrom(raw: String?): String? = raw?.uppercase()?.let { TRIP_CODE_IN_TEXT.find(it)?.value }
}
