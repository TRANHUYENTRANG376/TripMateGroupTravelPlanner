package vn.udn.ute.tripmate.ui.expense

import android.widget.Toast
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.utils.Constants
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tiện ích giao diện dùng chung cho 7 màn Chi tiêu (Hiền, H2). */

@StringRes
internal fun ExpenseCategory.labelRes(): Int =
    when (this) {
        ExpenseCategory.LODGING -> R.string.category_lodging
        ExpenseCategory.FOOD -> R.string.category_food
        ExpenseCategory.TRANSPORT -> R.string.category_transport
        ExpenseCategory.TICKET -> R.string.category_ticket
        ExpenseCategory.SHOPPING -> R.string.category_shopping
        ExpenseCategory.OTHER -> R.string.category_other
    }

/** Màu lát Donut và chấm chú thích: token màu có sẵn ở values và values-night. */
@ColorRes
internal fun ExpenseCategory.colorRes(): Int =
    when (this) {
        ExpenseCategory.LODGING -> R.color.color_primary
        ExpenseCategory.FOOD -> R.color.color_avatar_bg_1
        ExpenseCategory.TRANSPORT -> R.color.color_avatar_bg_2
        ExpenseCategory.TICKET -> R.color.color_chart_tier_3
        ExpenseCategory.SHOPPING -> R.color.color_error_danger
        ExpenseCategory.OTHER -> R.color.color_text_secondary
    }

/** Ngày chi lưu là Timestamp; hiển thị theo múi giờ Asia/Ho_Chi_Minh, dùng java.time (không Calendar). */
internal object ExpenseDates {
    private val zone: ZoneId = ZoneId.of(Constants.TIME_ZONE_ID)
    private val vietnamese: Locale = Locale.forLanguageTag("vi-VN")
    private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val dayHeaderFormat = DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", vietnamese)

    fun toLocalDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** 12:00 trưa giờ Việt Nam: đổi múi giờ máy cũng không lệch sang ngày khác. */
    fun noonMillis(date: LocalDate): Long =
        date
            .atTime(LocalTime.NOON)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    fun format(millis: Long): String = toLocalDate(millis).format(dateFormat)

    fun dayHeader(millis: Long): String = toLocalDate(millis).format(dayHeaderFormat).replaceFirstChar { it.titlecase(vietnamese) }

    /** MaterialDatePicker trả mốc 00:00 UTC của ngày được chọn. */
    fun fromPickerUtc(selection: Long): LocalDate = Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate()

    fun toPickerUtc(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

internal fun Fragment.showExpenseEvent(event: UiEvent) {
    if (!isAdded) return
    val text =
        when (event) {
            is UiEvent.Message -> event.text
            is UiEvent.WriteFailed -> event.text
        }
    Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
}
