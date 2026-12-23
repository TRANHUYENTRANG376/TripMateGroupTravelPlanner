package vn.udn.ute.tripmate.utils

/**
 * Kiểm tra form bằng Regex Kotlin thuần, không dùng android.util.Patterns (DAC_TA_V7 Mục 2.3 quy tắc 4).
 * Chỉ để báo lỗi sớm; ràng buộc thật nằm ở Security Rules. Không ném lỗi với mọi đầu vào.
 * Kiểm thử: TC-10, TC-11, TC-12, TC-13 (Mục 7).
 */
object FormValidator {
    /** Firebase Auth yêu cầu mật khẩu tối thiểu 6 ký tự. */
    const val MIN_PASSWORD_LENGTH = 6

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val PHONE_REGEX = Regex("^(03|05|07|08|09)\\d{8}$")
    private val PHONE_SEPARATORS = Regex("[\\s-]")

    /** Cùng mẫu với Rules tripCodes: TRIP-[0-9A-Z]{4} (Mục 5.7). */
    private val TRIP_CODE_REGEX = Regex("^TRIP-[0-9A-Z]{4}$")

    fun validateEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

    /** Bỏ khoảng trắng và gạch nối: "0905 412 889" thành "0905412889". */
    fun normalizePhone(phone: String): String = phone.replace(PHONE_SEPARATORS, "")

    fun validatePhone(phone: String): Boolean = PHONE_REGEX.matches(normalizePhone(phone))

    fun validatePassword(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

    /** Bỏ khoảng trắng hai đầu và viết hoa: " trip-4821 " thành "TRIP-4821". */
    fun normalizeTripCode(code: String): String = code.trim().uppercase()

    fun validateTripCode(code: String): Boolean = TRIP_CODE_REGEX.matches(normalizeTripCode(code))

    /** Tiền là Long (VNĐ): ép bằng toLongOrNull() ?: 0L. */
    fun parseAmount(amount: String): Long = amount.filter(Char::isDigit).toLongOrNull() ?: 0L

    fun validateAmount(amount: String): Boolean = parseAmount(amount) > 0L
}
