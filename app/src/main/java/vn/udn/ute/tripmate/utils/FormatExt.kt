
package vn.udn.ute.tripmate.utils

import java.util.Locale

// Định dạng số với dấu chấm phân cách hàng nghìn
private fun Long.formatNumber(): String {
    return String.format(Locale.GERMANY, "%,d", this)
}

// Ví dụ: 5000000 -> 5.000.000đ
fun Long.toCurrencyVn(): String {
    return "${formatNumber()}đ"
}

// Ví dụ: 570000 -> +570.000đ
//         -570000 -> -570.000đ
fun Long.toSignedCurrencyVn(): String {
    val prefix = if (this > 0L) "+" else ""
    return "$prefix${toCurrencyVn()}"
}

// Ví dụ: 4200000 -> 4,2 tr
//         1050000 -> 1.050k
fun Long.toShortCurrencyVn(): String {
    require(this >= 0L) {
        "So tien phai khong am"
    }

    if (this >= 1_000_000L && this % 100_000L == 0L) {
        val millions = this / 1_000_000L
        val decimal = (this % 1_000_000L) / 100_000L

        return if (decimal == 0L) {
            "$millions tr"
        } else {
            "$millions,$decimal tr"
        }
    }

    return if (this >= 1_000L) {
        "${(this / 1_000L).formatNumber()}k"
    } else {
        toCurrencyVn()
    }
}

// Ví dụ: 320000 -> ~320k/ng
fun Long.toApproxPerPersonVn(): String {
    require(this >= 0L) {
        "So tien phai khong am"
    }

    return "~${(this / 1_000L).formatNumber()}k/ng"
}
