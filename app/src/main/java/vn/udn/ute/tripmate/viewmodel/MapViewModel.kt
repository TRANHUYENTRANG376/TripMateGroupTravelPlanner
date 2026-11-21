package vn.udn.ute.tripmate.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.data.local.repository.PlaceRepository
import vn.udn.ute.tripmate.data.local.repository.RouteSummary
import vn.udn.ute.tripmate.ui.view.StaticMapPinView

data class MapStopItem(
    val activity: TripActivitiesEntity,
    val place: PlacesEntity?,
    val lat: Double?,
    val lng: Double?
) {
    val hasValidCoordinates: Boolean
        get() =
            lat != null &&
                lng != null &&
                lat.isFinite() &&
                lng.isFinite() &&
                lat in -90.0..90.0 &&
                lng in -180.0..180.0 &&
                !(lat == 0.0 && lng == 0.0)
}

class MapViewModel(
    private val placeRepository: PlaceRepository
) : ViewModel() {

    private val _selectedDayIndex = MutableStateFlow(1)
    val selectedDayIndex: StateFlow<Int> = _selectedDayIndex.asStateFlow()

    private val _stops = MutableStateFlow<List<MapStopItem>>(emptyList())
    val stops: StateFlow<List<MapStopItem>> = _stops.asStateFlow()

    private val _mapPins = MutableStateFlow<List<StaticMapPinView.MapPin>>(emptyList())
    val mapPins: StateFlow<List<StaticMapPinView.MapPin>> = _mapPins.asStateFlow()

    private val _routeSummary = MutableStateFlow(RouteSummary(0.0, 0, 0))
    val routeSummary: StateFlow<RouteSummary> = _routeSummary.asStateFlow()

    private val _selectedPinActivity = MutableStateFlow<MapStopItem?>(null)
    val selectedPinActivity: StateFlow<MapStopItem?> = _selectedPinActivity.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var routeJob: Job? = null

    fun observeDayRoute(
        tripId: Long,
        dayIndex: Int
    ) {
        if (tripId <= 0L || dayIndex <= 0) return
        _selectedDayIndex.value = dayIndex
        routeJob?.cancel()
        routeJob =
            viewModelScope.launch {
                placeRepository
                    .observeActivitiesByDay(tripId, dayIndex)
                    .catch { _errorMessage.value = it.message ?: DEFAULT_ERROR }
                    .collect { activities ->
                        val resolvedStops =
                            activities.map { activity ->
                                val place = activity.placeId?.let { placeRepository.getPlaceById(it) }
                                MapStopItem(
                                    activity = activity,
                                    place = place,
                                    lat = place?.latitude,
                                    lng = place?.longitude
                                )
                            }
                        _stops.value = resolvedStops
                        _routeSummary.value = placeRepository.getRouteSummaryForDay(tripId, dayIndex)

                        val currentSelectedId = _selectedPinActivity.value?.activity?.activityId
                        val nextSelected =
                            resolvedStops.firstOrNull { it.activity.activityId == currentSelectedId }
                                ?: resolvedStops.firstOrNull { it.hasValidCoordinates }
                                ?: resolvedStops.firstOrNull()
                        _selectedPinActivity.value = nextSelected
                        _mapPins.value = buildPins(resolvedStops, nextSelected?.activity?.activityId)
                    }
            }
    }

    fun selectDay(
        tripId: Long,
        dayIndex: Int
    ) {
        _selectedPinActivity.value = null
        observeDayRoute(tripId, dayIndex)
    }

    fun selectPin(activityId: Long?) {
        val currentStops = _stops.value
        val matched =
            if (activityId == null) {
                currentStops.firstOrNull { it.hasValidCoordinates } ?: currentStops.firstOrNull()
            } else {
                currentStops.firstOrNull { it.activity.activityId == activityId }
            }
        _selectedPinActivity.value = matched
        _mapPins.value = buildPins(currentStops, matched?.activity?.activityId)
    }

    fun consumeError() {
        _errorMessage.value = null
    }

    private fun buildPins(
        stops: List<MapStopItem>,
        selectedActivityId: Long?
    ): List<StaticMapPinView.MapPin> =
        stops.mapNotNull { stop ->
            if (!stop.hasValidCoordinates) return@mapNotNull null
            StaticMapPinView.MapPin(
                id = stop.activity.activityId,
                orderIndex = stop.activity.orderIndex,
                label = stop.activity.title,
                lat = stop.lat!!,
                lng = stop.lng!!,
                isSelected = stop.activity.activityId == selectedActivityId
            )
        }

    class Factory(
        private val placeRepository: PlaceRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MapViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return MapViewModel(placeRepository) as T
        }
    }

    companion object {
        private const val DEFAULT_ERROR = "Không thể tải lộ trình ngày"

        fun factory(context: Context): ViewModelProvider.Factory {
            val database = DatabaseProvider.getDatabase(context.applicationContext)
            return Factory(PlaceRepository(database))
        }
    }
}
