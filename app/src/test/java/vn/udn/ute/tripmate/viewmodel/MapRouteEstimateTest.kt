package vn.udn.ute.tripmate.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.utils.Constants

/** Bản đồ miễn phí: không gọi Routes API, km/phút ước lượng từ tọa độ khi chặng chưa có số. */
class MapRouteEstimateTest {
    private fun stop(
        order: Int,
        lat: Double,
        lng: Double,
        km: Double = 0.0,
        min: Int = 0,
    ) = Activity(
        id = "a$order",
        tripId = "t1",
        dayIndex = 1,
        orderIndex = order,
        placeId = null,
        title = "Điểm $order",
        location = "",
        lat = lat,
        lng = lng,
        startTimeMin = 420 + order * 60,
        endTimeMin = 450 + order * 60,
        travelFromPrevMin = min,
        distanceFromPrevKm = km,
        status = "PENDING",
    )

    @Test
    fun routesApi_isOffByDefault_soNoPaidCalls() {
        assertFalse(Constants.ROUTES_API_ENABLED)
    }

    @Test
    fun storedLegNumbers_areKept() {
        val stops =
            listOf(
                stop(1, 16.0544, 108.2475),
                stop(2, 16.1003, 108.2772, km = 4.8, min = 12),
                stop(3, 16.0896, 108.2447, km = 8.2, min = 18),
                stop(4, 16.0611, 108.2275, km = 5.5, min = 15),
            )
        val route = MapViewModel.fallbackRoute(stops, emptyList())
        assertEquals(18.5, route.distanceKm, 0.001)
        assertEquals(45, route.durationMin)
        assertTrue(route.isFallback)
    }

    @Test
    fun missingLegNumbers_areEstimatedFromCoordinates() {
        // Mỹ Khê -> Sơn Trà: khoảng 6 km chim bay, x1,3 đường phố = 7,8 km; 25 km/h = 19 phút.
        val stops = listOf(stop(1, 16.0544, 108.2475), stop(2, 16.1003, 108.2772))
        val route = MapViewModel.fallbackRoute(stops, emptyList())
        assertEquals(7.8, route.distanceKm, 0.05)
        assertEquals(19, route.durationMin)
    }

    @Test
    fun estimateHelpers_handleEdgeCases() {
        assertEquals(0.0, MapViewModel.estimateRoadKm(16.0, 108.0, 16.0, 108.0), 0.0001)
        assertEquals(0.0, MapViewModel.estimateRoadKm(Double.NaN, 108.0, 16.0, 108.0), 0.0)
        assertEquals(0, MapViewModel.estimateMinutes(0.0))
        assertEquals(1, MapViewModel.estimateMinutes(0.1))
    }
}
