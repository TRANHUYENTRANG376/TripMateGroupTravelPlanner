package vn.udn.ute.tripmate.model

/**
 * Model miền cho collection của Khuyên và Hiền (DAC_TA_V7 Mục 5.3). Core cung cấp DTO và Mapper
 * (CLAUDE.md Mục 3: DTO/Mapper thuộc Core); chủ phân hệ bổ sung trường khi cần qua PR nhỏ.
 */

enum class PlaceCategory { SIGHTSEEING, FOOD, BEACH, CAFE, HOTEL, NIGHT_MARKET }

enum class PaymentMethod { VIETQR, BANK_TRANSFER, CASH }

enum class PollStatus { OPEN, CLOSED }

data class Place(
    val id: String,
    val name: String,
    val searchKey: String,
    val address: String,
    val category: PlaceCategory,
    val latitude: Double,
    val longitude: Double,
    val openHours: String,
    val suggestedDurationMin: Int,
    val ticketPrice: Long,
    val ratingAvg: Double,
    val reviewCount: Long,
    val highlightsNote: String,
    /** Phần tử đầu là ảnh bìa. */
    val imageUrls: List<String>,
    val destination: String,
)

data class PlaceReview(
    /** ID = uid người viết. */
    val uid: String,
    val placeId: String,
    val rating: Int,
    val highlightTags: List<String>,
    val comment: String,
    val authorName: String,
    val authorAvatarUrl: String?,
    val createdAtMillis: Long,
    /** Web admin ẩn đánh giá vi phạm; chủ đánh giá thấy lý do và có thể khiếu nại. */
    val hidden: Boolean = false,
    val hiddenReason: String? = null,
    val appeal: String? = null,
)

data class FavoritePlace(
    val placeId: String,
    val savedAtMillis: Long,
)

data class Expense(
    val id: String,
    val tripId: String,
    val payerId: String,
    val categoryId: String,
    val title: String,
    val amount: Long,
    val receiptUrl: String?,
    val expenseDateMillis: Long,
    val splitType: String,
    val splits: Map<String, Long>,
    val createdBy: String,
    val updatedAtMillis: Long,
    /** Bản thu nhỏ 400 px của ảnh hóa đơn (Mục 12: danh sách dùng thumbUrl, chi tiết dùng receiptUrl). */
    val thumbUrl: String? = null,
)

data class Settlement(
    val id: String,
    val tripId: String,
    val fromId: String,
    val toId: String,
    val amount: Long,
    val paymentMethod: PaymentMethod,
    val qrPayload: String?,
    val settledAtMillis: Long,
)

data class PollOption(
    val id: String,
    val title: String,
    val subtitle: String?,
    val addedBy: String,
)

data class Poll(
    val id: String,
    val tripId: String,
    val question: String,
    val deadlineAtMillis: Long,
    val status: PollStatus,
    val createdBy: String,
    val options: List<PollOption>,
    val createdAtMillis: Long,
)

data class PollVote(
    /** ID = uid người bỏ phiếu. */
    val uid: String,
    val optionId: String,
    val votedAtMillis: Long,
)
