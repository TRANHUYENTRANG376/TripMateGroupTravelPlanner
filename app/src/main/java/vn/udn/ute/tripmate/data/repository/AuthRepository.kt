package vn.udn.ute.tripmate.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.data.local.dao.UsersDao
import vn.udn.ute.tripmate.data.local.entity.UsersEntity
import vn.udn.ute.tripmate.data.security.PasswordHasher

class AuthRepository(
    private val usersDao: UsersDao
) {

    suspend fun dangKy(
        hoTen: String,
        email: String,
        soDienThoai: String?,
        matKhau: String
    ): Result<Long> = withContext(Dispatchers.IO) {

        try {
            val emailChuanHoa = email.trim().lowercase()
            val soDienThoaiChuanHoa = soDienThoai
                ?.let { vn.udn.ute.tripmate.utils.FormValidator.normalizePhone(it) }
                ?.takeIf { it.isNotEmpty() }

            if (usersDao.getUserByEmail(emailChuanHoa) != null) {
                return@withContext Result.failure(
                    Exception("Email đã được sử dụng")
                )
            }

            if (soDienThoaiChuanHoa != null &&
                usersDao.getUserByPhone(soDienThoaiChuanHoa) != null
            ) {
                return@withContext Result.failure(
                    Exception("Số điện thoại đã được sử dụng")
                )
            }

            val salt = PasswordHasher.taoSalt()

            val matKhauDaBam = PasswordHasher.bamMatKhau(
                matKhau,
                salt
            )

            val thoiGianHienTai = System.currentTimeMillis()

            val nguoiDung = UsersEntity(
                email = emailChuanHoa,
                phoneNumber = soDienThoaiChuanHoa,
                passwordHash = matKhauDaBam,
                passwordSalt = salt,
                fullName = hoTen.trim(),
                createdAt = thoiGianHienTai,
                updatedAt = thoiGianHienTai
            )

            val userId = usersDao.insertUser(nguoiDung)

            Result.success(userId)

        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun dangNhap(
        email: String,
        matKhau: String
    ): Result<UsersEntity> = withContext(Dispatchers.IO) {

        try {
            val emailChuanHoa = email.trim().lowercase()

            val nguoiDung = usersDao.getUserByEmail(emailChuanHoa)

            if (nguoiDung == null) {
                return@withContext Result.failure(
                    Exception("Email hoặc mật khẩu không chính xác")
                )
            }

            val matKhauDung = PasswordHasher.kiemTraMatKhau(
                matKhau = matKhau,
                salt = nguoiDung.passwordSalt,
                hashGoc = nguoiDung.passwordHash
            )

            if (!matKhauDung) {
                return@withContext Result.failure(
                    Exception("Email hoặc mật khẩu không chính xác")
                )
            }

            Result.success(nguoiDung)

        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun layNguoiDungTheoEmail(email: String): Result<UsersEntity> =
        withContext(Dispatchers.IO) {
            try {
                val emailChuanHoa = email.trim().lowercase()
                val nguoiDung = usersDao.getUserByEmail(emailChuanHoa)

                if (nguoiDung == null) {
                    Result.failure(Exception("Email chưa được đăng ký"))
                } else {
                    Result.success(nguoiDung)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun capNhatMatKhau(
        email: String,
        matKhauMoi: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val emailChuanHoa = email.trim().lowercase()
            val nguoiDung = usersDao.getUserByEmail(emailChuanHoa)
                ?: return@withContext Result.failure(
                    Exception("Không tìm thấy tài khoản")
                )

            val saltMoi = PasswordHasher.taoSalt()
            val hashMoi = PasswordHasher.bamMatKhau(matKhauMoi, saltMoi)

            val nguoiDungCapNhat = nguoiDung.copy(
                passwordHash = hashMoi,
                passwordSalt = saltMoi,
                updatedAt = System.currentTimeMillis()
            )

            usersDao.updateUser(nguoiDungCapNhat)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
