package vn.udn.ute.tripmate.ui.map

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.repository.RouteSummary
import vn.udn.ute.tripmate.databinding.FragmentMapRouteBinding
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.viewmodel.MapStopItem
import vn.udn.ute.tripmate.viewmodel.MapViewModel
import java.util.Locale

class MapRouteFragment : Fragment() {

    private var _binding: FragmentMapRouteBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: MapViewModel

    private var tripId: Long = DEFAULT_TRIP_ID
    private var totalDays: Int = DEFAULT_TOTAL_DAYS
    private var isUpdatingDayChips = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMapRouteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        tripId = arguments?.getLong(ARG_TRIP_ID, DEFAULT_TRIP_ID) ?: DEFAULT_TRIP_ID
        totalDays = (arguments?.getInt(ARG_TOTAL_DAYS, DEFAULT_TOTAL_DAYS) ?: DEFAULT_TOTAL_DAYS).coerceAtLeast(1)
        viewModel = ViewModelProvider(requireActivity(), MapViewModel.factory(requireContext()))[MapViewModel::class.java]

        setupViews()
        observeState()

        val initialDay = viewModel.selectedDayIndex.value.coerceIn(1, totalDays)
        viewModel.observeDayRoute(tripId, initialDay)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.staticMapPinView.onPinClick = null
        _binding = null
    }

    private fun setupViews() {
        buildDayChips()

        binding.staticMapPinView.onPinClick = { pin ->
            viewModel.selectPin(pin.id)
        }

        binding.btnRecenterMap.setOnClickListener {
            viewModel.selectPin(null)
            val pins = viewModel.mapPins.value
            binding.staticMapPinView.setPins(pins)
        }

        binding.btnNavigateMaps.setOnClickListener {
            openGoogleMapsForSelectedStop()
        }
    }

    private fun buildDayChips() {
        binding.cgMapDays.removeAllViews()
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf()
        val bgColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFF0F7A63.toInt(), 0xFFFFFFFF.toInt())
            )
        val textColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF0F172A.toInt())
            )
        val strokeColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFF0F7A63.toInt(), 0xFFE5E7EB.toInt())
            )

        for (day in 1..totalDays) {
            val chip =
                Chip(requireContext()).apply {
                    id = View.generateViewId()
                    tag = day
                    text = "Ngày $day"
                    isCheckable = true
                    isCheckedIconVisible = false
                    chipBackgroundColor = bgColors
                    setTextColor(textColors)
                    chipStrokeColor = strokeColors
                    chipStrokeWidth = resources.displayMetrics.density
                    chipCornerRadius = 18f * resources.displayMetrics.density
                }
            binding.cgMapDays.addView(chip)
        }

        binding.cgMapDays.setOnCheckedStateChangeListener { group, checkedIds ->
            if (isUpdatingDayChips) return@setOnCheckedStateChangeListener
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val chipView =
                (0 until group.childCount)
                    .map { group.getChildAt(it) }
                    .firstOrNull { it.id == checkedId }
            val dayIndex = (chipView?.tag as? Int) ?: return@setOnCheckedStateChangeListener
            viewModel.selectDay(tripId, dayIndex)
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.selectedDayIndex.collect { day ->
                        syncSelectedDayChip(day)
                        renderRouteSummary(day, viewModel.routeSummary.value)
                    }
                }
                launch {
                    viewModel.mapPins.collect { pins ->
                        binding.staticMapPinView.setPins(pins)
                    }
                }
                launch {
                    viewModel.routeSummary.collect { summary ->
                        renderRouteSummary(viewModel.selectedDayIndex.value, summary)
                    }
                }
                launch {
                    viewModel.selectedPinActivity.collect { stop ->
                        renderSelectedStop(stop)
                    }
                }
                launch {
                    viewModel.errorMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    private fun syncSelectedDayChip(dayIndex: Int) {
        isUpdatingDayChips = true
        try {
            for (i in 0 until binding.cgMapDays.childCount) {
                val child = binding.cgMapDays.getChildAt(i)
                if ((child.tag as? Int) == dayIndex) {
                    if (binding.cgMapDays.checkedChipId != child.id) {
                        binding.cgMapDays.check(child.id)
                    }
                    break
                }
            }
        } finally {
            isUpdatingDayChips = false
        }
    }

    private fun renderRouteSummary(
        dayIndex: Int,
        summary: RouteSummary
    ) {
        val formattedKm = String.format(VN_LOCALE, "%.1f", summary.totalDistanceKm)
        binding.tvMapHeaderTitle.text = "Ngày $dayIndex · Đà Nẵng (${summary.stopCount} điểm)"
        binding.tvRouteTitle.text = "Lộ trình Ngày $dayIndex · $formattedKm km"
        binding.tvRouteSummary.text = "$formattedKm km · Ước tính ${summary.totalDurationMin} phút lái xe"
    }

    private fun renderSelectedStop(stop: MapStopItem?) {
        if (stop == null) {
            binding.cardSelectedStop.visibility = View.GONE
            binding.tvEmptyMapStop.visibility = View.VISIBLE
            binding.btnNavigateMaps.isEnabled = false
            return
        }
        binding.cardSelectedStop.visibility = View.VISIBLE
        binding.tvEmptyMapStop.visibility = View.GONE
        binding.btnNavigateMaps.isEnabled = stop.hasValidCoordinates

        val activity = stop.activity
        val startTime = DailyActivityAdapter.formatMinutes(activity.startTimeMin)
        binding.tvSelectedStopOrderTime.text = "Điểm ${activity.orderIndex} · $startTime"
        binding.tvSelectedStopName.text = activity.title

        val costLabel = DailyActivityAdapter.formatCost(activity.costEstimate)
        val distanceLabel =
            if (activity.orderIndex <= 1) {
                "Điểm xuất phát"
            } else {
                val km = String.format(VN_LOCALE, "%.1f", activity.distanceFromPrevKm)
                "Cách $km km · ${activity.travelFromPrevMin}p"
            }
        binding.tvSelectedStopMeta.text = "$distanceLabel · $costLabel"
    }

    private fun openGoogleMapsForSelectedStop() {
        val stop =
            viewModel.selectedPinActivity.value?.takeIf { it.hasValidCoordinates }
                ?: viewModel.stops.value.firstOrNull { it.hasValidCoordinates }

        if (stop == null) {
            Toast.makeText(requireContext(), "Điểm dừng chưa có tọa độ bản đồ", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = stop.lat!!
        val lng = stop.lng!!
        val name = stop.place?.name ?: stop.activity.title
        val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(name)})")
        val intent = Intent(Intent.ACTION_VIEW, uri)

        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                requireContext(),
                "Không tìm thấy ứng dụng bản đồ để dẫn đường",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    companion object {
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_TOTAL_DAYS = "arg_total_days"
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_TOTAL_DAYS = 5
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(
            tripId: Long,
            totalDays: Int = DEFAULT_TOTAL_DAYS
        ): MapRouteFragment =
            MapRouteFragment().apply {
                arguments =
                    bundleOf(
                        ARG_TRIP_ID to tripId,
                        ARG_TOTAL_DAYS to totalDays
                    )
            }
    }
}
