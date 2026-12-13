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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.model.PrepConfig
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.WakeUpCalculator

data class PrepUiState(
    val speedMode: String = PrepViewModel.SPEED_NORMAL,
    val hygieneMin: Int = WakeUpCalculator.PRESET_NORMAL.hygieneMin,
    val outfitMin: Int = WakeUpCalculator.PRESET_NORMAL.outfitMin,
    val breakfastMin: Int = WakeUpCalculator.PRESET_NORMAL.breakfastMin,
    val bufferMin: Int = PrepViewModel.DEFAULT_BUFFER_MIN,
    val autoAlarmEnabled: Boolean = true,
    val previewWakeUpMin: Int = 0,
    val previewDepartMin: Int = 0,
    val isPreviewWakePrevDay: Boolean = false,
    val isSaving: Boolean = false,
    val isDirty: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class PrepViewModel(
    private val prepRepository: PrepRepository
) : ViewModel() {

    private val tripId = MutableStateFlow<String?>(null)
    private var tripTitle: String = ""
    private var configJob: Job? = null

    private val _uiState = MutableStateFlow(PrepUiState().withPreview())
    val uiState: StateFlow<PrepUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: Flow<UiEvent> = merge(WriteEvents.events, _messages.asSharedFlow())

    fun bind(tripId: String?, tripTitle: String = "") {
        this.tripTitle = tripTitle
        if (this.tripId.value == tripId) return
        this.tripId.value = tripId
        _uiState.value = PrepUiState().withPreview()
        configJob?.cancel()
        if (tripId == null) return
        configJob = viewModelScope.launch {
            prepRepository.observePrepConfig(tripId)
                .catch { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }
                .collect { config -> _uiState.update { if (it.isDirty || it.isSaving) it else config.toUiState() } }
        }
    }

    val alarms: StateFlow<UiState<List<TripAlarm>>> =
        tripId.flatMapLatest { trip ->
            if (trip == null) {
                flowOf(UiState.Empty)
            } else {
                prepRepository.observeAlarms(trip) { tripTitle }
                    .map<List<TripAlarm>, UiState<List<TripAlarm>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                    .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun selectSpeedPreset(mode: String) {
        val preset = when (mode) {
            SPEED_FAST -> WakeUpCalculator.PRESET_FAST
            SPEED_SLOW -> WakeUpCalculator.PRESET_SLOW
            else -> WakeUpCalculator.PRESET_NORMAL
        }
        _uiState.update {
            it.copy(
                speedMode = if (mode == SPEED_FAST || mode == SPEED_SLOW) mode else SPEED_NORMAL,
                hygieneMin = preset.hygieneMin, outfitMin = preset.outfitMin, breakfastMin = preset.breakfastMin,
                isDirty = true
            ).withPreview()
        }
    }

    fun updateMinutes(hygieneMin: Int? = null, outfitMin: Int? = null, breakfastMin: Int? = null, bufferMin: Int? = null) {
        _uiState.update {
            it.copy(
                hygieneMin = hygieneMin?.coerceIn(0, MAX_MINUTES) ?: it.hygieneMin,
                outfitMin = outfitMin?.coerceIn(0, MAX_MINUTES) ?: it.outfitMin,
                breakfastMin = breakfastMin?.coerceIn(0, MAX_MINUTES) ?: it.breakfastMin,
                bufferMin = bufferMin?.coerceIn(0, MAX_MINUTES) ?: it.bufferMin,
                isDirty = true
            ).withPreview()
        }
    }

    fun toggleAutoAlarm(enabled: Boolean) {
        _uiState.update { it.copy(autoAlarmEnabled = enabled, isDirty = true) }
    }

    fun saveAndApplyToTrip() {
        val trip = tripId.value ?: return
        val draft = _uiState.value
        if (draft.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val result = prepRepository.applyToTrip(trip, draft.toConfig())
                val text = when {
                    !draft.autoAlarmEnabled -> "Đã lưu. Báo thức tự động đang tắt"
                    result == null -> "Đã lưu cấu hình"
                    else -> "Đã áp dụng cho ${result.upserts.size} ngày" +
                        if (result.cancelledDays.isNotEmpty()) ", hủy ${result.cancelledDays.size} ngày không còn hoạt động" else ""
                }
                _messages.tryEmit(UiEvent.Message(text))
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

    fun toggleAlarmEnabled(alarm: TripAlarm, enabled: Boolean): Boolean = prepRepository.setAlarmEnabled(alarm, enabled, tripTitle)

    fun updateAlarmTimeManually(alarm: TripAlarm, wakeUpTimeMin: Int): Boolean =
        runCatching { prepRepository.updateAlarmTimeManually(alarm, wakeUpTimeMin, tripTitle) }
            .onFailure { _messages.tryEmit(UiEvent.Message(it.message ?: DEFAULT_ERROR)) }
            .getOrDefault(true)

    private fun PrepConfig.toUiState() = PrepUiState(
        speedMode = speedMode, hygieneMin = hygieneMin, outfitMin = outfitMin, breakfastMin = breakfastMin,
        bufferMin = bufferMin, autoAlarmEnabled = autoAlarmEnabled
    ).withPreview()

    private fun PrepUiState.toConfig() =
        PrepConfig(speedMode, hygieneMin, outfitMin, breakfastMin, bufferMin, autoAlarmEnabled)

    companion object {
        const val SPEED_FAST = "FAST"
        const val SPEED_NORMAL = "NORMAL"
        const val SPEED_SLOW = "SLOW"
        const val DEFAULT_BUFFER_MIN = 15
        const val REFERENCE_FIRST_ACTIVITY_MIN = 450
        const val REFERENCE_TRAVEL_MIN = 12
        private const val MAX_MINUTES = 600
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"
    }
}

private fun PrepUiState.withPreview(): PrepUiState {
    val schedule = WakeUpCalculator.calculate(
        firstActivityMin = PrepViewModel.REFERENCE_FIRST_ACTIVITY_MIN,
        travelFromLodgingMin = PrepViewModel.REFERENCE_TRAVEL_MIN,
        hygieneMin = hygieneMin,
        outfitMin = outfitMin,
        breakfastMin = breakfastMin,
        bufferMin = bufferMin
    )
    return copy(
        previewWakeUpMin = schedule.wakeUpMin,
        previewDepartMin = schedule.departMin,
        isPreviewWakePrevDay = schedule.isWakePrevDay
    )
}
