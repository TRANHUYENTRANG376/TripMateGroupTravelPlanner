package vn.udn.ute.tripmate.data.repository

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.storage.StorageUploader
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.utils.FormValidator

class UserRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val authRepository: AuthRepository,
    private val storageUploader: StorageUploader
) {
    private val uid: String? get() = auth.currentUser?.uid

    fun observeProfile(): Flow<UserProfile?> {
        val u = uid ?: return emptyFlow()
        return authRepository.observeUser(u)
    }

    suspend fun countFavorites(): Long {
        val u = uid ?: return 0L
        return withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            FirestorePaths.favorites(db(), u).count().get(AggregateSource.SERVER).await().count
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
        FirestorePaths.user(db(), u)
            .update(mapOf(FIELD_FULL_NAME to name, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Họ tên")
    }

    suspend fun changePhone(oldPhone: String?, newPhoneRaw: String?) {
        val normalized = newPhoneRaw?.let(FormValidator::normalizePhone)?.takeIf { it.isNotEmpty() }
        require(normalized == null || FormValidator.validatePhone(normalized)) { "Số điện thoại không hợp lệ" }
        authRepository.changePhone(oldPhone, normalized)
    }

    suspend fun uploadAvatar(source: Uri): String? {
        val u = uid ?: return null
        val uploaded = try {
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
        FirestorePaths.user(db(), u)
            .update(mapOf(FIELD_AVATAR_URL to uploaded.url, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Ảnh đại diện")
        return uploaded.url
    }

    private companion object {
        const val FIELD_FULL_NAME = "fullName"
        const val FIELD_AVATAR_URL = "avatarUrl"
    }
}
