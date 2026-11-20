package vn.udn.ute.tripmate.ui.member

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

/** H-05: the QR payload comes from Room trips.trip_code, not a hardcoded sample. */
class InviteQrFragment : MemberRoomDialog() {
    companion object {
        fun newInstance(tripId: Long) = InviteQrFragment().apply {
            arguments = MemberRoomDialog.arguments(tripId, 0L)
        }
    }

    private lateinit var codeText: TextView
    private lateinit var qrImage: ImageView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }
        root.addView(ctx.memberText("MÃ QR THAM GIA NHÓM", 20f, true))
        codeText = ctx.memberText("Đang lấy mã chuyến đi…", 16f)
        root.addView(codeText)
        qrImage = ImageView(ctx).apply {
            contentDescription = "Mã QR tham gia chuyến đi"
            setBackgroundColor(Color.WHITE)
            adjustViewBounds = true
        }
        root.addView(qrImage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 480
        ))
        root.addView(ctx.memberText("Gửi mã này cho người muốn xin tham gia chuyến đi.", 13f))
        return ScrollView(ctx).apply { addView(root) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        task {
            val code = repository.tripCode(tripId)
            if (!isAdded) return@task
            codeText.text = "Mã chuyến đi: $code"
            val size = 420
            val matrix = MultiFormatWriter().encode(code, BarcodeFormat.QR_CODE, size, size)
            val pixels = IntArray(size * size)
            for (y in 0 until size) for (x in 0 until size) {
                pixels[y * size + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
            qrImage.setImageBitmap(Bitmap.createBitmap(
                pixels, size, size, Bitmap.Config.ARGB_8888
            ))
        }
    }
}
