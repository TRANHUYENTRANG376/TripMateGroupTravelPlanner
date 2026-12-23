package vn.udn.ute.tripmate

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.appcompat.app.AppCompatDelegate
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import vn.udn.ute.tripmate.data.remote.firestore.FirestoreAvatarFetcher
import vn.udn.ute.tripmate.di.AppContainer
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.viewmodel.AppViewModelFactory

class TripMateApplication :
    Application(),
    ImageLoaderFactory {
    lateinit var container: AppContainer
        private set
    lateinit var viewModelFactory: AppViewModelFactory
        private set

    override fun onCreate() {
        super.onCreate()
        // Firebase được google-services tự khởi tạo. Chỉ làm việc nhẹ ở đây (Mục 12.8).
        BuildTypeSetup.install(this) // App Check, Crashlytics, StrictMode theo bản debug/release (Mục 12.6, 12.8)
        applySavedNightMode()
        createNotificationChannels()
        container = AppContainer(this)
        viewModelFactory = AppViewModelFactory(container)
    }

    /** ImageLoader Coil dùng chung (K-10): imageView.load và context.imageLoader đều lấy từ đây, tạo khi cần. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader
            .Builder(this)
            .components { add(FirestoreAvatarFetcher.Factory { container.db }) }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(IMAGE_MEMORY_PERCENT).build() }
            .diskCache {
                DiskCache
                    .Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(IMAGE_DISK_BYTES)
                    .build()
            }.build()

    /** Dark Mode đã chọn ở Cài đặt được áp dụng lại mỗi lần mở app; chưa chọn bao giờ thì theo hệ thống. */
    private fun applySavedNightMode() {
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        if (!prefs.contains(Constants.PREF_DARK_MODE)) return
        val mode =
            if (prefs.getBoolean(Constants.PREF_DARK_MODE, false)) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Kênh "alarm" theo DAC_TA_V7 Mục 2.3 quy tắc 8 (báo cáo dùng AlarmReceiver.CHANNEL_ID).
        val alarm =
            NotificationChannel(
                Constants.NOTIFICATION_CHANNEL_ALARM,
                "Báo thức chuyến đi",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Nhắc giờ dậy và xuất phát cho từng ngày của chuyến đi"
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        val group =
            NotificationChannel(
                CHANNEL_GROUP,
                "Thông báo nhóm",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        manager.createNotificationChannels(listOf(alarm, group))
    }

    companion object {
        const val CHANNEL_GROUP = "group"
        private const val IMAGE_MEMORY_PERCENT = 0.25
        private const val IMAGE_DISK_BYTES = 50L * 1024 * 1024
    }
}
