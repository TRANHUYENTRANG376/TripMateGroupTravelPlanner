package vn.udn.ute.tripmate.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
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
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentMapRouteBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.DayRoute
import vn.udn.ute.tripmate.viewmodel.MapViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class MapRouteFragment : Fragment() {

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
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) enableMyLocation() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapRouteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        totalDays = 0
        val mapFragment = childFragmentManager.findFragmentById(R.id.mapContainer) as? SupportMapFragment
            ?: SupportMapFragment.newInstance().also {
                childFragmentManager.beginTransaction().replace(R.id.mapContainer, it).commitNow()
            }
        mapFragment.getMapAsync(::onMapReady)

        binding.btnRecenterMap.setOnClickListener {
            viewModel.selectStop(null)
            currentRoute?.let { fitCamera(it, animate = true) }
        }
        binding.btnNavigateMaps.setOnClickListener { navigateToSelectedStop() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch { viewModel.selectedDay.collect(::syncSelectedDayChip) }
                launch { viewModel.route.collect(::renderRoute) }
                launch {
                    combine(viewModel.route, viewModel.selectedStopId) { state, id -> state to id }
                        .collect { (state, id) -> renderSelectedStop((state as? UiState.Success)?.data, id) }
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
        viewModel.bind(trip?.id)
        binding.hsvMapDays.isVisible = trip != null
        if (trip == null) {
            totalDays = 0
            binding.cgMapDays.removeAllViews()
            binding.tvMapHeaderTitle.text = "Chưa có chuyến đi nào"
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
        val destination = session.currentTrip.value?.destination.orEmpty()
        val route = (state as? UiState.Success)?.data
        currentRoute = route
        when {
            route != null -> {
                val km = String.format(VN_LOCALE, "%.1f", route.distanceKm)
                binding.tvMapHeaderTitle.text = "Ngày $day · $destination (${route.stops.size} điểm)"
                binding.tvRouteTitle.text = "Lộ trình Ngày $day · $km km"
                binding.tvRouteSummary.text = if (route.isFallback) {
                    "$km km · Ước tính ${route.durationMin} phút (số đã lưu, chưa tải được đường đi)"
                } else {
                    "$km km · Ước tính ${route.durationMin} phút"
                }
                drawRoute(route)
            }
            state is UiState.Error -> {
                binding.tvRouteTitle.text = "Không tải được lộ trình"
                binding.tvRouteSummary.text = state.message
                clearMap()
            }
            state is UiState.Empty -> {
                binding.tvMapHeaderTitle.text = if (destination.isBlank()) "Ngày $day" else "Ngày $day · $destination"
                binding.tvRouteTitle.text = "Lộ trình Ngày $day"
                binding.tvRouteSummary.text = "Chưa có điểm nào có tọa độ trong ngày này"
                clearMap()
            }
            else -> binding.tvRouteSummary.text = getString(R.string.state_loading)
        }
    }

    private fun drawRoute(route: DayRoute) {
        val map = googleMap ?: return
        val key = route.stops.map { listOf(it.id, it.orderIndex, it.lat, it.lng) } + listOf(route.polyline.size, route.isFallback)
        if (key == drawnKey) return
        val shouldFit = drawnKey == null || drawnKey?.size != key.size
        clearMap()
        drawnKey = key
        val primary = ContextCompat.getColor(requireContext(), R.color.color_primary)
        route.stops.forEach { stop ->
            map.addMarker(
                MarkerOptions()
                    .position(com.google.android.gms.maps.model.LatLng(stop.lat, stop.lng))
                    .title("${stop.orderIndex}. ${stop.title}")
                    .snippet(DailyActivityAdapter.formatMinutes(stop.startTimeMin))
                    .icon(BitmapDescriptorFactory.defaultMarker(MARKER_HUE))
            )?.let { marker ->
                marker.tag = stop.id
                markers[stop.id] = marker
            }
        }
        if (route.polyline.size >= 2) {
            val options = PolylineOptions()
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

    private fun fitCamera(route: DayRoute, animate: Boolean) {
        val map = googleMap ?: return
        val points = route.polyline.ifEmpty { route.stops.map { com.google.android.gms.maps.model.LatLng(it.lat, it.lng) } }
        if (points.isEmpty()) return
        val update = if (points.size == 1) {
            CameraUpdateFactory.newLatLngZoom(points.first(), SINGLE_STOP_ZOOM)
        } else {
            val bounds = LatLngBounds.builder().apply { points.forEach(::include) }.build()
            CameraUpdateFactory.newLatLngBounds(bounds, (BOUNDS_PADDING_DP * resources.displayMetrics.density).toInt())
        }
        try {
            if (animate) map.animateCamera(update) else map.moveCamera(update)
        } catch (_: IllegalStateException) {
            map.setOnMapLoadedCallback { googleMap?.moveCamera(update) }
        }
    }

    private fun renderSelectedStop(route: DayRoute?, selectedId: String?) {
        val stop = route?.stops?.firstOrNull { it.id == selectedId }
        binding.cardSelectedStop.isVisible = stop != null
        binding.tvEmptyMapStop.isVisible = stop == null
        binding.btnNavigateMaps.isEnabled = route?.stops?.isNotEmpty() == true
        markers.forEach { (id, marker) ->
            marker.setIcon(BitmapDescriptorFactory.defaultMarker(if (id == selectedId) SELECTED_MARKER_HUE else MARKER_HUE))
        }
        if (stop == null) return
        binding.ivSelectedStopThumb.setImageResource(R.drawable.ic_nav_map)
        binding.tvSelectedStopOrderTime.text = "Điểm ${stop.orderIndex} · ${DailyActivityAdapter.formatMinutes(stop.startTimeMin)}"
        binding.tvSelectedStopName.text = stop.title
        binding.tvSelectedStopMeta.text = if (stop.orderIndex <= 1) {
            stop.location.ifBlank { "Điểm đầu ngày" }
        } else {
            "Cách ${String.format(VN_LOCALE, "%.1f", stop.distanceFromPrevKm)} km · ${stop.travelFromPrevMin}p"
        }
    }

    private fun navigateToSelectedStop() {
        val route = currentRoute ?: return
        val stop: Activity = route.stops.firstOrNull { it.id == viewModel.selectedStopId.value } ?: route.stops.firstOrNull() ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${stop.lat},${stop.lng}"))
            .setPackage(GOOGLE_MAPS_PACKAGE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${stop.lat},${stop.lng}?q=${stop.lat},${stop.lng}(${Uri.encode(stop.title)})")))
            } catch (_: ActivityNotFoundException) {
                binding.root.showSnackbar("Không tìm thấy ứng dụng bản đồ để dẫn đường")
            }
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun enableMyLocation() {
        if (hasLocationPermission()) googleMap?.isMyLocationEnabled = true
    }

    private fun buildDayChips(days: Int) {
        val context = requireContext()
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val primary = ContextCompat.getColor(context, R.color.color_primary)
        val bgColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_bg_surface)))
        val textColors = ColorStateList(
            states,
            intArrayOf(ContextCompat.getColor(context, R.color.color_text_on_primary), ContextCompat.getColor(context, R.color.color_text_primary))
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
                    text = "Ngày $day"
                    isCheckable = true
                    isCheckedIconVisible = false
                    chipBackgroundColor = bgColors
                    setTextColor(textColors)
                    chipStrokeColor = strokeColors
                    chipStrokeWidth = density
                    chipCornerRadius = CHIP_RADIUS_DP * density
                }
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
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val MARKER_HUE = 165f
        private const val SELECTED_MARKER_HUE = BitmapDescriptorFactory.HUE_ORANGE
        private const val POLYLINE_WIDTH_DP = 5f
        private const val DASH_PX = 24f
        private const val GAP_PX = 14f
        private const val SINGLE_STOP_ZOOM = 15f
        private const val BOUNDS_PADDING_DP = 48
        private const val MAP_TOP_PADDING_DP = 116
        private const val MAP_BOTTOM_PADDING_DP = 16
        private const val CHIP_RADIUS_DP = 18f
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(): MapRouteFragment = MapRouteFragment()
    }
}
