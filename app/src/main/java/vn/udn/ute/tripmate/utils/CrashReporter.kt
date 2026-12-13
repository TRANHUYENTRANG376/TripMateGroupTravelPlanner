package vn.udn.ute.tripmate.utils

import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.security.MessageDigest

/**
 * Crashlytics cho bản release (DAC_TA_V7 Mục 12.8, 12.6): chỉ gửi uid và tripId đã băm SHA-256,
 * không gửi email, SĐT hay số tài khoản. Bản debug tắt thu thập ở BuildTypeSetup.
 * Mọi lời gọi bọc runCatching để Unit Test JVM (không có Firebase) không lỗi.
 */
object CrashReporter {
    private const val KEY_TRIP = "trip_hash"

    fun setUser(uid: String?) {
        runCatching { FirebaseCrashlytics.getInstance().setUserId(uid?.let(::sha256).orEmpty()) }
    }

    fun setTrip(tripId: String?) {
        runCatching { FirebaseCrashlytics.getInstance().setCustomKey(KEY_TRIP, tripId?.let(::sha256).orEmpty()) }
    }

    /** Lỗi không gây crash: FirebaseFirestoreException, lỗi Routes API, lỗi thời tiết. */
    fun recordNonFatal(error: Throwable) {
        runCatching { FirebaseCrashlytics.getInstance().recordException(error) }
    }

    internal fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
