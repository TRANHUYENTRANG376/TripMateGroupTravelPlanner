package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** AlarmTime (BAO_CAO Mục 4.6, DAC_TA_V7 Mục 12.4): múi giờ Asia/Ho_Chi_Minh, không hẹn báo thức đã qua. */
class AlarmTimeTest {
    private val vn = ZoneId.of("Asia/Ho_Chi_Minh")
    private val tripStart = LocalDate.of(2026, 12, 20)

    private fun vnMillis(
        y: Int,
        mo: Int,
        d: Int,
        h: Int = 0,
        mi: Int = 0,
    ): Long =
        LocalDateTime
            .of(y, mo, d, h, mi)
            .atZone(vn)
            .toInstant()
            .toEpochMilli()

    @Test
    fun alarmDateMillis_dayIndexVaLuiMotNgayKhiDayTruocNuaDem() {
        assertEquals(vnMillis(2026, 12, 20), AlarmTime.alarmDateMillis(tripStart, 1, isWakePrevDay = false))
        assertEquals(vnMillis(2026, 12, 22), AlarmTime.alarmDateMillis(tripStart, 3, isWakePrevDay = false))
        assertEquals(vnMillis(2026, 12, 21), AlarmTime.alarmDateMillis(tripStart, 3, isWakePrevDay = true))
    }

    @Test
    fun triggerAtMillis_theoGioVietNam() {
        val day1 = AlarmTime.alarmDateMillis(tripStart, 1, isWakePrevDay = false)
        assertEquals(vnMillis(2026, 12, 20, 5, 48), AlarmTime.triggerAtMillis(day1, 348))
        assertEquals(vnMillis(2026, 12, 20, 23, 10), AlarmTime.triggerAtMillis(day1, 1390))
    }

    @Test
    fun triggerAtMillis_khongPhuThuocMuiGioMay() {
        val utcMidnight =
            LocalDate
                .of(2026, 12, 20)
                .atStartOfDay(ZoneId.of("UTC"))
                .toInstant()
                .toEpochMilli()
        // 00:00 UTC = 07:00 ngày 20/12 giờ Việt Nam, nên vẫn là ngày 20/12 theo múi giờ VN
        assertEquals(vnMillis(2026, 12, 20, 5, 48), AlarmTime.triggerAtMillis(utcMidnight, 348))
    }

    @Test
    fun shouldSchedule_boQuaBaoThucDaQuaHoacDangTat() {
        val trigger = vnMillis(2026, 12, 20, 5, 48)
        assertTrue(AlarmTime.shouldSchedule(true, trigger, trigger - 1))
        assertFalse(AlarmTime.shouldSchedule(true, trigger, trigger))
        assertFalse(AlarmTime.shouldSchedule(true, trigger, trigger + 1))
        assertFalse(AlarmTime.shouldSchedule(false, trigger, trigger - 1))
    }

    @Test
    fun formatTime_haiChuSo() {
        assertEquals("05:48", AlarmTime.formatTime(348))
        assertEquals("00:00", AlarmTime.formatTime(0))
        assertEquals("23:59", AlarmTime.formatTime(1439))
    }
}
