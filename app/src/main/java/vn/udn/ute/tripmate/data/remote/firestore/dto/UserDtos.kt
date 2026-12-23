package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp

/** users/{uid} (DAC_TA_V7 Mục 5.3). Không còn passwordHash, passwordSalt. */
data class UserDto(
    val email: String = "",
    val phoneNumber: String? = null,
    val fullName: String = "",
    val avatarUrl: String? = null,
    val bankCode: String? = null,
    val bankAccountNo: String? = null,
    val bankAccountName: String? = null,
    val fcmTokens: List<String> = emptyList(),
    val createdAt: Timestamp = Timestamp(0, 0),
    val updatedAt: Timestamp = Timestamp(0, 0),
)

/** users/{uid}/favorites/{placeId}: ID = placeId. */
data class FavoriteDto(
    val savedAt: Timestamp = Timestamp(0, 0),
)

/** phoneIndex/{phone}: chỉ tạo khi chưa tồn tại, không ai đọc trực tiếp. */
data class PhoneIndexDto(
    val uid: String = "",
)
