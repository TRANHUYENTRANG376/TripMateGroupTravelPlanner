package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.PrepConfig
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.WakeSummary
import vn.udn.ute.tripmate.utils.WakeTimes
import vn.udn.ute.tripmate.utils.WakeUpCalculator
import java.time.LocalDate

/** Bản nháp cấu hình Chuẩn bị của tôi (Frame 01, 02). */
data class PrepUiState(
    val speedMode: String = PrepViewModel.SPEED_NORMAL,
    val hygieneMin: Int = WakeUpCalculator.PRESET_NORMAL.hygieneMin,
    val outfitMin: Int = WakeUpCalculator.PRESET_NORMAL.outfitMin,
    val breakfastMin: Int = WakeUpCalculator.PRESET_NORMAL.breakfastMin,
    val bufferMin: Int = PrepViewModel.DEFAULT_BUFFER_MIN,
    val autoAlarmEnabled: Boolean = true,
    /** Nút "Lưu và áp dụng" đang chạy (Frame 02). */
    val isSaving: Boolean = false,
    /** Người dùng đã sửa nháp: snapshot từ máy khác không ghi đè lên nháp đang sửa. */
    val isDirty: Boolean = false,
)

/** Kết quả "Lưu và áp dụng"; appliedDays = null khi không đồng bộ ngày nào (tắt tự động, thiếu chuyến). */
data class PrepApplied(
    val autoAlarmEnabled: Boolean,
    val appliedDays: Int?,
    val cancelledDays: Int,
)

/**
 * Chuẩn bị của tôi và Báo thức (K-04, K-05). Nhận tripId qua bind(); chỉ gọi PrepRepository.
 * "Lưu và áp dụng" giữ nguyên ngày isManual (TC-15, TC-21). Không giữ Context.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PrepViewModel(
    private val prepRepository: PrepRepository,
) : ViewModel() {
    private val tripId = MutableStateFlow<String?>(null)
    private var tripTitle: String = ""
    private var configJob: Job? = null

    private val _uiState = MutableStateFlow(PrepUiState())
    val uiState: StateFlow<PrepUiState> = _uiState.asStateFlow()

    private val _applied = MutableSharedFlow<PrepApplied>(extraBufferCapacity = 1)
    val applied: Flow<PrepApplied> = _applied.asSharedFlow()

    private val _messages = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: Flow<UiEvent> = merge(WriteEvents.events, _messages.asSharedFlow())

    fun bind(
        tripId: String?,
        tripTitle: String = "",
    ) {
        this.tripTitle = tripTitle
        if (this.tripId.value == tripId) return
        this.tripId.value = tripId
        _uiState.value = PrepUiState()
        configJob?.cancel()
        if (tripId == null) return
        configJob =
            viewModelScope.launch {
                prepRepository
                    .observePrepConfig(tripId)
                    .catch { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }
                    .collect { config -> _uiState.update { if (it.isDirty || it.isSaving) it else config.toUiState() } }
            }
    }

    val alarms: StateFlow<UiState<List<TripAlarm>>> =
        tripId
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    prepRepository
                        .observeAlarms(trip) { tripTitle }
                        .map<List<TripAlarm>, UiState<List<TripAlarm>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val firstActivities: StateFlow<Map<Int, Activity>> =
        tripId
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(emptyMap())
                } else {
                    prepRepository.observeFirstActivities(trip).catch { emit(emptyMap()) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyMap())

    /** Giờ dậy/đi theo tripId cho Trang chủ và Chi tiết chuyến; chuyến thiếu dữ liệu thì không có trong map. */
    fun wakeTimes(
        trips: List<Trip>,
        today: LocalDate,
    ): Flow<Map<String, WakeTimes>> {
        val flows =
            trips.mapNotNull { trip ->
                val day = WakeSummary.displayDay(trip.startDate, trip.endDate, today) ?: return@mapNotNull null
                val lodgingKnown = trip.lodgingLat != 0.0 || trip.lodgingLng != 0.0
                prepRepository
                    .observeWakeTimes(trip.id, day, lodgingKnown)
                    .catch { emit(null) }
                    .onStart { emit(null) }
                    .map { trip.id to it }
            }
        if (flows.isEmpty()) return flowOf(emptyMap())
        return combine(flows) { pairs -> pairs.mapNotNull { (id, times) -> times?.let { id to it } }.toMap() }
    }

    fun selectSpeedPreset(mode: String) {
        val preset =
            when (mode) {
                SPEED_FAST -> WakeUpCalculator.PRESET_FAST
                SPEED_SLOW -> WakeUpCalculator.PRESET_SLOW
                else -> WakeUpCalculator.PRESET_NORMAL
            }
        _uiState.update {
            it.copy(
                speedMode = if (mode == SPEED_FAST || mode == SPEED_SLOW) mode else SPEED_NORMAL,
                hygieneMin = preset.hygieneMin,
                outfitMin = preset.outfitMin,
                breakfastMin = preset.breakfastMin,
                isDirty = true,
            )
        }
    }

    /** Tham số null giữ nguyên giá trị cũ; giá trị kẹp trong 0..MAX_MINUTES. */
    fun updateMinutes(
        hygieneMin: Int? = null,
        outfitMin: Int? = null,
        breakfastMin: Int? = null,
        bufferMin: Int? = null,
    ) {
        _uiState.update {
            it.copy(
                hygieneMin = hygieneMin?.coerceIn(0, MAX_MINUTES) ?: it.hygieneMin,
                outfitMin = outfitMin?.coerceIn(0, MAX_MINUTES) ?: it.outfitMin,
                breakfastMin = breakfastMin?.coerceIn(0, MAX_MINUTES) ?: it.breakfastMin,
                bufferMin = bufferMin?.coerceIn(0, MAX_MINUTES) ?: it.bufferMin,
                isDirty = true,
            )
        }
    }

    fun toggleAutoAlarm(enabled: Boolean) {
        _uiState.update { it.copy(autoAlarmEnabled = enabled, isDirty = true) }
    }

    /** "Lưu và áp dụng cho cả chuyến": lưu không chờ, đồng bộ báo thức (giữ ngày isManual), Toast kết quả. */
    fun saveAndApplyToTrip() {
        val trip = tripId.value ?: return
        val draft = _uiState.value
        if (draft.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val result = prepRepository.applyToTrip(trip, draft.toConfig())
                _applied.tryEmit(
                    PrepApplied(draft.autoAlarmEnabled, result?.upserts?.size, result?.cancelledDays?.size ?: 0),
                )
                _uiState.update { it.copy(isDirty = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit(UiEvent.Message(e.message ?: DEFAULT_ERROR))
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    /** @return false khi chỉ hẹn được kiểu có thể lệch vài phút; Fragment hiển thị lời giải thích và nút cấp quyền. */
    fun toggleAlarmEnabled(
        alarm: TripAlarm,
        enabled: Boolean,
    ): Boolean = prepRepository.setAlarmEnabled(alarm, enabled, tripTitle)

    /** "Tùy chỉnh": lưu giờ mới và đặt isManual = true. */
    fun updateAlarmTimeManually(
        alarm: TripAlarm,
        wakeUpTimeMin: Int,
    ): Boolean =
        runCatching { prepRepository.updateAlarmTimeManually(alarm, wakeUpTimeMin, tripTitle) }
            .onFailure { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }
            .getOrDefault(true)

    private fun PrepConfig.toUiState() =
        PrepUiState(
            speedMode = speedMode,
            hygieneMin = hygieneMin,
            outfitMin = outfitMin,
            breakfastMin = breakfastMin,
            bufferMin = bufferMin,
            autoAlarmEnabled = autoAlarmEnabled,
        )

    private fun PrepUiState.toConfig() = PrepConfig(speedMode, hygieneMin, outfitMin, breakfastMin, bufferMin, autoAlarmEnabled)

    companion object {
        const val SPEED_FAST = "FAST"
        const val SPEED_NORMAL = "NORMAL"
        const val SPEED_SLOW = "SLOW"
        const val DEFAULT_BUFFER_MIN = 15
        private const val MAX_MINUTES = 600
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"
    }
}
