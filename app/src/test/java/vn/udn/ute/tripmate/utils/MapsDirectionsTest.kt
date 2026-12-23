package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsDirectionsTest {
    private fun pts(n: Int) = (1..n).map { MapsDirections.Point(16.0 + it * 0.01, 108.0 + it * 0.01) }

    @Test fun shortRouteIsOneSegmentWithWaypoints() {
        val urls = MapsDirections.routeUrls(null, pts(4))
        assertEquals(1, urls.size)
        assertTrue(urls[0].contains("destination=16.040000,108.040000"))
        assertTrue(urls[0].contains("waypoints=16.010000,108.010000%7C16.020000,108.020000%7C16.030000,108.030000"))
        assertTrue(!urls[0].contains("origin="))
    }

    @Test fun longRouteIsSplitAndChained() {
        val segs = MapsDirections.segments(null, pts(15))
        assertTrue(segs.size >= 2)
        assertTrue(segs.all { it.size <= MapsDirections.MAX_WAYPOINTS + 2 })
        assertEquals(segs[0].last(), segs[1].first())
    }

    @Test fun invalidPointsDropped() {
        val stops = listOf(MapsDirections.Point(0.0, 0.0), MapsDirections.Point(95.0, 108.0))
        assertTrue(MapsDirections.segments(null, stops).isEmpty())
    }
}

