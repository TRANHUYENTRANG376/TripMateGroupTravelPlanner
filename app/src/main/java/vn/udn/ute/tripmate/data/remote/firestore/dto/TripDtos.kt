package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp
import com.google.firebase.firestore.PropertyName

/**
 * trips/{tripId} (DAC_TA_V7 Mục 5.3). status chỉ lưu PLANNING hoặc CANCELLED;
 * ONGOING và COMPLETED suy ra bằng effectiveStatus (Mục 12.3).
 */
data class TripDto(
    val tripCode: String = "",
    val title: String = "",
    val destination: String = "",
    val lodgingName: String = "",
    val lodgingLat: Double = 0.0,
    val lodgingLng: Double = 0.0,
    val expectedMemberCount: Int = 1,
    val totalBudget: Long = 0L,
    val startDate: Timestamp = Timestamp(0, 0),
    val endDate: Timestamp = Timestamp(0, 0),
    val paceLevel: String = "BALANCED",
    val budgetTier: String = "MODERATE",
    val preferredTopics: List<String> = emptyList(),
    val coverImageUrl: String? = null,
    val status: String = "PLANNING",
    val createdBy: String = "",
    val memberIds: List<String> = emptyList(),
    val createdAt: Timestamp = Timestamp(0, 0),
    val updatedAt: Timestamp = Timestamp(0, 0),
)

/** tripCodes/{code}: mã dạng TRIP-XXXX, client không đọc trực tiếp. */
data class TripCodeDto(
    val tripId: String = "",
    val createdAt: Timestamp = Timestamp(0, 0),
    /** CHẾ ĐỘ SPARK (S1): tên chuyến để màn Nhập mã hiện cho người xin tham gia (họ chưa đọc được trips). */
    val tripName: String = "",
)

/** trips/{id}/members/{uid}: isActive phải gắn @get:/@set:PropertyName (Mục 12.3). */
data class MemberDto(
    val nickname: String = "",
    val role: String = "MEMBER",
    val subRole: String? = null,
    val joinStatus: String = "PENDING",
    @get:PropertyName("isActive") @set:PropertyName("isActive") var isActive: Boolean = false,
    val joinedAt: Timestamp = Timestamp(0, 0),
    val leftAt: Timestamp? = null,
    val bankCode: String? = null,
    val bankAccountNo: String? = null,
    val bankAccountName: String? = null,
    val avatarUrl: String? = null,
)
