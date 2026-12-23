package vn.udn.ute.tripmate.utils

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")

/** "Sơn Trà" -> "son tra"; "Đà  Nẵng" -> "da nang". Script nạp dữ liệu phải dùng cùng thuật toán này. */
fun String.toSearchKey(): String =
    Normalizer
        .normalize(lowercase(Locale.forLanguageTag("vi-VN")).trim(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd')
        .replace(SPACES, " ")
