package vn.udn.ute.tripmate.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceRatingSummaryTest {

    @Test
    fun averageFromReviews_roundedToOneDecimal() {
        val summary = PlaceRepository.summarizeRating(listOf(5, 4, 4), fallbackAvg = 1.0, fallbackCount = 99)
        assertEquals(4.3, summary.average, 0.0001)
        assertEquals(3L, summary.count)
        assertTrue(summary.isFromReviews)
        assertFalse(summary.isPartial)
    }

    @Test
    fun invalidRatingsIgnored() {
        val summary = PlaceRepository.summarizeRating(listOf(0, 6, 3, 5))
        assertEquals(4.0, summary.average, 0.0001)
        assertEquals(2L, summary.count)
    }

    @Test
    fun noReviews_usesPlaceFallback() {
        val summary = PlaceRepository.summarizeRating(emptyList(), fallbackAvg = 4.7, fallbackCount = 12)
        assertEquals(4.7, summary.average, 0.0001)
        assertEquals(12L, summary.count)
        assertFalse(summary.isFromReviews)
    }

    @Test
    fun noReviewsNoFallback_isZero() {
        val summary = PlaceRepository.summarizeRating(emptyList())
        assertEquals(0.0, summary.average, 0.0001)
        assertEquals(0L, summary.count)
    }

    @Test
    fun reachingLimit_marksPartial() {
        val summary = PlaceRepository.summarizeRating(List(50) { 5 }, limit = 50)
        assertTrue(summary.isPartial)
        assertEquals(5.0, summary.average, 0.0001)
    }
}
