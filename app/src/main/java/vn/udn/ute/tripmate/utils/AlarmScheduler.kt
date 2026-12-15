package vn.udn.ute.tripmate.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import vn.udn.ute.tripmate.receiver.AlarmReceiver

/**
 * Hẹn và hủy báo thức (BAO_CAO Mục 4.6, DAC_TA_V7 Mục 12.4 K-08).
 * PendingIntent định danh bằng data URI tripmate://alarm/{tripId}/{alarmId}, requestCode luôn 0:
 * không dùng requestCode hay hashCode của ID.
 */
object AlarmScheduler {
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return alarmManager(context)?.canScheduleExactAlarms() == true
    }

    fun buildRequestExactAlarmIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    /** tripmate://alarm/{tripId}/{alarmId}: hai báo thức khác nhau luôn cho hai Intent khác nhau. */
    fun alarmUri(
        tripId: String,
        alarmId: String,
    ): Uri = Uri.parse("tripmate://alarm/$tripId/$alarmId")

    /** @return true nếu đặt chính xác (setAlarmClock); false nếu phải dùng phương án thay thế (có thể lệch vài phút). */
    fun schedule(
        context: Context,
        tripId: String,
        alarmId: String,
        triggerAtMillis: Long,
        tripTitle: String,
        firstActivityTitle: String,
        wakeUpTimeStr: String,
    ): Boolean {
        val manager = alarmManager(context) ?: return false
        val intent =
            buildIntent(context, tripId, alarmId).apply {
                putExtra(AlarmReceiver.EXTRA_TRIP_TITLE, tripTitle)
                putExtra(AlarmReceiver.EXTRA_FIRST_ACTIVITY_TITLE, firstActivityTitle)
                putExtra(AlarmReceiver.EXTRA_WAKE_UP_TIME_STR, wakeUpTimeStr)
            }
        val pending = PendingIntent.getBroadcast(context, 0, intent, FLAGS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            return false
        }
        return try {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, buildShowIntent(context)), pending)
            true
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            false
        }
    }

    /** Hủy dùng đúng Intent (cùng action, data, class) đã dùng khi hẹn. */
    fun cancel(
        context: Context,
        tripId: String,
        alarmId: String,
    ) {
        val manager = alarmManager(context) ?: return
        val pending = PendingIntent.getBroadcast(context, 0, buildIntent(context, tripId, alarmId), FLAGS)
        manager.cancel(pending)
        pending.cancel()
    }

    private fun buildIntent(
        context: Context,
        tripId: String,
        alarmId: String,
    ): Intent =
        Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIP_ALARM
            data = alarmUri(tripId, alarmId)
        }

    private fun buildShowIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, launch, FLAGS)
    }

    private fun alarmManager(context: Context): AlarmManager? = context.getSystemService(AlarmManager::class.java)
}
