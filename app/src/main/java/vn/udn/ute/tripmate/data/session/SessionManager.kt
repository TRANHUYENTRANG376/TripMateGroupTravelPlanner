package vn.udn.ute.tripmate.data.session

import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {

    private val preferences: SharedPreferences =
        context.getSharedPreferences("tripmate_session", Context.MODE_PRIVATE)

    fun luuPhienDangNhap(userId: Long, hoTen: String, email: String) {
        preferences.edit()
            .putLong("user_id", userId)
            .putString("full_name", hoTen)
            .putString("email", email)
            .putBoolean("is_logged_in", true)
            .apply()
    }

    fun dangNhapChua(): Boolean {
        return preferences.getBoolean("is_logged_in", false) &&
                layUserId() > 0L
    }

    fun layUserId(): Long {
        return preferences.getLong("user_id", -1L)
    }

    fun layHoTen(): String {
        return preferences.getString("full_name", "") ?: ""
    }

    fun layEmail(): String {
        return preferences.getString("email", "") ?: ""
    }

    fun dangXuat() {
        preferences.edit().clear().apply()
    }
}
