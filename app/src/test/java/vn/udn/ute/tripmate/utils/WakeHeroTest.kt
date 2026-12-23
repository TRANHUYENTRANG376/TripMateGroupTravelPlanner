package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.TripAlarm

class WakeHeroTest {
    private fun hm(
        hour: Int,
        minute: Int,
    ): Int = hour * 60 + minute

    private fun activity(
        startMin: Int,
        travelMin: Int,
    ) = Activity(
        id = "a1",
        tripId = "t1",
        dayIndex = 1,
        orderIndex = 1,
        placeId = null,
        title = "Bãi biển Mỹ Khê",
        location = "",
        lat = 0.0,
        lng = 0.0,
        startTimeMin = startMin,
        endTimeMin = startMin + 60,
        travelFromPrevMin = travelMin,
        distanceFromPrevKm = 4.8,
        status = "PENDING",
    )

    private fun normal(
        activity: Activity?,
        lodgingKnown: Boolean = true,
        bufferMin: Int = 15,
        manual: TripAlarm? = null,
    ) = WakeHero.compute(activity, manual, 25, 20, 30, bufferMin, lodgingKnown)

    @Test
    fun figmaCase_0730_travel12_prep75_buffer15() {
        val hero = normal(activity(hm(7, 30), 12))
        assertEquals(hm(7, 18), hero.departMin)
        assertEquals(hm(5, 48), hero.wakeMin)
        assertEquals(75, hero.prepTotalMin)
        assertEquals(15, hero.bufferMin)
        assertEquals(12, hero.travelMin)
        assertFalse(hero.isWakePrevDay)
        assertTrue(hero.hasActivity)
    }

    @Test
    fun noActivity_showsUnknownNotWrongNumbers() {
        val hero = normal(activity = null)
        assertNull(hero.wakeMin)
        assertNull(hero.departMin)
        assertFalse(hero.hasActivity)
    }

    @Test
    fun lodgingUnknown_ignoresTravel_likeAlarmSync() {
        val hero = normal(activity(hm(7, 30), 12), lodgingKnown = false)
        assertEquals(0, hero.travelMin)
        assertEquals(hm(7, 30), hero.departMin)
        assertEquals(hm(6, 0), hero.wakeMin)
    }

    @Test
    fun bufferOff_wakesLater() {
        val hero = normal(activity(hm(7, 30), 12), bufferMin = 0)
        assertEquals(hm(6, 3), hero.wakeMin)
    }

    @Test
    fun manualAlarm_wins_andIsNotPrevDay() {
        val manual =
            TripAlarm(
                id = "u_1",
                tripId = "t1",
                userId = "u",
                dayIndex = 1,
                alarmDateMillis = 0L,
                wakeUpTimeMin = hm(5, 0),
                departTimeMin = hm(6, 30),
                firstActivityTitle = "Bãi biển Mỹ Khê",
                isManual = true,
                isEnabled = true,
            )
        val hero = normal(activity(hm(1, 0), 12), manual = manual)
        assertEquals(hm(5, 0), hero.wakeMin)
        assertEquals(hm(6, 30), hero.departMin)
        assertFalse(hero.isWakePrevDay)
    }

    @Test
    fun earlyActivity_wakesPreviousDay() {
        val hero = normal(activity(hm(1, 0), 12))
        assertTrue(hero.isWakePrevDay)
    }
}
