package vn.udn.ute.tripmate.data.repository

import android.content.ContentResolver
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestoreAvatarFetcher
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.storage.StorageUploader
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.AvatarImage
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.utils.FormValidator

class UserRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val authRepository: AuthRepository,
    private val storageUploader: StorageUploader,
    private val contentResolver: ContentResolver? = null,
) {
    private val uid: String? get() = auth.currentUser?.uid

    fun observeProfile(): Flow<UserProfile?> {
        val u = uid ?: return emptyFlow()
        return authRepository.observeUser(u)
    }

    suspend fun countFavorites(): Long {
        val u = uid ?: return 0L
        return withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            FirestorePaths
                .favorites(db(), u)
                .count()
                .get(AggregateSource.SERVER)
                .await()
                .count
        }
    }

    fun observeFavoriteCount(): Flow<Int> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.favorites(db(), u).snapshotFlow().map { it.size() }
    }

    fun updateFullName(fullName: String) {
        val u = uid ?: return
        val name = fullName.trim()
        require(name.isNotEmpty()) { "Họ tên không được để trống" }
        FirestorePaths
            .user(db(), u)
            .update(mapOf(FIELD_FULL_NAME to name, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Họ tên")
    }

    suspend fun changePhone(
        oldPhone: String?,
        newPhoneRaw: String?,
    ) {
        val normalized = newPhoneRaw?.let(FormValidator::normalizePhone)?.takeIf { it.isNotEmpty() }
        require(normalized == null || FormValidator.validatePhone(normalized)) { "Số điện thoại không hợp lệ" }
        authRepository.changePhone(oldPhone, normalized)
    }

    suspend fun uploadAvatar(source: Uri): String? {
        val u = uid ?: return null
        if (!Constants.STORAGE_AVAILABLE) return saveAvatarToFirestore(u, source)
        val uploaded =
            try {
                withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                    storageUploader.uploadImage(source, FirestorePaths.avatarStoragePath(u, "avatar_${System.currentTimeMillis()}"))
                }
            } catch (e: TimeoutCancellationException) {
                CrashReporter.recordNonFatal(e)
                return null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashReporter.recordNonFatal(e)
                return null
            }
        FirestorePaths
            .user(db(), u)
            .update(mapOf(FIELD_AVATAR_URL to uploaded.url, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Ảnh đại diện")
        return uploaded.url
    }

    /**
     * Gói Spark (miễn phí, không cần Cloud Storage): ảnh đã nén (256x256, <= ~60 KB) ghi base64 vào avatars/{uid};
     * users.avatarUrl và tài liệu thành viên của mình trong các chuyến nhận tham chiếu có phiên bản mới để mọi màn
     * tải lại theo thời gian thực.
     *
     * Mọi lệnh ghi nằm trong MỘT batch: hoặc cùng thành công, hoặc không ghi gì. Trước đây ba lệnh ghi rời nhau nên khi
     * avatars/{uid} bị từ chối mà users.avatarUrl vẫn được ghi, hồ sơ trỏ tới một ảnh không tồn tại (ô ảnh trống).
     * Batch không chờ (lỗi đi qua WriteEvents); chỉ việc ĐỌC danh sách chuyến là chờ có giới hạn thời gian.
     */
    private suspend fun saveAvatarToFirestore(
        u: String,
        source: Uri,
    ): String? {
        val resolver = contentResolver ?: return null
        val base64 = withContext(Dispatchers.Default) { AvatarImage.encode(resolver, source) } ?: return null
        val ref = AvatarImage.ref(u, System.currentTimeMillis())
        val firestore = db()
        // Đọc trước các chuyến có mình; đọc lỗi hoặc hết giờ thì vẫn lưu ảnh và hồ sơ, chỉ bỏ phần thành viên.
        val tripIds =
            try {
                val trips =
                    withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                        FirestorePaths
                            .trips(firestore)
                            .whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, u)
                            .get()
                            .await()
                    }
                trips.documents.map { it.id }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                emptyList()
            } catch (e: Exception) {
                CrashReporter.recordNonFatal(e)
                emptyList()
            }
        val batch = firestore.batch()
        batch.set(
            firestore.collection(FirestoreAvatarFetcher.COLLECTION).document(u),
            mapOf(
                FirestoreAvatarFetcher.FIELD_DATA to base64,
                FIELD_MIME to MIME_JPEG,
                FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            ),
        )
        batch.update(
            FirestorePaths.user(firestore, u),
            mapOf(FIELD_AVATAR_URL to ref, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()),
        )
        tripIds.take(MAX_MEMBER_UPDATES).forEach { tripId ->
            batch.update(FirestorePaths.member(firestore, tripId, u), FIELD_AVATAR_URL, ref)
        }
        batch.commit().reportFailure("Ảnh đại diện (ảnh, hồ sơ và ${tripIds.size.coerceAtMost(MAX_MEMBER_UPDATES)} chuyến)")
        return ref
    }

    private companion object {
        const val FIELD_MIME = "mime"
        const val MIME_JPEG = "image/jpeg"

        /** Một batch Firestore tối đa 500 lệnh ghi; 2 lệnh dành cho avatars/{uid} và users/{uid}. */
        const val MAX_MEMBER_UPDATES = 498
        const val FIELD_FULL_NAME = "fullName"
        const val FIELD_AVATAR_URL = "avatarUrl"
    }
}
