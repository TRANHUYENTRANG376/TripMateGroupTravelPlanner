package vn.udn.ute.tripmate.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.udn.ute.tripmate.model.Activity

class ScheduleNextSlotTest {
    private fun activity(
        start: Int,
        end: Int,
    ) = Activity(
        id = "a$start",
        tripId = "t",
        dayIndex = 1,
        orderIndex = 1,
        placeId = null,
        title = "x",
        location = "",
        lat = 0.0,
        lng = 0.0,
        startTimeMin = start,
        endTimeMin = end,
        travelFromPrevMin = 0,
        distanceFromPrevKm = 0.0,
        status = ScheduleViewModel.STATUS_PENDING,
    )

    @Test
    fun emptyDay_startsAt0800() {
        assertEquals(480 to 570, ScheduleViewModel.nextSlot(emptyList(), 90))
    }

    @Test
    fun afterLatestEnd() {
        val day = listOf(activity(450, 540), activity(600, 690))
        assertEquals(690 to 750, ScheduleViewModel.nextSlot(day, 60))
    }

    @Test
    fun nonPositiveDuration_defaultsTo60() {
        assertEquals(480 to 540, ScheduleViewModel.nextSlot(emptyList(), 0))
    }

    @Test
    fun clampedBeforeMidnight() {
        assertEquals(1400 to 1439, ScheduleViewModel.nextSlot(listOf(activity(1300, 1400)), 120))
    }
}
