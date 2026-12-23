package vn.udn.ute.tripmate.utils

import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import java.util.logging.Logger

/**
 * CHẾ ĐỘ SPARK (S4/T4, thay Cloud Function generateItinerary + LLM): bộ sinh lịch trình theo luật, Kotlin thuần
 * (không phụ thuộc Android và Firebase) để chạy Unit Test trên JVM. KHÔNG có khóa LLM trong app.
 *
 * Luật:
 * - Nguồn: địa điểm yêu thích của đúng điểm đến trước, rồi địa điểm khác của điểm đến; bỏ HOTEL (đã có lưu trú).
 *   Trong mỗi nhóm: đúng chủ đề trước, rồi theo mức chi.
 * - Ba buổi: sáng 08:00–11:30, chiều 13:30–17:30, tối 18:00–21:00; số hoạt động mỗi buổi theo nhịp độ.
 *   Hai hoạt động cách nhau 30 phút. Địa điểm cần lâu hơn một buổi được chiếm nhiều buổi liên tiếp (lấn qua giờ nghỉ),
 *   chỉ bị rút khi không đủ thời gian còn lại trong ngày (tới 21:00) hoặc trong giờ mở cửa.
 * - openHours: "HH:mm-HH:mm" và các dạng nhập tay gần đúng ("7:00-18:00", gạch dài "–", "7h-18h", "7h30-21h",
 *   "7.30-18.00", "7h đến 18h"; đóng cửa sau nửa đêm được). "Cả ngày", "24/7", "24h" hoặc trống (chưa có dữ liệu)
 *   là mở cả ngày. Không đọc được thì ghi cảnh báo và KHÔNG xếp địa điểm đó (trước đây coi như mở cả ngày).
 *   Hoạt động phải nằm trọn trong giờ mở cửa.
 * - Không lặp trong một ngày. Giữa các ngày chỉ lặp khi không còn địa điểm chưa dùng nào hợp giờ buổi đó.
 * - Không có địa điểm hợp thì để trống, không ép.
 *
 * Khác bản LLM: không có ghi chú gợi ý theo ngữ cảnh, không ước tính thời gian di chuyển thật
 * (travelFromPrevMin, distanceFromPrevKm, transportMode để trống như bản Function).
 */
object ItineraryPlanner {
    enum class Slot(
        val startMin: Int,
        val endMin: Int,
    ) {
        MORNING(8 * 60, 11 * 60 + 30),
        AFTERNOON(13 * 60 + 30, 17 * 60 + 30),
        EVENING(18 * 60, 21 * 60),
    }

    const val BREAK_MIN = 30
    const val DEFAULT_DURATION_MIN = 90
    private const val DAY_MINUTES = 24 * 60

    /** Cuối ngày cho hoạt động lấn nhiều buổi: hết buổi tối. */
    private val DAY_END_MIN = Slot.EVENING.endMin
    private val logger: Logger = Logger.getLogger("ItineraryPlanner")

    // Giờ: "7", "07", "7h", "7h30", "7g30", "07:00", "7.30"; hai giờ nối bằng "-" (đã đổi gạch dài, "~", "đến").
    private const val TIME = """(\d{1,2})(?:[:h.g](\d{2})?)?"""
    private val OPEN_HOURS = Regex("^$TIME-$TIME\$")
    private val ALL_DAY = setOf("cảngày", "mởcảngày", "24/7", "24/24", "24h")
    private val DASHES = Regex("[\u2010-\u2015\u2212~]|đến|tới")

    /** Kết quả đọc openHours. */
    sealed interface OpenHours {
        data object AllDay : OpenHours

        data class Window(
            val minutes: IntRange,
        ) : OpenHours

        data class Unknown(
            val raw: String,
        ) : OpenHours
    }

    /** Số hoạt động tối đa mỗi buổi sáng, chiều, tối (Mục 5.6: RELAXED thong thả, EXPLORE dày đặc). */
    fun activitiesPerSlot(pace: PaceLevel): Map<Slot, Int> =
        when (pace) {
            PaceLevel.RELAXED -> mapOf(Slot.MORNING to 1, Slot.AFTERNOON to 1, Slot.EVENING to 1)
            PaceLevel.BALANCED -> mapOf(Slot.MORNING to 2, Slot.AFTERNOON to 1, Slot.EVENING to 1)
            PaceLevel.EXPLORE -> mapOf(Slot.MORNING to 2, Slot.AFTERNOON to 2, Slot.EVENING to 1)
        }

    /** Đọc openHours (luật ở đầu tệp). Hàm thuần, không ghi log. */
    fun parseOpenHours(openHours: String): OpenHours {
        // Bỏ mọi khoảng trắng (kể cả không ngắt khi dán từ web): "07:00 - 18:00" nhập tay ở Console vẫn đọc đúng.
        val compact = openHours.filterNot { it.isWhitespace() || it == '\u00A0' }.lowercase().replace(DASHES, "-")
        if (compact.isEmpty() || compact in ALL_DAY) return OpenHours.AllDay
        val match = OPEN_HOURS.matchEntire(compact) ?: return OpenHours.Unknown(openHours)
        val (openH, openM, closeH, closeM) = match.destructured
        val open = minuteOf(openH, openM)
        val close = minuteOf(closeH, closeM)
        if (open == null || close == null || open >= DAY_MINUTES || close > DAY_MINUTES || open == close) {
            return OpenHours.Unknown(openHours)
        }
        return OpenHours.Window(open..(if (close < open) close + DAY_MINUTES else close))
    }

    /** Khoảng mở cửa theo phút trong ngày; null khi mở cả ngày hoặc không đọc được (phân biệt bằng parseOpenHours). */
    fun openWindow(openHours: String): IntRange? = (parseOpenHours(openHours) as? OpenHours.Window)?.minutes

    private fun minuteOf(
        hour: String,
        minute: String,
    ): Int? {
        val m = if (minute.isEmpty()) 0 else minute.toInt()
        return if (m > 59) null else hour.toInt() * 60 + m
    }

    /** Địa điểm yêu thích thuộc [destinations] (null = không lọc) gộp với kết quả tìm theo điểm đến, không trùng ID. */
    fun candidates(
        found: List<Place>,
        favorites: List<Place>,
        destinations: List<String>?,
    ): List<Place> = (favorites.filter { destinations == null || it.destination in destinations } + found).distinctBy { it.id }

    /**
     * Thứ tự ưu tiên: đúng chủ đề trước, rồi theo mức chi (ECONOMY vé rẻ trước, còn lại điểm cao trước),
     * cuối cùng theo tên để kết quả ổn định (hai lần chạy cùng dữ liệu cho cùng lịch).
     */
    fun rank(
        places: List<Place>,
        topics: Set<PlaceCategory>,
        budget: BudgetTier,
    ): List<Place> {
        val byBudget: Comparator<Place> =
            when (budget) {
                BudgetTier.ECONOMY -> compareBy<Place> { it.ticketPrice }.thenByDescending { it.ratingAvg }
                BudgetTier.MODERATE, BudgetTier.LUXURY ->
                    compareByDescending<Place> { it.ratingAvg }
                        .thenBy { it.ticketPrice }
            }
        return places.sortedWith(
            compareByDescending<Place> { it.category in topics }
                .then(byBudget)
                .thenBy { it.name.lowercase() },
        )
    }

    /**
     * Lịch trình cho days ngày. Trả về danh sách map đúng dạng TripRepository.saveGeneratedActivities nhận
     * (cùng khóa với kết quả của Cloud Function generateItinerary).
     */
    fun plan(
        days: Int,
        places: List<Place>,
        pace: PaceLevel,
        budget: BudgetTier,
        topics: Set<PlaceCategory>,
        favoriteIds: Set<String> = emptySet(),
    ): List<Map<String, Any?>> {
        // sortedByDescending giữ nguyên thứ tự trong mỗi nhóm
        val hours = places.associate { it.id to parseOpenHours(it.openHours) }
        hours.forEach { (id, h) ->
            if (h is OpenHours.Unknown) logger.warning("Bỏ địa điểm $id: không đọc được giờ mở cửa \"${h.raw}\"")
        }
        val ranked =
            rank(
                places.filter { it.category != PlaceCategory.HOTEL && hours[it.id] !is OpenHours.Unknown },
                topics,
                budget,
            ).sortedByDescending { it.id in favoriteIds }
        if (days < 1 || ranked.isEmpty()) return emptyList()
        val perSlot = activitiesPerSlot(pace)
        val timesUsed = mutableMapOf<String, Int>()
        val result = mutableListOf<Map<String, Any?>>()
        for (day in 1..days) {
            val usedToday = mutableSetOf<String>()
            // Mốc sớm nhất còn trống trong ngày: hoạt động lấn sang buổi sau thì buổi đó bắt đầu muộn hơn hoặc bị bỏ.
            var dayCursor = 0
            for (slot in Slot.entries) {
                var cursor = maxOf(slot.startMin, dayCursor)
                for (n in 1..perSlot.getValue(slot)) {
                    if (cursor >= slot.endMin) break
                    // minByOrNull lấy phần tử đầu trong nhóm ít dùng nhất: chưa dùng trước, theo thứ tự ưu tiên
                    val (place, time) =
                        ranked
                            .asSequence()
                            .filter { it.id !in usedToday }
                            .mapNotNull { p -> fit(p, (hours[p.id] as? OpenHours.Window)?.minutes, cursor, slot)?.let { p to it } }
                            .minByOrNull { (p, _) -> timesUsed[p.id] ?: 0 }
                            ?: break
                    usedToday += place.id
                    timesUsed[place.id] = (timesUsed[place.id] ?: 0) + 1
                    result += activityOf(place, day, usedToday.size, time.first, time.last)
                    cursor = time.last + BREAK_MIN
                    dayCursor = cursor
                }
            }
        }
        return result
    }

    /**
     * Giờ bắt đầu..kết thúc nếu địa điểm xếp được từ [from] trong buổi [slot]; null nếu không. [window] null = mở cả ngày.
     * Hoạt động vừa một buổi phải nằm trọn buổi đó. Hoạt động dài hơn một buổi bắt đầu trong buổi rồi kéo sang các buổi
     * sau; chỉ rút ngắn khi không đủ thời gian tới cuối ngày hoặc giờ đóng cửa, và phải còn ít nhất một buổi.
     */
    private fun fit(
        place: Place,
        window: IntRange?,
        from: Int,
        slot: Slot,
    ): IntRange? {
        val wanted = place.suggestedDurationMin.takeIf { it > 0 } ?: DEFAULT_DURATION_MIN
        val slotLength = slot.endMin - slot.startMin
        val start = maxOf(from, window?.first ?: from)
        if (start >= slot.endMin) return null
        if (wanted <= slotLength) {
            val end = start + wanted
            val latest = minOf(slot.endMin, window?.last ?: slot.endMin)
            return if (end <= latest) start..end else null
        }
        val latest = minOf(DAY_END_MIN, window?.last ?: DAY_END_MIN)
        val end = minOf(start + wanted, latest)
        return if (end - start >= slotLength) start..end else null
    }

    private fun activityOf(
        place: Place,
        day: Int,
        orderIndex: Int,
        startMin: Int,
        endMin: Int,
    ): Map<String, Any?> =
        mapOf(
            "dayIndex" to day,
            "orderIndex" to orderIndex,
            "placeId" to place.id,
            "title" to place.name,
            "category" to place.category.name,
            "location" to place.address,
            "lat" to place.latitude,
            "lng" to place.longitude,
            "startTimeMin" to startMin,
            "endTimeMin" to endMin,
            "transportMode" to "",
            "travelFromPrevMin" to 0,
            "distanceFromPrevKm" to 0.0,
            "costEstimate" to place.ticketPrice,
            "note" to null,
            "status" to "PENDING",
        )
}
