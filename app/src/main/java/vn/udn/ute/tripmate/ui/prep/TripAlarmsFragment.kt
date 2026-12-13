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
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentTripAlarmsBinding
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.TripAlarmAdapter
import vn.udn.ute.tripmate.utils.AlarmScheduler
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class TripAlarmsFragment : Fragment() {

    private var _binding: FragmentTripAlarmsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: PrepViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) _binding?.root?.showSnackbar("Chưa cấp quyền thông báo nên báo thức sẽ không hiện")
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTripAlarmsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = TripAlarmAdapter(onToggle = ::handleAlarmToggle, onCustomize = ::showTimePicker)
        binding.rvAlarms.layoutManager = LinearLayoutManager(requireContext())
        binding.rvAlarms.adapter = adapter

        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.tvHeaderCustomize.setOnClickListener {
            val first = (viewModel.alarms.value as? UiState.Success)?.data?.firstOrNull()
            if (first != null) showTimePicker(first) else binding.root.showSnackbar("Chưa có báo thức để tùy chỉnh")
        }
        binding.btnGrantExactAlarm.setOnClickListener { openExactAlarmSettings() }
        binding.btnBatteryGuide.setOnClickListener { showBatteryGuide() }
        updateExactAlarmBanner()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch { viewModel.alarms.collect { renderAlarms(it, adapter) } }
                launch {
                    viewModel.uiState.collect { state ->
                        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
                        binding.tvAlarmsSubtitle.text = "Đồng bộ với cấu hình chuẩn bị ${prepTotal}p + đệm ${state.bufferMin}p"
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

    private fun renderAlarms(state: UiState<List<TripAlarm>>, adapter: TripAlarmAdapter) {
        val list = (state as? UiState.Success)?.data.orEmpty()
        binding.rvAlarms.isVisible = list.isNotEmpty()
        binding.layoutEmptyAlarms.isVisible = list.isEmpty() && state !is UiState.Loading
        when {
            session.currentTripId.value == null -> {
                binding.tvEmptyTitle.text = "Chưa có chuyến đi nào"
                binding.tvEmptySubtitle.text = "Tạo hoặc tham gia một chuyến để đặt báo thức"
            }
            state is UiState.Error -> {
                binding.tvEmptyTitle.text = "Không tải được báo thức"
                binding.tvEmptySubtitle.text = state.message
            }
            else -> {
                binding.tvEmptyTitle.text = "Chưa có báo thức"
                binding.tvEmptySubtitle.text = "Thêm hoạt động vào lịch trình và bấm \"Lưu và áp dụng\" ở mục Chuẩn bị"
            }
        }
        adapter.submitList(list)
    }

    private fun handleAlarmToggle(alarm: TripAlarm, isEnabled: Boolean) {
        if (isEnabled) {
            requestNotificationPermissionIfNeeded()
            updateExactAlarmBanner()
            if (!AlarmScheduler.canScheduleExactAlarms(requireContext())) {
                binding.root.showSnackbar(EXACT_ALARM_WARNING, "CẤP QUYỀN") { openExactAlarmSettings() }
            }
        }
        viewModel.toggleAlarmEnabled(alarm, isEnabled)
    }

    private fun showTimePicker(alarm: TripAlarm) {
        if (childFragmentManager.findFragmentByTag(TAG_TIME_PICKER) != null) return
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour((alarm.wakeUpTimeMin / 60).coerceIn(0, 23))
            .setMinute((alarm.wakeUpTimeMin % 60).coerceIn(0, 59))
            .setTitleText("Tùy chỉnh báo thức Ngày ${alarm.dayIndex}")
            .build()
        picker.addOnPositiveButtonClickListener {
            viewModel.updateAlarmTimeManually(alarm, picker.hour * 60 + picker.minute)
        }
        picker.show(childFragmentManager, TAG_TIME_PICKER)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun updateExactAlarmBanner() {
        val binding = _binding ?: return
        val needsPermission = !AlarmScheduler.canScheduleExactAlarms(requireContext())
        binding.cardExactAlarmBanner.isVisible = needsPermission
        if (needsPermission) binding.tvExactAlarmHint.text = EXACT_ALARM_WARNING
    }

    private fun openExactAlarmSettings() {
        val intent = AlarmScheduler.buildRequestExactAlarmIntent(requireContext()) ?: return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Không mở được cài đặt báo thức chính xác trên thiết bị này", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(requireContext(), "Vui lòng cấp quyền báo thức chính xác trong Cài đặt ứng dụng", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showBatteryGuide() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Giữ báo thức hoạt động")
            .setMessage(
                "Một số máy (Xiaomi, Oppo, Vivo, Samsung…) tự tắt ứng dụng chạy nền nên báo thức có thể không kêu.\n\n" +
                    "• Cài đặt › Ứng dụng › TripMate › Pin: chọn \"Không giới hạn\".\n" +
                    "• Bật \"Tự khởi động\" (Xiaomi, Oppo, Vivo).\n" +
                    "• Khóa TripMate trong màn đa nhiệm để không bị dọn."
            )
            .setPositiveButton("Đã hiểu", null)
            .show()
    }

    private fun showEvent(event: UiEvent) {
        val text = when (event) {
            is UiEvent.Message -> event.text
            is UiEvent.WriteFailed -> event.text
        }
        binding.root.showSnackbar(text)
    }

    companion object {
        private const val TAG_TIME_PICKER = "trip_alarm_time_picker"
        private const val EXACT_ALARM_WARNING = "Báo thức có thể lệch vài phút vì chưa có quyền báo thức chính xác"

        fun newInstance(): TripAlarmsFragment = TripAlarmsFragment()
    }
}
