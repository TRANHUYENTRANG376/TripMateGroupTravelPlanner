package vn.udn.ute.tripmate.utils

/**
 * So khớp phía máy cho bước tìm địa điểm dự phòng (K-09). Hàm thuần để kiểm thử.
 * Firestore chỉ so khớp chính xác và theo tiền tố, nên các trường hợp người dùng gõ khác dạng được xử lý ở đây.
 */
object PlaceSearchMatch {
    private val NON_ALNUM = Regex("[^a-z0-9]")

    /** Từ khóa (đã toSearchKey) nằm ở bất kỳ đâu trong tên: "xuan huong" khớp "Hồ Xuân Hương". */
    fun nameMatches(
        name: String,
        searchKey: String,
        queryKey: String,
    ): Boolean {
        if (queryKey.isEmpty()) return true
        return searchKey.contains(queryKey) || name.toSearchKey().contains(queryKey)
    }

    /**
     * Điểm đến của địa điểm và của chuyến cùng chỉ một nơi, bỏ qua dấu, hoa thường, khoảng trắng và dấu câu:
     * "Đà Lạt" khớp "Da Lat", "Dalat", "TP. Đà Lạt", "Đà Lạt, Lâm Đồng". Chuỗi rỗng không khớp gì.
     */
    fun destinationMatches(
        placeDestination: String,
        tripDestination: String,
    ): Boolean {
        val place = compact(placeDestination)
        val trip = compact(tripDestination)
        if (place.isEmpty() || trip.isEmpty()) return false
        return place.contains(trip) || trip.contains(place)
    }

    private fun compact(value: String): String = value.toSearchKey().replace(NON_ALNUM, "")
}
