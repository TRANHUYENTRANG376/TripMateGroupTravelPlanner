package vn.udn.ute.tripmate.utils

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.DayAlarm
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.FirstActivity
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner.PrepSettings


class AlarmSyncPlannerTest {

    private fun hm(hour: Int, minute: Int): Int = hour * 60 + minute

    private val vn = ZoneId.of("Asia/Ho_Chi_Minh")
    private val tripStart = LocalDate.of(2026, 12, 20)
    private val beforeTrip = LocalDateTime.of(2026, 12, 13, 10, 0).atZone(vn).toInstant().toEpochMilli()
    private val prep = PrepSettings(hygieneMin = 25, outfitMin = 20, breakfastMin = 30, bufferMin = 15)

    private val manualDay3 = DayAlarm(dayIndex = 3, wakeUpMin = hm(6, 0), departMin = hm(8, 0), isManual = true)
    private val existing = listOf(
        DayAlarm(dayIndex = 1, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
        DayAlarm(dayIndex = 2, wakeUpMin = hm(5, 0), departMin = hm(7, 0), isEnabled = false),
        manualDay3,
        DayAlarm(dayIndex = 4, wakeUpMin = hm(5, 0), departMin = hm(7, 0)),
        DayAlarm(dayIndex = 5, wakeUpMin = hm(5, 0), departMin = hm(7, 0))
    )


    private val activities = listOf(
        FirstActivity(dayIndex = 1, startTimeMin = hm(7, 30), travelFromLodgingMin = 12),
        FirstActivity(dayIndex = 2, startTimeMin = hm(8, 0), travelFromLodgingMin = 20),
        FirstActivity(dayIndex = 3, startTimeMin = hm(8, 30), travelFromLodgingMin = 25),
        FirstActivity(dayIndex = 5, startTimeMin = hm(10, 0), travelFromLodgingMin = 20)
    )

    private fun sync(now: Long = beforeTrip, lat: Double? = 16.06, lng: Double? = 108.24, acts: List<FirstActivity> = activities) =
        AlarmSyncPlanner.sync(existing, acts, prep, tripStart, now, lat, lng)

    @Test
    fun tc21_tatVanDoiGio_xoaHetHoatDongThiHuy_isManualGiuNguyen() {
        val result = sync()
        val byDay = result.upserts.associateBy { it.dayIndex }

        assertEquals(listOf(1, 2, 5), result.upserts.map { it.dayIndex })

        assertEquals(hm(6, 10), byDay.getValue(2).wakeUpMin)
        assertEquals(hm(7, 40), byDay.getValue(2).departMin)
        assertFalse(byDay.getValue(2).isEnabled) // Ngày 4 bị xóa hết hoạt động: hủy báo thức
        assertEquals(listOf(4), result.cancelledDays)

        assertFalse(3 in byDay)
        assertFalse(3 in result.cancelledDays)

        assertEquals(hm(5, 48), byDay.getValue(1).wakeUpMin)
        assertTrue(byDay.getValue(1).isEnabled)
        assertEquals(hm(8, 10), byDay.getValue(5).wakeUpMin)
        assertTrue(result.daysWithoutTravelData.isEmpty())
    }

    @Test
    fun khongTaoBaoThucOQuaKhu() {

        val now = LocalDateTime.of(2026, 12, 21, 6, 30).atZone(vn).toInstant().toEpochMilli()
        val result = sync(now = now)
        assertEquals(listOf(5), result.upserts.map { it.dayIndex })
        assertEquals(listOf(4), result.cancelledDays)
    }

    @Test
    fun chuaCoToaDoNoiLuuTru_khongDungThoiGianDiChuyen() {
        val result = sync(lat = 0.0, lng = 0.0)
        val byDay = result.upserts.associateBy { it.dayIndex }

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
}
