package vn.udn.ute.tripmate.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import vn.udn.ute.tripmate.receiver.AlarmReceiver


object AlarmScheduler {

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


    fun schedule(
        context: Context,
        alarmId: Long,
        triggerAtMillis: Long,
        tripTitle: String,
        firstActivityTitle: String,
        wakeUpTimeStr: String
    ): Boolean {
        val manager = alarmManager(context) ?: return false

        val pendingIntent =
            PendingIntent.getBroadcast(
                context,
                alarmId.toInt(),
                buildIntent(context, alarmId).apply {
                    putExtra(AlarmReceiver.EXTRA_TRIP_TITLE, tripTitle)
                    putExtra(AlarmReceiver.EXTRA_FIRST_ACTIVITY_TITLE, firstActivityTitle)
                    putExtra(AlarmReceiver.EXTRA_WAKE_UP_TIME_STR, wakeUpTimeStr)
                },
                FLAGS
            )

        val needsFallback =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()
        if (needsFallback) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            return false
        }

        return try {
            manager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtMillis, buildShowIntent(context, alarmId)),
                pendingIntent
            )
            true
        } catch (_: SecurityException) {

            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            false
        }
    }


    fun cancel(
        context: Context,
        alarmId: Long
    ) {
        val manager = alarmManager(context) ?: return
        val pendingIntent =
            PendingIntent.getBroadcast(context, alarmId.toInt(), buildIntent(context, alarmId), FLAGS)
        manager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun alarmManager(context: Context): AlarmManager? = context.getSystemService(AlarmManager::class.java)

    private fun buildIntent(
        context: Context,
        alarmId: Long
    ): Intent =
        Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIP_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
        }

    private fun buildShowIntent(
        context: Context,
        alarmId: Long
    ): PendingIntent? {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, alarmId.toInt(), launchIntent, FLAGS)
    }
}
