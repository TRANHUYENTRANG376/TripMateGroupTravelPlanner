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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.data.repository.NewActivity
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import vn.udn.ute.tripmate.data.repository.RatingSummary
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.PlaceReview
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants

/**
 * Lịch trình theo ngày và địa điểm (K-01, K-02, K-09). Gộp phần Địa điểm (tìm, chi tiết, yêu thích, đánh giá)
 * vì đặc tả chỉ có ScheduleViewModel cho nhóm màn này. Nhận tripId qua bind(); không giữ Context/View,
 * không biết Firestore (chỉ gọi Repository).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ScheduleViewModel(
    private val scheduleRepository: ScheduleRepository,
    private val placeRepository: PlaceRepository,
) : ViewModel() {
    private val tripId = MutableStateFlow<String?>(null)
    private val _selectedDay = MutableStateFlow(1)
    val selectedDay: StateFlow<Int> = _selectedDay.asStateFlow()

    /** Thông báo một lần: lỗi ghi (WriteEvents) và thông báo của màn này. */
    private val _messages = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: Flow<UiEvent> = merge(WriteEvents.events, _messages.asSharedFlow())

    /** Bản sao hoạt động vừa xóa để HOÀN TÁC (quy tắc 10). */
    private var lastDeleted: Activity? = null

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    private val retryTick = MutableStateFlow(0)

    /** Nút Thử lại: đăng ký lại listener của ngày đang chọn. */
    fun retry() {
        retryTick.value += 1
    }

    fun selectDay(dayIndex: Int) {
        if (dayIndex >= 1) _selectedDay.value = dayIndex
    }

    // --- Lịch trình ngày

    val dayActivities: StateFlow<UiState<List<Activity>>> =
        combine(tripId, _selectedDay, retryTick) { trip, day, _ -> trip to day }
            .flatMapLatest { (trip, day) ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    scheduleRepository
                        .observeDay(trip, day)
                        .map<List<Activity>, UiState<List<Activity>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    /** Số lượng hoạt động mỗi ngày của chuyến đang chọn (cho chip "15/07 · 4 điểm" theo Figma). */
    val dayCounts: StateFlow<Map<Int, Int>> =
        combine(tripId, retryTick) { trip, _ -> trip }
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(emptyMap())
                } else {
                    scheduleRepository
                        .observeActivities(trip)
                        .map { list -> list.groupingBy { it.dayIndex }.eachCount() }
                        .catch { emit(emptyMap()) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyMap())

    /**
     * Thêm địa điểm vào cuối ngày đang chọn. Đọc danh sách ngày một lần (cache trước) để tính orderIndex và
     * khung giờ, vì màn Lịch trình có thể không còn thu thập dayActivities khi đang ở màn Thêm địa điểm.
     * Trả về false khi chưa chọn chuyến để màn hình báo state_empty_no_trip.
     * Không truyền giờ thì xếp ngay sau hoạt động cuối (hoặc 08:00), dài suggestedDurationMin.
     */
    fun addPlaceToSelectedDay(
        place: Place,
        startTimeMin: Int? = null,
        endTimeMin: Int? = null,
    ): Boolean {
        val trip = tripId.value ?: return false
        val day = _selectedDay.value
        viewModelScope.launch {
            val existing = runCatching { scheduleRepository.observeDay(trip, day).first() }.getOrDefault(emptyList())
            val (start, end) =
                if (startTimeMin != null && endTimeMin != null) {
                    startTimeMin to endTimeMin
                } else {
                    nextSlot(existing, place.suggestedDurationMin)
                }
            val nextOrder = (existing.maxOfOrNull { it.orderIndex } ?: 0) + 1
            runSafely {
                scheduleRepository.addActivity(
                    trip,
                    NewActivity(
                        dayIndex = day,
                        orderIndex = nextOrder,
                        placeId = place.id,
                        title = place.name,
                        category = place.category.name,
                        location = place.address,
                        lat = place.latitude,
                        lng = place.longitude,
                        startTimeMin = start,
                        endTimeMin = end,
                        costEstimate = place.ticketPrice,
                    ),
                )
                _messages.tryEmit(UiEvent.Message("Đã thêm ${place.name} vào Ngày $day"))
            }
        }
        return true
    }

    /** Nhận placeId trả về từ AddPlaceFragment (Fragment Result), đọc địa điểm rồi thêm vào ngày đang chọn. */
    fun addPlaceByIdToSelectedDay(placeId: String) {
        viewModelScope.launch {
            val place = runCatching { placeRepository.getPlace(placeId) }.getOrNull()
            if (place == null) {
                _messages.tryEmit(UiEvent.Message("Không đọc được địa điểm, vui lòng thử lại"))
            } else {
                addPlaceToSelectedDay(place)
            }
        }
    }

    fun updateActivityTime(
        activity: Activity,
        startTimeMin: Int,
        endTimeMin: Int,
    ) {
        val trip = tripId.value ?: return
        runSafely { scheduleRepository.updateActivityTime(trip, activity, startTimeMin, endTimeMin) }
    }

    /** status: PENDING, IN_PROGRESS, COMPLETED, SKIPPED. */
    fun setActivityStatus(
        activity: Activity,
        status: String,
    ) {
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

    // --- Tìm địa điểm (AddPlace): tiền tố searchKey, debounce, limit 20

    private val searchQuery = MutableStateFlow("")
    private val searchCategory = MutableStateFlow<PlaceCategory?>(null)
    private val searchDestination = MutableStateFlow<String?>(null)

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectCategory(category: PlaceCategory?) {
        searchCategory.value = category
    }

    /** Điểm đến của chuyến (Trip.destination); null thì không lọc. */
    fun setSearchDestination(destination: String?) {
        searchDestination.value = destination
    }

    val searchResults: StateFlow<UiState<List<Place>>> =
        combine(searchQuery.debounce(Constants.SEARCH_DEBOUNCE_MS), searchCategory, searchDestination) { q, c, d ->
            Triple(q, c, d)
        }.mapLatest { (q, c, d) ->
            runCatching { placeRepository.searchPlaces(q, d, c) }.fold(
                onSuccess = { if (it.isEmpty()) UiState.Empty else UiState.Success(it) },
                onFailure = { UiState.Error(it.message ?: DEFAULT_ERROR) },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    // --- Chi tiết, đánh giá, yêu thích

    private val selectedPlaceId = MutableStateFlow<String?>(null)

    fun openPlace(placeId: String) {
        selectedPlaceId.value = placeId
    }

    val placeDetail: StateFlow<UiState<Place>> =
        selectedPlaceId
            .flatMapLatest { id ->
                if (id == null) {
                    flowOf(UiState.Empty)
                } else {
                    placeRepository
                        .observePlace(id)
                        .map<Place?, UiState<Place>> { it?.let { place -> UiState.Success(place) } ?: UiState.Empty }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val reviews: StateFlow<UiState<List<PlaceReview>>> =
        selectedPlaceId
            .flatMapLatest { id ->
                if (id == null) {
                    flowOf(UiState.Empty)
                } else {
                    placeRepository
                        .observeReviews(id)
                        .map<List<PlaceReview>, UiState<List<PlaceReview>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    /**
     * Điểm hiển thị tính ở client từ tối đa REVIEW_DISPLAY_LIMIT đánh giá mới nhất (gói Spark, không có
     * Cloud Function); chưa có đánh giá thì dùng ratingAvg/reviewCount của places làm dự phòng.
     */
    val placeRating: StateFlow<RatingSummary?> =
        combine(placeDetail, reviews) { detail, list ->
            val place = (detail as? UiState.Success)?.data ?: return@combine null
            val ratings = (list as? UiState.Success)?.data?.map { it.rating }.orEmpty()
            PlaceRepository.summarizeRating(ratings, fallbackAvg = place.ratingAvg, fallbackCount = place.reviewCount)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    val myReview: StateFlow<PlaceReview?> =
        selectedPlaceId
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else placeRepository.observeMyReview(id).catch { emit(null) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), null)

    val favoriteIds: StateFlow<Set<String>> =
        placeRepository
            .observeFavoriteIds()
            .catch { emit(emptySet()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptySet())

    val favoritePlaces: StateFlow<UiState<List<Place>>> =
        placeRepository
            .observeFavoritePlaces()
            .map<List<Place>, UiState<List<Place>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
            .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun toggleFavorite(placeId: String) {
        val isFavorite = placeId in favoriteIds.value
        runSafely { placeRepository.setFavorite(placeId, !isFavorite) }
    }

    fun reportReview(
        placeId: String,
        reviewUid: String,
        reason: String,
    ) {
        runSafely {
            placeRepository.reportReview(placeId, reviewUid, reason)
            _messages.tryEmit(UiEvent.Message("Đã gửi báo cáo. Cảm ơn bạn"))
        }
    }

    fun appealReview(
        placeId: String,
        text: String,
    ) {
        runSafely {
            placeRepository.appealReview(placeId, text)
            _messages.tryEmit(UiEvent.Message("Đã gửi khiếu nại"))
        }
    }

    /** Chỉ ghi reviews/{uid}; không ghi ratingAvg/reviewCount (điểm hiển thị tính bằng placeRating). */
    fun submitReview(
        placeId: String,
        rating: Int,
        highlightTags: List<String>,
        comment: String,
        authorName: String,
        authorAvatarUrl: String?,
    ) {
        val isEdit = myReview.value?.placeId == placeId
        runSafely {
            placeRepository.submitReview(placeId, rating, highlightTags, comment, authorName, authorAvatarUrl, isEdit)
            _messages.tryEmit(UiEvent.Message(if (isEdit) "Đã cập nhật đánh giá" else "Đã gửi đánh giá"))
        }
    }

    /** Lỗi kiểm tra dữ liệu (require) không làm crash: báo qua events. */
    private fun <T> runSafely(block: () -> T): T? =
        runCatching(block).onFailure { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }.getOrNull()

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_COMPLETED = "COMPLETED"

        /** Fragment Result: AddPlaceFragment trả placeId (String) cho DailyScheduleFragment trên supportFragmentManager. */
        const val REQ_KEY_PICK_PLACE = "req_key_pick_place"
        const val BUNDLE_PLACE_ID = "bundle_place_id"

        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"
        private const val DEFAULT_DAY_START_MIN = 8 * 60
        private const val DEFAULT_DURATION_MIN = 60
        private const val LAST_MINUTE = 24 * 60 - 1

        /** Hàm thuần: khung giờ ngay sau hoạt động kết thúc muộn nhất (hoặc 08:00), không vượt 23:59. */
        internal fun nextSlot(
            existing: List<Activity>,
            suggestedDurationMin: Int,
        ): Pair<Int, Int> {
            val duration = if (suggestedDurationMin > 0) suggestedDurationMin else DEFAULT_DURATION_MIN
            val start =
                (existing.maxOfOrNull { maxOf(it.endTimeMin, it.startTimeMin) } ?: DEFAULT_DAY_START_MIN)
                    .coerceIn(0, LAST_MINUTE)
            return start to (start + duration).coerceAtMost(LAST_MINUTE)
        }
    }
}
