package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment

/** H-05 manual join code; real implementation resolves TripRepository and inserts PENDING. */
class JoinCodeFragment : DialogFragment() {
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24,24,24,24)
        }
        root.addView(TextView(ctx).apply { text = "THAM GIA NHÓM BẰNG MÃ"; textSize = 20f })
        val code = EditText(ctx).apply { hint = "TRIP-4821"; setSingleLine() }
        val name = EditText(ctx).apply { hint = "Tên thành viên"; setSingleLine() }
        root.addView(code)
        root.addView(name)
        root.addView(Button(ctx).apply {
            text = "Gửi yêu cầu tham gia"
            setOnClickListener {
                val normalized = code.text.toString().trim().uppercase()
                if (!normalized.matches(Regex("TRIP-[0-9]{4}"))) {
                    code.error = "Mã phải có dạng TRIP-1234"
                    return@setOnClickListener
                }
                val ok = MemberDemoStore.joinPending(ctx, name.text.toString().trim(), normalized)
                Toast.makeText(ctx,
                    if (ok) "Đã gửi yêu cầu chờ duyệt (demo)" else "Mã chuyến đi không đúng (demo)",
                    Toast.LENGTH_LONG).show()
                if (ok) dismiss()
            }
        })
        return root
    }
}
