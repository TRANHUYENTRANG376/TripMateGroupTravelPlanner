package vn.udn.ute.tripmate.ui.member

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/** Common view-scope and feedback; avoids blocking Room queries on the UI thread. */
abstract class MemberRoomDialog : DialogFragment() {
    protected val repository by lazy { MemberPollRepository(requireContext()) }
    private var viewScope: CoroutineScope? = null

    protected val tripId: Long get() = requireArguments().getLong(ARG_TRIP_ID)
    protected val actorUserId: Long get() = requireArguments().getLong(ARG_USER_ID)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.WHITE))
    }

    protected fun task(action: suspend () -> Unit) {
        viewScope?.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (isAdded) notify(failure.message ?: "Đã xảy ra lỗi")
            }
        }
    }

    protected fun notify(message: String) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        viewScope?.cancel()
        viewScope = null
        super.onDestroyView()
    }

    companion object {
        internal const val ARG_TRIP_ID = "trip_id"
        internal const val ARG_USER_ID = "actor_user_id"
        internal const val ARG_CODE = "join_code"
        internal fun arguments(tripId: Long, userId: Long, code: String? = null): Bundle =
            Bundle().apply {
                putLong(ARG_TRIP_ID, tripId)
                putLong(ARG_USER_ID, userId)
                if (code != null) putString(ARG_CODE, code)
            }
    }
}

internal val memberGreen: Int = Color.rgb(15, 122, 99)
internal fun Long.asVnDong(): String = String.format(Locale.GERMANY, "%,dđ", this)

internal fun android.content.Context.memberText(
    value: String,
    fontSize: Float = 15f,
    isHeading: Boolean = false
): TextView = TextView(this).apply {
    text = value
    textSize = fontSize
    setTextColor(if (isHeading) memberGreen else Color.rgb(30, 41, 59))
    setPadding(12, 12, 12, 12)
    if (isHeading) setTypeface(null, android.graphics.Typeface.BOLD)
}

internal fun android.content.Context.memberButton(
    label: String,
    handler: () -> Unit
): Button = Button(this).apply {
    text = label
    setTextColor(Color.WHITE)
    backgroundTintList = ColorStateList.valueOf(memberGreen)
    setOnClickListener { handler() }
}
