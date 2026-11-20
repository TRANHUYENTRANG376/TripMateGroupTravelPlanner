package vn.udn.ute.tripmate.ui.member

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** H-05 QR decoding from gallery with a quick demo scan. Requires ZXing core. */
class ScanQrFragment : DialogFragment() {
    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val code = runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp = requireContext().contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input)
                    requireNotNull(BitmapFactory.decodeStream(input, null, opts))
                }
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val source = RGBLuminanceSource(bmp.width, bmp.height, pixels)
                val result = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)))
                bmp.recycle()
                result.text
            }.getOrNull()
            showCode(code)
        }
    }

    private fun showCode(raw: String?) {
        val value = raw?.trim()?.uppercase().orEmpty()
        if (!isAdded) return
        Toast.makeText(requireContext(),
            if (value == MemberDemoStore.TRIP_CODE) "QR hợp lệ: $value (demo)"
            else "Không nhận ra mã TripMate hợp lệ", Toast.LENGTH_LONG).show()
    }

    override fun onCreateView(inflater: android.view.LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        root.addView(TextView(ctx).apply { text = "QUÉT QR THAM GIA NHÓM"; textSize = 20f })
        root.addView(Button(ctx).apply {
            text = "Chọn ảnh QR từ thư viện"
            setOnClickListener { imagePicker.launch("image/*") }
        })
        root.addView(Button(ctx).apply {
            text = "Quét giả lập nhanh"
            setOnClickListener { showCode(MemberDemoStore.TRIP_CODE) }
        })
        root.addView(TextView(ctx).apply {
            text = "Đây là quét QR từ ảnh, chưa có quét camera trực tiếp. " +
                "Cần kết nối TripRepository để thực hiện tham gia nhóm thật."
        })
        return root
    }
}
