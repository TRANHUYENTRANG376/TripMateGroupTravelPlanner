package vn.udn.ute.tripmate

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import vn.udn.ute.tripmate.di.AppContainer
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.viewmodel.AppViewModelFactory

class TripMateApplication : Application() {
    lateinit var container: AppContainer
        private set
    lateinit var viewModelFactory: AppViewModelFactory
        private set

    override fun onCreate() {
        super.onCreate()
        // Firebase được google-services tự khởi tạo. Chỉ làm việc nhẹ ở đây (Mục 12.8).
        BuildTypeSetup.install(this) // App Check, Crashlytics, StrictMode theo bản debug/release (Mục 12.6, 12.8)
        createNotificationChannels()
        container = AppContainer(this)
        viewModelFactory = AppViewModelFactory(container)
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Kênh "alarm" theo DAC_TA_V7 Mục 2.3 quy tắc 8 (báo cáo dùng AlarmReceiver.CHANNEL_ID).
        val alarm = NotificationChannel(
            Constants.NOTIFICATION_CHANNEL_ALARM, "Báo thức chuyến đi", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Nhắc giờ dậy và xuất phát cho từng ngày của chuyến đi"
            enableVibration(true)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        val group = NotificationChannel(
            CHANNEL_GROUP, "Thông báo nhóm", NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannels(listOf(alarm, group))
    }

    companion object {
        const val CHANNEL_GROUP = "group"
    }
}
