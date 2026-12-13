package vn.udn.ute.tripmate.utils

import java.time.LocalDate
import java.time.ZoneId

object AlarmSyncPlanner {

    data class DayAlarm(
        val dayIndex: Int,
        val wakeUpMin: Int,
        val departMin: Int,
        val isWakePrevDay: Boolean = false,
        val isManual: Boolean = false,
        val isEnabled: Boolean = true
    )


    data class FirstActivity(
        val dayIndex: Int,
        val startTimeMin: Int,
        val travelFromLodgingMin: Int
    )


    data class PrepSettings(
        val hygieneMin: Int,
        val outfitMin: Int,
        val breakfastMin: Int,
        val bufferMin: Int
    )


    data class SyncResult(
        val upserts: List<DayAlarm>,
        val cancelledDays: List<Int>,
        val daysWithoutTravelData: List<Int> = emptyList()
    )
    fun plan(
        existing: List<DayAlarm>,
        firstActivities: List<FirstActivity>,
        prep: PrepSettings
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

    fun sync(
        existing: List<DayAlarm>,
        firstActivities: List<FirstActivity>,
        prep: PrepSettings,
        tripStart: LocalDate,
        nowMillis: Long,
        lodgingLat: Double?,
        lodgingLng: Double?,
        zone: ZoneId = AlarmTime.VN_ZONE
    ): SyncResult {
        val lodgingUnknown = (lodgingLat ?: 0.0) == 0.0 && (lodgingLng ?: 0.0) == 0.0
        val activityByDay = firstActivities.associateBy { it.dayIndex }
        val existingByDay = existing.associateBy { it.dayIndex }
        val upserts = mutableListOf<DayAlarm>()
        val cancelled = mutableListOf<Int>()
        val noTravel = mutableListOf<Int>()

        fun planFuture(current: DayAlarm?, activity: FirstActivity) {
            val missingTravel = lodgingUnknown || activity.travelFromLodgingMin == 0
            val usable = if (missingTravel) activity.copy(travelFromLodgingMin = 0) else activity
            val planned = planDay(current, usable, prep) ?: return
            val alarmDate = AlarmTime.alarmDateMillis(tripStart, planned.dayIndex, planned.isWakePrevDay, zone)
            val trigger = AlarmTime.triggerAtMillis(alarmDate, planned.wakeUpMin, zone)
            if (trigger <= nowMillis) return // không tạo báo thức ở quá khứ
            upserts += planned
            if (missingTravel) noTravel += planned.dayIndex
        }

        for (alarm in existing.sortedBy { it.dayIndex }) {
            if (alarm.isManual) continue
            val activity = activityByDay[alarm.dayIndex]
            if (activity == null) cancelled += alarm.dayIndex else planFuture(alarm, activity)
        }
        for (activity in firstActivities.sortedBy { it.dayIndex }) {
            if (existingByDay[activity.dayIndex] == null) planFuture(null, activity)
        }
        return SyncResult(upserts.sortedBy { it.dayIndex }, cancelled.sorted(), noTravel.sorted())
    }

    fun planDay(
        existing: DayAlarm?,
        firstActivity: FirstActivity?,
        prep: PrepSettings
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
                bufferMin = prep.bufferMin
            )
        return DayAlarm(
            dayIndex = firstActivity.dayIndex,
            wakeUpMin = schedule.wakeUpMin,
            departMin = schedule.departMin,
            isWakePrevDay = schedule.isWakePrevDay,
            isManual = false,
            isEnabled = existing?.isEnabled ?: true
        )
    }
}
