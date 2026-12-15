package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.data.remote.RoutesApi
import vn.udn.ute.tripmate.data.repository.RoutesDiskCache
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter
import java.security.MessageDigest
import java.time.Clock
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Lộ trình một ngày cho Google Maps (K-03). stops theo orderIndex; polyline từ Routes API hoặc đường thẳng dự phòng. */
data class DayRoute(
    val stops: List<Activity>,
    val polyline: List<LatLng>,
    val distanceKm: Double,
    val durationMin: Int,
    /** true: Routes API lỗi/mất mạng, vẽ đường thẳng và dùng số đã lưu (cộng các chặng orderIndex > 1). */
    val isFallback: Boolean,
)

/**
 * Bản đồ động (K-03, K-10). Chỉ tính lại khi danh sách điểm thật sự đổi (ID, tọa độ, thứ tự); kết quả đệm 24 giờ
 * theo mã băm tọa độ + phương tiện trong ViewModel (xoay màn hình không gọi lại) và trên đĩa (RoutesDiskCache,
 * mở lại app không gọi lại). Tối đa 25 điểm trung gian
 * mỗi lần gọi: lộ trình dài hơn được chia đoạn. Lỗi Routes ghi CrashReporter.recordNonFatal rồi dự phòng.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModel(
    private val scheduleRepository: ScheduleRepository,
    private val routesApi: RoutesApi,
    private val clock: Clock,
    private val diskCache: RoutesDiskCache? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val tripId = MutableStateFlow<String?>(null)
    private val currentTrip = MutableStateFlow<Trip?>(null)
    private val _selectedDay = MutableStateFlow(1)
    val selectedDay: StateFlow<Int> = _selectedDay.asStateFlow()

    private val _selectedFilter = MutableStateFlow(MapFilter.ALL)
    val selectedFilter: StateFlow<MapFilter> = _selectedFilter.asStateFlow()

    private val _selectedStopId = MutableStateFlow<String?>(null)
    val selectedStopId: StateFlow<String?> = _selectedStopId.asStateFlow()

    /** Đệm theo khóa băm; sống cùng ViewModel (qua xoay màn hình). */
    private val routeCache = HashMap<String, CachedRoute>()

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    fun bindTrip(trip: Trip?) {
        currentTrip.value = trip
        tripId.value = trip?.id
    }

    fun selectDay(dayIndex: Int) {
        if (dayIndex >= 1) {
            _selectedDay.value = dayIndex
            _selectedStopId.value = null
        }
    }

    fun selectFilter(filter: MapFilter) {
        if (_selectedFilter.value != filter) {
            _selectedFilter.value = filter
            _selectedStopId.value = null
        }
    }

    fun selectStop(activityId: String?) {
        _selectedStopId.value = activityId
    }

    val route: StateFlow<UiState<DayRoute>> =
        combine(tripId, _selectedDay, _selectedFilter, currentTrip) { trip, day, filter, tripObj ->
            RouteQuery(trip, day, filter, tripObj)
        }.flatMapLatest { (trip, day, filter, tripObj) ->
            if (trip == null) {
                flowOf(UiState.Empty)
            } else {
                scheduleRepository
                    .observeDay(trip, day)
                    .map { list -> filterStops(list, filter, tripObj) }
                    // So sánh trước khi vẽ: chỉ ID, thứ tự và tọa độ đổi mới tính lại (không vẽ lại mỗi snapshot).
                    .distinctUntilChangedBy { stops -> stops.map { StopKey(it.id, it.orderIndex, it.lat, it.lng) } }
                    .mapLatest<List<Activity>, UiState<DayRoute>> { stops ->
                        if (stops.isEmpty()) UiState.Empty else UiState.Success(buildRoute(stops))
                    }.catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    private suspend fun buildRoute(stops: List<Activity>): DayRoute {
        val points = stops.map { LatLng(it.lat, it.lng) }
        if (points.size < 2) return fallbackRoute(stops, points)
        // Routes API là dịch vụ tính phí của Google Maps Platform: mặc định tắt, dùng ước lượng miễn phí.
        if (!Constants.ROUTES_API_ENABLED) return fallbackRoute(stops, points)

        val key = cacheKey(points, TRAVEL_MODE)
        routeCache[key]?.takeIf { clock.millis() - it.savedAtMillis < CACHE_TTL_MS }?.let { return it.route.copy(stops = stops) }
        diskCache?.let { disk -> withContext(io) { disk.get(key) } }?.let { saved ->
            val cached = DayRoute(stops, saved.polyline, saved.distanceKm, saved.durationMin, isFallback = false)
            routeCache[key] = CachedRoute(cached, saved.savedAtMillis)
            return cached
        }

        return try {
            val legs = points.windowedForRoutes().map { routesApi.compute(it) }
            val result =
                DayRoute(
                    stops = stops,
                    polyline = legs.flatMapIndexed { i, leg -> if (i == 0) leg.polyline else leg.polyline.drop(1) },
                    distanceKm = legs.sumOf { it.distanceMeters } / METERS_PER_KM,
                    durationMin = legs.sumOf { it.durationSeconds } / SECONDS_PER_MIN,
                    isFallback = false,
                )
            val now = clock.millis()
            routeCache[key] = CachedRoute(result, now)
            diskCache?.let { disk ->
                val entry = RoutesDiskCache.Entry(result.polyline, result.distanceKm, result.durationMin, now)
                withContext(io) { disk.put(key, entry) }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashReporter.recordNonFatal(e)
            fallbackRoute(stops, points)
        }
    }

    private data class CachedRoute(
        val route: DayRoute,
        val savedAtMillis: Long,
    )

    enum class MapFilter { ALL, SCHEDULE, FOOD, HOTEL }

    private data class RouteQuery(
        val tripId: String?,
        val day: Int,
        val filter: MapFilter,
        val trip: Trip?,
    )

    private data class StopKey(
        val id: String,
        val orderIndex: Int,
        val lat: Double,
        val lng: Double,
    )

    companion object {
        private const val TRAVEL_MODE = "DRIVE"
        private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
        private const val METERS_PER_KM = 1000.0
        private const val SECONDS_PER_MIN = 60
        private const val EARTH_RADIUS_KM = 6371.0

        /** Đường thực tế dài hơn đường chim bay khoảng 30% trong đô thị Việt Nam. */
        private const val ROAD_FACTOR = 1.3

        /** Tốc độ trung bình đi xe máy/ô tô trong phố. */
        private const val CITY_SPEED_KMH = 25.0
        private const val MINUTES_PER_HOUR = 60.0

        /** Điểm đầu + 25 điểm trung gian + điểm cuối. */
        private const val MAX_POINTS_PER_CALL = 27
        private const val DEFAULT_ERROR = "Không tải được lộ trình"
        private val FOOD_CATEGORIES = setOf("FOOD", "CAFE", "NIGHT_MARKET")

        /** Hàm thuần: tọa độ dùng được (không 0,0, trong khoảng hợp lệ). */
        internal fun Activity.hasValidCoordinates(): Boolean =
            lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)

        /** Lọc điểm trên bản đồ theo chip Tất cả / Lịch trình / Ẩm thực / Khách sạn. */
        internal fun filterStops(
            stops: List<Activity>,
            filter: MapFilter,
            trip: Trip?,
        ): List<Activity> {
            val valid = stops.filter { it.hasValidCoordinates() }.sortedBy { it.orderIndex }
            return when (filter) {
                MapFilter.ALL -> valid
                MapFilter.SCHEDULE -> valid.filter { it.category.uppercase() !in FOOD_CATEGORIES && !it.category.equals("HOTEL", true) }
                MapFilter.FOOD -> valid.filter { it.category.uppercase() in FOOD_CATEGORIES }
                MapFilter.HOTEL -> {
                    val hotels = valid.filter { it.category.equals("HOTEL", true) }
                    val lodging =
                        trip
                            ?.takeIf {
                                it.lodgingLat.isFinite() &&
                                    it.lodgingLng.isFinite() &&
                                    it.lodgingLat in -90.0..90.0 &&
                                    it.lodgingLng in -180.0..180.0 &&
                                    !(it.lodgingLat == 0.0 && it.lodgingLng == 0.0)
                            }?.let { t ->
                                Activity(
                                    id = "lodging-${t.id}",
                                    tripId = t.id,
                                    dayIndex = 1,
                                    orderIndex = 0,
                                    placeId = null,
                                    title = t.lodgingName.ifBlank { "Khách sạn lưu trú" },
                                    location = t.destination,
                                    lat = t.lodgingLat,
                                    lng = t.lodgingLng,
                                    startTimeMin = 0,
                                    endTimeMin = 0,
                                    travelFromPrevMin = 0,
                                    distanceFromPrevKm = 0.0,
                                    status = "PENDING",
                                    category = "HOTEL",
                                    note = "Điểm lưu trú của nhóm",
                                )
                            }
                    if (lodging == null || hotels.any { it.title.equals(lodging.title, ignoreCase = true) }) {
                        hotels
                    } else {
                        listOf(lodging) + hotels
                    }
                }
            }
        }

        /**
         * Lộ trình miễn phí (Mục 5.1): đường thẳng nối các điểm; km và phút cộng các chặng orderIndex > 1.
         * Chặng đã lưu số (distanceFromPrevKm, travelFromPrevMin) thì dùng số đã lưu; chưa có (lịch do app tự xếp
         * ghi 0) thì ước lượng từ tọa độ: khoảng cách chim bay nhân hệ số đường phố, thời gian theo tốc độ đi trong phố.
         * Mẫu Ngày 1: 4,8 + 8,2 + 5,5 = 18,5 km; 12 + 18 + 15 = 45 phút.
         */
        internal fun fallbackRoute(
            stops: List<Activity>,
            points: List<LatLng>,
        ): DayRoute {
            var distanceKm = 0.0
            var durationMin = 0
            stops.forEachIndexed { index, stop ->
                if (stop.orderIndex <= 1 || index == 0) return@forEachIndexed
                val prev = stops[index - 1]
                val estimatedKm = estimateRoadKm(prev.lat, prev.lng, stop.lat, stop.lng)
                distanceKm += if (stop.distanceFromPrevKm > 0) stop.distanceFromPrevKm else estimatedKm
                durationMin += if (stop.travelFromPrevMin > 0) stop.travelFromPrevMin else estimateMinutes(estimatedKm)
            }
            return DayRoute(
                stops = stops,
                polyline = points,
                distanceKm = Math.round(distanceKm * 10) / 10.0,
                durationMin = durationMin,
                isFallback = true,
            )
        }

        /** Khoảng cách chim bay (Haversine) nhân hệ số đường phố; tọa độ không hợp lệ thì 0. */
        internal fun estimateRoadKm(
            lat1: Double,
            lng1: Double,
            lat2: Double,
            lng2: Double,
        ): Double {
            if (listOf(lat1, lng1, lat2, lng2).any { !it.isFinite() }) return 0.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLng = Math.toRadians(lng2 - lng1)
            val a =
                sin(dLat / 2).pow(2) +
                    cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
            val straightKm = 2 * EARTH_RADIUS_KM * atan2(sqrt(a), sqrt(1 - a))
            return straightKm * ROAD_FACTOR
        }

        /** Phút đi xe trong phố, làm tròn lên; chặng có quãng đường thì ít nhất 1 phút. */
        internal fun estimateMinutes(roadKm: Double): Int =
            if (roadKm <= 0.0) 0 else ceil(roadKm / CITY_SPEED_KMH * MINUTES_PER_HOUR).toInt().coerceAtLeast(1)

        /** Chia thành các đoạn tối đa 27 điểm, đoạn sau bắt đầu ở điểm cuối của đoạn trước. */
        internal fun List<LatLng>.windowedForRoutes(): List<List<LatLng>> =
            if (size <= MAX_POINTS_PER_CALL) {
                listOf(this)
            } else {
                windowed(MAX_POINTS_PER_CALL, MAX_POINTS_PER_CALL - 1, partialWindows = true).filter { it.size >= 2 }
            }

        internal fun cacheKey(
            points: List<LatLng>,
            mode: String,
        ): String =
            (points.joinToString("|") { "%.6f,%.6f".format(java.util.Locale.ROOT, it.latitude, it.longitude) } + "#" + mode)
                .let { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()) }
                .joinToString("") { "%02x".format(it) }
    }
}
