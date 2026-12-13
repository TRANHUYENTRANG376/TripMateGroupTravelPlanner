package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.databinding.FragmentDailyScheduleBinding
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

class DailyScheduleFragment : Fragment() {

    private var _binding: FragmentDailyScheduleBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ScheduleViewModel
    private lateinit var activityAdapter: DailyActivityAdapter

    private var tripId: Long = DEFAULT_TRIP_ID
    private var userId: Long = DEFAULT_USER_ID
    private var totalDays: Int = DEFAULT_TOTAL_DAYS
    private var isUpdatingDayChips = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDailyScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        tripId = arguments?.getLong(ARG_TRIP_ID, DEFAULT_TRIP_ID) ?: DEFAULT_TRIP_ID
        userId = arguments?.getLong(ARG_USER_ID, DEFAULT_USER_ID) ?: DEFAULT_USER_ID
        totalDays = (arguments?.getInt(ARG_TOTAL_DAYS, DEFAULT_TOTAL_DAYS) ?: DEFAULT_TOTAL_DAYS).coerceAtLeast(1)
        viewModel = ViewModelProvider(requireActivity(), ScheduleViewModel.factory(requireContext()))[ScheduleViewModel::class.java]

        setupFragmentResultListener()
        setupViews()
        observeState()

        val initialDay = viewModel.selectedDayIndex.value.coerceIn(1, totalDays)
        viewModel.observeDaySchedule(tripId, initialDay)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvDailyActivities.adapter = null
        _binding = null
    }

    private fun setupFragmentResultListener() {
        requireActivity().supportFragmentManager.setFragmentResultListener(
            ScheduleViewModel.REQ_KEY_PICK_PLACE,
            viewLifecycleOwner
        ) { _, bundle ->
            val placeId = bundle.getLong(ScheduleViewModel.BUNDLE_PLACE_ID, -1L)
            if (placeId > 0L) {
                viewModel.addPlaceToSelectedDay(tripId, placeId)
            }
        }
    }

    private fun setupViews() {
        activityAdapter =
            DailyActivityAdapter(
                onToggleComplete = { activity ->
                    viewModel.toggleActivityCompleted(activity.activityId)
                },
                onEditTime = { activity ->
                    showEditTimePicker(activity)
                },
                onDelete = { activity ->
                    showDeleteDialog(activity)
                },
                onItemClick = { activity ->
                    val placeId = activity.placeId
                    if (placeId != null && placeId > 0L) {
                        openPlaceReview(placeId)
                    }
                }
            )

        binding.rvDailyActivities.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDailyActivities.adapter = activityAdapter

        buildDayChips()

        binding.btnAddPlace.setOnClickListener {
            openAddPlace()
        }

        binding.btnAdjustAlarm.setOnClickListener {
            Toast.makeText(requireContext(), "Mở mục Chuẩn bị để tùy chỉnh giờ báo thức", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildDayChips() {
        binding.cgScheduleDays.removeAllViews()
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
                    chipCornerRadius = 14f * resources.displayMetrics.density
                }
            binding.cgScheduleDays.addView(chip)
        }

        binding.cgScheduleDays.setOnCheckedStateChangeListener { group, checkedIds ->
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
                    viewModel.selectedDayIndex.collect { selectedDay ->
                        syncSelectedDayChip(selectedDay)
                    }
                }
                launch {
                    viewModel.activities.collect { activities ->
                        val isEmpty = activities.isEmpty()
                        binding.rvDailyActivities.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        binding.layoutEmptySchedule.visibility = if (isEmpty) View.VISIBLE else View.GONE
                        activityAdapter.submitList(activities)
                        updateAlarmSyncBanner(activities)
                    }
                }
                launch {
                    viewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeToast()
                        }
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
            for (i in 0 until binding.cgScheduleDays.childCount) {
                val child = binding.cgScheduleDays.getChildAt(i)
                if ((child.tag as? Int) == dayIndex) {
                    if (binding.cgScheduleDays.checkedChipId != child.id) {
                        binding.cgScheduleDays.check(child.id)
                    }
                    break
                }
            }
        } finally {
            isUpdatingDayChips = false
        }
    }

    private fun updateAlarmSyncBanner(activities: List<TripActivitiesEntity>) {
        val first = activities.minByOrNull { it.orderIndex }
        if (first == null) {
            binding.tvAlarmSyncTitle.text = "Chưa có hoạt động đầu ngày"
            binding.tvAlarmSyncSubtitle.text = "Thêm địa điểm để tự động đồng bộ giờ dậy"
            return
        }
        val departRaw = first.startTimeMin - first.travelFromPrevMin.coerceAtLeast(0)
        val wakeRaw = departRaw - DEFAULT_PREP_AND_BUFFER_MIN
        val departMin = ((departRaw % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        val wakeMin = ((wakeRaw % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        binding.tvAlarmSyncTitle.text =
            "Dậy ${DailyActivityAdapter.formatMinutes(wakeMin)} · Xuất phát ${DailyActivityAdapter.formatMinutes(departMin)}"
        binding.tvAlarmSyncSubtitle.text = "Đồng bộ từ Chuẩn bị của tôi · ${first.title}"
    }

    private fun showEditTimePicker(activity: TripActivitiesEntity) {
        if (childFragmentManager.findFragmentByTag(TAG_EDIT_TIME) != null) return

        val startHour = (activity.startTimeMin / 60).coerceIn(0, 23)
        val startMinute = (activity.startTimeMin % 60).coerceIn(0, 59)
        val duration = (activity.endTimeMin - activity.startTimeMin).coerceAtLeast(30)

        val picker =
            MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(startHour)
                .setMinute(startMinute)
                .setTitleText("Đổi giờ bắt đầu")
                .build()

        picker.addOnPositiveButtonClickListener {
            val newStart = (picker.hour * 60 + picker.minute).coerceIn(0, MINUTES_PER_DAY - 1)
            val newEnd = (newStart + duration).coerceAtMost(MINUTES_PER_DAY - 1)
            viewModel.updateActivity(
                activity.copy(
                    startTimeMin = newStart,
                    endTimeMin = newEnd
                )
            )
        }

        picker.show(childFragmentManager, TAG_EDIT_TIME)
    }

    private fun showDeleteDialog(activity: TripActivitiesEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xóa hoạt động")
            .setMessage("Bạn có chắc muốn xóa \"${activity.title}\" khỏi lịch trình Ngày ${activity.dayIndex}?")
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Xóa") { _, _ ->
                viewModel.deleteActivity(activity.activityId)
            }
            .show()
    }

    private fun openAddPlace() {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, AddPlaceFragment.newInstance(viewModel.selectedDayIndex.value))
            addToBackStack(null)
        }
    }

    private fun openPlaceReview(placeId: Long) {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, PlaceReviewFragment.newInstance(placeId, userId))
            addToBackStack(null)
        }
    }

    private inline fun FragmentManager.commit(body: FragmentTransaction.() -> Unit) {
        val transaction = beginTransaction()
        transaction.body()
        transaction.commit()
    }

    companion object {
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val ARG_TOTAL_DAYS = "arg_total_days"
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val DEFAULT_TOTAL_DAYS = 5
        private const val DEFAULT_PREP_AND_BUFFER_MIN = 90
        private const val MINUTES_PER_DAY = 24 * 60
        private const val TAG_EDIT_TIME = "daily_schedule_edit_time"

        fun newInstance(
            tripId: Long,
            userId: Long,
            totalDays: Int = DEFAULT_TOTAL_DAYS
        ): DailyScheduleFragment =
            DailyScheduleFragment().apply {
                arguments =
                    bundleOf(
                        ARG_TRIP_ID to tripId,
                        ARG_USER_ID to userId,
                        ARG_TOTAL_DAYS to totalDays
                    )
            }
    }
}
