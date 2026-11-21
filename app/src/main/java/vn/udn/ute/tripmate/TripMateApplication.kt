package vn.udn.ute.tripmate

import android.app.Application
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TripMateApplication : Application() {

    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO
    )

    override fun onCreate() {
        super.onCreate()

        applicationScope.launch {
            DatabaseProvider
                .getDatabase(this@TripMateApplication)
                .openHelper
                .writableDatabase
        }
    }
}