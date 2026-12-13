package vn.udn.ute.tripmate

import android.app.Application
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Cấu hình riêng bản release (DAC_TA_V7 Mục 12.6): App Check dùng Play Integrity.
 * Enforcement trên Console chỉ bật khi mọi máy test đã ổn. Crashlytics thu thập mặc định.
 */
internal object BuildTypeSetup {
    fun install(app: Application) {
        runCatching {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        }
    }
}
