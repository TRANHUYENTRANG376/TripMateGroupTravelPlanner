package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.dto.PhoneIndexDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.UserDto
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toUserProfile
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.Constants

/** SĐT đã được tài khoản khác dùng (phoneIndex/{số} đã tồn tại; Rules từ chối tạo lại). */
class PhoneAlreadyUsedException : Exception("Số điện thoại đã được sử dụng")

/**
 * Phiên và hồ sơ người dùng (DAC_TA_V7 Mục 3.1, 5.3, 12.2, 12.3, 12.6).
 * Firebase Auth giữ phiên, không còn PREF_CURRENT_USER_ID và tài khoản demo.
 *
 * db là hàm cung cấp: sau signOut, Firestore bị terminate() và clearPersistence() nên phải lấy
 * instance mới từ FirebaseFirestore.getInstance() ở lần dùng sau.
 */
class AuthRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val messaging: FirebaseMessaging,
) {
    val currentUid: String? get() = auth.currentUser?.uid

    /** uid hiện tại; null khi chưa đăng nhập hoặc vừa đăng xuất. */
    fun authState(): Flow<String?> =
        callbackFlow {
            val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
            auth.addAuthStateListener(listener)
            awaitClose { auth.removeAuthStateListener(listener) }
        }.distinctUntilChanged()

    /** Hồ sơ users/{uid} theo thời gian thực (chỉ chủ tài khoản đọc được). */
    fun observeUser(uid: String): Flow<UserProfile?> = FirestorePaths.user(db(), uid).snapshotFlow().map { it.toUserProfile() }

    suspend fun signIn(
        email: String,
        password: String,
    ) {
        withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            auth.signInWithEmailAndPassword(email.trim(), password).await()
        }
        registerFcmToken()
    }

    /**
     * Đăng ký: tạo tài khoản Auth, rồi ghi users/{uid} và phoneIndex/{số} trong MỘT batch (Mục 5.3).
     * Đây là thao tác bắt buộc có mạng (Mục 12.2): chờ batch có thời hạn để biết SĐT có bị trùng hay không.
     * Batch lỗi vì BẤT KỲ lý do nào (SĐT trùng, mất mạng, hết thời hạn, bị hủy...) thì xóa tài khoản Auth
     * vừa tạo để không còn tài khoản thiếu hồ sơ; xóa cũng lỗi thì signOut. SĐT trùng ném
     * PhoneAlreadyUsedException, còn lại ném lại lỗi gốc.
     * phone đã chuẩn hóa (bỏ khoảng trắng, gạch nối) và qua FormValidator ở lớp gọi.
     */
    suspend fun register(
        email: String,
        password: String,
        fullName: String,
        phone: String?,
    ) {
        val user =
            withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            } ?: throw IllegalStateException("Không tạo được tài khoản")

        val now = Timestamp.now()
        val firestore = db()
        val batch = firestore.batch()
        batch.set(
            FirestorePaths.user(firestore, user.uid),
            UserDto(
                email = email.trim(),
                phoneNumber = phone,
                fullName = fullName.trim(),
                createdAt = now,
                updatedAt = now,
            ),
        )
        if (phone != null) batch.set(FirestorePaths.phoneIndex(firestore, phone), PhoneIndexDto(user.uid))
        try {
            withTimeout(Constants.NETWORK_TIMEOUT_MS) { batch.commit().await() }
        } catch (e: Exception) {
            // NonCancellable: vẫn dọn được khi coroutine bị hủy hoặc hết thời hạn (TimeoutCancellationException).
            withContext(NonCancellable) {
                val deleted =
                    runCatching {
                        withTimeout(Constants.NETWORK_TIMEOUT_MS) { user.delete().await() }
                    }.isSuccess
                if (!deleted) auth.signOut()
            }
            if (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                phone != null
            ) {
                throw PhoneAlreadyUsedException()
            }
            throw e
        }
        registerFcmToken()
    }

    /** Đăng nhập Google bằng idToken (Credential Manager ở màn Auth, P4); lần đầu thì tạo users/{uid}. */
    suspend fun signInWithGoogle(idToken: String) {
        val result =
            withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            }
        val user = result.user ?: throw IllegalStateException("Không đăng nhập được bằng Google")
        if (result.additionalUserInfo?.isNewUser == true) {
            val now = Timestamp.now()
            FirestorePaths
                .user(db(), user.uid)
                .set(
                    UserDto(
                        email = user.email.orEmpty(),
                        fullName = user.displayName.orEmpty(),
                        avatarUrl = user.photoUrl?.toString(),
                        createdAt = now,
                        updatedAt = now,
                    ),
                ).reportFailure("Hồ sơ")
        }
        registerFcmToken()
    }

    suspend fun sendPasswordReset(email: String) {
        withTimeout(Constants.NETWORK_TIMEOUT_MS) { auth.sendPasswordResetEmail(email.trim()).await() }
    }

    /**
     * Đổi SĐT: users/{uid}.phoneNumber, tạo phoneIndex mới và xóa phoneIndex cũ trong MỘT batch
     * (CLAUDE.md Mục 5.3: hàm dùng chung cho EditProfile). Cần mạng để biết SĐT mới có bị trùng.
     */
    suspend fun changePhone(
        oldPhone: String?,
        newPhone: String?,
    ) {
        val uid = currentUid ?: throw IllegalStateException("Chưa đăng nhập")
        if (oldPhone == newPhone) return
        val firestore = db()
        val batch = firestore.batch()
        batch.update(
            FirestorePaths.user(firestore, uid),
            mapOf("phoneNumber" to newPhone, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()),
        )
        if (newPhone != null) batch.set(FirestorePaths.phoneIndex(firestore, newPhone), PhoneIndexDto(uid))
        if (oldPhone != null) batch.delete(FirestorePaths.phoneIndex(firestore, oldPhone))
        try {
            withTimeout(Constants.NETWORK_TIMEOUT_MS) { batch.commit().await() }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && newPhone != null) {
                throw PhoneAlreadyUsedException()
            }
            throw e
        }
    }

    /**
     * Ghi token FCM vào users/{uid}.fcmTokens bằng arrayUnion (Mục 3.1, 12.6). Không chờ lệnh ghi.
     * newToken: token mới từ TripMateMessagingService.onNewToken; null thì lấy token hiện tại.
     */
    suspend fun registerFcmToken(newToken: String? = null) {
        val uid = currentUid ?: return
        // TODO: FCM 26 đã deprecated, quyết định trước/sau P7
        val token = newToken ?: runCatching { messaging.token.await() }.getOrNull() ?: return
        FirestorePaths
            .user(db(), uid)
            .set(mapOf(FirestorePaths.FIELD_FCM_TOKENS to FieldValue.arrayUnion(token)), SetOptions.merge())
            .reportFailure("Token thông báo")
    }

    /**
     * Đăng xuất (Mục 12.3): gỡ token FCM, signOut, rồi terminate() và clearPersistence() để máy dùng chung
     * không lộ cache của người trước. Hủy báo thức do PrepRepository (Khuyên) làm TRƯỚC khi gọi hàm này.
     * Gỡ token cần mạng; mất mạng thì bỏ qua (Function gửi FCM tự xóa token hỏng, Mục 12.6).
     */
    suspend fun signOut() {
        val uid = currentUid
        // TODO: FCM 26 đã deprecated, quyết định trước/sau P7
        val token = runCatching { messaging.token.await() }.getOrNull()
        if (uid != null && token != null) {
            runCatching {
                withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                    FirestorePaths
                        .user(db(), uid)
                        .update(FirestorePaths.FIELD_FCM_TOKENS, FieldValue.arrayRemove(token))
                        .await()
                }
            }
        }
        // TODO: FCM 26 đã deprecated, quyết định trước/sau P7
        runCatching { messaging.deleteToken().await() }
        auth.signOut()
        val firestore = db()
        runCatching { firestore.terminate().await() }
        runCatching { firestore.clearPersistence().await() }
    }
}
