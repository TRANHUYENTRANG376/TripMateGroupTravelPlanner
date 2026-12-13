package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import vn.udn.ute.tripmate.data.remote.RoutesApi
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter

data class DayRoute(
    val stops: List<Activity>,
    val polyline: List<LatLng>,
    val distanceKm: Double,
    val durationMin: Int,
    val isFallback: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModel(
    private val scheduleRepository: ScheduleRepository,
    private val routesApi: RoutesApi,
    private val clock: Clock
) : ViewModel() {

    private val tripId = MutableStateFlow<String?>(null)
    private val _selectedDay = MutableStateFlow(1)
    val selectedDay: StateFlow<Int> = _selectedDay.asStateFlow()

    private val _selectedStopId = MutableStateFlow<String?>(null)
    val selectedStopId: StateFlow<String?> = _selectedStopId.asStateFlow()

    private val routeCache = HashMap<String, CachedRoute>()

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    fun selectDay(dayIndex: Int) {
        if (dayIndex >= 1) {
            _selectedDay.value = dayIndex
            _selectedStopId.value = null
        }
    }

    fun selectStop(activityId: String?) {
        _selectedStopId.value = activityId
    }

    val route: StateFlow<UiState<DayRoute>> =
        combine(tripId, _selectedDay) { trip, day -> trip to day }
            .flatMapLatest { (trip, day) ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    scheduleRepository.observeDay(trip, day)
                        .map { list -> list.filter { it.hasValidCoordinates() }.sortedBy { it.orderIndex } }
                        .distinctUntilChangedBy { stops -> stops.map { StopKey(it.id, it.orderIndex, it.lat, it.lng) } }
                        .mapLatest<List<Activity>, UiState<DayRoute>> { stops ->
                            if (stops.isEmpty()) UiState.Empty else UiState.Success(buildRoute(stops))
                        }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    private suspend fun buildRoute(stops: List<Activity>): DayRoute {
        val points = stops.map { LatLng(it.lat, it.lng) }
        if (points.size < 2) return fallbackRoute(stops, points)

        val key = cacheKey(points, TRAVEL_MODE)
        routeCache[key]?.takeIf { clock.millis() - it.savedAtMillis < CACHE_TTL_MS }?.let { return it.route.copy(stops = stops) }

        return try {
            val legs = points.windowedForRoutes().map { routesApi.compute(it) }
            val result = DayRoute(
                stops = stops,
                polyline = legs.flatMapIndexed { i, leg -> if (i == 0) leg.polyline else leg.polyline.drop(1) },
                distanceKm = legs.sumOf { it.distanceMeters } / METERS_PER_KM,
                durationMin = legs.sumOf { it.durationSeconds } / SECONDS_PER_MIN,
                isFallback = false
            )
            routeCache[key] = CachedRoute(result, clock.millis())
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashReporter.recordNonFatal(e)
            fallbackRoute(stops, points)
        }
    }

    private data class CachedRoute(val route: DayRoute, val savedAtMillis: Long)
    private data class StopKey(val id: String, val orderIndex: Int, val lat: Double, val lng: Double)

    companion object {
        private const val TRAVEL_MODE = "DRIVE"
        private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
        private const val METERS_PER_KM = 1000.0
        private const val SECONDS_PER_MIN = 60
        private const val MAX_POINTS_PER_CALL = 27
        private const val DEFAULT_ERROR = "Không tải được lộ trình"

        internal fun Activity.hasValidCoordinates(): Boolean =
            lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)

        internal fun fallbackRoute(stops: List<Activity>, points: List<LatLng>): DayRoute {
            val legs = stops.filter { it.orderIndex > 1 }
            return DayRoute(
                stops = stops,
                polyline = points,
                distanceKm = legs.sumOf { it.distanceFromPrevKm },
                durationMin = legs.sumOf { it.travelFromPrevMin },
                isFallback = true
            )
        }

        internal fun List<LatLng>.windowedForRoutes(): List<List<LatLng>> =
            if (size <= MAX_POINTS_PER_CALL) {
                listOf(this)
            } else {
                windowed(MAX_POINTS_PER_CALL, MAX_POINTS_PER_CALL - 1, partialWindows = true).filter { it.size >= 2 }
            }

        internal fun cacheKey(points: List<LatLng>, mode: String): String =
            (points.joinToString("|") { "%.6f,%.6f".format(java.util.Locale.ROOT, it.latitude, it.longitude) } + "#" + mode)
                .hashCode().toString()
    }
}
