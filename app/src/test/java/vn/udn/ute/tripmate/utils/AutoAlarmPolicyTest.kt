package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.TripAlarm

class AutoAlarmPolicyTest {
    private fun alarm(
        day: Int,
        manual: Boolean,
    ) = TripAlarm(
        id = "u_$day",
        tripId = "t1",
        userId = "u",
        dayIndex = day,
        alarmDateMillis = 0L,
        wakeUpTimeMin = 348,
        departTimeMin = 438,
        firstActivityTitle = "Bãi biển Mỹ Khê",
        isManual = manual,
        isEnabled = true,
    )

    @Test
    fun autoOff_cancelsOnlyAutomaticAlarms_keepsManual() {
        val alarms = listOf(alarm(1, manual = false), alarm(2, manual = true), alarm(3, manual = false))
        val cancelled = AutoAlarmPolicy.toCancelWhenAutoOff(alarms).map { it.dayIndex }
        assertEquals(listOf(1, 3), cancelled)
    }

    @Test
    fun reschedule_respectsSwitch_butAlwaysKeepsManual() {
        assertTrue(AutoAlarmPolicy.mayReschedule(alarm(1, manual = false), autoAlarmEnabled = true))
        assertFalse(AutoAlarmPolicy.mayReschedule(alarm(1, manual = false), autoAlarmEnabled = false))
        assertTrue(AutoAlarmPolicy.mayReschedule(alarm(2, manual = true), autoAlarmEnabled = false))
    }

    @Test
    fun removedIds_areAlarmsThatDisappeared() {
        assertEquals(setOf("u_1", "u_3"), AutoAlarmPolicy.removedIds(setOf("u_1", "u_2", "u_3"), setOf("u_2")))
        assertEquals(emptySet<String>(), AutoAlarmPolicy.removedIds(emptySet(), setOf("u_1")))
    }
}
