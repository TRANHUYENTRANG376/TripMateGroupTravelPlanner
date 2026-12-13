package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.data.repository.NewActivity
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.PlaceReview
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ScheduleViewModel(
    private val scheduleRepository: ScheduleRepository,
    private val placeRepository: PlaceRepository
) : ViewModel() {

    private val tripId = MutableStateFlow<String?>(null)
    private val _selectedDay = MutableStateFlow(1)
    val selectedDay: StateFlow<Int> = _selectedDay.asStateFlow()

    private val _messages = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: Flow<UiEvent> = merge(WriteEvents.events, _messages.asSharedFlow())

    private var lastDeleted: Activity? = null

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    fun selectDay(dayIndex: Int) {
        if (dayIndex >= 1) _selectedDay.value = dayIndex
    }

    val dayActivities: StateFlow<UiState<List<Activity>>> =
        combine(tripId, _selectedDay) { trip, day -> trip to day }
            .flatMapLatest { (trip, day) ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    scheduleRepository.observeDay(trip, day)
                        .map<List<Activity>, UiState<List<Activity>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun addPlaceToSelectedDay(place: Place, startTimeMin: Int, endTimeMin: Int): String? {
        val trip = tripId.value ?: return null
        val nextOrder = ((dayActivities.value as? UiState.Success)?.data?.maxOfOrNull { it.orderIndex } ?: 0) + 1
        return runSafely {
            scheduleRepository.addActivity(
                trip,
                NewActivity(
                    dayIndex = _selectedDay.value, orderIndex = nextOrder, placeId = place.id, title = place.name,
                    category = place.category.name, location = place.address,
                    lat = place.latitude, lng = place.longitude,
                    startTimeMin = startTimeMin, endTimeMin = endTimeMin,
                    costEstimate = place.ticketPrice
                )
            )
        }
    }

    fun updateActivityTime(activity: Activity, startTimeMin: Int, endTimeMin: Int) {
        val trip = tripId.value ?: return
        runSafely { scheduleRepository.updateActivityTime(trip, activity, startTimeMin, endTimeMin) }
    }

    fun setActivityStatus(activity: Activity, status: String) {
        val trip = tripId.value ?: return
        runSafely { scheduleRepository.updateActivityStatus(trip, activity.id, status) }
    }

    fun toggleCompleted(activity: Activity) =
        setActivityStatus(activity, if (activity.status == STATUS_COMPLETED) STATUS_PENDING else STATUS_COMPLETED)

    fun deleteActivity(activity: Activity) {
        val trip = tripId.value ?: return
        lastDeleted = activity
        runSafely { scheduleRepository.deleteActivity(trip, activity) }
    }

    fun undoDelete() {
        val trip = tripId.value ?: return
        val activity = lastDeleted ?: return
        lastDeleted = null
        runSafely { scheduleRepository.restoreActivity(trip, activity) }
    }

    fun reorderSelectedDay(orderedIds: List<String>) {
        val trip = tripId.value ?: return
        runSafely { scheduleRepository.reorderDay(trip, _selectedDay.value, orderedIds) }
    }

    private val searchQuery = MutableStateFlow("")
    private val searchCategory = MutableStateFlow<PlaceCategory?>(null)
    private val searchDestination = MutableStateFlow<String?>(null)

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectCategory(category: PlaceCategory?) {
        searchCategory.value = category
    }

    fun setSearchDestination(destination: String?) {
        searchDestination.value = destination
    }

    val searchResults: StateFlow<UiState<List<Place>>> =
        combine(searchQuery.debounce(Constants.SEARCH_DEBOUNCE_MS), searchCategory, searchDestination) { q, c, d ->
            Triple(q, c, d)
        }
            .mapLatest { (q, c, d) ->
                runCatching { placeRepository.searchPlaces(q, d, c) }.fold(
                    onSuccess = { if (it.isEmpty()) UiState.Empty else UiState.Success(it) },
                    onFailure = { UiState.Error(it.message ?: DEFAULT_ERROR) }
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    private val selectedPlaceId = MutableStateFlow<String?>(null)

    fun openPlace(placeId: String) {
        selectedPlaceId.value = placeId
    }

    val placeDetail: StateFlow<UiState<Place>> =
        selectedPlaceId.flatMapLatest { id ->
            if (id == null) {
                flowOf(UiState.Empty)
            } else {
                placeRepository.observePlace(id)
                    .map<Place?, UiState<Place>> { it?.let { place -> UiState.Success(place) } ?: UiState.Empty }
                    .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val reviews: StateFlow<UiState<List<PlaceReview>>> =
        selectedPlaceId.flatMapLatest { id ->
            if (id == null) {
                flowOf(UiState.Empty)
            } else {
                placeRepository.observeReviews(id)
                    .map<List<PlaceReview>, UiState<List<PlaceReview>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                    .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val myReview: StateFlow<PlaceReview?> =
        selectedPlaceId.flatMapLatest { id ->
            if (id == null) flowOf(null) else placeRepository.observeMyReview(id).catch { emit(null) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    val favoriteIds: StateFlow<Set<String>> =
        placeRepository.observeFavoriteIds().catch { emit(emptySet()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptySet())

    val favoritePlaces: StateFlow<UiState<List<Place>>> =
        placeRepository.observeFavoritePlaces()
            .map<List<Place>, UiState<List<Place>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
            .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun toggleFavorite(placeId: String) {
        val isFavorite = placeId in favoriteIds.value
        runSafely { placeRepository.setFavorite(placeId, !isFavorite) }
    }

    fun submitReview(
        placeId: String,
        rating: Int,
        highlightTags: List<String>,
        comment: String,
        authorName: String,
        authorAvatarUrl: String?
    ) {
        runSafely {
            placeRepository.submitReview(placeId, rating, highlightTags, comment, authorName, authorAvatarUrl)
            _messages.tryEmit(UiEvent.Message("Đã gửi đánh giá"))
        }
    }

    private fun <T> runSafely(block: () -> T): T? =
        runCatching(block).onFailure { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }.getOrNull()

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_COMPLETED = "COMPLETED"
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"
    }
}
