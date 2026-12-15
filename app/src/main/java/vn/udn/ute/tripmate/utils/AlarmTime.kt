package vn.udn.ute.tripmate.utils

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

object AlarmTime {
    val VN_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    /** 00:00 của ngày báo thức. Dậy trước nửa đêm (isWakePrevDay) thì lùi thêm 1 ngày. */
    fun alarmDateMillis(
        tripStart: LocalDate,
        dayIndex: Int,
        isWakePrevDay: Boolean,
        zone: ZoneId = VN_ZONE,
    ): Long =
        tripStart
            .plusDays((dayIndex - 1 - if (isWakePrevDay) 1 else 0).toLong())
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

    fun triggerAtMillis(
        alarmDateMillis: Long,
        wakeUpTimeMin: Int,
        zone: ZoneId = VN_ZONE,
    ): Long =
        Instant
            .ofEpochMilli(alarmDateMillis)
            .atZone(zone)
            .toLocalDate()
            .atTime(wakeUpTimeMin / 60, wakeUpTimeMin % 60)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    /** Báo thức đã qua thì không hẹn: nếu không, setAlarmClock sẽ kêu ngay. */
    fun shouldSchedule(
        isEnabled: Boolean,
        triggerAtMillis: Long,
        nowMillis: Long,
    ): Boolean = isEnabled && triggerAtMillis > nowMillis

    fun formatTime(minuteOfDay: Int): String = String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
}
