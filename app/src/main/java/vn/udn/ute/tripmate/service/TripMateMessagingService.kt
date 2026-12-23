package vn.udn.ute.tripmate.service

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication

/**
 * Nhận FCM cho sự kiện nhóm (DAC_TA_V7 Mục 2.2, 5.6, 12.6):
 * - onNewToken: thêm token vào users/{uid}.fcmTokens bằng arrayUnion (chưa đăng nhập thì bỏ qua;
 *   đăng nhập xong AuthRepository.registerFcmToken() ghi lại).
 * - onMessageReceived: hiện thông báo qua kênh "group". Khi app ở nền, thông báo dạng notification do hệ thống
 *   tự hiện qua kênh mặc định khai báo trong Manifest.
 */
class TripMateMessagingService : FirebaseMessagingService() {
    private val container get() = (application as TripMateApplication).container

    
    override fun onNewToken(token: String) {
        container.appScope.launch { container.authRepository.registerFcmToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data[KEY_TITLE] ?: return
        val body = message.notification?.body ?: message.data[KEY_BODY].orEmpty()
        if (!canNotify()) return

        val open =
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent =
            PendingIntent.getActivity(
                this,
                0,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(this, TripMateApplication.CHANNEL_GROUP)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build()
        // Mỗi thông báo một id để không đè nhau; messageId do FCM cấp.
        val id = (message.messageId ?: "${System.nanoTime()}").hashCode()
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
    }

    /** Android 13+: chỉ hiện khi đã được cấp POST_NOTIFICATIONS (Mục 8.3); app không xin quyền ở đây. */
    private fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(this).areNotificationsEnabled()
    }

    private companion object {
        // Khóa data do Cloud Functions gửi (P7 phải khớp).
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
    }
}
