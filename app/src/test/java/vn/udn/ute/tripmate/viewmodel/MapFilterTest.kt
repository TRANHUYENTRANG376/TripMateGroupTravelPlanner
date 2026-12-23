package vn.udn.ute.tripmate.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.utils.TripStatus
import java.time.LocalDate

class MapFilterTest {
    private val trip =
        Trip(
            id = "t1",
            tripCode = "TRIP-4821",
            title = "Đà Nẵng",
            destination = "Đà Nẵng",
            lodgingName = "Khách sạn Sala",
            lodgingLat = 16.061,
            lodgingLng = 108.245,
            expectedMemberCount = 4,
            totalBudget = 5_000_000L,
            startDate = LocalDate.of(2026, 7, 15),
            endDate = LocalDate.of(2026, 7, 19),
            paceLevel = PaceLevel.BALANCED,
            budgetTier = BudgetTier.MODERATE,
            preferredTopics = emptyList(),
            coverImageUrl = null,
            storedStatus = TripStatus.PLANNING,
            createdBy = "u1",
            memberIds = listOf("u1"),
        )

    private val stops =
        listOf(
            Activity(id = "a1", tripId = "t1", dayIndex = 1, orderIndex = 1, placeId = "p1", title = "Biển Mỹ Khê", location = "", lat = 16.05, lng = 108.24, startTimeMin = 450, endTimeMin = 540, travelFromPrevMin = 0, distanceFromPrevKm = 0.0, status = "PENDING", category = "BEACH"),
            Activity(id = "a2", tripId = "t1", dayIndex = 1, orderIndex = 2, placeId = "p2", title = "Hải sản Năm Đảnh", location = "", lat = 16.08, lng = 108.24, startTimeMin = 720, endTimeMin = 800, travelFromPrevMin = 15, distanceFromPrevKm = 5.5, status = "PENDING", category = "FOOD"),
            Activity(id = "a3", tripId = "t1", dayIndex = 1, orderIndex = 3, placeId = "p3", title = "Cầu Rồng", location = "", lat = 16.06, lng = 108.22, startTimeMin = 1170, endTimeMin = 1230, travelFromPrevMin = 10, distanceFromPrevKm = 3.1, status = "PENDING", category = "NIGHT_MARKET"),
        )

    @Test fun filtersAllScheduleFoodAndHotel() {
        assertEquals(3, MapViewModel.filterStops(stops, MapViewModel.MapFilter.ALL, trip).size)
        val sched = MapViewModel.filterStops(stops, MapViewModel.MapFilter.SCHEDULE, trip)
        assertEquals(listOf("a1"), sched.map { it.id })
        val food = MapViewModel.filterStops(stops, MapViewModel.MapFilter.FOOD, trip)
        assertEquals(listOf("a2", "a3"), food.map { it.id })
        val hotel = MapViewModel.filterStops(stops, MapViewModel.MapFilter.HOTEL, trip)
        assertTrue(hotel.any { it.id == "lodging-t1" && it.title == "Khách sạn Sala" })
    }
}
