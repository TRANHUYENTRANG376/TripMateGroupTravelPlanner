package vn.udn.ute.tripmate.data.local

import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.data.local.entity.TripMembersEntity
import vn.udn.ute.tripmate.data.local.entity.TripsEntity
import vn.udn.ute.tripmate.data.local.entity.UsersEntity
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object SeedData {
    private const val MAT_KHAU_DEMO = "TripMate@123"
    private const val SO_LAN_LAP = 120000
    private const val DO_DAI_HASH = 256

    suspend fun populate(database: AppDatabase) {
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val thoiGianTao = System.currentTimeMillis()

                // 1. Tao 5 tai khoan demo
                val danhSachNguoiDung =
                    listOf(
                        taoNguoiDung(
                            "trang@tripmate.vn",
                            "Tran Huyen Trang",
                            thoiGianTao,
                        ),
                        taoNguoiDung(
                            "hien@tripmate.vn",
                            "Doan Thi Mai Hien",
                            thoiGianTao,
                        ),
                        taoNguoiDung(
                            "huy@tripmate.vn",
                            "Ha An Huy",
                            thoiGianTao,
                        ),
                        taoNguoiDung(
                            "khuyen@tripmate.vn",
                            "Ka Khuyen",
                            thoiGianTao,
                        ),
                        taoNguoiDung(
                            "duy@tripmate.vn",
                            "Hoang Duc Duy",
                            thoiGianTao,
                        ),
                    )

                val userIds =
                    danhSachNguoiDung.map {
                        database.usersDao().insertUser(it)
                    }

                // 2. Tao chuyen di mau

                val lichBatDau =
                    Calendar.getInstance().apply {
                        add(Calendar.DAY_OF_YEAR, 2)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }

                val ngayBatDau = lichBatDau.timeInMillis

                val lichKetThuc =
                    Calendar.getInstance().apply {
                        add(Calendar.DAY_OF_YEAR, 6)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }

                val ngayKetThuc = lichKetThuc.timeInMillis

                val tripId =
                    database.tripsDao().insertTrip(
                        TripsEntity(
                            tripCode = "TRIP-4821",
                            title = "Da Nang - Hoi An",
                            destination = "Da Nang - Hoi An, Viet Nam",
                            lodgingName = "Khach san Sala Da Nang",
                            expectedMemberCount = 4,
                            totalBudget = 10000000L,
                            startDate = ngayBatDau,
                            endDate = ngayKetThuc,
                            paceLevel = "BALANCED",
                            budgetTier = "MODERATE",
                            preferredTopics = "",
                            status = "PLANNING",
                            createdById = userIds[0],
                            createdAt = thoiGianTao,
                            updatedAt = thoiGianTao,
                        ),
                    )

                // 3. Tao 5 thanh vien cua chuyen di
                val danhSachThanhVien =
                    listOf(
                        TripMembersEntity(
                            tripId = tripId,
                            userId = userIds[0],
                            nickname = "Tran Huyen Trang",
                            role = "LEADER",
                            subRole = null,
                            joinStatus = "APPROVED",
                            isActive = true,
                            joinedAt = thoiGianTao,
                            leftAt = null,
                        ),
                        TripMembersEntity(
                            tripId = tripId,
                            userId = userIds[1],
                            nickname = "Doan Thi Mai Hien",
                            role = "MEMBER",
                            subRole = "Thu quy",
                            joinStatus = "APPROVED",
                            isActive = true,
                            joinedAt = thoiGianTao,
                            leftAt = null,
                        ),
                        TripMembersEntity(
                            tripId = tripId,
                            userId = userIds[2],
                            nickname = "Ha An Huy",
                            role = "MEMBER",
                            subRole = "Lai xe",
                            joinStatus = "APPROVED",
                            isActive = true,
                            joinedAt = thoiGianTao,
                            leftAt = null,
                        ),
                        TripMembersEntity(
                            tripId = tripId,
                            userId = userIds[3],
                            nickname = "Ka Khuyen",
                            role = "MEMBER",
                            subRole = null,
                            joinStatus = "APPROVED",
                            isActive = true,
                            joinedAt = thoiGianTao,
                            leftAt = null,
                        ),
                        TripMembersEntity(
                            tripId = tripId,
                            userId = userIds[4],
                            nickname = "Hoang Duc Duy",
                            role = "MEMBER",
                            subRole = null,
                            joinStatus = "PENDING",
                            isActive = true,
                            joinedAt = thoiGianTao,
                            leftAt = null,
                        ),
                    )

                danhSachThanhVien.forEach {
                    database.tripMembersDao().insertMember(it)
                }
            }
        }
    }

    private fun taoNguoiDung(
        email: String,
        hoTen: String,
        thoiGianTao: Long,
    ): UsersEntity {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)

        val saltBase64 =
            Base64.encodeToString(
                salt,
                Base64.NO_WRAP,
            )

        val hash = bamMatKhau(MAT_KHAU_DEMO, salt)

        return UsersEntity(
            email = email,
            phoneNumber = null,
            passwordHash = hash,
            passwordSalt = saltBase64,
            fullName = hoTen,
            avatarPath = null,
            bankCode = null,
            bankAccountNo = null,
            bankAccountName = null,
            createdAt = thoiGianTao,
            updatedAt = thoiGianTao,
        )
    }

    private fun bamMatKhau(
        matKhau: String,
        salt: ByteArray,
    ): String {
        val spec =
            PBEKeySpec(
                matKhau.toCharArray(),
                salt,
                SO_LAN_LAP,
                DO_DAI_HASH,
            )

        val factory =
            SecretKeyFactory.getInstance(
                "PBKDF2WithHmacSHA256",
            )

        val hash = factory.generateSecret(spec).encoded
        spec.clearPassword()

        return Base64.encodeToString(
            hash,
            Base64.NO_WRAP,
        )
    }
}
