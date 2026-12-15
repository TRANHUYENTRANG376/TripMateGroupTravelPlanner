package vn.udn.ute.tripmate.utils

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object AlarmSyncPlanner {
    data class DayAlarm(
        val dayIndex: Int,
        val wakeUpMin: Int,
        val departMin: Int,
        val isWakePrevDay: Boolean = false,
        val isManual: Boolean = false,
        val isEnabled: Boolean = true,
    )

    data class FirstActivity(
        val dayIndex: Int,
        val startTimeMin: Int,
        val travelFromLodgingMin: Int,
    )

    data class PrepSettings(
        val hygieneMin: Int,
        val outfitMin: Int,
        val breakfastMin: Int,
        val bufferMin: Int,
    )

    /**
     * Kết quả sync (BAO_CAO Mục 4.6, TC-21).
     * upserts: báo thức phải ghi lại và hẹn lại; cancelledDays: ngày không còn hoạt động nên phải xóa và hủy báo thức;
     * daysWithoutTravelData: ngày tính giờ dậy không có thời gian di chuyển (để giao diện báo cho người dùng).
     * expired: báo thức tự động đã có mà giờ mới tính ra đã qua (ví dụ dời chuyến sớm hơn). Người gọi ghi lại
     * ngày/giờ mới rồi hủy hẹn, để báo thức cũ không kêu ở ngày đã bỏ.
     */
    data class SyncResult(
        val upserts: List<DayAlarm>,
        val cancelledDays: List<Int>,
        val daysWithoutTravelData: List<Int> = emptyList(),
        val expired: List<DayAlarm> = emptyList(),
    )

    /** Giữ nguyên hành vi cũ (TC-15). */
    fun plan(
        existing: List<DayAlarm>,
        firstActivities: List<FirstActivity>,
        prep: PrepSettings,
    ): List<DayAlarm> {
        val existingByDay = existing.associateBy { it.dayIndex }
        val activityByDay = firstActivities.associateBy { it.dayIndex }

        val updated =
            (existingByDay.keys + activityByDay.keys).map { day ->
                planDay(existingByDay[day], activityByDay[day], prep)
                    ?: checkNotNull(existingByDay[day])
            }
        return updated.sortedBy { it.dayIndex }
    }

    /**
     * V7.1 (TC-21, DAC_TA_V7 Mục 7.2, 12.4). Hàm thuần, thời gian do người gọi truyền (tiêm Clock ở Repository):
     * - Ngày isManual = true: không ghi đè, không hủy.
     * - Ngày không còn hoạt động nào: hủy (cancelledDays).
     * - Ngày isEnabled = false: vẫn đổi giờ nhưng vẫn tắt.
     * - Không tạo hay cập nhật báo thức có thời điểm kêu (alarmDate + wakeUpMin, múi giờ [zone]) <= nowMillis.
     * - Chưa có dữ liệu di chuyển (nơi lưu trú tọa độ 0,0 hoặc null, hoặc travelFromLodgingMin == 0):
     *   không dùng thời gian di chuyển, tính giờ dậy với 0 phút đi và ghi ngày đó vào daysWithoutTravelData.
     * - Ngày vượt [tripDays] (chuyến bị rút ngắn) coi như không còn hoạt động: hủy báo thức tự động, giữ báo thức
     *   chỉnh tay, không tạo mới (Rules cũng từ chối tạo dayIndex vượt số ngày chuyến).
     */
    fun sync(
        existing: List<DayAlarm>,
        firstActivities: List<FirstActivity>,
        prep: PrepSettings,
        tripStart: LocalDate,
        nowMillis: Long,
        lodgingLat: Double?,
        lodgingLng: Double?,
        zone: ZoneId = AlarmTime.VN_ZONE,
        tripDays: Int = Int.MAX_VALUE,
    ): SyncResult {
        val lodgingUnknown = (lodgingLat ?: 0.0) == 0.0 && (lodgingLng ?: 0.0) == 0.0
        val inTrip = firstActivities.filter { it.dayIndex <= tripDays }
        val activityByDay = inTrip.associateBy { it.dayIndex }
        val existingByDay = existing.associateBy { it.dayIndex }
        val upserts = mutableListOf<DayAlarm>()
        val cancelled = mutableListOf<Int>()
        val noTravel = mutableListOf<Int>()
        val expired = mutableListOf<DayAlarm>()

        fun planFuture(
            current: DayAlarm?,
            activity: FirstActivity,
        ) {
            val missingTravel = lodgingUnknown || activity.travelFromLodgingMin == 0
            val usable = if (missingTravel) activity.copy(travelFromLodgingMin = 0) else activity
            val planned = planDay(current, usable, prep) ?: return
            val alarmDate = AlarmTime.alarmDateMillis(tripStart, planned.dayIndex, planned.isWakePrevDay, zone)
            val trigger = AlarmTime.triggerAtMillis(alarmDate, planned.wakeUpMin, zone)
            if (trigger <= nowMillis) {
                // Không tạo báo thức ở quá khứ; báo thức tự động đã có thì báo để người gọi hủy hẹn cũ.
                if (current != null) expired += planned
                return
            }
            upserts += planned
            if (missingTravel) noTravel += planned.dayIndex
        }

        for (alarm in existing.sortedBy { it.dayIndex }) {
            if (alarm.isManual) continue
            val activity = activityByDay[alarm.dayIndex]
            if (activity == null) cancelled += alarm.dayIndex else planFuture(alarm, activity)
        }
        for (activity in inTrip.sortedBy { it.dayIndex }) {
            if (existingByDay[activity.dayIndex] == null) planFuture(null, activity)
        }
        return SyncResult(upserts.sortedBy { it.dayIndex }, cancelled.sorted(), noTravel.sorted(), expired.sortedBy { it.dayIndex })
    }

    /**
     * Dời ngày chuyến: ngày mới của báo thức chỉnh tay (isManual), giữ nguyên giờ người dùng đã chọn.
     * Firestore không lưu "dậy từ hôm trước" nên suy ra từ ngày cũ: báo thức trùng ngày đó (0) hay hôm trước (1).
     * Đã khớp lịch mới (do máy khác dời trước) thì không đổi, để không dời hai lần. Khi cả lịch cũ lẫn lịch mới
     * đều khớp (dời đúng 1 ngày) hoặc không biết ngày cũ, coi giờ từ 12:00 trở đi là dậy từ hôm trước.
     * @return ngày báo thức mới, null nếu không cần đổi.
     */
    fun manualAlarmDate(
        storedDate: LocalDate,
        dayIndex: Int,
        wakeUpMin: Int,
        oldTripStart: LocalDate?,
        newTripStart: LocalDate,
    ): LocalDate? {
        val newDay = newTripStart.plusDays((dayIndex - 1).toLong())
        val offsetNew = ChronoUnit.DAYS.between(storedDate, newDay)
        val offsetOld = oldTripStart?.let { ChronoUnit.DAYS.between(storedDate, it.plusDays((dayIndex - 1).toLong())) }
        val fitsNew = offsetNew in 0L..1L
        val fitsOld = offsetOld != null && offsetOld in 0L..1L
        val wakePrevDay =
            when {
                fitsOld && fitsNew -> wakeUpMin >= NOON_MIN
                fitsOld -> offsetOld == 1L
                fitsNew -> return null
                else -> wakeUpMin >= NOON_MIN
            }
        val target = if (wakePrevDay) newDay.minusDays(1) else newDay
        return target.takeIf { it != storedDate }
    }

    private const val NOON_MIN = 12 * 60

    fun planDay(
        existing: DayAlarm?,
        firstActivity: FirstActivity?,
        prep: PrepSettings,
    ): DayAlarm? {
        if (existing?.isManual == true) return existing
        if (firstActivity == null) return existing

        val schedule =
            WakeUpCalculator.calculate(
                firstActivityMin = firstActivity.startTimeMin,
                travelFromLodgingMin = firstActivity.travelFromLodgingMin,
                hygieneMin = prep.hygieneMin,
                outfitMin = prep.outfitMin,
                breakfastMin = prep.breakfastMin,
                bufferMin = prep.bufferMin,
            )
        return DayAlarm(
            dayIndex = firstActivity.dayIndex,
            wakeUpMin = schedule.wakeUpMin,
            departMin = schedule.departMin,
            isWakePrevDay = schedule.isWakePrevDay,
            isManual = false,
            isEnabled = existing?.isEnabled ?: true,
        )
    }
}
