package vn.udn.ute.tripmate.utils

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
