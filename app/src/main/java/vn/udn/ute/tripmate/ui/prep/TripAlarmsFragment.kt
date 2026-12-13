package vn.udn.ute.tripmate.ui.prep

import android.content.ActivityNotFoundException
import android.os.Build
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
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.entity.TripAlarmsEntity
import vn.udn.ute.tripmate.databinding.FragmentTripAlarmsBinding
import vn.udn.ute.tripmate.ui.adapter.TripAlarmAdapter
import vn.udn.ute.tripmate.utils.AlarmScheduler
import vn.udn.ute.tripmate.viewmodel.PrepViewModel

class TripAlarmsFragment : Fragment() {

    private var _binding: FragmentTripAlarmsBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: PrepViewModel
    private lateinit var alarmAdapter: TripAlarmAdapter

    private var tripId: Long = DEFAULT_TRIP_ID
    private var userId: Long = DEFAULT_USER_ID

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTripAlarmsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        tripId = arguments?.getLong(ARG_TRIP_ID, DEFAULT_TRIP_ID) ?: DEFAULT_TRIP_ID
        userId = arguments?.getLong(ARG_USER_ID, DEFAULT_USER_ID) ?: DEFAULT_USER_ID
        viewModel = ViewModelProvider(requireActivity(), PrepViewModel.factory(requireContext()))[PrepViewModel::class.java]

        setupViews()
        observeData()
        viewModel.loadPrepConfig(tripId, userId)
        viewModel.observeAlarms(tripId, userId)
    }

    override fun onResume() {
        super.onResume()
        updateExactAlarmBanner()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvAlarms.adapter = null
        _binding = null
    }

    private fun setupViews() {
        alarmAdapter =
            TripAlarmAdapter(
                onToggle = { alarm, isEnabled ->
                    handleAlarmToggle(alarm, isEnabled)
                },
                onCustomize = { alarm ->
                    showTimePicker(alarm)
                }
            )

        binding.rvAlarms.layoutManager = LinearLayoutManager(requireContext())
        binding.rvAlarms.adapter = alarmAdapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.tvHeaderCustomize.setOnClickListener {
            val firstAlarm = viewModel.alarms.value.firstOrNull()
            if (firstAlarm != null) {
                showTimePicker(firstAlarm)
            } else {
                Toast.makeText(requireContext(), "Chưa có báo thức để tùy chỉnh", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnGrantExactAlarm.setOnClickListener {
            openExactAlarmSettingsSafely()
        }

        updateExactAlarmBanner()
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.alarms.collect { alarms ->
                        val isEmpty = alarms.isEmpty()
                        binding.rvAlarms.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        binding.layoutEmptyAlarms.visibility = if (isEmpty) View.VISIBLE else View.GONE
                        alarmAdapter.submitList(alarms)
                    }
                }
                launch {
                    viewModel.uiState.collect { state ->
                        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
                        binding.tvAlarmsSubtitle.text =
                            "Đồng bộ với cấu hình chuẩn bị ${prepTotal}p + đệm ${state.bufferMin}p"
                        state.toastMessage?.let { message ->
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeToast()
                        }
                        state.errorMessage?.let { message ->
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    private fun handleAlarmToggle(
        alarm: TripAlarmsEntity,
        isEnabled: Boolean
    ) {
        if (isEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val canScheduleExact = AlarmScheduler.canScheduleExactAlarms(requireContext())
            updateExactAlarmBanner()
            if (!canScheduleExact) {
                Toast.makeText(
                    requireContext(),
                    "Chưa có quyền báo thức chính xác. Báo thức có thể lệch vài phút.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        viewModel.toggleAlarmEnabled(alarm.alarmId, isEnabled)
    }

    private fun showTimePicker(alarm: TripAlarmsEntity) {
        if (childFragmentManager.findFragmentByTag(TAG_TIME_PICKER) != null) return

        val hour = (alarm.wakeUpTimeMin / 60).coerceIn(0, 23)
        val minute = (alarm.wakeUpTimeMin % 60).coerceIn(0, 59)

        val picker =
            MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(hour)
                .setMinute(minute)
                .setTitleText("Tùy chỉnh báo thức Ngày ${alarm.dayIndex}")
                .build()

        picker.addOnPositiveButtonClickListener {
            val newWakeUpMin = picker.hour * 60 + picker.minute
            viewModel.updateAlarmTimeManually(alarm.alarmId, newWakeUpMin)
        }

        picker.show(childFragmentManager, TAG_TIME_PICKER)
    }

    private fun updateExactAlarmBanner() {
        val needsPermission =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !AlarmScheduler.canScheduleExactAlarms(requireContext())
        binding.cardExactAlarmBanner.visibility = if (needsPermission) View.VISIBLE else View.GONE
    }

    private fun openExactAlarmSettingsSafely() {
        val intent = AlarmScheduler.buildRequestExactAlarmIntent(requireContext()) ?: return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                requireContext(),
                "Không thể mở cài đặt báo thức chính xác trên thiết bị này",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: SecurityException) {
            Toast.makeText(
                requireContext(),
                "Vui lòng cấp quyền báo thức chính xác trong Cài đặt ứng dụng",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    companion object {
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val TAG_TIME_PICKER = "trip_alarm_time_picker"

        fun newInstance(
            tripId: Long,
            userId: Long
        ): TripAlarmsFragment =
            TripAlarmsFragment().apply {
                arguments = bundleOf(ARG_TRIP_ID to tripId, ARG_USER_ID to userId)
            }
    }
}
