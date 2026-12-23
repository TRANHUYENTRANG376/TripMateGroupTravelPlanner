package vn.udn.ute.tripmate

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Cấu hình riêng bản debug (DAC_TA_V7 Mục 12.6, 12.8):
 * - App Check dùng debug provider cho máy phát triển và Emulator (token debug in ra Logcat, đăng ký trên Console).
 * - Tắt Crashlytics (chỉ thu thập bản release).
 * - StrictMode ghi log vi phạm chặn luồng chính và rò rỉ tài nguyên. LeakCanary tự cài khi có trong debugImplementation.
 */
internal object BuildTypeSetup {
    fun install(app: Application) {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
        requestLocalNetwork(app)
        runCatching { FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = false }
        runCatching {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        }
    }

    /**
     * Server SQL (sql-server/) và Firebase Emulator nằm trong mạng cục bộ. Từ Android 17 cần quyền
     * ACCESS_LOCAL_NETWORK, nếu không kết nối sẽ treo đến hết thời gian chờ. Chỉ bản debug xin quyền này.
     */
    private fun requestLocalNetwork(app: Application) {
        if (Build.VERSION.SDK_INT < LOCAL_NETWORK_SDK) return
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                private var asked = false

                override fun onActivityResumed(activity: Activity) {
                    if (asked || activity !is MainActivity) return
                    asked = true
                    if (activity.checkSelfPermission(LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED) {
                        activity.requestPermissions(arrayOf(LOCAL_NETWORK), REQUEST_LOCAL_NETWORK)
                    }
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val LOCAL_NETWORK_SDK = 37
    private const val REQUEST_LOCAL_NETWORK = 3000
}
