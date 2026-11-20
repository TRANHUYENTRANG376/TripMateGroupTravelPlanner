package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.DayAlarm
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.FirstActivity
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.PrepSettings

class TripAlarmsSyncTest {
    private fun hm(
        hour: Int,
        minute: Int
    ): Int = hour * 60 + minute

    @Test
    fun tc15_applyNewConfig_keepsManualDay3() {
        // Giờ cũ (khác giờ mới) – Ngày 3 do người dùng chỉnh tay 06:00 / 08:00; Ngày 4 đang tắt.
        val manualDay3 = DayAlarm(dayIndex = 3, wakeUpMin = hm(6, 0), departMin = hm(8, 0), isManual = true)
        val existing =
            listOf(
                DayAlarm(dayIndex = 1, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
                DayAlarm(dayIndex = 2, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
                manualDay3,
                DayAlarm(dayIndex = 4, wakeUpMin = hm(5, 0), departMin = hm(7, 0), isEnabled = false),
                DayAlarm(dayIndex = 5, wakeUpMin = hm(5, 0), departMin = hm(7, 0))
            )
        val activities =
            listOf(
                FirstActivity(dayIndex = 1, startTimeMin = hm(7, 30), travelFromLodgingMin = 12),
                FirstActivity(dayIndex = 2, startTimeMin = hm(8, 0), travelFromLodgingMin = 20),
                FirstActivity(dayIndex = 3, startTimeMin = hm(8, 30), travelFromLodgingMin = 25),
                FirstActivity(dayIndex = 4, startTimeMin = hm(9, 0), travelFromLodgingMin = 15),
                FirstActivity(dayIndex = 5, startTimeMin = hm(10, 0), travelFromLodgingMin = 20)
            )

        val prep = PrepSettings(hygieneMin = 25, outfitMin = 20, breakfastMin = 30, bufferMin = 15)

        val result = AlarmSyncPlanner.plan(existing, activities, prep).associateBy { it.dayIndex }

        assertEquals(5, result.size)

        assertEquals(hm(5, 48), result.getValue(1).wakeUpMin)
        assertEquals(hm(7, 18), result.getValue(1).departMin)
        assertEquals(hm(6, 10), result.getValue(2).wakeUpMin)
        assertEquals(hm(7, 40), result.getValue(2).departMin)
        assertEquals(hm(7, 15), result.getValue(4).wakeUpMin)
        assertEquals(hm(8, 45), result.getValue(4).departMin)
        assertEquals(hm(8, 10), result.getValue(5).wakeUpMin)
        assertEquals(hm(9, 40), result.getValue(5).departMin)


        assertEquals(manualDay3, result.getValue(3))
        assertTrue(result.getValue(3).isManual)


        assertFalse(result.getValue(4).isEnabled)
        assertTrue(result.getValue(1).isEnabled)
    }
}
