package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp

/** places/{placeId}: chỉ đọc với client (DAC_TA_V7 Mục 5.3). imageUrls[0] là ảnh bìa. */
data class PlaceDto(
    val name: String = "",
    val searchKey: String = "",
    val address: String = "",
    val category: String = "SIGHTSEEING",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val openHours: String = "",
    val suggestedDurationMin: Int = 0,
    val ticketPrice: Long = 0L,
    val ratingAvg: Double = 0.0,
    val reviewCount: Long = 0L,
    val highlightsNote: String = "",
    val imageUrls: List<String> = emptyList(),
    val destination: String = "",
    val createdAt: Timestamp = Timestamp(0, 0),
)

/** places/{pid}/reviews/{uid}: ID = uid; rating 1..5 (Rules kiểm tra). */
data class ReviewDto(
    val rating: Int = 0,
    val highlightTags: List<String> = emptyList(),
    val comment: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String? = null,
    val createdAt: Timestamp = Timestamp(0, 0),
    val hidden: Boolean = false,
    val hiddenReason: String? = null,
    val appeal: String? = null,
)
