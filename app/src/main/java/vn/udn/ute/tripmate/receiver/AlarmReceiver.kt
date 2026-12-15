package vn.udn.ute.tripmate.receiver

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.utils.Constants

/**
 * Báo thức kêu (BAO_CAO Mục 4.6, DAC_TA_V7 K-05): chỉ dựng thông báo rồi kết thúc, không truy vấn mạng.
 * Kênh "alarm" (Constants.NOTIFICATION_CHANNEL_ALARM) do TripMateApplication tạo sẵn.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_TRIP_ALARM) return
        // Định danh nằm ở data URI tripmate://alarm/{tripId}/{alarmId}
        val alarmId = intent.data?.lastPathSegment ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val tripTitle = intent.getStringExtra(EXTRA_TRIP_TITLE).orEmpty()
        val firstActivity = intent.getStringExtra(EXTRA_FIRST_ACTIVITY_TITLE).orEmpty()
        val wakeTime = intent.getStringExtra(EXTRA_WAKE_UP_TIME_STR).orEmpty()

        val title = if (tripTitle.isNotBlank()) "Đến giờ dậy – $tripTitle" else "Đến giờ dậy rồi!"
        val text =
            buildString {
                if (wakeTime.isNotBlank()) append("Báo thức $wakeTime. ")
                if (firstActivity.isNotBlank()) append("Hoạt động đầu tiên: $firstActivity")
            }.trim().ifEmpty { "Đã đến giờ chuẩn bị cho chuyến đi." }

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val content =
            launch?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(content)
                .build()
        try {
            NotificationManagerCompat.from(context).notify(alarmId.hashCode(), notification)
        } catch (_: SecurityException) {
            // Quyền thông báo bị thu hồi giữa chừng: bỏ qua, không crash.
        }
    }

    companion object {
        const val ACTION_TRIP_ALARM = "vn.udn.ute.tripmate.action.TRIP_ALARM"
        const val EXTRA_TRIP_TITLE = "extra_trip_title"
        const val EXTRA_FIRST_ACTIVITY_TITLE = "extra_first_activity_title"
        const val EXTRA_WAKE_UP_TIME_STR = "extra_wake_up_time_str"
        const val CHANNEL_ID = Constants.NOTIFICATION_CHANNEL_ALARM
    }
}
