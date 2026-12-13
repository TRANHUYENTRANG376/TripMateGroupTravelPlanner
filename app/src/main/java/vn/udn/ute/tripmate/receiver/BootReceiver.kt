package vn.udn.ute.tripmate.receiver

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.utils.AlarmTime
import vn.udn.ute.tripmate.utils.AlarmScheduler


class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?
    ) {
        if (intent?.action !in RESTORE_ACTIONS) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreAlarms(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "Không thể khôi phục báo thức", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun restoreAlarms(context: Context) {
        val database = DatabaseProvider.getDatabase(context)
        val tripsDao = database.tripsDao()
        val now = System.currentTimeMillis()
        val startOfToday = Instant.ofEpochMilli(now).atZone(AlarmTime.VN_ZONE).toLocalDate()
            .atStartOfDay(AlarmTime.VN_ZONE).toInstant().toEpochMilli()
        val alarms = database.tripAlarmsDao().getEnabledAlarmsFrom(startOfToday)
        val tripTitles = HashMap<Long, String>()

        for (alarm in alarms) {
            val triggerAtMillis = AlarmTime.triggerAtMillis(alarm.alarmDate, alarm.wakeUpTimeMin)
            if (!AlarmTime.shouldSchedule(alarm.isEnabled, triggerAtMillis, now)) continue

            try {
                val tripTitle =
                    tripTitles.getOrPut(alarm.tripId) {
                        tripsDao.getTripById(alarm.tripId)?.title.orEmpty()
                    }
                AlarmScheduler.schedule(
                    context = context,
                    tripId = alarm.tripId.toString(),
                    alarmId = alarm.alarmId.toString(),
                    triggerAtMillis = triggerAtMillis,
                    tripTitle = tripTitle,
                    firstActivityTitle = alarm.firstActivityTitle,
                    wakeUpTimeStr = AlarmTime.formatTime(alarm.wakeUpTimeMin)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Không thể đặt lại báo thức ${alarm.alarmId}", e)
            }
        }
    }
    private companion object {
        const val TAG = "BootReceiver"


        val RESTORE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, // "android.intent.action.TIME_SET"
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
