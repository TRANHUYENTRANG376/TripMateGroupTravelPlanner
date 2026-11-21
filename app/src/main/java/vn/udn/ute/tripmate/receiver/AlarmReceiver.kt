package vn.udn.ute.tripmate.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
        if (alarmId < 0L) return


        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val tripTitle = intent.getStringExtra(EXTRA_TRIP_TITLE).orEmpty()
        val firstActivityTitle = intent.getStringExtra(EXTRA_FIRST_ACTIVITY_TITLE).orEmpty()
        val wakeUpTimeStr = intent.getStringExtra(EXTRA_WAKE_UP_TIME_STR).orEmpty()

        createChannelIfNeeded(context)

        val title = if (tripTitle.isNotBlank()) "Đến giờ dậy – $tripTitle" else "Đến giờ dậy rồi!"
        val text =
            buildString {
                if (wakeUpTimeStr.isNotBlank()) append("Báo thức $wakeUpTimeStr. ")
                if (firstActivityTitle.isNotBlank()) append("Hoạt động đầu tiên: $firstActivityTitle")
            }.trim().ifEmpty { "Đã đến giờ chuẩn bị cho chuyến đi." }

        val notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(buildContentIntent(context, alarmId.toInt()))
                .build()

        try {
            NotificationManagerCompat.from(context).notify(alarmId.toInt(), notification)
        } catch (_: SecurityException) {

        }
    }

    private fun buildContentIntent(
        context: Context,
        requestCode: Int
    ): PendingIntent? {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannelIfNeeded(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel =
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_DESCRIPTION
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_TRIP_ALARM = "vn.udn.ute.tripmate.action.TRIP_ALARM"

        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_TRIP_TITLE = "extra_trip_title"
        const val EXTRA_FIRST_ACTIVITY_TITLE = "extra_first_activity_title"
        const val EXTRA_WAKE_UP_TIME_STR = "extra_wake_up_time_str"

        const val CHANNEL_ID = "tripmate_trip_alarms"
        private const val CHANNEL_NAME = "Báo thức chuyến đi"
        private const val CHANNEL_DESCRIPTION = "Nhắc giờ dậy và xuất phát cho từng ngày của chuyến đi"
    }
}
