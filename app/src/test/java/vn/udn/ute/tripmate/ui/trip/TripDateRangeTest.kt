package vn.udn.ute.tripmate.ui.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Ngày về phải sau ngày đi ít nhất 1 ngày (cùng ngày hoặc ngược thứ tự đều bị từ chối). */
class TripDateRangeTest {
    private val start = LocalDate.of(2026, 3, 10)

    @Test
    fun `cung ngay bi tu choi`() {
        assertFalse(isValidTripDateRange(start, start))
    }

    @Test
    fun `ngay ve truoc ngay di bi tu choi`() {
        assertFalse(isValidTripDateRange(start, start.minusDays(1)))
    }

    @Test
    fun `sau ngay di dung 1 ngay hop le`() {
        assertTrue(isValidTripDateRange(start, start.plusDays(1)))
    }

    @Test
    fun `sau ngay di nhieu ngay hop le`() {
        assertTrue(isValidTripDateRange(start, start.plusDays(4)))
    }

    @Test
    fun `hang so toi thieu la 1 ngay`() {
        assertEquals(1L, MIN_TRIP_DAYS_AFTER_START)
    }
}
