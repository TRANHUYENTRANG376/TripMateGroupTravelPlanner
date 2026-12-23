package vn.udn.ute.tripmate.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat

/**
 * Tiện ích Context dùng chung (DAC_TA_V7 Mục 2.1 utils/ContextExt).
 */

/** SharedPreferences của app (chỉ dark_mode, push_enabled, last_active_trip_id - Mục 1.1). */
fun Context.appPreferences(): SharedPreferences = applicationContext.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)

/** Quyền runtime đã được cấp chưa (POST_NOTIFICATIONS, CAMERA, ACCESS_FINE_LOCATION...). */
fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun Context.toast(
    message: CharSequence,
    duration: Int = Toast.LENGTH_SHORT,
) {
    Toast.makeText(this, message, duration).show()
}

fun Context.toast(
    @StringRes messageRes: Int,
    duration: Int = Toast.LENGTH_SHORT,
) {
    Toast.makeText(this, messageRes, duration).show()
}

/**
 * Mở Intent ra ngoài app (google.navigation:, chia sẻ PDF/CSV...) có bọc try/catch
 * ActivityNotFoundException (Mục 3.x, 8.3). Trả false nếu máy không có app xử lý.
 */
fun Context.startActivitySafely(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
