package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.dto.ActivityDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.MemberDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.TripCodeDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.UserDto
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toDto
import vn.udn.ute.tripmate.data.remote.firestore.toTrip
import vn.udn.ute.tripmate.data.remote.firestore.toTripMember
import vn.udn.ute.tripmate.domain.util.TripCodeGenerator
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.utils.TripStatus
import java.util.concurrent.ConcurrentHashMap

/**
 * Chuyến đi và thành viên trên Firestore (DAC_TA_V7 Mục 5.3, 5.5, 12.2, 12.3). Thay bản Room V6.
 * - "Chuyến của tôi": where memberIds array-contains uid, orderBy startDate (chỉ mục Mục 5.5).
 * - Tạo chuyến cần mạng: runTransaction ghi trips, tripCodes và members/{uid} (Trưởng nhóm);
 *   mã trùng thì Rules từ chối, thử lại tối đa 5 lần với mã mới.
 * - Sửa và hủy (soft delete) không chờ lệnh ghi; lỗi phát qua WriteEvents.
 * - members dùng shareIn theo từng chuyến để 3 tab TripHub không mở listener trùng (Mục 12.3).
 */
class TripRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val appScope: CoroutineScope,
) {
    private val membersCache = ConcurrentHashMap<String, Flow<List<TripMember>>>()

    fun observeMyTrips(uid: String): Flow<List<Trip>> =
        FirestorePaths
            .trips(db())
            .whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, uid)
            .orderBy(FirestorePaths.FIELD_START_DATE, Query.Direction.ASCENDING)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toTrip() } }

    fun observeTrip(tripId: String): Flow<Trip?> = FirestorePaths.trip(db(), tripId).snapshotFlow().map { it.toTrip() }

    /** Một luồng dùng chung cho mỗi chuyến; listener gỡ 5 giây sau khi không còn ai thu thập. */
    fun observeMembers(tripId: String): Flow<List<TripMember>> =
        membersCache.getOrPut(tripId) {
            // flow { } lấy db() ở mỗi lần thu thập lại: sau đăng xuất instance cũ đã bị terminate().
            flow { emitAll(FirestorePaths.members(db(), tripId).snapshotFlow()) }
                .map { snap -> snap.documents.mapNotNull { it.toTripMember() } }
                // Lỗi của luồng shareIn không tới được nơi thu thập mà rơi vào appScope và làm sập app (vd. vừa rời nhóm
                // thì Rules từ chối đọc members). Bắt tại đây; SessionViewModel tự đưa người dùng về Trang chủ.
                .catch { e ->
                    CrashReporter.recordNonFatal(e)
                    emit(emptyList())
                }.shareIn(appScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), replay = 1)
        }

    /**
     * Đọc một lần (ảnh đại diện ở thẻ chuyến trên Trang chủ). Không dùng observeMembers: lỗi của luồng shareIn
     * không tới được nơi thu thập mà rơi vào appScope.
     */
    suspend fun getMembers(tripId: String): List<TripMember> =
        FirestorePaths
            .members(db(), tripId)
            .get()
            .await()
            .documents
            .mapNotNull { it.toTripMember() }

    fun observeMember(
        tripId: String,
        uid: String,
    ): Flow<TripMember?> = FirestorePaths.member(db(), tripId, uid).snapshotFlow().map { it.toTripMember() }

    /**
     * Tạo chuyến (Mục 12.2: không làm ngoại tuyến). draft.id, tripCode, createdBy, memberIds và
     * storedStatus được bỏ qua và gán ở đây. Trả về tripId mới.
     */
    suspend fun createTrip(
        draft: Trip,
        leaderNickname: String,
    ): String {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("Chưa đăng nhập")
        val firestore = db()
        // Sao chép thông tin ngân hàng từ hồ sơ để tạo VietQR mà không đọc hồ sơ người khác (Mục 5.3).
        val profile =
            withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                FirestorePaths
                    .user(firestore, uid)
                    .get()
                    .await()
                    .toObject(UserDto::class.java)
            }
        var lastError: Exception? = null
        repeat(MAX_CODE_ATTEMPTS) {
            val code = TripCodeGenerator.taoMaChuyenDi()
            val tripRef = FirestorePaths.trips(firestore).document()
            val now = Timestamp.now()
            val trip =
                draft.copy(
                    id = tripRef.id,
                    tripCode = code,
                    createdBy = uid,
                    memberIds = listOf(uid),
                    storedStatus = TripStatus.PLANNING,
                )
            val leader =
                MemberDto(
                    nickname = leaderNickname,
                    role = MemberRole.LEADER.name,
                    joinStatus = JoinStatus.APPROVED.name,
                    isActive = true,
                    joinedAt = now,
                    bankCode = profile?.bankCode,
                    bankAccountNo = profile?.bankAccountNo,
                    bankAccountName = profile?.bankAccountName,
                    avatarUrl = profile?.avatarUrl,
                )
            try {
                withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                    firestore
                        .runTransaction { tx ->
                            tx.set(tripRef, trip.toDto(createdAt = now, updatedAt = now))
                            tx.set(FirestorePaths.tripCode(firestore, code), TripCodeDto(tripRef.id, now, trip.title))
                            tx.set(FirestorePaths.member(firestore, tripRef.id, uid), leader)
                        }.await()
                }
                return tripRef.id
            } catch (e: FirebaseFirestoreException) {
                // Mã đã tồn tại: Rules chỉ cho tạo tripCodes/{mã} khi chưa có, nên thử mã khác.
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    e.code != FirebaseFirestoreException.Code.ALREADY_EXISTS
                ) {
                    throw e
                }
                lastError = e
            }
        }
        throw IllegalStateException("Không thể tạo mã chuyến đi duy nhất", lastError)
    }

    /** Trưởng nhóm sửa thông tin chuyến; không chờ lệnh ghi (Mục 12.2). fields dùng tên trường Firestore. */
    fun updateTrip(
        tripId: String,
        fields: Map<String, Any?>,
    ) {
        FirestorePaths
            .trip(db(), tripId)
            .update(fields + (FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Thông tin chuyến đi")
        (fields[FIELD_TITLE] as? String)?.let { syncTripCodeName(tripId, it) }
    }

    /** CHẾ ĐỘ SPARK (S1): đổi tên chuyến thì cập nhật tripCodes/{mã}.tripName; mã lấy từ cache, không chờ. */
    private fun syncTripCodeName(
        tripId: String,
        title: String,
    ) {
        val firestore = db()
        FirestorePaths.trip(firestore, tripId).get(Source.CACHE).addOnSuccessListener { snapshot ->
            val code = snapshot.getString(FIELD_TRIP_CODE)?.takeIf { it.isNotBlank() } ?: return@addOnSuccessListener
            FirestorePaths.tripCode(firestore, code).update(FIELD_TRIP_NAME, title).reportFailure("Tên chuyến theo mã")
        }
    }

    /** Soft Delete: status = CANCELLED (Mục 5.3). Xóa hẳn dùng CloudFunctionsClient.deleteTrip. */
    fun cancelTrip(tripId: String) {
        updateTrip(tripId, mapOf(FirestorePaths.FIELD_STATUS to TripStatus.CANCELLED.name))
    }

    /**
     * Ghi các hoạt động do Cloud Function generateItinerary trả về vào trips/{tripId}/activities bằng MỘT batch
     * (DAC_TA_V7 Mục 5.6). Không chờ lệnh ghi (Mục 12.2); lỗi phát qua WriteEvents. Bỏ phần tử sai kiểu hoặc
     * không qua validActivity() của Rules (dayIndex >= 1, startTimeMin trong 0..1439). Trả về số hoạt động đã ghi.
     * Chỉ thêm mới, không xóa hoạt động cũ. Bỏ cả phần tử có dayIndex > maxDayIndex: Rules từ chối dayIndex vượt
     * số ngày chuyến và một phần tử sai làm hỏng cả batch.
     */
    fun saveGeneratedActivities(
        tripId: String,
        items: List<Map<String, Any?>>,
        maxDayIndex: Int = Int.MAX_VALUE,
    ): Int {
        val now = Timestamp.now()
        val activities =
            items
                .mapNotNull { it.toActivityDtoOrNull(now) }
                .filter { it.dayIndex <= maxDayIndex }
                .take(MAX_BATCH_WRITES)
        if (activities.isEmpty()) return 0
        val firestore = db()
        val collection = FirestorePaths.activities(firestore, tripId)
        val batch = firestore.batch()
        activities.forEach { batch.set(collection.document(), it) }
        batch.commit().reportFailure("Lịch trình")
        return activities.size
    }

    private fun Map<String, Any?>.toActivityDtoOrNull(now: Timestamp): ActivityDto? {
        val dayIndex = int("dayIndex") ?: return null
        val startTimeMin = int("startTimeMin") ?: return null
        val title = (this["title"] as? String)?.trim().orEmpty()
        if (dayIndex < 1 || startTimeMin !in 0..LAST_MINUTE_OF_DAY || title.isEmpty()) return null
        return ActivityDto(
            dayIndex = dayIndex,
            orderIndex = int("orderIndex") ?: 1,
            placeId = this["placeId"] as? String,
            title = title,
            category = this["category"] as? String ?: "",
            location = this["location"] as? String ?: "",
            lat = double("lat") ?: 0.0,
            lng = double("lng") ?: 0.0,
            startTimeMin = startTimeMin,
            endTimeMin = (int("endTimeMin") ?: startTimeMin).coerceIn(startTimeMin, LAST_MINUTE_OF_DAY),
            transportMode = this["transportMode"] as? String ?: "",
            travelFromPrevMin = int("travelFromPrevMin") ?: 0,
            distanceFromPrevKm = double("distanceFromPrevKm") ?: 0.0,
            costEstimate = (this["costEstimate"] as? Number)?.toLong() ?: 0L,
            note = this["note"] as? String,
            updatedAt = now,
        )
    }

    private fun Map<String, Any?>.int(key: String): Int? = (this[key] as? Number)?.toInt()

    private fun Map<String, Any?>.double(key: String): Double? = (this[key] as? Number)?.toDouble()

    private companion object {
        const val FIELD_TITLE = "title"
        const val FIELD_TRIP_CODE = "tripCode"
        const val FIELD_TRIP_NAME = "tripName"
        const val MAX_CODE_ATTEMPTS = 5

        /** Giới hạn 500 thao tác của một batch Firestore. */
        const val MAX_BATCH_WRITES = 500
        const val LAST_MINUTE_OF_DAY = 1439
    }
}
