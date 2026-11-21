package vn.udn.ute.tripmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.PlaceReviewsEntity
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.data.local.repository.PlaceRepository
import vn.udn.ute.tripmate.ui.adapter.FavoritePlaceItem

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ScheduleViewModel(
    private val placeRepository: PlaceRepository
) : ViewModel() {

    private val _selectedDayIndex = MutableStateFlow(1)
    val selectedDayIndex: StateFlow<Int> = _selectedDayIndex.asStateFlow()

    private val _activities = MutableStateFlow<List<TripActivitiesEntity>>(emptyList())
    val activities: StateFlow<List<TripActivitiesEntity>> = _activities.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _places = MutableStateFlow<List<PlacesEntity>>(emptyList())
    val places: StateFlow<List<PlacesEntity>> = _places.asStateFlow()

    private val _selectedPlace = MutableStateFlow<PlacesEntity?>(null)
    val selectedPlace: StateFlow<PlacesEntity?> = _selectedPlace.asStateFlow()

    private val _reviews = MutableStateFlow<List<PlaceReviewsEntity>>(emptyList())
    val reviews: StateFlow<List<PlaceReviewsEntity>> = _reviews.asStateFlow()

    private val _favoritePlaces = MutableStateFlow<List<FavoritePlaceItem>>(emptyList())
    val favoritePlaces: StateFlow<List<FavoritePlaceItem>> = _favoritePlaces.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var activitiesJob: Job? = null
    private var placeDetailJob: Job? = null
    private var reviewsJob: Job? = null
    private var favoritesJob: Job? = null

    init {
        viewModelScope.launch {
            combine(_searchQuery.debounce(SEARCH_DEBOUNCE_MS), _selectedCategory) { query, category ->
                query to category
            }
                .flatMapLatest { (query, category) ->
                    placeRepository.searchPlaces(query, category)
                }
                .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                .collect { _places.value = it }
        }
    }

    fun observeDaySchedule(
        tripId: Long,
        dayIndex: Int
    ) {
        if (tripId <= 0L || dayIndex <= 0) return
        _selectedDayIndex.value = dayIndex
        activitiesJob?.cancel()
        activitiesJob =
            viewModelScope.launch {
                placeRepository
                    .observeActivitiesByDay(tripId, dayIndex)
                    .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                    .collect { _activities.value = it }
            }
    }

    fun selectDay(
        tripId: Long,
        dayIndex: Int
    ) {
        observeDaySchedule(tripId, dayIndex)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: String?) {
        _selectedCategory.value = category?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun observePlaceReviews(placeId: Long) {
        if (placeId <= 0L) return
        placeDetailJob?.cancel()
        placeDetailJob =
            viewModelScope.launch {
                placeRepository
                    .observePlaceById(placeId)
                    .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                    .collect { _selectedPlace.value = it }
            }

        reviewsJob?.cancel()
        reviewsJob =
            viewModelScope.launch {
                placeRepository
                    .observeReviewsByPlace(placeId)
                    .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                    .collect { _reviews.value = it }
            }
    }

    fun observeFavoritePlaces(userId: Long) {
        if (userId <= 0L) return
        favoritesJob?.cancel()
        favoritesJob =
            viewModelScope.launch {
                placeRepository
                    .observeFavoritePlaces(userId)
                    .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                    .collect { placesList ->
                        _favoritePlaces.value =
                            placesList.map { place ->
                                FavoritePlaceItem(place = place, isFavorite = true)
                            }
                    }
            }
    }

    fun addActivity(activity: TripActivitiesEntity) {
        launchSafe {
            placeRepository.addActivity(activity)
            _toastMessage.value = "Đã thêm hoạt động vào Ngày ${activity.dayIndex}"
        }
    }

    fun addPlaceToSelectedDay(
        tripId: Long,
        placeId: Long
    ) {
        val targetDay = _selectedDayIndex.value
        launchSafe {
            val place =
                placeRepository.getPlaceById(placeId) ?: run {
                    _errorMessage.value = "Không tìm thấy địa điểm đã chọn"
                    return@launchSafe
                }
            val currentList = _activities.value
            val lastEndMin = currentList.maxOfOrNull { it.endTimeMin }
            val startMin = ((lastEndMin ?: DEFAULT_START_MIN) + if (lastEndMin != null) DEFAULT_GAP_MIN else 0).coerceAtMost(MAX_START_MIN)
            val duration = place.suggestedDurationMin.coerceAtLeast(30)
            val endMin = (startMin + duration).coerceAtMost(MAX_DAY_MINUTE)
            val nextOrder = (currentList.maxOfOrNull { it.orderIndex } ?: 0) + 1
            placeRepository.addActivity(
                TripActivitiesEntity(
                    tripId = tripId,
                    placeId = place.placeId,
                    dayIndex = targetDay,
                    orderIndex = nextOrder,
                    title = place.name,
                    category = place.category,
                    location = place.address,
                    startTimeMin = startMin,
                    endTimeMin = endMin,
                    costEstimate = place.ticketPrice,
                    note = place.highlightsNote.takeIf { it.isNotBlank() },
                    status = PlaceRepository.STATUS_PENDING,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _toastMessage.value = "Đã thêm ${place.name} vào Ngày $targetDay"
        }
    }

    fun updateActivity(activity: TripActivitiesEntity) {
        launchSafe {
            placeRepository.updateActivity(activity)
            _toastMessage.value = "Đã cập nhật hoạt động"
        }
    }

    fun deleteActivity(activityId: Long) {
        launchSafe {
            placeRepository.deleteActivity(activityId)
            _toastMessage.value = "Đã xóa hoạt động"
        }
    }

    fun toggleActivityCompleted(activityId: Long) {
        launchSafe {
            placeRepository.toggleActivityCompleted(activityId)
        }
    }

    fun toggleFavorite(
        userId: Long,
        placeId: Long
    ) {
        launchSafe {
            val isNowFavorite = placeRepository.toggleFavorite(userId, placeId)
            _toastMessage.value =
                if (isNowFavorite) {
                    "Đã lưu vào địa điểm yêu thích"
                } else {
                    "Đã bỏ khỏi địa điểm yêu thích"
                }
        }
    }

    fun addReview(
        placeId: Long,
        userId: Long,
        rating: Int,
        comment: String,
        highlightTags: String = ""
    ) {
        if (rating !in MIN_RATING..MAX_RATING) {
            _errorMessage.value = "Vui lòng chọn từ 1 đến 5 sao"
            return
        }
        val cleanComment = comment.trim()
        if (cleanComment.isEmpty()) {
            _errorMessage.value = "Vui lòng nhập nhận xét của bạn"
            return
        }
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        viewModelScope.launch {
            try {
                placeRepository.addReview(
                    placeId = placeId,
                    userId = userId,
                    rating = rating,
                    comment = cleanComment,
                    highlightTags = highlightTags.trim()
                )
                _toastMessage.value = "Đã gửi đánh giá thành công"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: DEFAULT_ERROR
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun consumeError() {
        _errorMessage.value = null
    }

    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: DEFAULT_ERROR
            }
        }
    }

    class Factory(
        private val placeRepository: PlaceRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ScheduleViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return ScheduleViewModel(placeRepository) as T
        }
    }

    companion object {
        const val REQ_KEY_PICK_PLACE = "REQ_KEY_PICK_PLACE"
        const val BUNDLE_PLACE_ID = "BUNDLE_PLACE_ID"

        private const val SEARCH_DEBOUNCE_MS = 300L
        private const val MIN_RATING = 1
        private const val MAX_RATING = 5
        private const val DEFAULT_START_MIN = 480
        private const val DEFAULT_GAP_MIN = 30
        private const val MAX_START_MIN = 1380
        private const val MAX_DAY_MINUTE = 1439
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"

        fun factory(context: Context): ViewModelProvider.Factory {
            val database = DatabaseProvider.getDatabase(context.applicationContext)
            return Factory(PlaceRepository(database))
        }
    }
}
