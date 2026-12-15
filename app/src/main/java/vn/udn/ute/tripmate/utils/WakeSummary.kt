package vn.udn.ute.tripmate.utils

import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.PrepConfig
import vn.udn.ute.tripmate.model.TripAlarm
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Giờ dậy và giờ xuất phát (phút trong ngày) để hiển thị ở Trang chủ và Chi tiết chuyến. */
data class WakeTimes(
    val wakeMin: Int,
    val departMin: Int,
)

/** Hàm thuần: chỉ dùng dữ liệu thật; thiếu dữ liệu thì trả null để giao diện ẩn dòng. */
object WakeSummary {
    /**
     * Ngày cần hiển thị: chưa đi thì Ngày 1, đang đi thì ngày hôm nay, đã qua ngày cuối thì null.
     */
    fun displayDay(
        start: LocalDate,
        end: LocalDate,
        today: LocalDate,
    ): Int? {
        if (today > end) return null
        return (ChronoUnit.DAYS.between(start, today) + 1).toInt().coerceAtLeast(1)
    }

    /**
     * Ưu tiên báo thức đã lưu (kể cả giờ chỉnh tay); chưa có báo thức thì tính từ hoạt động đầu ngày và cấu hình
     * chuẩn bị đã lưu. Ngày không có hoạt động hoặc người dùng chưa lưu cấu hình thì null.
     */
    fun pick(
        activity: Activity?,
        alarm: TripAlarm?,
        config: PrepConfig?,
        lodgingKnown: Boolean,
    ): WakeTimes? {
        if (activity == null) return null
        if (alarm != null) return WakeTimes(alarm.wakeUpTimeMin, alarm.departTimeMin)
        if (config == null) return null
        val travel = if (lodgingKnown) activity.travelFromPrevMin else 0
        val planned =
            AlarmSyncPlanner.planDay(
                existing = null,
                firstActivity = AlarmSyncPlanner.FirstActivity(activity.dayIndex, activity.startTimeMin, travel),
                prep =
                    AlarmSyncPlanner.PrepSettings(
                        config.hygieneMin,
                        config.outfitMin,
                        config.breakfastMin,
                        config.bufferMin,
                    ),
            ) ?: return null
        return WakeTimes(planned.wakeUpMin, planned.departMin)
    }
}
