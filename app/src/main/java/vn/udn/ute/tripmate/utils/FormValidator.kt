package vn.udn.ute.tripmate.utils

object FormValidator {

    private val emailRegex =
        Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    private val phoneRegex =
        Regex("^(03|05|07|08|09)\\d{8}$")

    private val tripCodeRegex =
        Regex("^TRIP-\\d{4}$")

    fun validateEmail(email: String): Boolean {
        return email.trim().matches(emailRegex)
    }

    fun normalizePhone(phone: String): String {
        return phone.trim().replace(Regex("[\\s-]"), "")
    }

    fun validatePhone(phone: String): Boolean {
        return normalizePhone(phone).matches(phoneRegex)
    }

    fun validatePassword(password: String): Boolean {
        return password.length >= 6
    }

    fun validateTripCode(tripCode: String): Boolean {
        return tripCode.trim()
            .uppercase()
            .matches(tripCodeRegex)
    }

    fun validateConfirmPassword(
        password: String,
        confirmPassword: String
    ): Boolean {
        return password == confirmPassword
    }
}
