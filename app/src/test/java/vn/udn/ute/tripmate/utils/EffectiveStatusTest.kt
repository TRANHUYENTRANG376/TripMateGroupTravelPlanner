package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** TC-16 (DAC_TA_V7 Mục 12.9): effectiveStatus suy ra ONGOING/COMPLETED từ ngày; CANCELLED giữ nguyên. */
class EffectiveStatusTest {
    private val start = LocalDate.of(2026, 12, 20)
    private val end = LocalDate.of(2026, 12, 24)

    private fun status(
        today: LocalDate,
        stored: TripStatus = TripStatus.PLANNING,
    ) = effectiveStatus(stored, start, end, today)

    @Test
    fun tc16_effectiveStatus() {
        assertEquals(TripStatus.PLANNING, status(start.minusDays(1)))
        assertEquals(TripStatus.ONGOING, status(start))
        assertEquals(TripStatus.ONGOING, status(end))
        assertEquals(TripStatus.COMPLETED, status(end.plusDays(1)))
        assertEquals(TripStatus.CANCELLED, status(start, stored = TripStatus.CANCELLED))
    }
}
