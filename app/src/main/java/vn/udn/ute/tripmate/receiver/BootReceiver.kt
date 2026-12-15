package vn.udn.ute.tripmate.receiver

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import vn.udn.ute.tripmate.worker.RescheduleAlarmsWorker

/**
 * Hẹn lại báo thức sau khởi động máy, cập nhật app, đổi giờ, đổi múi giờ hoặc đổi quyền báo thức chính xác
 * (DAC_TA_V7 K-05, Mục 12.4; BAO_CAO Mục 4.6). Receiver chỉ xếp RescheduleAlarmsWorker vào hàng đợi, không làm
 * việc nặng; WorkManager chỉ được lấy ở đây, khi cần (Mục 12.8). RESTORE_ACTIONS khớp 5 action trong AndroidManifest.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        if (intent?.action !in RESTORE_ACTIONS) return
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            RescheduleAlarmsWorker.UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RescheduleAlarmsWorker>().build(),
        )
    }

    private companion object {
        /** Khớp các action của BootReceiver trong AndroidManifest.xml. */
        val RESTORE_ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, // "android.intent.action.TIME_SET"
                Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )
    }
}
