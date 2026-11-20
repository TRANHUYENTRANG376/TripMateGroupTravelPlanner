package vn.udn.ute.tripmate.ui.member

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** H-06: Room-backed create/add option/vote/change vote/close + deadline checks. */
class GroupPollFragment : MemberRoomDialog() {
    companion object {
        fun newInstance(tripId: Long, currentUserId: Long) = GroupPollFragment().apply {
            arguments = MemberRoomDialog.arguments(tripId, currentUserId)
        }
    }

    private lateinit var content: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }
        return ScrollView(ctx).apply {
            setBackgroundColor(Color.WHITE)
            addView(content)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        render()
    }

    private fun render(): Unit = task {
        val polls = repository.polls(tripId, actorUserId)
        val leader = repository.isLeader(tripId, actorUserId)
        if (!isAdded) return@task
        val ctx = requireContext()
        content.removeAllViews()
        content.addView(ctx.memberText("BÌNH CHỌN NHÓM", 22f, true))
        content.addView(ctx.memberButton("+ Tạo bình chọn") { createPollDialog() })
        content.addView(ctx.memberButton("Làm mới / kiểm tra hạn chót") { render() })
        if (polls.isEmpty()) content.addView(ctx.memberText("Chưa có bình chọn nào"))
        val formatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("vi-VN"))
        polls.forEach { entry ->
            val poll = entry.poll
            val closed = poll.status == "CLOSED" || poll.deadlineAt <= System.currentTimeMillis()
            content.addView(ctx.memberText(poll.question, 19f, true))
            content.addView(ctx.memberText(
                "Hạn: ${formatter.format(Date(poll.deadlineAt))} • ${if (closed) "ĐÃ ĐÓNG" else "ĐANG MỞ"}", 13f
            ))
            entry.options.forEach { option ->
                val selected = entry.myOptionId == option.option.optionId
                val caption = "${if (selected) "✓ " else ""}${option.option.title} • ${option.votes} phiếu"
                content.addView(ctx.memberButton(caption) {
                    if (closed) {
                        notify("Bình chọn đã đóng")
                    } else {
                        task {
                            repository.vote(tripId, actorUserId, poll.pollId, option.option.optionId)
                            render()
                        }
                    }
                })
            }
            if (!closed) {
                content.addView(ctx.memberButton("+ Thêm phương án") {
                    addOptionDialog(poll.pollId)
                })
                if (leader) {
                    content.addView(ctx.memberButton("Đóng bình chọn") {
                        task {
                            repository.closePoll(tripId, actorUserId, poll.pollId)
                            notify("Đã đóng bình chọn")
                            render()
                        }
                    })
                }
            }
            content.addView(ctx.memberText("────────────────────────", 12f))
        }
        content.addView(ctx.memberText("Dữ liệu được lưu trong Room của chuyến đi.", 12f))
    }

    private fun createPollDialog() {
        val ctx = requireContext()
        val fields = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
        }
        val question = EditText(ctx).apply { hint = "Câu hỏi bình chọn" }
        val hours = EditText(ctx).apply {
            hint = "Hạn chót (số giờ kể từ hiện tại)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("24")
        }
        fields.addView(question)
        fields.addView(hours)
        AlertDialog.Builder(ctx)
            .setTitle("Tạo bình chọn")
            .setView(fields)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Tạo") { _, _ ->
                task {
                    repository.createPoll(tripId, actorUserId,
                        question.text.toString(), hours.text.toString().toIntOrNull() ?: 0)
                    render()
                }
            }.show()
    }

    private fun addOptionDialog(pollId: Long) {
        val ctx = requireContext()
        val title = EditText(ctx).apply { hint = "Tên phương án" }
        AlertDialog.Builder(ctx)
            .setTitle("Thêm phương án")
            .setView(title)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Thêm") { _, _ ->
                task {
                    repository.addOption(tripId, actorUserId, pollId, title.text.toString())
                    render()
                }
            }.show()
    }
}
