package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.utils.Constants

/** Thông báo chung do web admin đặt trong config/app.announcement. */
data class Announcement(
    val id: String,
    val title: String,
    val body: String,
)

/** Cấu hình do web admin ghi ở config/app; thiếu hoặc lỗi mạng thì dùng giá trị mặc định (app không phụ thuộc vào nó). */
data class AppConfig(
    val joinCodeMaxTries: Int = DEFAULT_MAX_TRIES,
    val joinCodeWindowMin: Int = DEFAULT_WINDOW_MIN,
    val announcement: Announcement? = null,
) {
    companion object {
        const val DEFAULT_MAX_TRIES = 10
        const val DEFAULT_WINDOW_MIN = 10
    }
}

class AppConfigRepository(
    private val db: () -> FirebaseFirestore,
) {
    suspend fun load(nowMillis: Long = System.currentTimeMillis()): AppConfig =
        runCatching {
            val data =
                withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                    db().collection("config").document("app").get().await().data
                }
            parse(data, nowMillis)
        }.getOrDefault(AppConfig())

    companion object {
        /** Hàm thuần (test JVM). Giá trị ngoài khoảng hợp lý bị kẹp lại để cấu hình sai không khóa người dùng. */
        internal fun parse(
            data: Map<String, Any?>?,
            nowMillis: Long,
        ): AppConfig {
            if (data == null) return AppConfig()
            val tries = (data["joinCodeMaxTries"] as? Number)?.toInt()?.coerceIn(1, 100) ?: AppConfig.DEFAULT_MAX_TRIES
            val window = (data["joinCodeWindowMin"] as? Number)?.toInt()?.coerceIn(1, 1440) ?: AppConfig.DEFAULT_WINDOW_MIN
            val ann = data["announcement"] as? Map<*, *>
            val active = ann?.get("active") == true
            val expires = (ann?.get("expiresAt") as? Timestamp)?.toDate()?.time
            val id = ann?.get("id") as? String
            val body = ann?.get("body") as? String
            val announcement =
                if (active && !id.isNullOrBlank() && !body.isNullOrBlank() && (expires == null || expires > nowMillis)) {
                    Announcement(id, (ann["title"] as? String).orEmpty(), body)
                } else {
                    null
                }
            return AppConfig(tries, window, announcement)
        }
    }
}

/** Giới hạn số lần thử mã mời trong một cửa sổ thời gian (chỉ trong bộ nhớ; Spark không có chỗ thực thi ở server). */
class JoinAttemptLimiter(
    private val maxTries: () -> Int,
    private val windowMillis: () -> Long,
) {
    private val attempts = ArrayDeque<Long>()

    /** @return true nếu được thử thêm (và ghi nhận lần thử này). */
    @Synchronized
    fun tryAcquire(nowMillis: Long): Boolean {
        while (attempts.isNotEmpty() && nowMillis - attempts.first() >= windowMillis()) attempts.removeFirst()
        if (attempts.size >= maxTries()) return false
        attempts.addLast(nowMillis)
        return true
    }
}
