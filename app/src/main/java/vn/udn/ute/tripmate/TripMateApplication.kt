package vn.udn.ute.tripmate

import android.app.Application
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.data.session.SessionManager
import vn.udn.ute.tripmate.viewmodel.AppViewModelFactory

class TripMateApplication : Application() {

    lateinit var appViewModelFactory: AppViewModelFactory
        private set

    override fun onCreate() {
        super.onCreate()

        val database = DatabaseProvider.getDatabase(this)

        val tripRepository = TripRepository(
            database.tripsDao()
        )

        val sessionManager = SessionManager(this)

        val userId = sessionManager.layUserId()

        appViewModelFactory = AppViewModelFactory(
            tripRepository = tripRepository,
            userId = userId
        )
    }
}
