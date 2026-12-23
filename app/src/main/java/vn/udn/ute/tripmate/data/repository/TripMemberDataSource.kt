package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.dto.MemberDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.TripCodeDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.UserDto
import vn.udn.ute.tripmate.data.remote.firestore.toExpense
import vn.udn.ute.tripmate.data.remote.firestore.toSettlement
import vn.udn.ute.tripmate.data.remote.functions.LeaveTripBlockedException
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.utils.Constants

/** Kết quả xin tham gia: tripName đọc từ tripCodes (mã cũ chưa có tên thì rỗng). */
data class JoinRequestResult(
    val tripId: String,
    val tripName: String,
    val joinStatus: String,
)

/** Lỗi nghiệp vụ có sẵn thông điệp tiếng Việt để hiện cho người dùng. */
class MemberActionException(
    message: String,
) : Exception(message)

/**
 * Thao tác thành viên chuyến đi (Hiền, H-05; DAC_TA_V7 Mục 4, 5.6).
 *
 * CHẾ ĐỘ SPARK (S1, lệch đặc tả V7 Mục 5.6): tham gia, duyệt, từ chối, rời nhóm ghi thẳng Firestore thay cho
 * Cloud Functions joinTripByCode / reviewJoinRequest / leaveTrip (mã Functions vẫn giữ, chưa triển khai).
 * Rules (firestore.rules, khối "CHẾ ĐỘ SPARK (S1)") bảo đảm: chỉ tạo PENDING cho chính mình, chỉ Trưởng nhóm
 * duyệt (một batch member + memberIds), tự rời chỉ bỏ chính mình, Trưởng nhóm không rời.
 * - Đọc (tripCodes, members/{uid}, hồ sơ, expenses, settlements) lấy từ server có withTimeout: các thao tác này
 *   cần mạng (Mục 12.2).
 * - Lệnh ghi KHÔNG chờ (Mục 12.2); Rules từ chối thì báo qua WriteEvents, giao diện cập nhật theo snapshot.
 * - Chặn rời nhóm khi còn số dư chỉ làm ở app (Rules không cộng được expenses/settlements).
 * - Mất: giới hạn 10 lần thử mã / 10 phút và thông báo đẩy cho Trưởng nhóm (cần Functions).
 */
class TripMemberDataSource(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val tripRepository: TripRepository,
    private val configRepository: AppConfigRepository? = null,
) {
    private var config = AppConfig()
    private val limiter = JoinAttemptLimiter({ config.joinCodeMaxTries }, { config.joinCodeWindowMin * 60_000L })

    val currentUid: String? get() = auth.currentUser?.uid

    fun observeMembers(tripId: String): Flow<List<TripMember>> = tripRepository.observeMembers(tripId)

    fun observeTrip(tripId: String): Flow<Trip?> = tripRepository.observeTrip(tripId)

    /** Tra mã rồi tạo yêu cầu PENDING cho chính mình (hoặc trả trạng thái hiện có nếu đã xin/đã ở trong chuyến). */
    suspend fun joinByCode(code: String): JoinRequestResult {
        val uid = currentUid ?: throw MemberActionException(NOT_SIGNED_IN)
        configRepository?.let { config = it.load() }
        if (!limiter.tryAcquire(System.currentTimeMillis())) throw MemberActionException(TOO_MANY_ATTEMPTS)
        val firestore = db()
        val (tripCode, existing, profile) =
            withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                val codeSnap = FirestorePaths.tripCode(firestore, code).get(Source.SERVER).await()
                // Web admin vô hiệu hóa mã mời bằng tripCodes/{mã}.disabled (trường chỉ Admin SDK ghi, không nằm trong TripCodeDto).
                if (codeSnap.getBoolean("disabled") == true) throw MemberActionException(CODE_DISABLED)
                val codeDto =
                    codeSnap.toObject(TripCodeDto::class.java)?.takeIf { it.tripId.isNotBlank() }
                        ?: throw MemberActionException(CODE_NOT_FOUND)
                val memberDto =
                    FirestorePaths
                        .member(firestore, codeDto.tripId, uid)
                        .get(Source.SERVER)
                        .await()
                        .toObject(MemberDto::class.java)
                val userDto =
                    FirestorePaths
                        .user(firestore, uid)
                        .get(Source.SERVER)
                        .await()
                        .toObject(UserDto::class.java)
                Triple(codeDto, memberDto, userDto)
            }
        return when (val decision = decideJoin(existing)) {
            is JoinDecision.Existing -> {
                if (decision.joinStatus == JoinStatus.APPROVED.name) throw MemberActionException(ALREADY_MEMBER)
                JoinRequestResult(tripCode.tripId, tripCode.tripName, decision.joinStatus)
            }
            is JoinDecision.Request -> {
                val request =
                    MemberDto(
                        nickname = nicknameOf(profile?.fullName, auth.currentUser?.email),
                        role = MemberRole.MEMBER.name,
                        subRole = decision.subRole,
                        joinStatus = JoinStatus.PENDING.name,
                        isActive = false,
                        joinedAt = Timestamp.now(),
                        leftAt = null,
                        bankCode = profile?.bankCode,
                        bankAccountNo = profile?.bankAccountNo,
                        bankAccountName = profile?.bankAccountName,
                        avatarUrl = profile?.avatarUrl,
                    )
                FirestorePaths.member(firestore, tripCode.tripId, uid).set(request).reportFailure("Yêu cầu tham gia")
                JoinRequestResult(tripCode.tripId, tripCode.tripName, JoinStatus.PENDING.name)
            }
        }
    }

    /** Trưởng nhóm duyệt (member APPROVED + thêm uid vào memberIds trong MỘT batch) hoặc từ chối. */
    fun review(
        tripId: String,
        targetUid: String,
        approve: Boolean,
    ) {
        val firestore = db()
        val memberRef = FirestorePaths.member(firestore, tripId, targetUid)
        if (!approve) {
            memberRef
                .update(
                    mapOf(FIELD_JOIN_STATUS to JoinStatus.REJECTED.name, FIELD_IS_ACTIVE to false),
                ).reportFailure("Từ chối thành viên")
            return
        }
        firestore
            .batch()
            .update(memberRef, mapOf(FIELD_JOIN_STATUS to JoinStatus.APPROVED.name, FIELD_IS_ACTIVE to true, FIELD_LEFT_AT to null))
            .update(
                FirestorePaths.trip(firestore, tripId),
                mapOf(
                    FirestorePaths.FIELD_MEMBER_IDS to FieldValue.arrayUnion(targetUid),
                    FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).commit()
            .reportFailure("Duyệt thành viên")
    }

    /**
     * Tự rời nhóm. Trưởng nhóm không rời được (phải hủy chuyến). Tính số dư từ dữ liệu server; khác 0 thì ném
     * LeaveTripBlockedException. Bằng 0 thì ghi MỘT batch (isActive = false, leftAt; bỏ uid khỏi memberIds).
     */
    suspend fun leave(tripId: String) {
        val uid = currentUid ?: throw MemberActionException(NOT_SIGNED_IN)
        val firestore = db()
        val balance =
            withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                val trip = FirestorePaths.trip(firestore, tripId).get(Source.SERVER).await()
                if (trip.getString(FIELD_CREATED_BY) == uid) throw MemberActionException(LEADER_CANNOT_LEAVE)
                val expenses =
                    FirestorePaths
                        .expenses(firestore, tripId)
                        .get(Source.SERVER)
                        .await()
                        .documents
                        .mapNotNull { it.toExpense(tripId) }
                        .map { DebtSimplifier.ExpenseRecord(it.payerId, it.amount, it.splits) }
                val settlements =
                    FirestorePaths
                        .settlements(firestore, tripId)
                        .get(Source.SERVER)
                        .await()
                        .documents
                        .mapNotNull { it.toSettlement(tripId) }
                        .map { DebtSimplifier.DebtTx(it.fromId, it.toId, it.amount) }
                balanceOf(uid, expenses, settlements)
            }
        if (balance != 0L) throw LeaveTripBlockedException(balance)
        firestore
            .batch()
            .update(
                FirestorePaths.member(firestore, tripId, uid),
                mapOf(FIELD_IS_ACTIVE to false, FIELD_LEFT_AT to FieldValue.serverTimestamp()),
            ).update(
                FirestorePaths.trip(firestore, tripId),
                mapOf(
                    FirestorePaths.FIELD_MEMBER_IDS to FieldValue.arrayRemove(uid),
                    FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).commit()
            .reportFailure("Rời nhóm")
    }

    sealed interface JoinDecision {
        /** Đã có yêu cầu đang chờ hoặc đang là thành viên: không ghi gì. */
        data class Existing(
            val joinStatus: String,
        ) : JoinDecision

        /** Tạo mới hoặc xin lại (sau khi bị từ chối / đã rời); giữ subRole cũ vì Rules không cho tự đổi. */
        data class Request(
            val subRole: String?,
        ) : JoinDecision
    }

    companion object {
        private const val FIELD_JOIN_STATUS = "joinStatus"
        private const val FIELD_IS_ACTIVE = "isActive"
        private const val FIELD_LEFT_AT = "leftAt"
        private const val FIELD_CREATED_BY = "createdBy"
        private const val MAX_NICKNAME = 50

        const val NOT_SIGNED_IN = "Bạn cần đăng nhập"
        const val CODE_NOT_FOUND = "Mã chuyến đi không tồn tại"
        const val CODE_DISABLED = "Mã mời của chuyến này đã bị vô hiệu hóa"
        const val TOO_MANY_ATTEMPTS = "Bạn đã thử mã quá nhiều lần. Vui lòng thử lại sau ít phút"
        const val ALREADY_MEMBER = "Bạn đã là thành viên của chuyến này"
        const val LEADER_CANNOT_LEAVE = "Trưởng nhóm không thể rời nhóm. Hãy hủy chuyến đi nếu không đi nữa"
        private const val DEFAULT_NICKNAME = "Thành viên"

        /** Hàm thuần (test JVM): quyết định theo tài liệu members/{uid} hiện có của chính mình. */
        internal fun decideJoin(existing: MemberDto?): JoinDecision =
            when {
                existing == null -> JoinDecision.Request(subRole = null)
                existing.joinStatus == JoinStatus.PENDING.name -> JoinDecision.Existing(JoinStatus.PENDING.name)
                existing.joinStatus == JoinStatus.APPROVED.name && existing.isActive ->
                    JoinDecision.Existing(JoinStatus.APPROVED.name)
                else -> JoinDecision.Request(subRole = existing.subRole) // REJECTED hoặc đã rời
            }

        /** Tên hiển thị khi xin tham gia: họ tên trong hồ sơ, rồi phần trước @ của email, cắt 50 ký tự. */
        internal fun nicknameOf(
            fullName: String?,
            email: String?,
        ): String {
            val name = fullName?.trim().orEmpty().ifEmpty { email?.substringBefore('@')?.trim().orEmpty() }
            return name.ifEmpty { DEFAULT_NICKNAME }.take(MAX_NICKNAME)
        }

        /** Số dư ròng của uid (dương: được nhận lại; âm: còn nợ), cùng cách tính với màn Chia tiền. */
        internal fun balanceOf(
            uid: String,
            expenses: List<DebtSimplifier.ExpenseRecord>,
            settlements: List<DebtSimplifier.DebtTx>,
        ): Long = DebtSimplifier.computeNetBalances(listOf(uid), expenses, settlements)[uid] ?: 0L
    }
}
