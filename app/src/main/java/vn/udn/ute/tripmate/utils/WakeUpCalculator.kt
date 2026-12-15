package vn.udn.ute.tripmate.utils

object WakeUpCalculator {
    private const val DAY_MINUTES = 24 * 60

    data class Preset(
        val hygieneMin: Int,
        val outfitMin: Int,
        val breakfastMin: Int,
    ) {
        val totalMin: Int get() = hygieneMin + outfitMin + breakfastMin
    }

    val PRESET_FAST = Preset(hygieneMin = 15, outfitMin = 10, breakfastMin = 15)

    val PRESET_NORMAL = Preset(hygieneMin = 25, outfitMin = 20, breakfastMin = 30)

    val PRESET_SLOW = Preset(hygieneMin = 35, outfitMin = 30, breakfastMin = 40)

    data class WakeSchedule(
        val wakeUpMin: Int,
        val departMin: Int,
        val prepMin: Int,
        val isDepartPrevDay: Boolean,
        val isWakePrevDay: Boolean,
    )

    fun calculate(
        firstActivityMin: Int,
        travelFromLodgingMin: Int,
        hygieneMin: Int,
        outfitMin: Int,
        breakfastMin: Int,
        bufferMin: Int,
    ): WakeSchedule {
        require(firstActivityMin in 0 until DAY_MINUTES)
        require(travelFromLodgingMin >= 0 && bufferMin >= 0)
        require(hygieneMin >= 0 && outfitMin >= 0 && breakfastMin >= 0)

        val prepTotal = hygieneMin + outfitMin + breakfastMin
        val rawDepart = firstActivityMin - travelFromLodgingMin
        val rawWake = rawDepart - prepTotal - bufferMin

        return WakeSchedule(
            wakeUpMin = ((rawWake % DAY_MINUTES) + DAY_MINUTES) % DAY_MINUTES,
            departMin = ((rawDepart % DAY_MINUTES) + DAY_MINUTES) % DAY_MINUTES,
            prepMin = prepTotal,
            isDepartPrevDay = rawDepart < 0,
            isWakePrevDay = rawWake < 0,
        )
    }

    fun calculate(
        firstActivityMin: Int,
        travelFromLodgingMin: Int,
        preset: Preset,
        bufferMin: Int,
    ): WakeSchedule =
        calculate(
            firstActivityMin = firstActivityMin,
            travelFromLodgingMin = travelFromLodgingMin,
            hygieneMin = preset.hygieneMin,
            outfitMin = preset.outfitMin,
            breakfastMin = preset.breakfastMin,
            bufferMin = bufferMin,
        )
}
