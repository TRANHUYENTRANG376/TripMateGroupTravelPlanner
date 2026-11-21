package vn.udn.ute.tripmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.PrepConfigsEntity
import vn.udn.ute.tripmate.data.local.entity.TripAlarmsEntity
import vn.udn.ute.tripmate.data.repository.PrepRepository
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
    val toastMessage: String? = null,
    val errorMessage: String? = null
)

class PrepViewModel(
    private val prepRepository: PrepRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PrepUiState().withPreview())
    val uiState: StateFlow<PrepUiState> = _uiState.asStateFlow()

    private val _alarms = MutableStateFlow<List<TripAlarmsEntity>>(emptyList())
    val alarms: StateFlow<List<TripAlarmsEntity>> = _alarms.asStateFlow()

    private var alarmsJob: Job? = null

    fun loadPrepConfig(
        tripId: Long,
        userId: Long
    ) {
        launchSafe {
            val config = prepRepository.getPrepConfigOrDefault(tripId, userId)
            val mode =
                when (config.speedMode) {
                    SPEED_FAST, SPEED_NORMAL, SPEED_SLOW -> config.speedMode
                    else -> SPEED_NORMAL
                }
            updateState {
                it.copy(
                    speedMode = mode,
                    hygieneMin = config.hygieneMin,
                    outfitMin = config.outfitMin,
                    breakfastMin = config.breakfastMin,
                    bufferMin = config.bufferMin,
                    autoAlarmEnabled = config.autoAlarmEnabled
                )
            }
        }
    }

    fun selectSpeedPreset(mode: String) {
        val preset =
            when (mode) {
                SPEED_FAST -> WakeUpCalculator.PRESET_FAST
                SPEED_NORMAL -> WakeUpCalculator.PRESET_NORMAL
                SPEED_SLOW -> WakeUpCalculator.PRESET_SLOW
                else -> {
                    postError("Chế độ chuẩn bị không hợp lệ")
                    return
                }
            }
        updateState {
            it.copy(
                speedMode = mode,
                hygieneMin = preset.hygieneMin,
                outfitMin = preset.outfitMin,
                breakfastMin = preset.breakfastMin
            )
        }
    }

    fun updateMinutes(
        hygieneMin: Int? = null,
        outfitMin: Int? = null,
        breakfastMin: Int? = null,
        bufferMin: Int? = null
    ) {
        val values = listOfNotNull(hygieneMin, outfitMin, breakfastMin, bufferMin)
        if (values.any { it < 0 || it > MAX_MINUTES }) {
            postError("Số phút phải từ 0 đến $MAX_MINUTES")
            return
        }
        updateState {
            it.copy(
                hygieneMin = hygieneMin ?: it.hygieneMin,
                outfitMin = outfitMin ?: it.outfitMin,
                breakfastMin = breakfastMin ?: it.breakfastMin,
                bufferMin = bufferMin ?: it.bufferMin
            )
        }
    }

    fun toggleAutoAlarm(enabled: Boolean) {
        updateState { it.copy(autoAlarmEnabled = enabled) }
    }

    fun saveAndApplyToTrip(
        tripId: Long,
        userId: Long
    ) {
        val current = _uiState.value
        if (current.isSaving) return
        val values = listOf(current.hygieneMin, current.outfitMin, current.breakfastMin, current.bufferMin)
        if (values.any { it < 0 }) {
            postError("Số phút phải lớn hơn hoặc bằng 0")
            return
        }
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val appliedDays =
                    prepRepository.saveAndApplyToTrip(
                        PrepConfigsEntity(
                            tripId = tripId,
                            userId = userId,
                            speedMode = current.speedMode,
                            hygieneMin = current.hygieneMin,
                            outfitMin = current.outfitMin,
                            breakfastMin = current.breakfastMin,
                            bufferMin = current.bufferMin,
                            autoAlarmEnabled = current.autoAlarmEnabled,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                val message =
                    if (current.autoAlarmEnabled) {
                        "Đã lưu và áp dụng cho $appliedDays ngày"
                    } else {
                        "Đã lưu cấu hình chuẩn bị"
                    }
                _uiState.update { it.copy(toastMessage = message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                postError(e.message ?: DEFAULT_ERROR)
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun observeAlarms(
        tripId: Long,
        userId: Long
    ) {
        alarmsJob?.cancel()
        alarmsJob =
            viewModelScope.launch {
                prepRepository
                    .observeAlarms(tripId, userId)
                    .catch { postError(it.message ?: DEFAULT_ERROR) }
                    .collect { _alarms.value = it }
            }
    }

    fun toggleAlarmEnabled(
        alarmId: Long,
        isEnabled: Boolean
    ) {
        val alarm = _alarms.value.firstOrNull { it.alarmId == alarmId } ?: return
        launchSafe { prepRepository.setAlarmEnabled(alarm, isEnabled) }
    }

    fun updateAlarmTimeManually(
        alarmId: Long,
        newWakeUpMin: Int
    ) {
        if (newWakeUpMin !in 0..MAX_DAY_MINUTE) {
            postError("Giờ báo thức không hợp lệ")
            return
        }
        val alarm = _alarms.value.firstOrNull { it.alarmId == alarmId } ?: return
        launchSafe {
            prepRepository.updateAlarmTimeManually(alarm, newWakeUpMin)
            _uiState.update { it.copy(toastMessage = "Đã đặt giờ báo thức thủ công") }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun consumeError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun updateState(transform: (PrepUiState) -> PrepUiState) {
        _uiState.update { transform(it).withPreview() }
    }

    private fun postError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                postError(e.message ?: DEFAULT_ERROR)
            }
        }
    }

    class Factory(
        private val prepRepository: PrepRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(PrepViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return PrepViewModel(prepRepository) as T
        }
    }

    companion object {
        const val SPEED_FAST = "FAST"
        const val SPEED_NORMAL = "NORMAL"
        const val SPEED_SLOW = "SLOW"
        const val DEFAULT_BUFFER_MIN = 15
        const val REFERENCE_FIRST_ACTIVITY_MIN = 450
        const val REFERENCE_TRAVEL_MIN = 12
        private const val MAX_MINUTES = 600
        private const val MAX_DAY_MINUTE = 1439
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"

        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            val database = DatabaseProvider.getDatabase(appContext)
            return Factory(
                PrepRepository(
                    context = appContext,
                    prepConfigsDao = database.prepConfigsDao(),
                    tripAlarmsDao = database.tripAlarmsDao(),
                    tripActivitiesDao = database.tripActivitiesDao(),
                    tripsDao = database.tripsDao()
                )
            )
        }
    }
}

private fun PrepUiState.withPreview(): PrepUiState {
    val schedule =
        WakeUpCalculator.calculate(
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
