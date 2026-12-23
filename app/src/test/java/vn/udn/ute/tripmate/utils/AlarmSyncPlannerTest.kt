package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.DayAlarm
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.FirstActivity
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.PrepSettings
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** TC-21 (DAC_TA_V7 Mục 12.9): AlarmSyncPlanner.sync, mở rộng TC-15. */
class AlarmSyncPlannerTest {
    private fun hm(
        hour: Int,
        minute: Int,
    ): Int = hour * 60 + minute

    private val vn = ZoneId.of("Asia/Ho_Chi_Minh")
    private val tripStart = LocalDate.of(2026, 12, 20)
    private val beforeTrip =
        LocalDateTime
            .of(2026, 12, 13, 10, 0)
            .atZone(vn)
            .toInstant()
            .toEpochMilli()
    private val prep = PrepSettings(hygieneMin = 25, outfitMin = 20, breakfastMin = 30, bufferMin = 15)

    private val manualDay3 = DayAlarm(dayIndex = 3, wakeUpMin = hm(6, 0), departMin = hm(8, 0), isManual = true)
    private val existing =
        listOf(
            DayAlarm(dayIndex = 1, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
            DayAlarm(dayIndex = 2, wakeUpMin = hm(5, 0), departMin = hm(7, 0), isEnabled = false),
            manualDay3,
            DayAlarm(dayIndex = 4, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
            DayAlarm(dayIndex = 5, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
        )

    // Ngày 4 bị xóa hết hoạt động nên không có trong danh sách.
    private val activities =
        listOf(
            FirstActivity(dayIndex = 1, startTimeMin = hm(7, 30), travelFromLodgingMin = 12),
            FirstActivity(dayIndex = 2, startTimeMin = hm(8, 0), travelFromLodgingMin = 20),
            FirstActivity(dayIndex = 3, startTimeMin = hm(8, 30), travelFromLodgingMin = 25),
            FirstActivity(dayIndex = 5, startTimeMin = hm(10, 0), travelFromLodgingMin = 20),
        )

    private fun sync(
        now: Long = beforeTrip,
        lat: Double? = 16.06,
        lng: Double? = 108.24,
        acts: List<FirstActivity> = activities,
    ) = AlarmSyncPlanner.sync(existing, acts, prep, tripStart, now, lat, lng)

    @Test
    fun tc21_tatVanDoiGio_xoaHetHoatDongThiHuy_isManualGiuNguyen() {
        val result = sync()
        val byDay = result.upserts.associateBy { it.dayIndex }

        assertEquals(listOf(1, 2, 5), result.upserts.map { it.dayIndex })
        // Ngày 2 có isEnabled = false: đổi giờ nhưng vẫn tắt
        assertEquals(hm(6, 10), byDay.getValue(2).wakeUpMin)
        assertEquals(hm(7, 40), byDay.getValue(2).departMin)
        assertFalse(byDay.getValue(2).isEnabled)
        // Ngày 4 bị xóa hết hoạt động: hủy báo thức
        assertEquals(listOf(4), result.cancelledDays)
        // Ngày 3 isManual: không ghi đè, không hủy
        assertFalse(3 in byDay)
        assertFalse(3 in result.cancelledDays)
        // Các ngày còn lại nhận giờ mới
        assertEquals(hm(5, 48), byDay.getValue(1).wakeUpMin)
        assertTrue(byDay.getValue(1).isEnabled)
        assertEquals(hm(8, 10), byDay.getValue(5).wakeUpMin)
        assertTrue(result.daysWithoutTravelData.isEmpty())
    }

    @Test
    fun rutNganChuyen_huyBaoThucTuDongNgayBiCat_giuBaoThucChinhTay() {
        // Chuyến 5 ngày rút còn 2: ngày 4, 5 tự động bị hủy (ngày 5 vẫn còn hoạt động), ngày 3 chỉnh tay giữ nguyên
        val result = AlarmSyncPlanner.sync(existing, activities, prep, tripStart, beforeTrip, 16.06, 108.24, tripDays = 2)

        assertEquals(listOf(1, 2), result.upserts.map { it.dayIndex })
        assertEquals(listOf(4, 5), result.cancelledDays)
        assertFalse(3 in result.cancelledDays)
        assertFalse(result.upserts.any { it.dayIndex == 3 })
    }

    @Test
    fun rutNganChuyen_khongTaoBaoThucMoiChoNgayBiCat() {
        val result = AlarmSyncPlanner.sync(emptyList(), activities, prep, tripStart, beforeTrip, 16.06, 108.24, tripDays = 2)

        assertEquals(listOf(1, 2), result.upserts.map { it.dayIndex })
        assertTrue(result.cancelledDays.isEmpty())
    }

    @Test
    fun khongTaoBaoThucOQuaKhu() {
        // 06:30 ngày 21/12: báo thức Ngày 1 (05:48 ngày 20/12) và Ngày 2 (06:10 ngày 21/12) đã qua
        val now =
            LocalDateTime
                .of(2026, 12, 21, 6, 30)
                .atZone(vn)
                .toInstant()
                .toEpochMilli()
        val result = sync(now = now)
        assertEquals(listOf(5), result.upserts.map { it.dayIndex })
        assertEquals(listOf(4), result.cancelledDays)
    }

    @Test
    fun chuaCoToaDoNoiLuuTru_khongDungThoiGianDiChuyen() {
        val result = sync(lat = 0.0, lng = 0.0)
        val byDay = result.upserts.associateBy { it.dayIndex }
        // 07:30 - (75 + 15) phút, không trừ 12 phút đi
        assertEquals(hm(6, 0), byDay.getValue(1).wakeUpMin)
        assertEquals(hm(7, 30), byDay.getValue(1).departMin)
        assertEquals(listOf(1, 2, 5), result.daysWithoutTravelData)
        assertEquals(result.daysWithoutTravelData, sync(lat = null, lng = null).daysWithoutTravelData)
    }

    @Test
    fun travelBangKhong_coiLaChuaCoDuLieuDiChuyen() {
        val acts = activities.map { if (it.dayIndex == 5) it.copy(travelFromLodgingMin = 0) else it }
        val result = sync(acts = acts)
        assertEquals(listOf(5), result.daysWithoutTravelData)
        assertEquals(hm(8, 30), result.upserts.first { it.dayIndex == 5 }.wakeUpMin)
    }

    @Test
    fun doiChuyenSomHon_baoThucTuDongDaQuaDuocBaoDeHuy() {
        // Dời chuyến sớm 2 ngày (bắt đầu 18/12), bây giờ là 06:30 ngày 19/12: Ngày 1 (18/12) và Ngày 2 (19/12 06:10) đã qua.
        val now =
            LocalDateTime
                .of(2026, 12, 19, 6, 30)
                .atZone(vn)
                .toInstant()
                .toEpochMilli()
        val result = AlarmSyncPlanner.sync(existing, activities, prep, LocalDate.of(2026, 12, 18), now, 16.06, 108.24)
        assertEquals(listOf(1, 2), result.expired.map { it.dayIndex })
        assertEquals(listOf(5), result.upserts.map { it.dayIndex })
        assertTrue(result.expired.none { it.isManual })
    }

    @Test
    fun baoThucChinhTay_doiNgayGiuGio() {
        val oldStart = LocalDate.of(2026, 12, 20)
        val newStart = LocalDate.of(2026, 12, 25)
        // Ngày 3 cũ = 22/12, cùng ngày -> 27/12; dậy từ hôm trước (21/12) -> 26/12.
        assertEquals(
            LocalDate.of(2026, 12, 27),
            AlarmSyncPlanner.manualAlarmDate(LocalDate.of(2026, 12, 22), 3, hm(6, 0), oldStart, newStart),
        )
        assertEquals(
            LocalDate.of(2026, 12, 26),
            AlarmSyncPlanner.manualAlarmDate(LocalDate.of(2026, 12, 21), 3, hm(23, 0), oldStart, newStart),
        )
        // Máy khác đã dời rồi: không dời lần hai.
        assertEquals(null, AlarmSyncPlanner.manualAlarmDate(LocalDate.of(2026, 12, 27), 3, hm(6, 0), oldStart, newStart))
    }

    @Test
    fun baoThucChinhTay_doiMotNgay_khongDoiHaiLan() {
        val d20 = LocalDate.of(2026, 12, 20)
        val d21 = LocalDate.of(2026, 12, 21)
        // Dời sau 1 ngày: báo thức 06:00 ngày 20 -> 21.
        assertEquals(d21, AlarmSyncPlanner.manualAlarmDate(d20, 1, hm(6, 0), d20, d21))
        // Dời sớm 1 ngày nhưng máy khác đã dời (đang là 20): giữ nguyên.
        assertEquals(null, AlarmSyncPlanner.manualAlarmDate(d20, 1, hm(6, 0), d21, d20))
        // Không biết ngày cũ, ngày lưu lệch xa: suy từ giờ (06:00 = cùng ngày).
        assertEquals(d21, AlarmSyncPlanner.manualAlarmDate(LocalDate.of(2026, 12, 10), 1, hm(6, 0), null, d21))
    }
}
