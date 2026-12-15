package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.trip.HubAddAction
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentDailyScheduleBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.ui.trip.CreateTripFragment
import vn.udn.ute.tripmate.ui.trip.bindNoTrip
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner
import vn.udn.ute.tripmate.utils.MapsDirections
import vn.udn.ute.tripmate.utils.applyVisibility
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.PrepUiState
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.temporal.ChronoUnit

/**
 * Tab A "Lịch trình" trong TripHub (K-01, frame 15). Chuyến lấy từ SessionViewModel; ScheduleViewModel dùng chung
 * phạm vi Activity với các màn Địa điểm. AddPlaceFragment trả placeId bằng Fragment Result trên
 * requireActivity().supportFragmentManager (Tab này nằm trong childFragmentManager của TripHub).
 */
class DailyScheduleFragment :
    Fragment(),
    HubAddAction {
    private var _binding: FragmentDailyScheduleBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val prepViewModel: PrepViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var totalDays = 0
    private var dayCountsCache: Map<Int, Int> = emptyMap()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentDailyScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        totalDays = 0
        binding.stateNoTrip.bindNoTrip { openTripScreen(CreateTripFragment()) }
        requireActivity().supportFragmentManager.setFragmentResultListener(
            ScheduleViewModel.REQ_KEY_PICK_PLACE,
            viewLifecycleOwner,
        ) { _, bundle ->
            bundle.getString(ScheduleViewModel.BUNDLE_PLACE_ID)?.let(viewModel::addPlaceByIdToSelectedDay)
        }

        val adapter =
            DailyActivityAdapter(
                onToggleComplete = viewModel::toggleCompleted,
                onEditTime = ::showEditTimePicker,
                onDelete = ::confirmDelete,
                onItemClick = ::openActivityDetail,
            )
        binding.rvDailyActivities.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDailyActivities.adapter = adapter

        binding.btnAddPlace.setOnClickListener { openAddPlace() }
        binding.btnScheduleMap.setOnClickListener {
            (requireActivity() as? MainActivity)?.openTab(R.id.nav_map)
        }
        binding.btnSchedulePoll.setOnClickListener {
            openTripScreen(vn.udn.ute.tripmate.ui.member.GroupPollFragment.newInstance())
        }
        binding.btnEmptyAddActivity.setOnClickListener { openAddPlace() }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }
        binding.btnAdjustAlarm.setOnClickListener {
            (requireActivity() as? MainActivity)?.openTab(R.id.nav_prep)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::renderTrip) }
                launch { viewModel.selectedDay.collect(::syncSelectedDayChip) }
                launch {
                    viewModel.dayCounts.collect { counts ->
                        dayCountsCache = counts
                        refreshDayChipLabels()
                    }
                }
                launch {
                    combine(
                        viewModel.dayActivities,
                        prepViewModel.alarms,
                        prepViewModel.uiState,
                        viewModel.selectedDay,
                    ) { state, alarms, prepState, day ->
                        BannerData(state, (alarms as? UiState.Success)?.data.orEmpty().firstOrNull { it.dayIndex == day }, prepState)
                    }.collect { banner ->
                        renderActivities(banner.state, banner.dayAlarm, banner.prepState, adapter)
                    }
                }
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
        prepViewModel.bind(trip?.id, trip?.title.orEmpty())
        binding.stateNoTrip.root.isVisible = trip == null
        binding.hsvScheduleDays.isVisible = trip != null
        // Figma: thêm địa điểm bằng nút "+" trên header xanh của TripHub.
        binding.btnAddPlace.isVisible = false
        binding.layoutScheduleActions.isVisible = trip != null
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

    private fun renderActivities(
        state: UiState<List<Activity>>,
        dayAlarm: TripAlarm?,
        prepState: PrepUiState,
        adapter: DailyActivityAdapter,
    ) {
        if (session.currentTripId.value == null) {
            listOf(binding.rvDailyActivities, binding.stateSkeleton.root, binding.layoutEmptySchedule, binding.stateError.root)
                .forEach { it.isVisible = false }
            return
        }
        state.applyVisibility(
            content = binding.rvDailyActivities,
            skeleton = binding.stateSkeleton.root,
            empty = binding.layoutEmptySchedule,
            error = binding.stateError.root,
        )
        when (state) {
            is UiState.Success -> {
                adapter.submitList(state.data) {
                    if (_binding != null && state.data.isNotEmpty()) adapter.notifyDataSetChanged()
                }
                updateAlarmSyncBanner(state.data, dayAlarm, prepState)
            }
            is UiState.Error -> binding.stateError.tvErrorMessage.text = state.message
            else -> {
                adapter.submitList(emptyList())
                updateAlarmSyncBanner(emptyList(), dayAlarm, prepState)
            }
        }
    }

    /** Chip ngày theo Figma: dòng 1 "Ngày 1" đậm, dòng 2 "15/07 · 4 điểm" nhỏ. */
    private fun dayChipText(
        day: Int,
        count: Int,
    ): CharSequence {
        val start = session.currentTrip.value?.startDate
        val date = start?.plusDays((day - 1).toLong())?.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")).orEmpty()
        val full =
            if (date.isNotEmpty()) {
                getString(R.string.schedule_day_chip, day, date, count)
            } else {
                getString(R.string.day_label, day)
            }
        val firstLineEnd = full.indexOf('\n').let { if (it < 0) full.length else it }
        return android.text.SpannableStringBuilder(full).apply {
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, firstLineEnd, 0)
            if (firstLineEnd < full.length) {
                setSpan(android.text.style.RelativeSizeSpan(DAY_CHIP_SUB_SCALE), firstLineEnd + 1, length, 0)
            }
        }
    }

    private fun refreshDayChipLabels() {
        for (i in 0 until binding.cgScheduleDays.childCount) {
            val child = binding.cgScheduleDays.getChildAt(i) as? com.google.android.material.button.MaterialButton ?: continue
            val day = child.tag as? Int ?: continue
            child.text = dayChipText(day, dayCountsCache[day] ?: 0)
        }
    }

    private fun buildDayChips(days: Int) {
        val context = requireContext()
        val checked = intArrayOf(android.R.attr.state_checked)
        val states = arrayOf(checked, intArrayOf())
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

        binding.cgScheduleDays.removeAllViews()
        for (day in 1..days) {
            val button =
                com.google.android.material.button.MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    id = View.generateViewId()
                    tag = day
                    text = dayChipText(day, dayCountsCache[day] ?: 0)
                    isAllCaps = false
                    isCheckable = true
                    gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    textSize = DAY_CHIP_TEXT_SP
                    setLineSpacing(0f, 1f)
                    insetTop = 0
                    insetBottom = 0
                    minWidth = (DAY_CHIP_MIN_WIDTH_DP * density).toInt()
                    minHeight = (DAY_CHIP_HEIGHT_DP * density).toInt()
                    setPadding((12 * density).toInt(), (4 * density).toInt(), (12 * density).toInt(), (4 * density).toInt())
                    backgroundTintList = bgColors
                    setTextColor(textColors)
                    strokeColor = strokeColors
                    strokeWidth = density.toInt().coerceAtLeast(1)
                    cornerRadius = (CHIP_RADIUS_DP * density).toInt()
                    setOnClickListener { viewModel.selectDay(day) }
                }
            val lp = android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (day > 1) lp.marginStart = (8 * density).toInt()
            binding.cgScheduleDays.addView(button, lp)
        }
    }

    private fun syncSelectedDayChip(dayIndex: Int) {
        for (i in 0 until binding.cgScheduleDays.childCount) {
            val child = binding.cgScheduleDays.getChildAt(i) as? com.google.android.material.button.MaterialButton ?: continue
            child.isChecked = (child.tag as? Int) == dayIndex
        }
    }

    /** Hiện giờ báo thức thật của ngày đang chọn (ưu tiên TripAlarm đã lưu), fallback theo PrepUiState. */
    private fun updateAlarmSyncBanner(
        activities: List<Activity>,
        dayAlarm: TripAlarm?,
        prepState: PrepUiState,
    ) {
        val first = activities.minByOrNull { it.orderIndex }
        if (first == null || first.startTimeMin !in 0 until MINUTES_PER_DAY) {
            binding.tvAlarmSyncTitle.text = getString(R.string.daily_alarm_empty_title)
            binding.tvAlarmSyncSubtitle.text = getString(R.string.daily_alarm_empty_subtitle)
            return
        }
        val (wakeMin, departMin) =
            if (dayAlarm != null) {
                dayAlarm.wakeUpTimeMin to dayAlarm.departTimeMin
            } else {
                val planned =
                    AlarmSyncPlanner.planDay(
                        existing = null,
                        firstActivity = AlarmSyncPlanner.FirstActivity(first.dayIndex, first.startTimeMin, first.travelFromPrevMin.coerceAtLeast(0)),
                        prep = AlarmSyncPlanner.PrepSettings(prepState.hygieneMin, prepState.outfitMin, prepState.breakfastMin, prepState.bufferMin),
                    )
                if (planned == null) {
                    binding.tvAlarmSyncTitle.text = getString(R.string.daily_alarm_empty_title)
                    binding.tvAlarmSyncSubtitle.text = getString(R.string.daily_alarm_empty_subtitle)
                    return
                }
                planned.wakeUpMin to planned.departMin
            }
        binding.tvAlarmSyncTitle.text =
            getString(
                R.string.daily_alarm_times,
                DailyActivityAdapter.formatMinutes(wakeMin),
                DailyActivityAdapter.formatMinutes(departMin),
            )
        binding.tvAlarmSyncSubtitle.text = getString(R.string.daily_alarm_source, first.title)
    }

    private fun openActivityDetail(activity: Activity) {
        val placeId = activity.placeId
        if (!placeId.isNullOrBlank()) {
            openTripScreen(PlaceDetailFragment.newInstance(placeId))
            return
        }
        val target = MapsDirections.Point(activity.lat, activity.lng)
        if (target.isValid()) {
            binding.root.showSnackbar(activity.title, getString(R.string.daily_place_directions)) {
                MapsDirections.navigateTo(requireContext(), target)
            }
        } else {
            binding.root.showSnackbar(getString(R.string.daily_place_no_detail))
        }
    }

    private fun showEditTimePicker(activity: Activity) {
        if (childFragmentManager.findFragmentByTag(TAG_EDIT_TIME) != null) return
        val duration = (activity.endTimeMin - activity.startTimeMin).coerceAtLeast(MIN_DURATION_MIN)
        val picker =
            MaterialTimePicker
                .Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour((activity.startTimeMin / 60).coerceIn(0, 23))
                .setMinute((activity.startTimeMin % 60).coerceIn(0, 59))
                .setTitleText(getString(R.string.daily_time_picker_title))
                .build()
        picker.addOnPositiveButtonClickListener {
            val newStart = (picker.hour * 60 + picker.minute).coerceIn(0, MINUTES_PER_DAY - 1)
            viewModel.updateActivityTime(activity, newStart, (newStart + duration).coerceAtMost(MINUTES_PER_DAY - 1))
        }
        picker.show(childFragmentManager, TAG_EDIT_TIME)
    }

    private fun confirmDelete(activity: Activity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.daily_delete_title))
            .setMessage(getString(R.string.daily_delete_message, activity.title, activity.dayIndex))
            .setCancelable(false)
            .setNegativeButton(getString(R.string.action_cancel), null)
            .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                viewModel.deleteActivity(activity)
                binding.root.showSnackbar(getString(R.string.daily_deleted, activity.title), getString(R.string.action_undo_upper)) {
                    viewModel.undoDelete()
                }
            }.show()
    }

    private fun showEvent(event: UiEvent) {
        val text =
            when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.WriteFailed -> event.text
            }
        binding.root.showSnackbar(text)
    }

    private fun openAddPlace() {
        if (session.currentTripId.value == null) return
        openTripScreen(AddPlaceFragment.newInstance(viewModel.selectedDay.value))
    }

    override fun onHubAdd() {
        openAddPlace()
    }

    private data class BannerData(
        val state: UiState<List<Activity>>,
        val dayAlarm: TripAlarm?,
        val prepState: PrepUiState,
    )

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val MIN_DURATION_MIN = 30
        const val CHIP_RADIUS_DP = 14f
        const val DAY_CHIP_HEIGHT_DP = 44f
        const val DAY_CHIP_MIN_WIDTH_DP = 96f
        const val DAY_CHIP_TEXT_SP = 13f
        const val DAY_CHIP_SUB_SCALE = 0.82f
        const val TAG_EDIT_TIME = "daily_schedule_edit_time"
    }
}
