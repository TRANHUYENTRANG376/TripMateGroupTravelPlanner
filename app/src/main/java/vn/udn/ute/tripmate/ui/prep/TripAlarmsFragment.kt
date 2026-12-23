package vn.udn.ute.tripmate.ui.prep

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.FragmentTripAlarmsBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.AlarmRow
import vn.udn.ute.tripmate.ui.adapter.TripAlarmAdapter
import vn.udn.ute.tripmate.utils.AlarmScheduler
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Báo thức thông minh từng ngày (K-05, K-08, frame 03). Chuyến lấy từ SessionViewModel; Switch và giờ tay
 * ghi alarms/{uid}_{dayIndex} (giờ tay đặt isManual = true). Thiếu quyền báo thức chính xác thì nói thật
 * "Báo thức có thể lệch vài phút" và có nút mở màn cấp quyền. Quyền thông báo xin khi người dùng bật báo thức.
 */
class TripAlarmsFragment : Fragment() {
    private var _binding: FragmentTripAlarmsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: PrepViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) _binding?.root?.showSnackbar(getString(R.string.alarm_notification_denied_hint))
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTripAlarmsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = TripAlarmAdapter(onToggle = ::handleAlarmToggle, onCustomize = ::showTimePicker)
        binding.rvAlarms.layoutManager = LinearLayoutManager(requireContext())
        binding.rvAlarms.adapter = adapter

        binding.header.tvHeaderTitle.setText(R.string.alarms_bao_thuc_chuyen_di)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.tvHeaderCustomize.setOnClickListener { pickAlarmToEdit() }
        binding.btnGrantExactAlarm.setOnClickListener { openExactAlarmSettings() }
        binding.btnBatteryGuide.setOnClickListener { showBatteryGuide() }
        updateExactAlarmBanner()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch {
                    combine(viewModel.alarms, viewModel.firstActivities) { alarms, activities -> alarms to activities }
                        .collect { (alarms, activities) -> renderAlarms(alarms, activities, adapter) }
                }
                launch {
                    viewModel.uiState.collect { state ->
                        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
                        binding.tvAlarmsSubtitle.text = getString(R.string.alarms_sync_subtitle, prepTotal, state.bufferMin)
                    }
                }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateExactAlarmBanner()
    }

    override fun onDestroyView() {
        binding.rvAlarms.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun bindTrip(trip: Trip?) {
        viewModel.bind(trip?.id, trip?.title.orEmpty())
    }

    private fun renderAlarms(
        state: UiState<List<TripAlarm>>,
        activities: Map<Int, Activity>,
        adapter: TripAlarmAdapter,
    ) {
        val list = (state as? UiState.Success)?.data.orEmpty()
        binding.rvAlarms.isVisible = list.isNotEmpty()
        binding.layoutEmptyAlarms.isVisible = list.isEmpty() && state !is UiState.Loading
        when {
            session.currentTripId.value == null -> {
                binding.tvEmptyTitle.text = getString(R.string.state_empty_no_trip)
                binding.tvEmptySubtitle.text = getString(R.string.alarms_empty_no_trip_subtitle)
            }
            state is UiState.Error -> {
                binding.tvEmptyTitle.text = getString(R.string.alarms_load_error)
                binding.tvEmptySubtitle.text = state.message
            }
            else -> {
                binding.tvEmptyTitle.text = getString(R.string.alarms_empty_title)
                binding.tvEmptySubtitle.text = getString(R.string.alarms_empty_subtitle)
            }
        }
        adapter.submitList(
            list.map { AlarmRow(it, activities[it.dayIndex]?.startTimeMin, activities[it.dayIndex]?.title) },
        )
    }

    /** "Tùy chỉnh" trên tiêu đề: một ngày thì mở luôn bộ chọn giờ, nhiều ngày thì hỏi ngày nào. */
    private fun pickAlarmToEdit() {
        val alarms = (viewModel.alarms.value as? UiState.Success)?.data.orEmpty()
        when {
            alarms.isEmpty() -> binding.root.showSnackbar(getString(R.string.alarm_none_to_edit))
            alarms.size == 1 -> showTimePicker(alarms.first())
            else ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.alarm_pick_day)
                    .setItems(
                        alarms
                            .map {
                                getString(R.string.alarm_day_date, it.dayIndex, PrepRepository.formatTime(it.wakeUpTimeMin))
                            }.toTypedArray(),
                    ) { _, i -> showTimePicker(alarms[i]) }
                    .setNegativeButton(R.string.expense_cancel, null)
                    .show()
        }
    }

    private fun handleAlarmToggle(
        alarm: TripAlarm,
        isEnabled: Boolean,
    ) {
        if (isEnabled) {
            requestNotificationPermissionIfNeeded()
            updateExactAlarmBanner()
            if (!AlarmScheduler.canScheduleExactAlarms(requireContext())) {
                binding.root.showSnackbar(getString(R.string.alarm_exact_warning), getString(R.string.alarm_grant_permission_upper)) {
                    openExactAlarmSettings()
                }
            }
        }
        viewModel.toggleAlarmEnabled(alarm, isEnabled)
    }

    private fun showTimePicker(alarm: TripAlarm) {
        if (childFragmentManager.findFragmentByTag(TAG_TIME_PICKER) != null) return
        val picker =
            MaterialTimePicker
                .Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour((alarm.wakeUpTimeMin / 60).coerceIn(0, 23))
                .setMinute((alarm.wakeUpTimeMin % 60).coerceIn(0, 59))
                .setTitleText(getString(R.string.alarm_customize_title, alarm.dayIndex))
                .build()
        picker.addOnPositiveButtonClickListener {
            viewModel.updateAlarmTimeManually(alarm, picker.hour * 60 + picker.minute)
        }
        picker.show(childFragmentManager, TAG_TIME_PICKER)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted =
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun updateExactAlarmBanner() {
        val binding = _binding ?: return
        val needsPermission = !AlarmScheduler.canScheduleExactAlarms(requireContext())
        binding.cardExactAlarmBanner.isVisible = needsPermission
        if (needsPermission) binding.tvExactAlarmHint.text = getString(R.string.alarm_exact_warning)
    }

    private fun openExactAlarmSettings() {
        val intent = AlarmScheduler.buildRequestExactAlarmIntent(requireContext()) ?: return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), getString(R.string.alarm_settings_unavailable), Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(requireContext(), getString(R.string.alarm_grant_in_settings), Toast.LENGTH_SHORT).show()
        }
    }

    /** K-08: chỉ hướng dẫn; app không tự yêu cầu miễn tối ưu pin. */
    private fun showBatteryGuide() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.alarm_keep_alive_title))
            .setMessage(
                getString(R.string.alarm_keep_alive_intro) + "\n\n" +
                    getString(R.string.alarm_tip_battery) + "\n" +
                    getString(R.string.alarm_tip_autostart) + "\n" +
                    getString(R.string.alarm_tip_recents),
            ).setPositiveButton(getString(R.string.alarm_tip_understood), null)
            .show()
    }

    private fun showEvent(event: UiEvent) {
        val text =
            when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.WriteFailed -> event.text
            }
        binding.root.showSnackbar(text)
    }

    companion object {
        private const val TAG_TIME_PICKER = "trip_alarm_time_picker"

        fun newInstance(): TripAlarmsFragment = TripAlarmsFragment()
    }
}
