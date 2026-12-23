package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeUpCalculatorTest {
    private val bufferMin = 15

    private fun hm(
        hour: Int,
        minute: Int,
    ): Int = hour * 60 + minute

    private fun normal(
        firstActivityMin: Int,
        travelMin: Int,
    ) = WakeUpCalculator.calculate(
        firstActivityMin = firstActivityMin,
        travelFromLodgingMin = travelMin,
        preset = WakeUpCalculator.PRESET_NORMAL,
        bufferMin = bufferMin,
    )

    @Test
    fun tc06_day1And2_normalPreset() {
        val day1 = normal(firstActivityMin = hm(7, 30), travelMin = 12)
        assertEquals(hm(5, 48), day1.wakeUpMin)
        assertEquals(hm(7, 18), day1.departMin)

        val day2 = normal(firstActivityMin = hm(8, 0), travelMin = 20)
        assertEquals(hm(6, 10), day2.wakeUpMin)
        assertEquals(hm(7, 40), day2.departMin)
    }

    @Test
    fun tc07_day3To5_normalPreset() {
        assertEquals(hm(6, 35), normal(hm(8, 30), 25).wakeUpMin)
        assertEquals(hm(7, 15), normal(hm(9, 0), 15).wakeUpMin)
        assertEquals(hm(8, 10), normal(hm(10, 0), 20).wakeUpMin)
    }

    @Test
    fun tc08_crossMidnight_wakeOnPreviousDay() {
        val result = normal(firstActivityMin = hm(1, 0), travelMin = 20)

        assertEquals(1390, result.wakeUpMin)
        assertTrue(result.isWakePrevDay)
        assertEquals(40, result.departMin)
        assertFalse(result.isDepartPrevDay)
    }

    @Test
    fun tc09_fastAndSlowPresets() {
        val fast =
            WakeUpCalculator.calculate(
                firstActivityMin = hm(7, 30),
                travelFromLodgingMin = 12,
                preset = WakeUpCalculator.PRESET_FAST,
                bufferMin = bufferMin,
            )
        val slow =
            WakeUpCalculator.calculate(
                firstActivityMin = hm(7, 30),
                travelFromLodgingMin = 12,
                preset = WakeUpCalculator.PRESET_SLOW,
                bufferMin = bufferMin,
            )

        assertEquals(40, fast.prepMin)
        assertEquals(hm(6, 23), fast.wakeUpMin)
        assertEquals(105, slow.prepMin)
        assertEquals(hm(5, 18), slow.wakeUpMin)
    }
}
