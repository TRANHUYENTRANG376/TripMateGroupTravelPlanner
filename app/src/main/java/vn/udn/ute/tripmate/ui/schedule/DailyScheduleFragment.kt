package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentDailyScheduleBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.WakeUpCalculator
import vn.udn.ute.tripmate.utils.applyVisibility
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class DailyScheduleFragment : Fragment() {

    private var _binding: FragmentDailyScheduleBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var totalDays = 0
    private var isUpdatingDayChips = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDailyScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        totalDays = 0
        requireActivity().supportFragmentManager.setFragmentResultListener(
            ScheduleViewModel.REQ_KEY_PICK_PLACE,
            viewLifecycleOwner
        ) { _, bundle ->
            bundle.getString(ScheduleViewModel.BUNDLE_PLACE_ID)?.let(viewModel::addPlaceByIdToSelectedDay)
        }

        val adapter = DailyActivityAdapter(
            onToggleComplete = viewModel::toggleCompleted,
            onEditTime = ::showEditTimePicker,
            onDelete = ::confirmDelete,
            onItemClick = { activity -> activity.placeId?.let { openTripScreen(PlaceReviewFragment.newInstance(it)) } }
        )
        binding.rvDailyActivities.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDailyActivities.adapter = adapter

        binding.btnAddPlace.setOnClickListener { openAddPlace() }
        binding.btnEmptyAddActivity.setOnClickListener { openAddPlace() }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }
        binding.btnAdjustAlarm.setOnClickListener {
            Toast.makeText(requireContext(), "Mở mục Chuẩn bị để tùy chỉnh giờ báo thức", Toast.LENGTH_SHORT).show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::renderTrip) }
                launch { viewModel.selectedDay.collect(::syncSelectedDayChip) }
                launch { viewModel.dayActivities.collect { renderActivities(it, adapter) } }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onDestroyView() {
        binding.rvDailyActivities.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun renderTrip(trip: Trip?) {
        viewModel.bind(trip?.id)
        binding.stateNoTrip.root.isVisible = trip == null
        binding.hsvScheduleDays.isVisible = trip != null
        binding.btnAddPlace.isVisible = trip != null
        binding.cardAlarmSync.isVisible = trip != null
        if (trip == null) {
            totalDays = 0
            binding.cgScheduleDays.removeAllViews()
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

    private fun renderActivities(state: UiState<List<Activity>>, adapter: DailyActivityAdapter) {
        if (session.currentTripId.value == null) {
            listOf(binding.rvDailyActivities, binding.stateSkeleton.root, binding.layoutEmptySchedule, binding.stateError.root)
                .forEach { it.isVisible = false }
            return
        }
        state.applyVisibility(
            content = binding.rvDailyActivities,
            skeleton = binding.stateSkeleton.root,
            empty = binding.layoutEmptySchedule,
            error = binding.stateError.root
        )
        when (state) {
            is UiState.Success -> {
                adapter.submitList(state.data)
                updateAlarmSyncBanner(state.data)
            }
            is UiState.Error -> binding.stateError.tvErrorMessage.text = state.message
            else -> {
                adapter.submitList(emptyList())
                updateAlarmSyncBanner(emptyList())
            }
        }
    }

    private fun buildDayChips(days: Int) {
        val context = requireContext()
        val checked = intArrayOf(android.R.attr.state_checked)
        val states = arrayOf(checked, intArrayOf())
        val primary = ContextCompat.getColor(context, R.color.color_primary)
        val bgColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_bg_surface)))
        val textColors = ColorStateList(
            states,
            intArrayOf(ContextCompat.getColor(context, R.color.color_text_on_primary), ContextCompat.getColor(context, R.color.color_text_primary))
        )
        val strokeColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_divider)))
        val density = resources.displayMetrics.density

        isUpdatingDayChips = true
        binding.cgScheduleDays.removeAllViews()
        for (day in 1..days) {
            binding.cgScheduleDays.addView(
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
        binding.cgScheduleDays.setOnCheckedStateChangeListener { group, checkedIds ->
            if (isUpdatingDayChips) return@setOnCheckedStateChangeListener
            val checkedId = checkedIds.firstOrNull()
            val chip = (0 until group.childCount).map(group::getChildAt).firstOrNull { it.id == checkedId }
            (chip?.tag as? Int)?.let(viewModel::selectDay)
        }
    }

    private fun syncSelectedDayChip(dayIndex: Int) {
        isUpdatingDayChips = true
        try {
            for (i in 0 until binding.cgScheduleDays.childCount) {
                val child = binding.cgScheduleDays.getChildAt(i)
                if ((child.tag as? Int) == dayIndex && binding.cgScheduleDays.checkedChipId != child.id) {
                    binding.cgScheduleDays.check(child.id)
                }
            }
        } finally {
            isUpdatingDayChips = false
        }
    }

    private fun updateAlarmSyncBanner(activities: List<Activity>) {
        val first = activities.minByOrNull { it.orderIndex }
        if (first == null || first.startTimeMin !in 0 until MINUTES_PER_DAY) {
            binding.tvAlarmSyncTitle.text = "Chưa có hoạt động đầu ngày"
            binding.tvAlarmSyncSubtitle.text = "Thêm địa điểm để tự động đồng bộ giờ dậy"
            return
        }
        val schedule = WakeUpCalculator.calculate(
            firstActivityMin = first.startTimeMin,
            travelFromLodgingMin = first.travelFromPrevMin.coerceAtLeast(0),
            preset = WakeUpCalculator.PRESET_NORMAL,
            bufferMin = PREVIEW_BUFFER_MIN
        )
        binding.tvAlarmSyncTitle.text =
            "Dậy ${DailyActivityAdapter.formatMinutes(schedule.wakeUpMin)} · Xuất phát ${DailyActivityAdapter.formatMinutes(schedule.departMin)}"
        binding.tvAlarmSyncSubtitle.text = "Đồng bộ từ Chuẩn bị của tôi · ${first.title}"
    }

    private fun showEditTimePicker(activity: Activity) {
        if (childFragmentManager.findFragmentByTag(TAG_EDIT_TIME) != null) return
        val duration = (activity.endTimeMin - activity.startTimeMin).coerceAtLeast(MIN_DURATION_MIN)
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour((activity.startTimeMin / 60).coerceIn(0, 23))
            .setMinute((activity.startTimeMin % 60).coerceIn(0, 59))
            .setTitleText("Đổi giờ bắt đầu")
            .build()
        picker.addOnPositiveButtonClickListener {
            val newStart = (picker.hour * 60 + picker.minute).coerceIn(0, MINUTES_PER_DAY - 1)
            viewModel.updateActivityTime(activity, newStart, (newStart + duration).coerceAtMost(MINUTES_PER_DAY - 1))
        }
        picker.show(childFragmentManager, TAG_EDIT_TIME)
    }

    private fun confirmDelete(activity: Activity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xóa hoạt động")
            .setMessage("Bạn có chắc muốn xóa \"${activity.title}\" khỏi lịch trình Ngày ${activity.dayIndex}?")
            .setCancelable(false)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Xóa") { _, _ ->
                viewModel.deleteActivity(activity)
                binding.root.showSnackbar("Đã xóa \"${activity.title}\"", "HOÀN TÁC") { viewModel.undoDelete() }
            }
            .show()
    }

    private fun showEvent(event: UiEvent) {
        val text = when (event) {
            is UiEvent.Message -> event.text
            is UiEvent.WriteFailed -> event.text
        }
        binding.root.showSnackbar(text)
    }

    private fun openAddPlace() {
        if (session.currentTripId.value == null) return
        openTripScreen(AddPlaceFragment.newInstance(viewModel.selectedDay.value))
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val MIN_DURATION_MIN = 30
        const val PREVIEW_BUFFER_MIN = 15
        const val CHIP_RADIUS_DP = 14f
        const val TAG_EDIT_TIME = "daily_schedule_edit_time"
    }
}
