package vn.udn.ute.tripmate.ui.trip

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.LayoutStateEmptyBinding
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.utils.TripStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Mở màn con trên FragmentManager của Activity (DAC_TA_V7 Mục 3.3; CLAUDE.md quy tắc 3). */
internal fun Fragment.openTripScreen(target: Fragment) {
    requireActivity().supportFragmentManager.commit {
        setReorderingAllowed(true)
        replace(R.id.mainFragmentContainer, target)
        addToBackStack(null)
    }
}

/** Trạng thái "chưa có chuyến": thêm mô tả và nút tạo chuyến vào layout_state_empty dùng chung. */
internal fun LayoutStateEmptyBinding.bindNoTrip(onCreate: () -> Unit) {
    tvEmptyMessage.setText(R.string.state_empty_no_trip)
    tvEmptyDescription.isVisible = true
    btnEmptyAction.isVisible = true
    btnEmptyAction.setOnClickListener { onCreate() }
}

/** Về Trang chủ, xóa back stack (sau khi tạo xong, hủy hoặc xóa chuyến). */
internal fun Fragment.backToHome() {
    (requireActivity() as? MainActivity)?.showHome()
}

/** Chọn tab Lịch trình (TripHub) của BottomNav; chuyến đang chọn lấy từ SessionViewModel. */
internal fun Fragment.openTripHubTab() {
    (requireActivity() as? MainActivity)?.openTab(R.id.nav_schedule)
}

/**
 * Nhãn trên ảnh bìa: chuyến PLANNING còn trong tương lai thì đếm ngược từ startDate, còn lại hiện trạng thái
 * (Trang chủ và Chi tiết chuyến dùng chung).
 */
internal fun TripListItem.countdownText(
    context: Context,
    today: LocalDate,
): String {
    val daysLeft = ChronoUnit.DAYS.between(today, trip.startDate).toInt()
    return when {
        status != TripStatus.PLANNING || daysLeft <= 0 -> context.getString(status.labelRes())
        daysLeft == 1 -> context.getString(R.string.home_countdown_tomorrow)
        else -> context.getString(R.string.home_countdown_days, daysLeft)
    }
}

/** Số ngày của chuyến, tính cả ngày đầu và ngày cuối. */
internal fun TripListItem.dayCount(): Int = ChronoUnit.DAYS.between(trip.startDate, trip.endDate).toInt() + 1

/** Ngày về phải sau ngày đi ít nhất bấy nhiêu ngày (người dùng yêu cầu: tối thiểu +1 ngày). */
internal const val MIN_TRIP_DAYS_AFTER_START = 1L

/** Khoảng ngày hợp lệ của một chuyến: ngày về sau ngày đi ít nhất [MIN_TRIP_DAYS_AFTER_START] ngày. */
internal fun isValidTripDateRange(
    start: LocalDate,
    end: LocalDate,
): Boolean = !end.isBefore(start.plusDays(MIN_TRIP_DAYS_AFTER_START))

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

internal fun LocalDate.toDisplayDate(): String = format(DATE_FORMAT)

@StringRes
internal fun TripStatus.labelRes(): Int =
    when (this) {
        TripStatus.PLANNING -> R.string.trip_status_planning
        TripStatus.ONGOING -> R.string.trip_status_ongoing
        TripStatus.COMPLETED -> R.string.trip_status_completed
        TripStatus.CANCELLED -> R.string.trip_status_cancelled
    }

@StringRes
internal fun PaceLevel.labelRes(): Int =
    when (this) {
        PaceLevel.RELAXED -> R.string.trip_pace_relaxed
        PaceLevel.BALANCED -> R.string.trip_pace_balanced
        PaceLevel.EXPLORE -> R.string.trip_pace_explore
    }

/** Một bộ nhãn ngân sách duy nhất (DAC_TA_V7 Mục 2.4 dòng BudgetTier). */
@StringRes
internal fun BudgetTier.labelRes(): Int =
    when (this) {
        BudgetTier.ECONOMY -> R.string.trip_budget_economy
        BudgetTier.MODERATE -> R.string.trip_budget_moderate
        BudgetTier.LUXURY -> R.string.trip_budget_luxury
    }

/** Chủ đề sở thích theo enum PlaceCategory (DAC_TA_V7 Mục 2.4). */
@StringRes
internal fun PlaceCategory.topicLabelRes(): Int =
    when (this) {
        PlaceCategory.SIGHTSEEING -> R.string.trip_topic_sightseeing
        PlaceCategory.FOOD -> R.string.trip_topic_food
        PlaceCategory.BEACH -> R.string.trip_topic_beach
        PlaceCategory.CAFE -> R.string.trip_topic_cafe
        PlaceCategory.HOTEL -> R.string.trip_topic_hotel
        PlaceCategory.NIGHT_MARKET -> R.string.trip_topic_night_market
    }

/** Mô tả mã thời tiết WMO của Open-Meteo (trường weather_code). */
@StringRes
internal fun weatherDescriptionRes(code: Int): Int =
    when (code) {
        0 -> R.string.weather_clear
        1, 2 -> R.string.weather_partly_cloudy
        3 -> R.string.weather_cloudy
        45, 48 -> R.string.weather_fog
        in 51..57 -> R.string.weather_drizzle
        in 61..67, in 71..77 -> R.string.weather_rain
        in 80..86 -> R.string.weather_showers
        in 95..99 -> R.string.weather_thunderstorm
        else -> R.string.weather_unknown
    }
