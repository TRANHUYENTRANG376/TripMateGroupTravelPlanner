package vn.udn.ute.tripmate.utils

/**
 * Hằng số dùng chung của Core (DAC_TA_V7 Mục 1.1, 3.3, 8.2, 12.2, 12.3).
 * Quy ước tên: UPPER_SNAKE_CASE, tiền tố PREF_ / REQ_ / BUNDLE_ (Mục 4.1 đặc tả).
 */
object Constants {
    /**
     * CHẾ ĐỘ SPARK (S5): gói Spark không có Cloud Storage nên ẩn đính kèm ảnh hóa đơn và đổi ảnh đại diện
     * (mã tải ảnh giữ nguyên). Lên Blaze thì đổi thành true.
     */
    const val STORAGE_AVAILABLE = false

    /**
     * Routes API (Google Maps Platform) tính phí theo lượt gọi và cần bật thanh toán. Để app không phát sinh chi phí,
     * bản đồ vẽ đường thẳng và ước lượng km/phút từ tọa độ (miễn phí). Đặt true chỉ khi nhóm chấp nhận chi phí.
     */
    const val ROUTES_API_ENABLED = false

    // --- SharedPreferences: chỉ lưu dark_mode, push_enabled, last_active_trip_id (Mục 1.1).
    // Danh tính do FirebaseAuth quản lý, không còn PREF_CURRENT_USER_ID.
    const val PREFS_NAME = "tripmate_preferences"
    const val PREF_DARK_MODE = "dark_mode"
    const val PREF_PUSH_ENABLED = "push_enabled"
    const val PREF_ACTIVE_TRIP_ID = "last_active_trip_id"

    // --- Mạng và luồng dữ liệu (Mục 12.2, 12.3)

    /** Thao tác cần mạng bọc withTimeout(15 giây). */
    const val NETWORK_TIMEOUT_MS = 15_000L

    /** stateIn(..., SharingStarted.WhileSubscribed(5_000), ...). */
    const val STATE_SUBSCRIBE_TIMEOUT_MS = 5_000L

    /** Tìm kiếm theo tiền tố có debounce 300 ms (Mục 10.2, T-07). */
    const val SEARCH_DEBOUNCE_MS = 300L

    /** Phân trang: tìm địa điểm limit(20), danh sách chi tiêu limit(30). */
    const val PLACE_SEARCH_LIMIT = 20L
    const val EXPENSE_PAGE_LIMIT = 30L

    // --- Thời gian: mọi hàm ngày dùng múi giờ Việt Nam (Mục 7.x).
    const val TIME_ZONE_ID = "Asia/Ho_Chi_Minh"

    // --- Thông báo: kênh báo thức do TripMateApplication tạo.
    const val NOTIFICATION_CHANNEL_ALARM = "alarm"

    // --- Firebase Emulator Suite, chỉ bản debug (Mục 8.2 bước 8); cổng khớp firebase.json.
    const val EMULATOR_HOST = "10.0.2.2"
    const val EMULATOR_PORT_AUTH = 9099
    const val EMULATOR_PORT_FIRESTORE = 8080
    const val EMULATOR_PORT_FUNCTIONS = 5001
    const val EMULATOR_PORT_STORAGE = 9199
}
