package vn.udn.ute.tripmate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.utils.ItineraryPlanner

/** CHẾ ĐỘ SPARK (S4): bộ sinh lịch trình theo luật trong app. */
class ItineraryPlannerTest {
    private fun place(
        id: String,
        name: String = id,
        category: PlaceCategory = PlaceCategory.SIGHTSEEING,
        durationMin: Int = 90,
        ticketPrice: Long = 0L,
        rating: Double = 4.0,
        openHours: String = "Cả ngày",
    ) = Place(
        id = id,
        name = name,
        searchKey = name.lowercase(),
        address = "Đà Nẵng",
        category = category,
        latitude = 16.0,
        longitude = 108.2,
        openHours = openHours,
        suggestedDurationMin = durationMin,
        ticketPrice = ticketPrice,
        ratingAvg = rating,
        reviewCount = 10,
        highlightsNote = "",
        imageUrls = emptyList(),
        destination = "Đà Nẵng",
    )

    private val tenPlaces = (1..10).map { place("p$it", name = "Điểm $it") }

    private fun plan(
        days: Int,
        places: List<Place>,
        pace: PaceLevel = PaceLevel.RELAXED,
        favoriteIds: Set<String> = emptySet(),
    ) = ItineraryPlanner.plan(days, places, pace, BudgetTier.MODERATE, emptySet(), favoriteIds)

    private fun List<Map<String, Any?>>.ids() = map { it["placeId"] }

    private fun List<Map<String, Any?>>.starts() = map { it["startTimeMin"] }

    @Test
    fun soHoatDongMoiBuoiTheoNhipDo() {
        fun counts(pace: PaceLevel) = ItineraryPlanner.activitiesPerSlot(pace).values.toList()
        assertEquals(listOf(1, 1, 1), counts(PaceLevel.RELAXED))
        assertEquals(listOf(2, 1, 1), counts(PaceLevel.BALANCED))
        assertEquals(listOf(2, 2, 1), counts(PaceLevel.EXPLORE))
    }

    @Test
    fun chiaSangChieuToiVaNghiGiuaHaiDiem() {
        val relaxed = plan(1, tenPlaces)
        assertEquals(listOf(480, 810, 1080), relaxed.starts())
        assertEquals(listOf(570, 900, 1170), relaxed.map { it["endTimeMin"] })
        val explore = plan(1, tenPlaces, PaceLevel.EXPLORE)
        assertEquals(listOf(480, 600, 810, 930, 1080), explore.starts())
        assertEquals(listOf(1, 2, 3, 4, 5), explore.map { it["orderIndex"] })
    }

    @Test
    fun docGioMoCua() {
        assertEquals(420..1080, ItineraryPlanner.openWindow("07:00-18:00"))
        assertEquals(1020..1500, ItineraryPlanner.openWindow("17:00-01:00"))
        assertEquals(0..1440, ItineraryPlanner.openWindow("00:00-24:00"))
        listOf("Cả ngày", "", "24/7", "24h")
            .forEach { assertEquals(it, ItineraryPlanner.OpenHours.AllDay, ItineraryPlanner.parseOpenHours(it)) }
        listOf("25:00-26:00", "08:75-10:00", "09:00-09:00", "Sáng thứ 7", "8-")
            .forEach { assertTrue(it, ItineraryPlanner.parseOpenHours(it) is ItineraryPlanner.OpenHours.Unknown) }
        listOf("Cả ngày", "Sáng thứ 7").forEach { assertNull(it, ItineraryPlanner.openWindow(it)) }
    }

    @Test
    fun gioMoCuaNhapTayGanDung() {
        listOf("7:00-18:00", "07:00–18:00", "07:00 — 18:00", "7h-18h", "7H - 18H", "7g-18g", "7.00-18.00", "7-18", "7h đến 18h")
            .forEach { assertEquals(it, 420..1080, ItineraryPlanner.openWindow(it)) }
        assertEquals(450..1290, ItineraryPlanner.openWindow("7h30-21h30"))
        assertEquals(1020..1500, ItineraryPlanner.openWindow("17h–1h"))
    }

    @Test
    fun gioMoCuaKhongDocDuoc_khongXepDiaDiem() {
        assertEquals(listOf("ok"), plan(1, listOf(place("bad", openHours = "Sáng thứ 7"), place("ok"))).ids())
        assertTrue(plan(1, listOf(place("bad", openHours = "??"))).isEmpty())
    }

    @Test
    fun gioMoCuaNhapDuKhoangTrangVanDocDung() {
        listOf("07:00 - 18:00", " 07:00-18:00 ", "07 : 00 -18:00", "07:00\u00A0-\u00A018:00")
            .forEach { assertEquals(it, 420..1080, ItineraryPlanner.openWindow(it)) }
        val evening = plan(1, listOf(place("night", openHours = "18:00 - 23:00")))
        assertEquals(listOf(1080), evening.starts())
    }

    @Test
    fun khongXepNgoaiGioMoCua() {
        val places =
            listOf(
                place("night", openHours = "18:00-01:00", rating = 5.0),
                place("late", openHours = "09:00-11:00", rating = 4.5),
                place("day", openHours = "07:00-12:00"),
            )
        val result = plan(1, places)
        // Buổi chiều: "night" chưa mở, "late" đã dùng, "day" đã đóng cửa nên để trống
        assertEquals(listOf("late", "night"), result.ids())
        assertEquals(listOf(540, 1080), result.starts())
    }

    @Test
    fun itDiaDiem_motNoiChoBaNgay_moiNgayMotLan() {
        val result = plan(3, listOf(place("only")), PaceLevel.EXPLORE)
        assertEquals(listOf(1, 2, 3), result.map { it["dayIndex"] })
        assertEquals(listOf("only", "only", "only"), result.ids())
    }

    @Test
    fun itDiaDiem_haiNoiChoBaNgay_khongLapTrongNgay() {
        val result = plan(3, listOf(place("a", rating = 5.0), place("b")), PaceLevel.EXPLORE)
        assertEquals(6, result.size)
        result.groupBy { it["dayIndex"] }.values.forEach { day ->
            assertEquals(2, day.ids().distinct().size)
            assertEquals(listOf(1, 2), day.map { it["orderIndex"] })
        }
    }

    @Test
    fun itDiaDiem_chiMoBuoiToi_cacBuoiKhacDeTrong() {
        val result = plan(3, listOf(place("night", openHours = "17:00-23:00")))
        assertEquals(listOf(1080, 1080, 1080), result.starts())
    }

    @Test
    fun khongNoiNaoHopGio_traVeRong() {
        assertTrue(plan(3, listOf(place("dawn", openHours = "04:00-07:00")), PaceLevel.EXPLORE).isEmpty())
    }

    @Test
    fun diaDiemLauHonMotBuoi_chiemNhieuBuoiLienTiep() {
        // Bà Nà 7 tiếng: 08:00–15:00 (hết sáng, lấn giờ nghỉ trưa và đầu chiều), điểm sau xếp từ 15:30.
        val result = plan(1, listOf(place("baNa", durationMin = 420), place("p")))
        assertEquals(listOf("baNa", "p"), result.ids())
        assertEquals(listOf(480, 930), result.starts())
        assertEquals(listOf(900, 1020), result.map { it["endTimeMin"] })
    }

    @Test
    fun diaDiemLauHonMotBuoi_chiRutKhiKhongDuThoiGian() {
        val long = plan(1, listOf(place("long", durationMin = 900)))
        assertEquals(listOf(480), long.starts())
        assertEquals(listOf(1260), long.map { it["endTimeMin"] }) // rút còn tới 21:00
        // Đóng cửa 11:00: không vừa một buổi và không còn đủ một buổi để rút ngắn.
        assertTrue(plan(1, listOf(place("park", durationMin = 420, openHours = "08:00-11:00"))).isEmpty())
    }

    @Test
    fun boKhachSan() {
        val hotel = place("h", category = PlaceCategory.HOTEL, rating = 5.0)
        assertEquals(listOf("p"), plan(1, listOf(hotel, place("p"))).ids())
        assertTrue(plan(1, listOf(hotel)).isEmpty())
    }

    @Test
    fun yeuThichXepTruocVaChiLayDungDiemDen() {
        val liked = place("liked", rating = 1.0)
        val elsewhere = place("hanoi").copy(destination = "Hà Nội")
        val found = listOf(place("top", rating = 5.0), liked)
        val merged = ItineraryPlanner.candidates(found, listOf(liked, elsewhere), listOf("Đà Nẵng", "da nang"))
        assertEquals(listOf("liked", "top"), merged.map { it.id })
        assertEquals(listOf("liked", "top"), plan(1, merged, favoriteIds = setOf("liked", "hanoi")).ids())
    }

    @Test
    fun uuTienChuDeRoiMucChi() {
        val places =
            listOf(
                place("a", name = "A", category = PlaceCategory.SIGHTSEEING, ticketPrice = 0, rating = 3.0),
                place("b", name = "B", category = PlaceCategory.BEACH, ticketPrice = 500_000, rating = 5.0),
                place("c", name = "C", category = PlaceCategory.BEACH, ticketPrice = 100_000, rating = 4.0),
            )
        val economy = ItineraryPlanner.rank(places, setOf(PlaceCategory.BEACH), BudgetTier.ECONOMY)
        assertEquals(listOf("c", "b", "a"), economy.map { it.id })
        val luxury = ItineraryPlanner.rank(places, setOf(PlaceCategory.BEACH), BudgetTier.LUXURY)
        assertEquals(listOf("b", "c", "a"), luxury.map { it.id })
    }

    @Test
    fun khongLapDiaDiemKhiConDuVaQuayVongKhiHet() {
        val fiveDays = plan(5, tenPlaces, PaceLevel.BALANCED)
        assertEquals(20, fiveDays.size)
        assertEquals(
            10,
            fiveDays
                .ids()
                .take(10)
                .distinct()
                .size,
        ) // hết 10 nơi mới lặp
        assertEquals(10, fiveDays.ids().distinct().size)
    }

    @Test
    fun khongCoDiaDiemHoacSoNgaySaiThiKhongSinhGi() {
        assertTrue(ItineraryPlanner.plan(3, emptyList(), PaceLevel.BALANCED, BudgetTier.MODERATE, emptySet()).isEmpty())
        assertTrue(ItineraryPlanner.plan(0, tenPlaces, PaceLevel.BALANCED, BudgetTier.MODERATE, emptySet()).isEmpty())
    }

    @Test
    fun hoatDongCoDuTruongChoSaveGeneratedActivities() {
        val one =
            ItineraryPlanner
                .plan(
                    1,
                    listOf(place("p1", name = "Sơn Trà", ticketPrice = 50_000)),
                    PaceLevel.RELAXED,
                    BudgetTier.MODERATE,
                    emptySet(),
                ).first()
        assertEquals("p1", one["placeId"])
        assertEquals("Sơn Trà", one["title"])
        assertEquals("SIGHTSEEING", one["category"])
        assertEquals("Đà Nẵng", one["location"])
        assertEquals(50_000L, one["costEstimate"])
        assertEquals("PENDING", one["status"])
        assertEquals(1, one["dayIndex"])
    }
}
