package vn.udn.ute.tripmate.utils

import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import java.text.NumberFormat
import java.util.Locale

private val VN_LOCALE = Locale.forLanguageTag("vi-VN")

/** Định dạng số tiền VND lúc gõ: 5000000 -> 5.000.000 (cùng cách với ô Số tiền chi ở màn Thêm khoản chi). */
fun EditText.formatAsMoney() {
    var busy = false
    doAfterTextChanged { editable ->
        if (busy) return@doAfterTextChanged
        val digits = editable?.toString().orEmpty().filter(Char::isDigit)
        val formatted = digits.toLongOrNull()?.let { NumberFormat.getIntegerInstance(VN_LOCALE).format(it) } ?: digits
        if (editable?.toString() != formatted) {
            busy = true
            setText(formatted)
            setSelection(formatted.length)
            busy = false
        }
    }
}
