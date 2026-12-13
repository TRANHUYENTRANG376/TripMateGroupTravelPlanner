package vn.udn.ute.tripmate.di

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import vn.udn.ute.tripmate.BuildConfig
import vn.udn.ute.tripmate.data.remote.RoutesApi
import vn.udn.ute.tripmate.data.remote.api.HttpClients
import vn.udn.ute.tripmate.data.remote.api.WeatherApi
import vn.udn.ute.tripmate.data.remote.functions.CloudFunctionsClient
import vn.udn.ute.tripmate.data.remote.storage.StorageUploader
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.utils.Constants

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val clock: Clock = Clock.system(ZoneId.of(Constants.TIME_ZONE_ID))

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val useEmulator = BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR
    private var emulatorDb: FirebaseFirestore? = null

    val auth: FirebaseAuth by lazy {
        FirebaseAuth.getInstance().apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_AUTH) }
    }

    @get:Synchronized
    val db: FirebaseFirestore
        get() = FirebaseFirestore.getInstance().also { instance ->
            if (useEmulator && instance !== emulatorDb) {
                instance.useEmulator(EMULATOR_HOST, PORT_FIRESTORE)
                emulatorDb = instance
            }
        }
    val storage: FirebaseStorage by lazy {
        FirebaseStorage.getInstance().apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_STORAGE) }
    }
    val functions: FirebaseFunctions by lazy {
        FirebaseFunctions.getInstance().apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_FUNCTIONS) }
    }
    val messaging: FirebaseMessaging by lazy { FirebaseMessaging.getInstance() }

    val httpClient by lazy { HttpClients.create() }
    val storageUploader by lazy { StorageUploader(appContext.contentResolver, storage) }
    val cloudFunctions by lazy { CloudFunctionsClient(functions) }
    val weatherApi by lazy { WeatherApi(httpClient, appContext.cacheDir, clock) }
    val routesApi by lazy {
        RoutesApi(BuildConfig.MAPS_API_KEY, httpClient, appContext.packageName, RoutesApi.signingCertSha1(appContext))
    }

    val authRepository by lazy { AuthRepository(auth, { db }, messaging) }
    val tripRepository by lazy { TripRepository(auth, { db }, appScope) }
    val prepRepository by lazy { PrepRepository(appContext, auth, { db }, clock) }
    val scheduleRepository by lazy { ScheduleRepository({ db }, prepRepository, appScope) }
    val placeRepository by lazy { PlaceRepository(auth, { db }) }
    val userRepository by lazy { UserRepository(auth, { db }, authRepository, storageUploader) }

    private companion object {
        const val EMULATOR_HOST = "10.0.2.2"
        const val PORT_AUTH = 9099
        const val PORT_FIRESTORE = 8080
        const val PORT_FUNCTIONS = 5001
        const val PORT_STORAGE = 9199
    }
}
