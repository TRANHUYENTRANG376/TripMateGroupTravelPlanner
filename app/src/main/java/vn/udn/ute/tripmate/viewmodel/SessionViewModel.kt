package vn.udn.ute.tripmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.utils.TripStatus
import vn.udn.ute.tripmate.utils.appPreferences
import vn.udn.ute.tripmate.utils.effectiveStatus
import vn.udn.ute.tripmate.worker.ReceiptUploadQueue
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Phiên dùng chung cho mọi màn (by activityViewModels()): người dùng hiện tại, chuyến đang chọn,
 * vai trò trong chuyến (DAC_TA_V7 Mục 3.1, 3.2, 3.3, 12.2; BAO_CAO Mục 4.3).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModel(
    context: Context,
    private val authRepository: AuthRepository,
    private val tripRepository: TripRepository,
    private val prepRepository: PrepRepository,
    private val receiptUploadQueue: ReceiptUploadQueue,
    private val clock: Clock,
) : ViewModel() {
    private val prefs = context.appPreferences()

    private val _currentTripId =
        MutableStateFlow(
            runCatching { prefs.getString(Constants.PREF_ACTIVE_TRIP_ID, null) }.getOrNull(),
        )
    val currentTripId: StateFlow<String?> = _currentTripId.asStateFlow()

    /** Sự kiện một lần: "Bạn không còn trong chuyến này" (bị loại, chuyến bị xóa). */
    private val _lostAccess = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val lostAccess: SharedFlow<Unit> = _lostAccess.asSharedFlow()

    val uid: String? get() = authRepository.currentUid

    private val authUid: StateFlow<String?> =
        authRepository
            .authState()
            .stateIn(viewModelScope, SharingStarted.Eagerly, authRepository.currentUid)

    /** Hồ sơ users/{uid}; null khi chưa đăng nhập. */
    val currentUser: StateFlow<UserProfile?> =
        authUid
            .flatMapLatest { uid ->
                if (uid == null) flowOf(null) else authRepository.observeUser(uid).catch { emit(null) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    /** Chuyến đang chọn; PERMISSION_DENIED (bị loại, chuyến bị xóa) thì về Trang chủ, không crash (Mục 12.2). */
    val currentTrip: StateFlow<Trip?> =
        currentTripId
            .flatMapLatest { tripId ->
                if (tripId == null) {
                    flowOf(null)
                } else {
                    tripRepository.observeTrip(tripId).catch { e ->
                        handleTripError(e)
                        emit(null)
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    /** Vai trò trong chuyến đang chọn; null khi chưa được duyệt hoặc đã rời nhóm. */
    val currentRole: StateFlow<MemberRole?> =
        combine(authUid, currentTripId) { uid, tripId -> uid to tripId }
            .flatMapLatest { (uid, tripId) ->
                if (uid == null || tripId == null) {
                    flowOf(null)
                } else {
                    tripRepository
                        .observeMember(tripId, uid)
                        .map { member -> member?.takeIf { it.isActive && it.joinStatus == JoinStatus.APPROVED }?.role }
                        .catch { e ->
                            handleTripError(e)
                            emit(null)
                        }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    init {
        // Crashlytics: chỉ uid và tripId đã băm (Mục 12.8)
        viewModelScope.launch { authUid.collect(CrashReporter::setUser) }
        viewModelScope.launch { _currentTripId.collect(CrashReporter::setTrip) }
        // Ngày chuyến đổi (kể cả từ máy khác, hoặc khi app đang đóng) thì đồng bộ lại báo thức.
        viewModelScope.launch {
            authUid.collectLatest { uid ->
                if (uid == null) return@collectLatest
                tripRepository
                    .observeMyTrips(uid)
                    .catch { e -> CrashReporter.recordNonFatal(e) }
                    .collect { trips -> trips.forEach { resyncAlarmsIfDatesChanged(uid, it) } }
            }
        }
        // Chưa có last_active_trip_id thì chọn chuyến chưa hủy gần hôm nay nhất (Mục 3.1).
        viewModelScope.launch {
            authUid.filterNotNull().collectLatest { uid ->
                if (_currentTripId.value != null) return@collectLatest
                val trips =
                    runCatching { tripRepository.observeMyTrips(uid).first() }.getOrNull()
                        ?: return@collectLatest
                pickDefaultTrip(trips, LocalDate.now(clock))?.let { selectTrip(it.id) }
            }
        }
    }

    /** Chỉ ghi nhớ ngày chuyến khi đồng bộ thành công, nên mất mạng thì lần sau thử lại. */
    private suspend fun resyncAlarmsIfDatesChanged(
        uid: String,
        trip: Trip,
    ) {
        val key = "$PREF_ALARM_DATES${uid}_${trip.id}"
        val dates = "${trip.startDate}|${trip.endDate}"
        val saved = runCatching { prefs.getString(key, null) }.getOrNull()
        if (saved == dates) return
        val previousStart = saved?.substringBefore('|')?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        runCatching { prepRepository.syncAfterDatesChanged(trip.id, previousStart) }
            .onSuccess { prefs.edit().putString(key, dates).apply() }
            .onFailure { if (it is CancellationException) throw it else CrashReporter.recordNonFatal(it) }
    }

    fun selectTrip(tripId: String?) {
        _currentTripId.value = tripId
        runCatching { prefs.edit().putString(Constants.PREF_ACTIVE_TRIP_ID, tripId).apply() }
    }

    /** Fragment gọi khi snapshot listener trả PERMISSION_DENIED: không crash, về Trang chủ. */
    fun onTripAccessLost() {
        selectTrip(null)
        _lostAccess.tryEmit(Unit)
    }

    /**
     * Đăng xuất theo Mục 12.3: xóa chuyến đang chọn, hủy báo thức và ảnh hóa đơn đang chờ tải (không để tải lên
     * dưới tài khoản đăng nhập sau), rồi AuthRepository gỡ token FCM, signOut, terminate() và clearPersistence().
     */
    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            selectTrip(null)
            uid?.let { u -> runCatching { prepRepository.cancelAllAlarmsOfUser(u) }.onFailure(CrashReporter::recordNonFatal) }
            runCatching { receiptUploadQueue.cancelAll() }.onFailure(CrashReporter::recordNonFatal)
            runCatching { authRepository.signOut() }
            onDone()
        }
    }

    private fun handleTripError(e: Throwable) {
        if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            onTripAccessLost()
        }
    }

    companion object {
        private const val PREF_ALARM_DATES = "alarm_dates_"

        /**
         * Hàm thuần: chuyến chưa hủy có khoảng ngày gần hôm nay nhất (đang diễn ra = 0 ngày);
         * bằng nhau thì ưu tiên chuyến sắp tới.
         */
        internal fun pickDefaultTrip(
            trips: List<Trip>,
            today: LocalDate,
        ): Trip? =
            trips
                .filter { it.storedStatus != TripStatus.CANCELLED }
                .minWithOrNull(
                    compareBy<Trip> { distanceDays(it, today) }
                        .thenBy { if (effectiveStatus(it.storedStatus, it.startDate, it.endDate, today) == TripStatus.COMPLETED) 1 else 0 }
                        .thenBy { it.startDate },
                )

        private fun distanceDays(
            trip: Trip,
            today: LocalDate,
        ): Long =
            when {
                today.isBefore(trip.startDate) -> ChronoUnit.DAYS.between(today, trip.startDate)
                today.isAfter(trip.endDate) -> ChronoUnit.DAYS.between(trip.endDate, today)
                else -> 0L
            }
    }
}
