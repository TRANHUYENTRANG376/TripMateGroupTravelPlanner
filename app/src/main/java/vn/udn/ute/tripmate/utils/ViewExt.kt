package vn.udn.ute.tripmate.utils

import android.view.View
import androidx.core.view.isVisible
import com.google.android.material.snackbar.Snackbar
import vn.udn.ute.tripmate.model.UiState

/**
 * Tiện ích View dùng chung (DAC_TA_V7 Mục 2.1 utils/ViewExt).
 */

/**
 * Hiện đúng một vùng theo UiState (frame 36, 37; Mục 3.3):
 * Loading -> skeleton, Empty -> empty, Error -> error (có nút Thử lại), Success -> content.
 */
fun UiState<*>.applyVisibility(
    content: View,
    skeleton: View,
    empty: View,
    error: View,
) {
    skeleton.isVisible = this is UiState.Loading
    empty.isVisible = this is UiState.Empty
    error.isVisible = this is UiState.Error
    content.isVisible = this is UiState.Success
}

/**
 * Snackbar có nút hành động, dùng cho "Cần kết nối mạng" + Thử lại (Mục 12.2)
 * và Hoàn tác sau khi xóa (quy tắc 10 CLAUDE.md).
 */
fun View.showSnackbar(
    message: CharSequence,
    actionText: CharSequence? = null,
    duration: Int = Snackbar.LENGTH_LONG,
    action: (() -> Unit)? = null,
): Snackbar {
    val snackbar = Snackbar.make(this, message, duration)
    if (actionText != null && action != null) {
        snackbar.setAction(actionText) { action() }
    }
    snackbar.show()
    return snackbar
}
