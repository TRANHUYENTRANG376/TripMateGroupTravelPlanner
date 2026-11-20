package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment

/** H-05 demo member list, grouped APPROVED and PENDING. */
class MemberListFragment : DialogFragment() {
    private lateinit var content: LinearLayout
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        return ScrollView(requireContext()).apply { addView(content) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        render()
    }

    private fun render() {
        content.removeAllViews()
        label("THÀNH VIÊN CHUYẾN ĐI (DEMO)", 23f)
        button("Mã QR mời tham gia") {
            InviteQrFragment().show(childFragmentManager, "invite_qr")
        }
        button("Nhập mã tham gia") {
            JoinCodeFragment().show(childFragmentManager, "join_code")
        }
        button("Quét QR từ ảnh") {
            ScanQrFragment().show(childFragmentManager, "scan_qr")
        }
        val members = MemberDemoStore.all(requireContext())
        label("ĐÃ DUYỆT", 18f)
        members.filter { it.joinStatus == "APPROVED" }.forEach { member ->
            label("${member.name}  •  ${if (member.isActive) "Đang tham gia" else "Đã rời nhóm"}")
            if (member.id == MemberDemoStore.CURRENT_MEMBER_ID && member.isActive) {
                button("Rời nhóm") {
                    if (MemberDemoStore.leave(requireContext(), member.id)) {
                        message("Đã rời nhóm (demo)")
                        render()
                    } else {
                        message("Không thể rời nhóm khi còn công nợ khác 0đ")
                    }
                }
            }
        }
        label("CHỜ DUYỆT", 18f)
        members.filter { it.joinStatus == "PENDING" }.forEach { member ->
            label(member.name)
            button("Duyệt ${member.name}") {
                MemberDemoStore.review(requireContext(), member.id, true)
                render()
            }
            button("Từ chối ${member.name}") {
                MemberDemoStore.review(requireContext(), member.id, false)
                render()
            }
        }
        label("Các nút duyệt ở đây dành cho chế độ demo của trưởng nhóm. Khi nối Room cần kiểm tra quyền trưởng nhóm.", 12f)
    }

    private fun label(value: String, size: Float = 15f) {
        content.addView(TextView(requireContext()).apply {
            text = value; textSize = size; setPadding(0, dp(8), 0, dp(6))
        })
    }
    private fun button(value: String, action: () -> Unit) {
        content.addView(Button(requireContext()).apply {
            text = value; setOnClickListener { action() }
        })
    }
    private fun message(value: String) =
        Toast.makeText(requireContext(), value, Toast.LENGTH_LONG).show()
}
