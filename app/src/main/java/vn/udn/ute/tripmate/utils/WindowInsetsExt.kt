package vn.udn.ute.tripmate.utils

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * Xử lý WindowInsets cho giao diện tràn viền (DAC_TA_V7 Mục 3.1 bước 9, 12.7; BAO_CAO Mục 4.3).
 * MainActivity gọi enableEdgeToEdge(); mỗi màn dùng hàm này để đệm phía trên (thanh trạng thái),
 * phía dưới (thanh điều hướng) và bàn phím (ime) để nút Lưu không bị che.
 *
 * Padding gốc của View được giữ lại và cộng thêm phần inset, nên gọi nhiều lần không bị cộng dồn.
 * Trả insets về nguyên vẹn (không CONSUMED) để View con vẫn nhận được.
 */
fun View.applySystemInsetsPadding(
    top: Boolean = false,
    bottom: Boolean = false,
    includeIme: Boolean = false,
) {
    val initialTop = paddingTop
    val initialBottom = paddingBottom
    val initialLeft = paddingLeft
    val initialRight = paddingRight

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars =
            insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val bottomInset = if (includeIme) maxOf(bars.bottom, ime.bottom) else bars.bottom
        view.updatePadding(
            left = initialLeft + bars.left,
            right = initialRight + bars.right,
            top = initialTop + if (top) bars.top else 0,
            bottom = initialBottom + if (bottom) bottomInset else 0,
        )
        insets
    }
    requestApplyInsetsWhenAttached()
}

/** Yêu cầu áp inset ngay cả khi View chưa gắn vào cửa sổ lúc đăng ký listener. */
fun View.requestApplyInsetsWhenAttached() {
    if (isAttachedToWindow) {
        ViewCompat.requestApplyInsets(this)
    } else {
        addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    ViewCompat.requestApplyInsets(v)
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            },
        )
    }
}
