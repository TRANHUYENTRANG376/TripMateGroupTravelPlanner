package vn.udn.ute.tripmate.model

import vn.udn.ute.tripmate.utils.TripStatus
import java.time.LocalDate

/**
 * Model miền của Core (DAC_TA_V7 Mục 5.3): không chứa kiểu Firebase; ViewModel chỉ nhận các lớp này.
 * ID là String (ID tài liệu Firestore); tiền là Long (VNĐ); ngày chuyến là LocalDate (Asia/Ho_Chi_Minh).
 */

enum class PaceLevel { RELAXED, BALANCED, EXPLORE }

enum class BudgetTier { ECONOMY, MODERATE, LUXURY }

enum class MemberRole { LEADER, MEMBER }

enum class JoinStatus { PENDING, APPROVED, REJECTED }

data class UserProfile(
    val uid: String,
    val email: String,
    val phoneNumber: String?,
    val fullName: String,
    val avatarUrl: String?,
    val bankCode: String?,
    val bankAccountNo: String?,
    val bankAccountName: String?,
    /** Web admin khóa tài khoản (users/{uid}.disabled, chỉ Admin SDK ghi được). */
    val isDisabled: Boolean = false,
    /** Web admin xóa mềm tài khoản (users/{uid}.deletedAt). */
    val isDeleted: Boolean = false,
)

data class Trip(
    val id: String,
    val tripCode: String,
    val title: String,
    val destination: String,
    val lodgingName: String,
    val lodgingLat: Double,
    val lodgingLng: Double,
    val expectedMemberCount: Int,
    val totalBudget: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val paceLevel: PaceLevel,
    val budgetTier: BudgetTier,
    val preferredTopics: List<String>,
    val coverImageUrl: String?,
    /** Trạng thái đã lưu (PLANNING hoặc CANCELLED); hiển thị dùng effectiveStatus. */
    val storedStatus: TripStatus,
    val createdBy: String,
    val memberIds: List<String>,
)

data class TripMember(
    val uid: String,
    val nickname: String,
    val role: MemberRole,
    val subRole: String?,
    val joinStatus: JoinStatus,
    val isActive: Boolean,
    val joinedAtMillis: Long,
    val leftAtMillis: Long?,
    val bankCode: String?,
    val bankAccountNo: String?,
    val bankAccountName: String?,
    val avatarUrl: String?,
)
