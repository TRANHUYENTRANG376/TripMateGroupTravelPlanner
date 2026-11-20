package vn.udn.ute.tripmate.ui.member

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.Locale

/** H-05: read QR from gallery, verify trip_code in Room, then join as PENDING. */
class ScanQrFragment : MemberRoomDialog() {
    companion object {
        fun newInstance(userId: Long, demoTripId: Long = 0L) = ScanQrFragment().apply {
            arguments = MemberRoomDialog.arguments(demoTripId, userId)
        }
    }

    private lateinit var status: TextView
    private lateinit var joinContainer: LinearLayout

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) task {
            val code = requireContext().contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Không đọc được ảnh" }
                val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bitmap = requireNotNull(BitmapFactory.decodeStream(input, null, options)) {
                    "Không giải mã được ảnh"
                }
                try {
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
                    MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text
                } finally {
                    bitmap.recycle()
                }
            }
            checkCode(code)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(ctx.memberText("QUÉT QR THAM GIA NHÓM", 20f, true))
        root.addView(ctx.memberButton("Chọn ảnh QR từ thư viện") {
            imagePicker.launch("image/*")
        })
        if (tripId > 0L) {
            root.addView(ctx.memberButton("Quét giả lập nhanh (demo)") {
                task { checkCode(repository.tripCode(tripId)) }
            })
        }
        status = ctx.memberText("Chưa quét mã", 15f)
        root.addView(status)
        joinContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(joinContainer)
        root.addView(ctx.memberText("Quét ảnh QR thật, không sử dụng mã QR giả lập.", 13f))
        return ScrollView(ctx).apply { addView(root) }
    }

    private suspend fun checkCode(value: String) {
        val code = value.trim().uppercase(Locale.ROOT)
        joinContainer.removeAllViews()
        if (!code.matches(Regex("TRIP-[0-9]{4}"))) {
            status.text = "Mã QR không thuộc định dạng TripMate"
            return
        }
        status.text = "Đã đọc mã: $code"
        // No mutation until the user confirms the join request.
        joinContainer.addView(requireContext().memberButton("Xin tham gia $code") {
            task {
                notify(repository.joinByCode(actorUserId, code))
                parentFragmentManager.setFragmentResult("member_changed", Bundle())
                dismiss()
            }
        })
    }
}
