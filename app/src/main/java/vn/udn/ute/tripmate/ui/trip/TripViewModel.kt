package vn.udn.ute.tripmate.ui.trip

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.remote.api.WeatherApi
import vn.udn.ute.tripmate.data.remote.api.WeatherNow
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.toStartOfDayTimestampVn
import vn.udn.ute.tripmate.data.remote.functions.CloudFunctionsClient
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.utils.FormValidator
import vn.udn.ute.tripmate.utils.ItineraryPlanner
import vn.udn.ute.tripmate.utils.TripStatus
import vn.udn.ute.tripmate.utils.effectiveStatus
import vn.udn.ute.tripmate.utils.toSearchKey
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Một dòng ở danh sách chuyến của Trang chủ: trạng thái hiển thị đã suy ra bằng effectiveStatus (Mục 12.3). */
data class TripListItem(
    val trip: Trip,
    val status: TripStatus,
)

enum class TripField { TITLE, DESTINATION, LODGING, BUDGET, MEMBER_COUNT, DATES }

/** Dữ liệu form Tạo/Sửa chuyến (frame 10, 14). Ngày giữ trong ViewModel để xoay màn không mất. */
data class TripFormState(
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val isSaving: Boolean = false,
    val fieldErrors: Map<TripField, Int> = emptyMap(),
)

/** Màn Đang tạo (frame 12): trạng thái lỗi có nút Thử lại (T-07). */
sealed interface GenerateState {
    data object Running : GenerateState

    data class Done(
        val activityCount: Int,
    ) : GenerateState

    data class Failed(
        @StringRes val messageRes: Int,
    ) : GenerateState
}

sealed interface TripEvent {
    data class Created(
        val tripId: String,
    ) : TripEvent

    data object Saved : TripEvent

    data object Cancelled : TripEvent

    data object Deleted : TripEvent

    /** deleteTrip từ chối vì còn số dư chưa tất toán: hỏi lần hai rồi gọi lại với confirmDataLoss (Mục 12.6). */
    data object DeleteNeedsConfirmation : TripEvent

    data class Failure(
        @StringRes val messageRes: Int,
    ) : TripEvent
}

/**
 * ViewModel cho 6 màn Trang chủ và Chuyến đi (DAC_TA_V7 Mục 6 frame 09 đến 14, T-07).
 * Mỗi Fragment có một instance riêng; màn cần một chuyến gọi bind(tripId).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TripViewModel(
    private val authRepository: AuthRepository,
    private val tripRepository: TripRepository,
    private val cloudFunctions: CloudFunctionsClient,
    private val placeRepository: PlaceRepository,
    private val weatherApi: WeatherApi,
    private val clock: Clock,
) : ViewModel() {
    private val events = Channel<TripEvent>(Channel.BUFFERED)
    val tripEvents: Flow<TripEvent> = events.receiveAsFlow()

    // ---------- Trang chủ (frame 09) ----------

    private val searchQuery = MutableStateFlow("")
    private val reloadTrips = MutableStateFlow(0)

    /** Chuyến của tôi (where memberIds array-contains uid) lọc theo tiền tố, debounce 300ms (T-07). */
    val tripsState: StateFlow<UiState<List<TripListItem>>> =
        reloadTrips
            .flatMapLatest {
                combine(
                    authRepository.authState().flatMapLatest { uid ->
                        if (uid == null) flowOf(emptyList()) else tripRepository.observeMyTrips(uid)
                    },
                    searchQuery.debounce(Constants.SEARCH_DEBOUNCE_MS).map { it.toSearchKey() }.onStart { emit("") },
                ) { trips, key ->
                    val today = LocalDate.now(clock)
                    val items =
                        trips
                            .filter { key.isEmpty() || it.matchesPrefix(key) }
                            .map { TripListItem(it, effectiveStatus(it.storedStatus, it.startDate, it.endDate, today)) }
                    if (items.isEmpty()) UiState.Empty else UiState.Success(items)
                }.catch<UiState<List<TripListItem>>> { emit(UiState.Error(MESSAGE_LOAD_TRIPS_FAILED)) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun searchTrips(keyword: String) {
        searchQuery.value = keyword
    }

    /** Nút Thử lại: dựng lại listener danh sách chuyến. */
    fun retryTrips() {
        reloadTrips.update { it + 1 }
    }

    /** Thành viên đang hoạt động của từng chuyến, cho avatar trên thẻ. Lỗi một chuyến thì chuyến đó không có avatar. */
    val homeMembers: StateFlow<Map<String, List<TripMember>>> =
        tripsState
            .map { state ->
                (state as? UiState.Success)
                    ?.data
                    ?.map { it.trip.id }
                    ?.sorted()
                    .orEmpty()
            }.distinctUntilChanged()
            .mapLatest { ids -> ids.associateWith { loadActiveMembers(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyMap())

    private suspend fun loadActiveMembers(tripId: String): List<TripMember> =
        try {
            withTimeoutOrNull(Constants.NETWORK_TIMEOUT_MS) { tripRepository.getMembers(tripId) }
                .orEmpty()
                .filter { it.isActive && it.joinStatus == JoinStatus.APPROVED }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashReporter.recordNonFatal(e)
            emptyList()
        }

    private val weatherTarget = MutableStateFlow<Trip?>(null)

    /** Gợi ý điểm đến & tìm kiếm địa điểm thật từ Firestore theo từ khóa ở Trang chủ. */
    val suggestions: StateFlow<List<Place>> =
        combine(
            weatherTarget.map { it?.destination }.distinctUntilChanged(),
            searchQuery.debounce(Constants.SEARCH_DEBOUNCE_MS).map { it.trim() }.onStart { emit("") }.distinctUntilChanged(),
        ) { destination, query -> destination to query }
            .flatMapLatest { (destination, query) ->
                flow {
                    val places =
                        if (query.isNotEmpty()) {
                            val prefixMatches = placeRepository.searchPlaces(query = query, destination = null)
                            if (prefixMatches.size >= SUGGESTION_LIMIT) {
                                prefixMatches
                            } else {
                                val key = query.toSearchKey()
                                val containsMatches =
                                    placeRepository.searchPlaces(query = "", destination = null)
                                        .filter { p ->
                                            p.searchKey.contains(key) ||
                                                p.name.toSearchKey().contains(key) ||
                                                p.address.toSearchKey().contains(key)
                                        }
                                (prefixMatches + containsMatches).distinctBy { it.id }
                            }
                        } else {
                            placeRepository.searchPlaces(query = "", destination = destination)
                        }
                    emit(places.sortedByDescending { it.ratingAvg }.take(SUGGESTION_LIMIT))
                }.catch { e ->
                    CrashReporter.recordNonFatal(e)
                    emit(emptyList())
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyList())

    /** Thời tiết theo tọa độ nơi lưu trú của chuyến đang chọn; chưa có tọa độ (0, 0) thì Empty. */
    val weatherState: StateFlow<UiState<WeatherNow>> =
        weatherTarget
            .flatMapLatest { trip ->
                if (trip == null || !trip.hasLodgingCoordinates()) {
                    flowOf(UiState.Empty)
                } else {
                    flow<UiState<WeatherNow>> {
                        emit(UiState.Loading)
                        emit(UiState.Success(weatherApi.current(trip.destination.toSearchKey(), trip.lodgingLat, trip.lodgingLng)))
                    }.catch { e ->
                        CrashReporter.recordNonFatal(e) // Mục 12.8: non-fatal cho lỗi thời tiết
                        emit(UiState.Error(MESSAGE_WEATHER_FAILED))
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Empty)

    fun showWeatherFor(trip: Trip?) {
        if (weatherTarget.value != trip) weatherTarget.value = trip
    }

    fun retryWeather() {
        val trip = weatherTarget.value
        weatherTarget.value = null
        weatherTarget.value = trip
    }

    // ---------- Một chuyến (frame 11, 12, 13, 14) ----------

    private val tripId = MutableStateFlow<String?>(null)
    private val reloadTrip = MutableStateFlow(0)

    fun bind(tripId: String) {
        this.tripId.value = tripId
    }

    /** Nút Thử lại ở trạng thái lỗi: dựng lại listener của chuyến. */
    fun retryTrip() {
        reloadTrip.update { it + 1 }
    }

    /** Chuyến theo thời gian thực; PERMISSION_DENIED (bị loại) do SessionViewModel xử lý, ở đây hiện lỗi. */
    val tripState: StateFlow<UiState<TripListItem>> =
        combine(tripId.filterNotNull(), reloadTrip) { id, _ -> id }
            .flatMapLatest { id ->
                tripRepository
                    .observeTrip(id)
                    .map<Trip?, UiState<TripListItem>> { trip ->
                        if (trip == null) {
                            UiState.Empty
                        } else {
                            UiState.Success(
                                TripListItem(trip, effectiveStatus(trip.storedStatus, trip.startDate, trip.endDate, LocalDate.now(clock))),
                            )
                        }
                    }.catch { emit(UiState.Error(MESSAGE_LOAD_TRIP_FAILED)) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val currentUid: String? get() = authRepository.currentUid

    // ---------- Form Tạo/Sửa chuyến (frame 10, 14) ----------

    private val _form = MutableStateFlow(TripFormState())
    val form: StateFlow<TripFormState> = _form.asStateFlow()

    fun setStartDate(date: LocalDate) {
        _form.update { state ->
            val end = state.endDate?.takeIf { isValidTripDateRange(date, it) }
            state.copy(startDate = date, endDate = end, fieldErrors = state.fieldErrors - TripField.DATES)
        }
    }

    fun setEndDate(date: LocalDate) {
        _form.update { it.copy(endDate = date, fieldErrors = it.fieldErrors - TripField.DATES) }
    }

    /** Nạp ngày của chuyến đang sửa vào form một lần. */
    fun prefillDates(
        start: LocalDate,
        end: LocalDate,
    ) {
        if (_form.value.startDate == null) _form.update { it.copy(startDate = start, endDate = end) }
    }

    fun clearFieldError(field: TripField) {
        if (field in _form.value.fieldErrors) _form.update { it.copy(fieldErrors = it.fieldErrors - field) }
    }

    /**
     * Frame 10: transaction ghi trips, tripCodes và thành viên Trưởng nhóm (TripRepository.createTrip).
     * lodgingLat/lodgingLng lưu 0.0: đặc tả chưa quy định cách chọn tọa độ.
     * TODO: thay khi nhóm chốt cách chọn nơi lưu trú.
     */
    fun createTrip(
        title: String,
        destination: String,
        lodgingName: String,
        budget: String,
        memberCount: String,
        paceLevel: PaceLevel,
        budgetTier: BudgetTier,
    ) {
        if (_form.value.isSaving) return
        val state = _form.value
        val totalBudget = FormValidator.parseAmount(budget)
        val expectedMembers = memberCount.trim().toIntOrNull() ?: 0
        val errors =
            buildMap {
                if (title.isBlank()) put(TripField.TITLE, R.string.trip_error_title_required)
                if (destination.isBlank()) put(TripField.DESTINATION, R.string.trip_error_destination_required)
                if (lodgingName.isBlank()) put(TripField.LODGING, R.string.trip_error_lodging_required)
                if (totalBudget <= 0L) put(TripField.BUDGET, R.string.trip_error_budget_invalid)
                if (expectedMembers <= 0) put(TripField.MEMBER_COUNT, R.string.trip_error_member_count_invalid)
                datesError(state)?.let { put(TripField.DATES, it) }
            }
        if (errors.isNotEmpty()) {
            _form.update { it.copy(fieldErrors = errors) }
            return
        }
        val start = state.startDate ?: return
        val end = state.endDate ?: return
        val draft =
            Trip(
                id = "",
                tripCode = "",
                title = title.trim(),
                destination = destination.trim(),
                lodgingName = lodgingName.trim(),
                lodgingLat = 0.0,
                lodgingLng = 0.0,
                expectedMemberCount = expectedMembers,
                totalBudget = totalBudget,
                startDate = start,
                endDate = end,
                paceLevel = paceLevel,
                budgetTier = budgetTier,
                preferredTopics = emptyList(),
                coverImageUrl = null,
                storedStatus = TripStatus.PLANNING,
                createdBy = "",
                memberIds = emptyList(),
            )
        _form.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val event =
                runNetwork {
                    val uid = authRepository.currentUid ?: throw IllegalStateException("Chưa đăng nhập")
                    val nickname =
                        withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                            authRepository.observeUser(uid).first()?.fullName
                        }?.takeIf { it.isNotBlank() } ?: DEFAULT_LEADER_NICKNAME
                    TripEvent.Created(tripRepository.createTrip(draft, nickname))
                }
            _form.update { it.copy(isSaving = false) }
            events.send(event)
        }
    }

    /** Frame 14: Trưởng nhóm sửa; không chờ lệnh ghi (Mục 12.2), lỗi phát qua WriteEvents. */
    fun updateTrip(
        tripId: String,
        title: String,
        destination: String,
        lodgingName: String,
        budget: String,
    ) {
        val state = _form.value
        val totalBudget = FormValidator.parseAmount(budget)
        val errors =
            buildMap {
                if (title.isBlank()) put(TripField.TITLE, R.string.trip_error_title_required)
                if (destination.isBlank()) put(TripField.DESTINATION, R.string.trip_error_destination_required)
                if (lodgingName.isBlank()) put(TripField.LODGING, R.string.trip_error_lodging_required)
                if (totalBudget <= 0L) put(TripField.BUDGET, R.string.trip_error_budget_invalid)
                datesError(state)?.let { put(TripField.DATES, it) }
            }
        if (errors.isNotEmpty()) {
            _form.update { it.copy(fieldErrors = errors) }
            return
        }
        val start = state.startDate ?: return
        val end = state.endDate ?: return
        tripRepository.updateTrip(
            tripId,
            mapOf(
                "title" to title.trim(),
                FirestorePaths.FIELD_DESTINATION to destination.trim(),
                "lodgingName" to lodgingName.trim(),
                "totalBudget" to totalBudget,
                FirestorePaths.FIELD_START_DATE to start.toStartOfDayTimestampVn(),
                "endDate" to end.toStartOfDayTimestampVn(),
            ),
        )
        events.trySend(TripEvent.Saved)
    }

    /** Soft Delete: status = CANCELLED (Mục 5.3). */
    fun cancelTrip(tripId: String) {
        tripRepository.cancelTrip(tripId)
        events.trySend(TripEvent.Cancelled)
    }

    /** Hard Delete qua Cloud Function deleteTrip; lần đầu confirmDataLoss = false (Mục 12.6). */
    fun deleteTrip(
        tripId: String,
        confirmDataLoss: Boolean,
    ) {
        if (_form.value.isSaving) return
        _form.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val event =
                try {
                    cloudFunctions.deleteTrip(tripId, confirmDataLoss)
                    TripEvent.Deleted
                } catch (e: FirebaseFunctionsException) {
                    if (e.code == FirebaseFunctionsException.Code.FAILED_PRECONDITION && !confirmDataLoss) {
                        TripEvent.DeleteNeedsConfirmation
                    } else {
                        TripEvent.Failure(e.toMessageRes())
                    }
                } catch (e: TimeoutCancellationException) {
                    TripEvent.Failure(R.string.error_network_required)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    TripEvent.Failure(e.toMessageRes())
                }
            _form.update { it.copy(isSaving = false) }
            events.send(event)
        }
    }

    // ---------- Sở thích và Đang tạo (frame 11, 12) ----------

    /** Frame 11: lưu chủ đề vào trips.preferredTopics (Trưởng nhóm), không chờ lệnh ghi. */
    fun savePreferredTopics(
        tripId: String,
        topics: List<String>,
    ) {
        tripRepository.updateTrip(tripId, mapOf("preferredTopics" to topics))
    }

    fun savePreferences(
        tripId: String,
        topics: List<String>,
        paceLevel: PaceLevel?,
        budgetTier: BudgetTier?,
    ) {
        val fields = mutableMapOf<String, Any>("preferredTopics" to topics)
        paceLevel?.let { fields["paceLevel"] = it.name }
        budgetTier?.let { fields["budgetTier"] = it.name }
        tripRepository.updateTrip(tripId, fields)
    }

    /** Điểm đến gợi ý lấy từ các địa điểm thật trên Firestore (nhiều địa điểm nhất trước), không hardcode. */
    val popularDestinations: StateFlow<List<String>> =
        flow {
            val names =
                placeRepository
                    .searchPlaces(query = "", destination = null)
                    .map { it.destination.trim() }
                    .filter { it.isNotEmpty() }
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .take(POPULAR_DESTINATION_LIMIT)
                    .map { it.key }
            emit(names)
        }.catch { e ->
            CrashReporter.recordNonFatal(e)
            emit(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyList())

    private val _generateState = MutableStateFlow<GenerateState?>(null)
    val generateState: StateFlow<GenerateState?> = _generateState.asStateFlow()

    /**
     * Frame 12: lập lịch trình rồi ghi activities bằng một batch (TripRepository).
     * Chỉ chạy một lần cho mỗi ViewModel (xoay màn không gọi lại); Thử lại gọi lần nữa sau khi lỗi.
     *
     * CHẾ ĐỘ SPARK (S4): dùng ItineraryPlanner trong app thay Cloud Function generateItinerary + LLM
     * (Function giữ lại, chưa triển khai). Không có khóa LLM trong app. Địa điểm yêu thích của điểm đến, bù bằng
     * places theo điểm đến (tối đa Constants.PLACE_SEARCH_LIMIT); không còn giới hạn 5 lần mỗi ngày vì bộ đếm
     * aiGenerateCount do Function giữ.
     */
    fun generateItinerary(
        tripId: String,
        topics: List<String>,
    ) {
        if (_generateState.value is GenerateState.Running || _generateState.value is GenerateState.Done) return
        _generateState.value = GenerateState.Running
        viewModelScope.launch {
            _generateState.value =
                try {
                    val trip =
                        withTimeout(Constants.NETWORK_TIMEOUT_MS) {
                            tripRepository.observeTrip(tripId).first()
                        } ?: throw IllegalStateException("Không tìm thấy chuyến đi")
                    val found = placeRepository.searchPlaces(query = "", destination = trip.destination)
                    // Không đọc được yêu thích (mất mạng, chưa lưu gì) thì vẫn lập lịch từ kết quả tìm kiếm.
                    val favorites =
                        runCatching {
                            withTimeoutOrNull(Constants.NETWORK_TIMEOUT_MS) { placeRepository.observeFavoritePlaces().firstOrNull() }
                        }.getOrNull().orEmpty()
                    val places =
                        ItineraryPlanner.candidates(
                            found,
                            favorites,
                            PlaceRepository.destinationVariants(trip.destination),
                        )
                    val days = ChronoUnit.DAYS.between(trip.startDate, trip.endDate).toInt() + 1
                    val items =
                        ItineraryPlanner.plan(
                            days = days,
                            places = places,
                            pace = trip.paceLevel,
                            budget = trip.budgetTier,
                            topics =
                                topics.mapNotNullTo(mutableSetOf()) { name ->
                                    PlaceCategory.entries.firstOrNull { it.name == name }
                                },
                            favoriteIds = favorites.mapTo(mutableSetOf()) { it.id },
                        )
                    val saved = tripRepository.saveGeneratedActivities(tripId, items, maxDayIndex = days)
                    when {
                        saved > 0 -> GenerateState.Done(saved)
                        places.isEmpty() -> GenerateState.Failed(R.string.trip_generate_no_places)
                        else -> GenerateState.Failed(R.string.trip_generate_empty)
                    }
                } catch (e: TimeoutCancellationException) {
                    GenerateState.Failed(R.string.error_network_required)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    GenerateState.Failed(e.toMessageRes())
                }
        }
    }

    fun retryGenerate(
        tripId: String,
        topics: List<String>,
    ) {
        if (_generateState.value is GenerateState.Failed) {
            _generateState.value = null
            generateItinerary(tripId, topics)
        }
    }

    // ---------- Tiện ích ----------

    private fun datesError(state: TripFormState): Int? =
        when {
            state.startDate == null || state.endDate == null -> R.string.trip_error_dates_required
            !isValidTripDateRange(state.startDate, state.endDate) -> R.string.trip_error_dates_order
            else -> null
        }

    private suspend fun runNetwork(block: suspend () -> TripEvent): TripEvent =
        try {
            block()
        } catch (e: TimeoutCancellationException) {
            TripEvent.Failure(R.string.error_network_required)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TripEvent.Failure(e.toMessageRes())
        }

    @StringRes
    private fun Exception.toMessageRes(): Int =
        when {
            this is FirebaseNetworkException -> R.string.error_network_required
            this is FirebaseFunctionsException && code == FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
                R.string.trip_error_quota_exceeded
            this is FirebaseFunctionsException && code == FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                R.string.trip_error_leader_only
            this is FirebaseFunctionsException && code == FirebaseFunctionsException.Code.UNAVAILABLE ->
                R.string.error_network_required
            else -> R.string.trip_error_generic
        }

    private fun Trip.matchesPrefix(key: String): Boolean =
        listOf(title, destination).any { text ->
            val searchKey = text.toSearchKey()
            searchKey.startsWith(key) || searchKey.split(' ').any { it.startsWith(key) }
        }

    private fun Trip.hasLodgingCoordinates(): Boolean = lodgingLat != 0.0 || lodgingLng != 0.0

    private companion object {
        const val DEFAULT_LEADER_NICKNAME = "Trưởng nhóm"
        const val MESSAGE_LOAD_TRIPS_FAILED = "Không tải được danh sách chuyến đi"
        const val MESSAGE_LOAD_TRIP_FAILED = "Không tải được chuyến đi"
        private const val SUGGESTION_LIMIT = 8
        private const val POPULAR_DESTINATION_LIMIT = 6
        const val MESSAGE_WEATHER_FAILED = "Không tải được thời tiết"
    }
}
