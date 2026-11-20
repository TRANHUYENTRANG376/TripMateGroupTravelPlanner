package vn.udn.ute.tripmate.ui.member

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

/** H-05 QR encoder. Requires com.google.zxing:core dependency from team catalog. */
class InviteQrFragment : DialogFragment() {
    override fun onCreateView(inflater: android.view.LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        root.addView(TextView(ctx).apply { text = "MÃ QR MỜI THAM GIA (DEMO)"; textSize = 20f })
        root.addView(TextView(ctx).apply { text = "Mã: ${MemberDemoStore.TRIP_CODE}"; textSize = 17f })
        val matrix = MultiFormatWriter().encode(
            MemberDemoStore.TRIP_CODE, BarcodeFormat.QR_CODE, 500, 500
        )
        val pixels = IntArray(500 * 500)
        for (y in 0 until 500) for (x in 0 until 500) {
            pixels[y * 500 + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        }
        val bitmap = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, 500, 0, 0, 500, 500)
        root.addView(ImageView(ctx).apply { setImageBitmap(bitmap) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 600))
        root.addView(TextView(ctx).apply {
            text = "Khi có TripRepository, thay mã ví dụ bằng trip_code của chuyến đi."
        })
        return root
    }
}
