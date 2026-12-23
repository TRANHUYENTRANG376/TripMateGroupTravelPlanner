package vn.udn.ute.tripmate.di

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import vn.udn.ute.tripmate.BuildConfig
import vn.udn.ute.tripmate.data.remote.RoutesApi
import vn.udn.ute.tripmate.data.remote.api.HttpClients
import vn.udn.ute.tripmate.data.remote.api.WeatherApi
import vn.udn.ute.tripmate.data.remote.functions.CloudFunctionsClient
import vn.udn.ute.tripmate.data.remote.sql.SqlApi
import vn.udn.ute.tripmate.data.remote.storage.StorageUploader
import vn.udn.ute.tripmate.data.repository.AppConfigRepository
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.ExpenseRepository
import vn.udn.ute.tripmate.data.repository.NoticeDataSource
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import vn.udn.ute.tripmate.data.repository.PollRepository
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.data.repository.RoutesDiskCache
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.data.repository.SqlStatsRepository
import vn.udn.ute.tripmate.data.repository.TripMemberDataSource
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.worker.ReceiptUploadQueue
import java.io.File
import java.time.Clock
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class AppContainer(
    context: Context,
) {
    val appContext: Context = context.applicationContext
    val clock: Clock = Clock.system(ZoneId.of(Constants.TIME_ZONE_ID))

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val useEmulator = BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR
    private var emulatorDb: FirebaseFirestore? = null

    /**
     * Bản debug chạy với Emulator dùng một FirebaseApp riêng có projectId "demo-tripmate": mọi yêu cầu Auth/Firestore
     * chỉ đi tới emulator ở 10.0.2.2 và không bao giờ mang projectId của dự án thật. Bản release luôn dùng app mặc định.
     */
    private val firebaseApp: FirebaseApp by lazy {
        if (!useEmulator) {
            FirebaseApp.getInstance()
        } else {
            FirebaseApp.getApps(appContext).firstOrNull { it.name == EMULATOR_APP_NAME }
                ?: FirebaseApp.initializeApp(
                    appContext,
                    FirebaseOptions.Builder(FirebaseApp.getInstance().options).setProjectId(EMULATOR_PROJECT_ID).build(),
                    EMULATOR_APP_NAME,
                )
        }
    }

    val auth: FirebaseAuth by lazy {
        FirebaseAuth.getInstance(firebaseApp).apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_AUTH) }
    }

    @get:Synchronized
    val db: FirebaseFirestore
        get() =
            FirebaseFirestore.getInstance(firebaseApp).also { instance ->
                if (useEmulator && instance !== emulatorDb) {
                    instance.useEmulator(EMULATOR_HOST, PORT_FIRESTORE)
                    emulatorDb = instance
                }
            }
    val storage: FirebaseStorage by lazy {
        FirebaseStorage.getInstance(firebaseApp).apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_STORAGE) }
    }
    val functions: FirebaseFunctions by lazy {
        FirebaseFunctions.getInstance(firebaseApp).apply { if (useEmulator) useEmulator(EMULATOR_HOST, PORT_FUNCTIONS) }
    }
    val messaging: FirebaseMessaging by lazy { FirebaseMessaging.getInstance() }

    val httpClient by lazy { HttpClients.create() }
    val storageUploader by lazy { StorageUploader(appContext.contentResolver, storage) }
    val cloudFunctions by lazy { CloudFunctionsClient(functions) }
    val weatherApi by lazy { WeatherApi(httpClient, appContext.cacheDir, clock) }
    val routesApi by lazy {
        RoutesApi(BuildConfig.MAPS_API_KEY, httpClient, appContext.packageName, RoutesApi.signingCertSha1(appContext))
    }

    val routesDiskCache by lazy { RoutesDiskCache(File(appContext.cacheDir, "routes"), clock) }

    val authRepository by lazy { AuthRepository(auth, { db }, messaging) }
    val tripRepository by lazy { TripRepository(auth, { db }, appScope) }
    val prepRepository by lazy { PrepRepository(appContext, auth, { db }, clock) }
    val scheduleRepository by lazy { ScheduleRepository({ db }, prepRepository, appScope) }
    val placeRepository by lazy { PlaceRepository(auth, { db }) }
    val userRepository by lazy { UserRepository(auth, { db }, authRepository, storageUploader, appContext.contentResolver) }
    val expenseRepository by lazy { ExpenseRepository(auth, { db }, tripRepository, storageUploader) }
    val noticeDataSource by lazy { NoticeDataSource(auth, { db }, tripRepository) }
    val appConfigRepository by lazy { AppConfigRepository { db } }
    val tripMemberDataSource by lazy { TripMemberDataSource(auth, { db }, tripRepository, appConfigRepository) }
    val pollRepository by lazy { PollRepository(auth, { db }) }
    val receiptUploadQueue by lazy { ReceiptUploadQueue(appContext) }

    // Bản sao SQL (sql-server/): phần phụ, server tắt thì các màn liên quan tự ẩn.
    val sqlStatsRepository by lazy {
        SqlStatsRepository(
            SqlApi.create(BuildConfig.SQL_API_BASE_URL) {
                auth.currentUser?.let { user ->
                    runCatching { Tasks.await(user.getIdToken(false), TOKEN_TIMEOUT_S, TimeUnit.SECONDS).token }.getOrNull()
                }
            },
        )
    }

    private companion object {
        const val TOKEN_TIMEOUT_S = 3L
        const val EMULATOR_HOST = "10.0.2.2"
        const val EMULATOR_APP_NAME = "tripmate-emulator"
        const val EMULATOR_PROJECT_ID = "demo-tripmate"
        const val PORT_AUTH = 9099
        const val PORT_FIRESTORE = 8080
        const val PORT_FUNCTIONS = 5001
        const val PORT_STORAGE = 9199
    }
}
