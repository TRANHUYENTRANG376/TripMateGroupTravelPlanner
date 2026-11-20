package vn.udn.ute.tripmate.ui.member

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.text.InputType

/** H-05: join request is persisted in Room as PENDING for the signed-in user. */
class JoinCodeFragment : MemberRoomDialog() {
    companion object {
        fun newInstance(userId: Long, code: String? = null) = JoinCodeFragment().apply {
            arguments = MemberRoomDialog.arguments(0L, userId, code)
        }
    }

    private lateinit var codeInput: EditText

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(ctx.memberText("THAM GIA BẰNG MÃ CHUYẾN ĐI", 20f, true))
        codeInput = EditText(ctx).apply {
            hint = "TRIP-4821"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            setText(arguments?.getString(MemberRoomDialog.ARG_CODE).orEmpty())
        }
        root.addView(codeInput)
        root.addView(ctx.memberButton("Gửi yêu cầu tham gia") {
            task {
                val result = repository.joinByCode(actorUserId, codeInput.text.toString())
                notify(result)
                parentFragmentManager.setFragmentResult("member_changed", Bundle())
                dismiss()
            }
        })
        root.addView(ctx.memberText("Yêu cầu sẽ chờ trưởng nhóm duyệt. Không tự thêm tài khoản mới.", 13f))
        return ScrollView(ctx).apply { addView(root) }
    }
}
