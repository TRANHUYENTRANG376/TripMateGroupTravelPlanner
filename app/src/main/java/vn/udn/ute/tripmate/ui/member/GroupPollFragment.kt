package vn.udn.ute.tripmate.ui.member

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** H-06 demo poll UI: create, options, vote/change vote, auto close, manual close. */
class GroupPollFragment : DialogFragment() {
    private lateinit var content: LinearLayout
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreateView(inflater: android.view.LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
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

    private fun label(textValue: String, size: Float = 16f) {
        content.addView(TextView(requireContext()).apply {
            text = textValue; textSize = size; setPadding(0, dp(8), 0, dp(8))
        })
    }

    private fun button(caption: String, action: () -> Unit) {
        content.addView(Button(requireContext()).apply {
            text = caption
            setOnClickListener { action() }
        })
    }

    private fun render() {
        content.removeAllViews()
        label("BÌNH CHỌN NHÓM (DEMO)", 22f)
        button("+ Tạo bình chọn") { createPollDialog() }
        val polls = PollDemoStore.all(requireContext()).sortedByDescending { it.id }
        if (polls.isEmpty()) label("Chưa có bình chọn nào")
        val formatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("vi", "VN"))
        polls.forEach { p ->
            val closed = PollRules.isClosed(p.deadlineAt, p.manuallyClosed, System.currentTimeMillis())
            label(p.question, 19f)
            label("Hạn: ${formatter.format(Date(p.deadlineAt))} • ${if (closed) "CLOSED" else "OPEN"}", 13f)
            p.options.forEachIndexed { index, option ->
                val count = PollRules.countVotes(p.votes, index)
                val chosen = p.votes[MemberDemoStore.CURRENT_MEMBER_ID] == index
                button("${if (chosen) "✓ " else ""}$option • $count phiếu") {
                    if (PollDemoStore.vote(requireContext(), p.id, MemberDemoStore.CURRENT_MEMBER_ID, index)) {
                        render() // Existing vote is replaced: uniqueness per member.
                    } else {
                        Toast.makeText(requireContext(), "Bình chọn đã đóng", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (!closed) {
                button("+ Thêm phương án") { addOptionDialog(p.id) }
                button("Đóng bình chọn (demo trưởng nhóm)") {
                    PollDemoStore.close(requireContext(), p.id)
                    render()
                }
            }
        }
        label("Dữ liệu đang lưu cục bộ (SharedPreferences), chưa đồng bộ Room hay tài khoản thành viên.", 12f)
    }

    private fun createPollDialog() {
        val ctx = requireContext()
        val fields = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val question = EditText(ctx).apply { hint = "Câu hỏi bình chọn" }
        val hours = EditText(ctx).apply {
            hint = "Hạn chót (số giờ từ hiện tại)"; inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("24")
        }
        fields.addView(question)
        fields.addView(hours)
        AlertDialog.Builder(ctx)
            .setTitle("Tạo bình chọn")
            .setView(fields)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Tạo") { _, _ ->
                val h = hours.text.toString().toIntOrNull()
                if (question.text.isNullOrBlank() || h == null || h <= 0 || h > 24 * 365) {
                    Toast.makeText(ctx, "Nhập câu hỏi và hạn chót 1–8760 giờ", Toast.LENGTH_LONG).show()
                } else {
                    PollDemoStore.create(ctx, question.text.toString(), h)
                    render()
                }
            }.show()
    }

    private fun addOptionDialog(pollId: Long) {
        val ctx = requireContext()
        val input = EditText(ctx).apply { hint = "Tên phương án" }
        AlertDialog.Builder(ctx)
            .setTitle("Thêm phương án")
            .setView(input)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Thêm") { _, _ ->
                if (input.text.isNullOrBlank()) return@setPositiveButton
                PollDemoStore.addOption(ctx, pollId, input.text.toString())
                render()
            }.show()
    }
}
