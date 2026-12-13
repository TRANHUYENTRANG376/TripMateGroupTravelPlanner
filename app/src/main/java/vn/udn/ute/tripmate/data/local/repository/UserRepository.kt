package vn.udn.ute.tripmate.data.local.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.data.local.AppDatabase
import vn.udn.ute.tripmate.data.local.dao.FavoritePlacesDao
import vn.udn.ute.tripmate.data.local.dao.PlaceReviewsDao
import vn.udn.ute.tripmate.data.local.dao.TripMembersDao
import vn.udn.ute.tripmate.data.local.dao.TripsDao
import vn.udn.ute.tripmate.data.local.dao.UsersDao
import vn.udn.ute.tripmate.data.local.entity.TripMembersEntity
import vn.udn.ute.tripmate.data.local.entity.UsersEntity
import vn.udn.ute.tripmate.data.session.SessionManager
import vn.udn.ute.tripmate.utils.AppConstants
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class DemoAccountItem(
    val user: UsersEntity,
    val roleLabel: String,
    val joinStatus: String,
    val isCurrent: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
class UserRepository(
    context: Context,
    private val usersDao: UsersDao,
    private val favoritePlacesDao: FavoritePlacesDao,
    private val tripMembersDao: TripMembersDao,
    private val tripsDao: TripsDao,
    private val placeReviewsDao: PlaceReviewsDao
) {
    private val appContext = context.applicationContext
    private val sessionManager = SessionManager(appContext)
    private val preferences = appContext.getSharedPreferences(AppConstants.PREF_NAME, Context.MODE_PRIVATE)

    constructor(
        context: Context,
        appDatabase: AppDatabase
    ) : this(
        context = context,
        usersDao = appDatabase.usersDao(),
        favoritePlacesDao = appDatabase.favoritePlacesDao(),
        tripMembersDao = appDatabase.tripMembersDao(),
        tripsDao = appDatabase.tripsDao(),
        placeReviewsDao = appDatabase.placeReviewsDao()
    )

    fun observeUserById(userId: Long): Flow<UsersEntity?> {
        if (userId <= 0L) return flowOf(null)
        return usersDao.observeUserById(userId)
    }

    fun observeFavoriteCount(userId: Long): Flow<Int> {
        if (userId <= 0L) return flowOf(0)
        return favoritePlacesDao.observeFavoriteCount(userId)
    }

    fun observeTripCount(userId: Long): Flow<Int> {
        if (userId <= 0L) return flowOf(0)
        return tripsDao.getTripsOfUser(userId).map { it.size }
    }

    fun observeReviewCount(userId: Long): Flow<Int> {
        if (userId <= 0L) return flowOf(0)
        return placeReviewsDao.getReviewsByUser(userId).map { it.size }
    }

    fun observeMembershipsByUser(userId: Long): Flow<List<TripMembersEntity>> {
        if (userId <= 0L) return flowOf(emptyList())
        return tripMembersDao.getMembershipsByUser(userId)
    }

    fun observeAllUsers(): Flow<List<UsersEntity>> =
        usersDao.getAllUsers().map { users -> users.sortedBy { it.userId } }

    fun observeDemoAccounts(currentUserId: Long): Flow<List<DemoAccountItem>> =
        observeAllUsers().flatMapLatest { users ->
            if (users.isEmpty()) {
                flowOf(emptyList())
            } else {
                val memberFlows =
                    users.map { user ->
                        tripMembersDao.getMembershipsByUser(user.userId).map { memberships ->
                            val primary = memberships.firstOrNull()
                            DemoAccountItem(
                                user = user,
                                roleLabel = formatMemberRole(primary),
                                joinStatus = primary?.joinStatus ?: STATUS_APPROVED,
                                isCurrent = user.userId == currentUserId
                            )
                        }
                    }
                combine(memberFlows) { array -> array.toList() }
            }
        }

    suspend fun getUserById(userId: Long): UsersEntity? {
        if (userId <= 0L) return null
        return usersDao.getUserById(userId)
    }

    suspend fun updateProfile(
        userId: Long,
        fullName: String,
        phoneNumber: String?,
        avatarPath: String?
    ): UsersEntity {
        require(userId > 0L)
        val existing =
            usersDao.getUserById(userId)
                ?: throw IllegalArgumentException("Không tìm thấy thông tin người dùng")

        val cleanName = fullName.trim().replace(Regex("\\s+"), " ")
        require(cleanName.length >= MIN_NAME_LENGTH) {
            "Họ và tên cần có ít nhất $MIN_NAME_LENGTH ký tự"
        }

        val normalizedPhone = normalizePhoneNumber(phoneNumber)
        if (normalizedPhone != null) {
            val owner = usersDao.getUserByPhone(normalizedPhone)
            if (owner != null && owner.userId != userId) {
                throw IllegalArgumentException("Số điện thoại này đã được tài khoản khác sử dụng")
            }
        }

        val cleanAvatarPath = avatarPath?.trim()?.takeIf { it.isNotEmpty() }
        val updated =
            existing.copy(
                fullName = cleanName,
                phoneNumber = normalizedPhone,
                avatarPath = cleanAvatarPath,
                updatedAt = System.currentTimeMillis()
            )
        usersDao.updateUser(updated)

        if (getCurrentUserId() == userId) {
            sessionManager.luuPhienDangNhap(updated.userId, updated.fullName, updated.email)
        }
        return updated
    }

    suspend fun copyAvatarToInternalStorage(
        sourceUri: Uri,
        userId: Long
    ): String =
        withContext(Dispatchers.IO) {
            val avatarsDir = File(appContext.filesDir, AVATARS_DIR_NAME)
            if (!avatarsDir.exists()) {
                avatarsDir.mkdirs()
            }
            val fileName = "avatar_${userId}_${System.currentTimeMillis()}.jpg"
            val destination = File(avatarsDir, fileName)
            val inputStream =
                appContext.contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalStateException("Không thể đọc ảnh đã chọn")
            inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                }
            }
            destination.absolutePath
        }

    fun getCurrentUserId(): Long {
        val sessionId = sessionManager.layUserId()
        if (sessionId > 0L) return sessionId
        val storedId = preferences.getLong(PREF_CURRENT_USER_ID, -1L)
        return if (storedId > 0L) storedId else -1L
    }

    fun switchCurrentUser(user: UsersEntity) {
        sessionManager.luuPhienDangNhap(user.userId, user.fullName, user.email)
        preferences.edit().putLong(PREF_CURRENT_USER_ID, user.userId).apply()
    }

    fun logoutCurrentUser() {
        sessionManager.dangXuat()
        preferences.edit().remove(PREF_CURRENT_USER_ID).apply()
    }

    fun isDarkModeEnabled(): Boolean = preferences.getBoolean(PREF_DARK_MODE, false)

    fun setDarkModeEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(PREF_DARK_MODE, enabled).apply()
    }

    fun isPushNotificationEnabled(): Boolean = preferences.getBoolean(PREF_PUSH_NOTIFICATIONS, true)

    fun setPushNotificationEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(PREF_PUSH_NOTIFICATIONS, enabled).apply()
    }

    companion object {
        const val PREF_DARK_MODE = "PREF_DARK_MODE"
        const val PREF_PUSH_NOTIFICATIONS = "PREF_PUSH_NOTIFICATIONS"
        const val PREF_CURRENT_USER_ID = "PREF_CURRENT_USER_ID"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_PENDING = "PENDING"

        private const val AVATARS_DIR_NAME = "avatars"
        private const val MIN_NAME_LENGTH = 2

        fun normalizePhoneNumber(raw: String?): String? {
            val cleaned = raw?.replace(Regex("\\s+"), "").orEmpty()
            return cleaned.takeIf { it.isNotEmpty() }
        }

        fun isValidPhoneNumber(normalizedPhone: String?): Boolean {
            if (normalizedPhone.isNullOrEmpty()) return true
            return Regex("^(\\+84|0)\\d{8,10}$").matches(normalizedPhone)
        }

        fun formatMemberRole(member: TripMembersEntity?): String {
            if (member == null) return "Thành viên"
            val subRole = member.subRole?.trim().orEmpty()
            return when {
                member.role.equals("LEADER", ignoreCase = true) -> "Trưởng nhóm"
                subRole.isNotEmpty() -> subRole
                else -> "Thành viên"
            }
        }

        fun extractInitials(fullName: String): String {
            val parts =
                fullName
                    .trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
            if (parts.isEmpty()) return "TM"
            if (parts.size == 1) return parts[0].take(2).uppercase(Locale.ROOT)
            val first = parts.first().first().uppercaseChar()
            val last = parts.last().first().uppercaseChar()
            return "$first$last"
        }

        suspend fun decodeSampledAvatar(
            filePath: String?,
            reqWidth: Int,
            reqHeight: Int
        ): Bitmap? =
            withContext(Dispatchers.IO) {
                val path = filePath?.trim().orEmpty()
                if (path.isEmpty()) return@withContext null
                val file = File(path)
                if (!file.exists() || !file.isFile) return@withContext null

                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
                if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                    return@withContext null
                }

                val decodeOptions =
                    BitmapFactory.Options().apply {
                        inSampleSize =
                            calculateInSampleSize(
                                rawWidth = boundsOptions.outWidth,
                                rawHeight = boundsOptions.outHeight,
                                reqWidth = reqWidth.coerceAtLeast(1),
                                reqHeight = reqHeight.coerceAtLeast(1)
                            )
                    }
                BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
            }

        private fun calculateInSampleSize(
            rawWidth: Int,
            rawHeight: Int,
            reqWidth: Int,
            reqHeight: Int
        ): Int {
            var inSampleSize = 1
            if (rawHeight > reqHeight || rawWidth > reqWidth) {
                val halfHeight = rawHeight / 2
                val halfWidth = rawWidth / 2
                while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }
    }
}
