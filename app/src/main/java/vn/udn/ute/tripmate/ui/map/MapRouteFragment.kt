package vn.udn.ute.tripmate.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.LocationManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.material.chip.Chip
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentMapRouteBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.utils.MapsDirections
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.DayRoute
import vn.udn.ute.tripmate.viewmodel.MapViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Bản đồ động (K-03, frame 20, Tab 4) bằng Google Maps SDK. Marker theo orderIndex, polyline từ Routes API
 * (đường thẳng nét đứt khi dự phòng), tự zoom vừa lộ trình. Chỉ xóa và vẽ lại khi danh sách điểm thật sự đổi.
 * Vị trí hiện tại chỉ bật khi được cấp ACCESS_FINE_LOCATION; từ chối vẫn dùng bình thường.
 */
class MapRouteFragment :
    Fragment(),
    TopLevelDestination {
    override val navId: Int = R.id.nav_map

    private var _binding: FragmentMapRouteBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: MapViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var googleMap: GoogleMap? = null
    private val markers = HashMap<String, Marker>()
    private var polyline: Polyline? = null
    private var drawnKey: List<Any>? = null
    private var currentRoute: DayRoute? = null
    private var totalDays = 0
    private var isUpdatingDayChips = false

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                enableMyLocation()
                if (pendingCenterMyLocation) centerOnMyLocation()
            } else if (pendingCenterMyLocation) {
                _binding?.root?.showSnackbar(getString(R.string.map_location_denied))
            }
            pendingCenterMyLocation = false
        }
    private var pendingCenterMyLocation = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentMapRouteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        totalDays = 0
        val mapFragment =
            childFragmentManager.findFragmentById(R.id.mapContainer) as? SupportMapFragment
                ?: SupportMapFragment.newInstance().also {
                    childFragmentManager.beginTransaction().replace(R.id.mapContainer, it).commitNow()
                }
        mapFragment.getMapAsync(::onMapReady)

        binding.btnRecenterMap.setOnClickListener {
            viewModel.selectStop(null)
            currentRoute?.let { fitCamera(it, animate = true) }
        }
        binding.btnMyLocation.setOnClickListener { onMyLocationClick() }
        binding.btnNavigateMaps.setOnClickListener { navigateToSelectedStop() }
        binding.cgMapFilters.setOnCheckedStateChangeListener { _, checkedIds ->
            val filter =
                when (checkedIds.firstOrNull()) {
                    R.id.chipMapSchedule -> MapViewModel.MapFilter.SCHEDULE
                    R.id.chipMapFood -> MapViewModel.MapFilter.FOOD
                    R.id.chipMapHotel -> MapViewModel.MapFilter.HOTEL
                    else -> MapViewModel.MapFilter.ALL
                }
            viewModel.selectFilter(filter)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch { viewModel.selectedDay.collect(::syncSelectedDayChip) }
                launch { viewModel.selectedFilter.collect(::syncFilterChip) }
                launch { viewModel.route.collect(::renderRoute) }
                launch {
                    combine(viewModel.route, viewModel.selectedStopId) { state, id -> state to id }
                        .collect { (state, id) -> renderSelectedStop(state, id) }
                }
            }
        }
    }

    override fun onDestroyView() {
        googleMap?.setOnMarkerClickListener(null)
        googleMap = null
        markers.clear()
        polyline = null
        drawnKey = null
        super.onDestroyView()
        _binding = null
    }

    private fun onMapReady(map: GoogleMap) {
        if (_binding == null) return
        googleMap = map
        val density = resources.displayMetrics.density
        map.setPadding(0, (MAP_TOP_PADDING_DP * density).toInt(), 0, (MAP_BOTTOM_PADDING_DP * density).toInt())
        map.uiSettings.isMapToolbarEnabled = false
        map.uiSettings.isMyLocationButtonEnabled = false
        map.setOnMarkerClickListener { marker ->
            viewModel.selectStop(marker.tag as? String)
            false
        }
        drawnKey = null
        currentRoute?.let(::drawRoute)
        if (hasLocationPermission()) {
            enableMyLocation()
        } else {
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun bindTrip(trip: Trip?) {
        viewModel.bindTrip(trip)
        binding.hsvMapDays.isVisible = trip != null
        binding.hsvMapFilters.isVisible = trip != null
        if (trip == null) {
            totalDays = 0
            binding.cgMapDays.removeAllViews()
            binding.tvMapHeaderTitle.text = getString(R.string.map_no_trip)
            return
        }
        val days = (ChronoUnit.DAYS.between(trip.startDate, trip.endDate) + 1).toInt().coerceAtLeast(1)
        if (days != totalDays) {
            totalDays = days
            buildDayChips(days)
            if (viewModel.selectedDay.value > days) viewModel.selectDay(1)
            syncSelectedDayChip(viewModel.selectedDay.value)
        }
    }

    private fun renderRoute(state: UiState<DayRoute>) {
        val day = viewModel.selectedDay.value
        val destination =
            session.currentTrip.value
                ?.destination
                .orEmpty()
        val route = (state as? UiState.Success)?.data
        currentRoute = route
        when {
            route != null -> {
                val km = String.format(VN_LOCALE, "%.1f", route.distanceKm)
                binding.tvMapHeaderTitle.text = getString(R.string.map_header_with_stops, day, destination, route.stops.size)
                binding.tvRouteTitle.text = getString(R.string.map_route_title, day, km)
                binding.tvRouteSummary.text =
                    if (route.isFallback) {
                        getString(R.string.map_summary_saved, km, route.durationMin)
                    } else {
                        getString(R.string.map_summary, km, route.durationMin)
                    }
                drawRoute(route)
            }
            state is UiState.Error -> {
                binding.tvRouteTitle.text = getString(R.string.map_route_error)
                binding.tvRouteSummary.text = state.message
                clearMap()
            }
            state is UiState.Empty -> {
                binding.tvMapHeaderTitle.text =
                    if (destination.isBlank()) {
                        getString(
                            R.string.day_label,
                            day,
                        )
                    } else {
                        getString(R.string.map_day_destination, day, destination)
                    }
                binding.tvRouteTitle.text = getString(R.string.map_route_title_day, day)
                binding.tvRouteSummary.text = getString(R.string.map_no_coordinates)
                clearMap()
            }
            else -> binding.tvRouteSummary.text = getString(R.string.state_loading)
        }
    }

    /** So sánh trước khi vẽ: cùng ID, thứ tự, tọa độ và đường đi thì giữ nguyên marker/polyline. */
    private fun drawRoute(route: DayRoute) {
        val map = googleMap ?: return
        val key = route.stops.map { listOf(it.id, it.orderIndex, it.lat, it.lng) } + listOf(route.polyline.size, route.isFallback)
        if (key == drawnKey) return
        val shouldFit = drawnKey == null || drawnKey?.size != key.size
        clearMap()
        drawnKey = key
        val primary = ContextCompat.getColor(requireContext(), R.color.color_primary)
        route.stops.forEach { stop ->
            map
                .addMarker(
                    MarkerOptions()
                        .position(
                            com.google.android.gms.maps.model
                                .LatLng(stop.lat, stop.lng),
                        ).title("${stop.orderIndex}. ${stop.title}")
                        .snippet(DailyActivityAdapter.formatMinutes(stop.startTimeMin))
                        .icon(pillIcon(stop, selected = false))
                        .anchor(PILL_ANCHOR_X, PILL_ANCHOR_Y),
                )?.let { marker ->
                    marker.tag = stop.id
                    markers[stop.id] = marker
                }
        }
        if (route.polyline.size >= 2) {
            val options =
                PolylineOptions()
                    .addAll(route.polyline)
                    .color(primary)
                    .width(POLYLINE_WIDTH_DP * resources.displayMetrics.density)
            if (route.isFallback) options.pattern(listOf(Dash(DASH_PX), Gap(GAP_PX)))
            polyline = map.addPolyline(options)
        }
        if (shouldFit) fitCamera(route, animate = false)
    }

    private fun clearMap() {
        markers.values.forEach(Marker::remove)
        markers.clear()
        polyline?.remove()
        polyline = null
        drawnKey = null
    }

    private fun fitCamera(
        route: DayRoute,
        animate: Boolean,
    ) {
        val map = googleMap ?: return
        val points =
            route.polyline.ifEmpty {
                route.stops.map {
                    com.google.android.gms.maps.model
                        .LatLng(it.lat, it.lng)
                }
            }
        if (points.isEmpty()) return
        val update =
            if (points.size == 1) {
                CameraUpdateFactory.newLatLngZoom(points.first(), SINGLE_STOP_ZOOM)
            } else {
                val bounds = LatLngBounds.builder().apply { points.forEach(::include) }.build()
                val w = binding.root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                val h = binding.root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                CameraUpdateFactory.newLatLngBounds(bounds, w, h, (BOUNDS_PADDING_DP * resources.displayMetrics.density).toInt())
            }
        try {
            if (animate) map.animateCamera(update) else map.moveCamera(update)
        } catch (_: IllegalStateException) {
            map.setOnMapLoadedCallback { googleMap?.moveCamera(update) }
        }
    }

    private fun renderSelectedStop(
        state: UiState<DayRoute>,
        selectedId: String?,
    ) {
        val route = (state as? UiState.Success)?.data
        val stops = route?.stops.orEmpty()
        val hasStops = stops.isNotEmpty()
        val stop = stops.firstOrNull { it.id == selectedId } ?: stops.firstOrNull()
        binding.cardSelectedStop.isVisible = stop != null
        binding.tvEmptyMapStop.isVisible = state is UiState.Empty || (state is UiState.Success && !hasStops)
        binding.btnNavigateMaps.isEnabled = hasStops
        stops.forEach { s -> markers[s.id]?.setIcon(pillIcon(s, selected = s.id == stop?.id)) }
        if (stop == null) return
        binding.ivSelectedStopThumb.setImageResource(DailyActivityAdapter.categoryThumbRes(stop.category))
        binding.tvSelectedStopOrderTime.text =
            if (stop.orderIndex <= 0) {
                getString(R.string.map_filter_hotel)
            } else {
                getString(R.string.map_stop_title, stop.orderIndex, DailyActivityAdapter.formatMinutes(stop.startTimeMin))
            }
        binding.tvSelectedStopName.text = stop.title
        binding.tvSelectedStopMeta.text =
            if (stop.orderIndex <= 1) {
                stop.location.ifBlank { getString(R.string.map_stop_start_fallback) }
            } else {
                getString(R.string.map_stop_distance, String.format(VN_LOCALE, "%.1f", stop.distanceFromPrevKm), stop.travelFromPrevMin)
            }
    }

    /**
     * Đã chọn một điểm: dẫn đường tới điểm đó (google.navigation, không có app Maps thì mở URL trên trình duyệt).
     * Chưa chọn: mở cả lộ trình trong ngày bằng Maps URLs (tối đa 9 điểm dừng mỗi đoạn, dài hơn thì chia đoạn
     * và Snackbar cho mở đoạn tiếp theo).
     */
    private fun navigateToSelectedStop() {
        val route = currentRoute ?: return
        val selected: Activity? = route.stops.firstOrNull { it.id == viewModel.selectedStopId.value }
        if (selected != null) {
            if (!MapsDirections.navigateTo(requireContext(), MapsDirections.Point(selected.lat, selected.lng))) {
                binding.root.showSnackbar(getString(R.string.map_no_navigation_app))
            }
            return
        }
        val urls = MapsDirections.routeUrls(null, route.stops.map { MapsDirections.Point(it.lat, it.lng) })
        openRouteSegment(urls, 0)
    }

    private fun openRouteSegment(
        urls: List<String>,
        index: Int,
    ) {
        val url = urls.getOrNull(index) ?: return
        if (!MapsDirections.openUrl(requireContext(), url)) {
            binding.root.showSnackbar(getString(R.string.map_no_navigation_app))
            return
        }
        if (index + 1 < urls.size) {
            com.google.android.material.snackbar.Snackbar
                .make(binding.root, getString(R.string.map_route_segment, index + 1, urls.size), LONG_SNACKBAR_MS)
                .setAction(R.string.map_route_next_segment) { openRouteSegment(urls, index + 1) }
                .show()
        }
    }

    /** Marker dạng viên thuốc "1 - Mỹ Khê" (nền xanh chính, chữ trắng; đang chọn thì viền đậm hơn). */
    private fun pillIcon(
        stop: Activity,
        selected: Boolean,
    ): com.google.android.gms.maps.model.BitmapDescriptor {
        val density = resources.displayMetrics.density
        val shortTitle = shortStopName(stop.title)
        val prefix = if (stop.orderIndex <= 0) "KS" else stop.orderIndex.toString()
        val label = "$prefix - $shortTitle"
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = PILL_TEXT_SP * density
                typeface = Typeface.DEFAULT_BOLD
                color = ContextCompat.getColor(requireContext(), R.color.color_text_on_primary)
            }
        val padH = PILL_PAD_H_DP * density
        val height = PILL_HEIGHT_DP * density
        val stroke = (if (selected) PILL_STROKE_SELECTED_DP else PILL_STROKE_DP) * density
        val width = paint.measureText(label) + padH * 2
        val bitmap = Bitmap.createBitmap((width + stroke * 2).toInt(), (height + stroke * 2).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(stroke, stroke, stroke + width, stroke + height)
        val radius = height / 2
        canvas.drawRoundRect(
            RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
            radius + stroke,
            radius + stroke,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE },
        )
        val fill = if (selected) R.color.color_primary_pressed else R.color.color_primary
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(requireContext(), fill) })
        val baseline = rect.centerY() - (paint.descent() + paint.ascent()) / 2
        canvas.drawText(label, rect.left + padH, baseline, paint)
        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun onMyLocationClick() {
        if (hasLocationPermission()) {
            enableMyLocation()
            centerOnMyLocation()
        } else {
            pendingCenterMyLocation = true
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    @SuppressLint("MissingPermission")
    private fun centerOnMyLocation() {
        val map = googleMap ?: return
        val manager = requireContext().getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val location =
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .firstNotNullOfOrNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
        if (location != null) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(
                    com.google.android.gms.maps.model.LatLng(location.latitude, location.longitude),
                    SINGLE_STOP_ZOOM,
                ),
            )
        } else {
            binding.root.showSnackbar(getString(R.string.map_location_unavailable))
            currentRoute?.let { fitCamera(it, animate = true) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocation() {
        if (hasLocationPermission()) googleMap?.isMyLocationEnabled = true
    }

    private fun syncFilterChip(filter: MapViewModel.MapFilter) {
        val targetId =
            when (filter) {
                MapViewModel.MapFilter.ALL -> R.id.chipMapAll
                MapViewModel.MapFilter.SCHEDULE -> R.id.chipMapSchedule
                MapViewModel.MapFilter.FOOD -> R.id.chipMapFood
                MapViewModel.MapFilter.HOTEL -> R.id.chipMapHotel
            }
        if (binding.cgMapFilters.checkedChipId != targetId) binding.cgMapFilters.check(targetId)
    }

    private fun shortStopName(title: String): String {
        val stripped =
            listOf("Bãi biển ", "Bán đảo ", "Phố cổ ", "Khách sạn ", "Hải sản ", "Chợ đêm ")
                .fold(title.trim()) { acc, prefix ->
                    if (acc.startsWith(prefix, ignoreCase = true) && acc.length > prefix.length) acc.drop(prefix.length) else acc
                }
        return stripped.take(PILL_MAX_CHARS)
    }

    private fun buildDayChips(days: Int) {
        val context = requireContext()
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val primary = ContextCompat.getColor(context, R.color.color_primary)
        val bgColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_bg_surface)))
        val textColors =
            ColorStateList(
                states,
                intArrayOf(
                    ContextCompat.getColor(context, R.color.color_text_on_button_primary),
                    ContextCompat.getColor(context, R.color.color_text_primary),
                ),
            )
        val strokeColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_divider)))
        val density = resources.displayMetrics.density
        isUpdatingDayChips = true
        binding.cgMapDays.removeAllViews()
        for (day in 1..days) {
            binding.cgMapDays.addView(
                Chip(context).apply {
                    id = View.generateViewId()
                    tag = day
                    text = getString(R.string.day_label, day)
                    isCheckable = true
                    isCheckedIconVisible = false
                    chipBackgroundColor = bgColors
                    setTextColor(textColors)
                    chipStrokeColor = strokeColors
                    chipStrokeWidth = density
                    chipCornerRadius = CHIP_RADIUS_DP * density
                },
            )
        }
        isUpdatingDayChips = false
        binding.cgMapDays.setOnCheckedStateChangeListener { group, checkedIds ->
            if (isUpdatingDayChips) return@setOnCheckedStateChangeListener
            val checkedId = checkedIds.firstOrNull()
            val chip = (0 until group.childCount).map(group::getChildAt).firstOrNull { it.id == checkedId }
            (chip?.tag as? Int)?.let(viewModel::selectDay)
        }
    }

    private fun syncSelectedDayChip(dayIndex: Int) {
        isUpdatingDayChips = true
        try {
            for (i in 0 until binding.cgMapDays.childCount) {
                val child = binding.cgMapDays.getChildAt(i)
                if ((child.tag as? Int) == dayIndex && binding.cgMapDays.checkedChipId != child.id) binding.cgMapDays.check(child.id)
            }
        } finally {
            isUpdatingDayChips = false
        }
    }

    companion object {
        private const val PILL_TEXT_SP = 12f
        private const val PILL_PAD_H_DP = 10f
        private const val PILL_HEIGHT_DP = 26f
        private const val PILL_STROKE_DP = 2f
        private const val PILL_STROKE_SELECTED_DP = 3f
        private const val PILL_MAX_CHARS = 18
        private const val PILL_ANCHOR_X = 0.5f
        private const val PILL_ANCHOR_Y = 1f
        private const val LONG_SNACKBAR_MS = 8000
        private const val POLYLINE_WIDTH_DP = 5f
        private const val DASH_PX = 24f
        private const val GAP_PX = 14f
        private const val SINGLE_STOP_ZOOM = 15f
        private const val BOUNDS_PADDING_DP = 48
        private const val MAP_TOP_PADDING_DP = 160
        private const val MAP_BOTTOM_PADDING_DP = 16
        private const val CHIP_RADIUS_DP = 18f
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(): MapRouteFragment = MapRouteFragment()
    }
}
