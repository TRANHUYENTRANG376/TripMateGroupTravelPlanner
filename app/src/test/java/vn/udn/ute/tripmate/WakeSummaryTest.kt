package vn.udn.ute.tripmate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.udn.ute.tripmate.utils.WakeSummary
import java.time.LocalDate

class WakeSummaryTest {
    private val start = LocalDate.of(2026, 7, 15)
    private val end = LocalDate.of(2026, 7, 19)

    @Test
    fun displayDay_truocChuyenLaNgay1_dangDiLaHomNay_xongThiNull() {
        assertEquals(1, WakeSummary.displayDay(start, end, start.minusDays(10)))
        assertEquals(3, WakeSummary.displayDay(start, end, start.plusDays(2)))
        assertNull(WakeSummary.displayDay(start, end, end.plusDays(1)))
    }

    @Test
    fun pick_khongCoHoatDong_thiAn() {
        assertNull(WakeSummary.pick(activity = null, alarm = null, config = null, lodgingKnown = true))
    }
}
