package vn.udn.ute.tripmate.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.utils.AlarmScheduler

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?
    ) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreAlarms(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "Không thể khôi phục báo thức sau khi khởi động lại", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun restoreAlarms(context: Context) {
        val database = DatabaseProvider.getDatabase(context)
        val tripsDao = database.tripsDao()
        val now = System.currentTimeMillis()
        val alarms = database.tripAlarmsDao().getEnabledAlarmsFrom(PrepRepository.startOfDayMillis(now))
        val tripTitles = HashMap<Long, String>()

        for (alarm in alarms) {
            val triggerAtMillis = PrepRepository.triggerAtMillis(alarm.alarmDate, alarm.wakeUpTimeMin)
            if (triggerAtMillis <= now) continue

            try {
                val tripTitle =
                    tripTitles.getOrPut(alarm.tripId) {
                        tripsDao.getTripById(alarm.tripId)?.title.orEmpty()
                    }
                AlarmScheduler.schedule(
                    context = context,
                    alarmId = alarm.alarmId,
                    triggerAtMillis = triggerAtMillis,
                    tripTitle = tripTitle,
                    firstActivityTitle = alarm.firstActivityTitle,
                    wakeUpTimeStr = PrepRepository.formatTime(alarm.wakeUpTimeMin)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Không thể đặt lại báo thức ${alarm.alarmId}", e)
            }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
