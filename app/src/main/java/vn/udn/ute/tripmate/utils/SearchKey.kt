package vn.udn.ute.tripmate.utils

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")
fun String.toSearchKey(): String =
    Normalizer.normalize(lowercase(Locale.forLanguageTag("vi-VN")).trim(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd')
        .replace(SPACES, " ")
