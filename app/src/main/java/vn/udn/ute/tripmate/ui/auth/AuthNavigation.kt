package vn.udn.ute.tripmate.ui.auth

import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.AuthEvent
import vn.udn.ute.tripmate.viewmodel.AuthField
import vn.udn.ute.tripmate.viewmodel.AuthFormState
import vn.udn.ute.tripmate.viewmodel.AuthViewModel

/**
 * Mở màn Auth kế tiếp trên FragmentManager của Activity (DAC_TA_V7 Mục 3.2: Auth ẩn BottomNav).
 * Welcome là gốc; các màn sau vào back stack nên nút Back quay lại màn trước.
 */
internal fun Fragment.openAuthScreen(target: Fragment) {
    requireActivity().supportFragmentManager.commit {
        setReorderingAllowed(true)
        replace(R.id.mainFragmentContainer, target)
        addToBackStack(null)
    }
}

/** Đăng nhập hoặc đăng ký xong: xóa back stack Auth và vào Trang chủ (Mục 3.1). */
internal fun Fragment.onSignedIn() {
    (requireActivity() as? MainActivity)?.showHome()
}

/** Thu thập trạng thái form và sự kiện một lần với viewLifecycleOwner (Mục 2.3 quy tắc 5). */
internal fun Fragment.collectAuth(
    viewModel: AuthViewModel,
    render: (AuthFormState) -> Unit,
    onEvent: (AuthEvent) -> Unit,
) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { viewModel.state.collect(render) }
            launch { viewModel.events.collect(onEvent) }
        }
    }
}

/** Lỗi chung của màn Auth: hiện Snackbar. */
internal fun Fragment.showAuthFailure(event: AuthEvent.Failure) {
    view?.showSnackbar(getString(event.messageRes))
}

/** Nạp lỗi của một ô và xóa lỗi khi người dùng sửa (doAfterTextChanged, CLAUDE.md quy tắc 9). */
internal fun TextInputLayout.bindFieldError(
    field: AuthField,
    state: AuthFormState,
) {
    error = state.fieldErrors[field]?.let(context::getString)
}

internal fun TextInputLayout.clearErrorOnEdit(
    viewModel: AuthViewModel,
    field: AuthField,
) {
    editText?.doAfterTextChanged { viewModel.clearFieldError(field) }
}
