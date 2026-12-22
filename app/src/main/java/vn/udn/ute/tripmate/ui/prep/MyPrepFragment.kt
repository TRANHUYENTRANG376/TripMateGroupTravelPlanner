package vn.udn.ute.tripmate.ui.prep

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.FragmentMyPrepBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.applyBrandTint
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.WakeHero
import vn.udn.ute.tripmate.utils.WakeSummary
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.PrepApplied
import vn.udn.ute.tripmate.viewmodel.PrepUiState
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.LocalDate

/**
 * Chuẩn bị của tôi (K-04, frame 01–02, Tab 3). Chuyến lấy từ SessionViewModel; "Lưu và áp dụng cho cả chuyến"
 * ghi prepConfigs/{uid} và cập nhật báo thức (giữ ngày isManual = true). Quyền thông báo xin khi bật "Nhắc tôi dậy".
 */
class MyPrepFragment :
    Fragment(),
    TopLevelDestination {
    override val navId: Int = R.id.nav_prep

    private var _binding: FragmentMyPrepBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: PrepViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var isUpdatingFromState = false
    private var toastHideJob: Job? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) _binding?.root?.showSnackbar(getString(R.string.prep_notification_denied_hint))
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentMyPrepBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        setupViews()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch { viewModel.uiState.collect(::renderState) }
                launch {
                    combine(viewModel.uiState, viewModel.firstActivities, viewModel.alarms, session.currentTrip) {
                        state,
                        activities,
                        alarms,
                        trip,
                        ->
                        val day = heroDay(trip)
                        val dayAlarm = (alarms as? UiState.Success)?.data?.firstOrNull { it.dayIndex == day }
                        HeroData(state, day, activities[day], dayAlarm, trip)
                    }.collect(::renderHero)
                }
                launch { viewModel.applied.collect(::showApplied) }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onDestroyView() {
        toastHideJob?.cancel()
        toastHideJob = null
        super.onDestroyView()
        _binding = null
    }

    private fun setupViews() {
        binding.swBufferEnabled.applyBrandTint()
        binding.swAutoAlarm.applyBrandTint()
        binding.header.tvHeaderTitle.setText(R.string.prep_chuan_bi_cua_toi)
        // Là tab gốc thì ẩn nút quay lại nhưng giữ chỗ để tiêu đề vẫn ở giữa.
        binding.header.btnBack.visibility = if (parentFragmentManager.backStackEntryCount > 0) View.VISIBLE else View.INVISIBLE
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.header.btnHeaderAction.isVisible = true
        binding.header.btnHeaderAction.setImageResource(R.drawable.ic_history)
        binding.header.btnHeaderAction.contentDescription = getString(R.string.prep_lich_su_bao_thuc)
        binding.header.btnHeaderAction.setOnClickListener {
            if (session.currentTripId.value == null) {
                binding.root.showSnackbar(getString(R.string.state_empty_no_trip))
            } else {
                openTripScreen(TripAlarmsFragment.newInstance())
            }
        }
        binding.btnSpeedFast.setOnClickListener { viewModel.selectSpeedPreset(PrepViewModel.SPEED_FAST) }
        binding.btnSpeedNormal.setOnClickListener { viewModel.selectSpeedPreset(PrepViewModel.SPEED_NORMAL) }
        binding.btnSpeedSlow.setOnClickListener { viewModel.selectSpeedPreset(PrepViewModel.SPEED_SLOW) }

        binding.btnHygieneMinus.setOnClickListener { viewModel.updateMinutes(hygieneMin = step(viewModel.uiState.value.hygieneMin, -1)) }
        binding.btnHygienePlus.setOnClickListener { viewModel.updateMinutes(hygieneMin = step(viewModel.uiState.value.hygieneMin, 1)) }
        binding.btnOutfitMinus.setOnClickListener { viewModel.updateMinutes(outfitMin = step(viewModel.uiState.value.outfitMin, -1)) }
        binding.btnOutfitPlus.setOnClickListener { viewModel.updateMinutes(outfitMin = step(viewModel.uiState.value.outfitMin, 1)) }
        binding.btnBreakfastMinus.setOnClickListener {
            viewModel.updateMinutes(
                breakfastMin = step(viewModel.uiState.value.breakfastMin, -1),
            )
        }
        binding.btnBreakfastPlus.setOnClickListener {
            viewModel.updateMinutes(
                breakfastMin = step(viewModel.uiState.value.breakfastMin, 1),
            )
        }

        binding.swBufferEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) viewModel.updateMinutes(bufferMin = if (isChecked) PrepViewModel.DEFAULT_BUFFER_MIN else 0)
        }
        binding.swAutoAlarm.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                if (isChecked) requestNotificationPermissionIfNeeded()
                viewModel.toggleAutoAlarm(isChecked)
            }
        }
        binding.btnApplyAllDays.setOnClickListener {
            if (session.currentTripId.value ==
                null
            ) {
                binding.root.showSnackbar(getString(R.string.state_empty_no_trip))
            } else {
                viewModel.saveAndApplyToTrip()
            }
        }
    }

    private fun bindTrip(trip: Trip?) {
        viewModel.bind(trip?.id, trip?.title.orEmpty())
    }

    /**
     * Ngày hiển thị ở thẻ giờ dậy, cùng quy tắc với Trang chủ (WakeSummary.displayDay): chưa đi thì Ngày 1, đang đi thì
     * hôm nay; chuyến đã kết thúc thì quay về Ngày 1 để màn vẫn xem lại được cấu hình.
     */
    private fun heroDay(trip: Trip?): Int {
        if (trip == null) return 1
        return WakeSummary.displayDay(trip.startDate, trip.endDate, LocalDate.now()) ?: 1
    }

    /**
     * Thẻ giờ dậy của ngày đang hiển thị (WakeHero): giờ tính từ hoạt động đầu ngày thật và cấu hình đang chọn; báo
     * thức của ngày đó đã chỉnh tay thì hiện đúng giờ tay. Chưa có hoạt động thì hiện "--:--" và lời nhắc, không dùng số mẫu.
     */
    private fun renderHero(data: HeroData) {
        val state = data.state
        val activity = data.firstActivity
        val lodgingKnown = (data.trip?.lodgingLat ?: 0.0) != 0.0 || (data.trip?.lodgingLng ?: 0.0) != 0.0
        val hero =
            WakeHero.compute(
                firstActivity = activity,
                manualAlarm = data.dayAlarm,
                hygieneMin = state.hygieneMin,
                outfitMin = state.outfitMin,
                breakfastMin = state.breakfastMin,
                bufferMin = state.bufferMin,
                lodgingKnown = lodgingKnown,
            )

        // Dòng trên cùng: "Cho hoạt động 07:30 · Bãi biển Mỹ Khê"; chưa có hoạt động thì nhắc đặt giờ thay vì ẩn.
        binding.tvFirstActivityInfo.isVisible = true
        binding.tvFirstActivityInfo.text =
            when {
                activity == null -> getString(R.string.prep_no_activity_hint, data.day)
                data.day == 1 ->
                    getString(R.string.prep_for_activity, PrepRepository.formatTime(activity.startTimeMin), activity.title)
                else ->
                    getString(
                        R.string.prep_for_activity_day,
                        data.day,
                        PrepRepository.formatTime(activity.startTimeMin),
                        activity.title,
                    )
            }
        binding.tvWakeUpTime.text =
            when {
                hero.wakeMin == null -> getString(R.string.prep_wake_unknown)
                hero.isWakePrevDay -> getString(R.string.prep_wake_prev_day, PrepRepository.formatTime(hero.wakeMin))
                else -> getString(R.string.prep_wake, PrepRepository.formatTime(hero.wakeMin))
            }
        // Figma: "Chuẩn bị 75p · Đệm 15p · Di chuyển 12p" rồi "Xuất phát 07:18" ở dòng riêng (chữ đậm).
        binding.tvPrepSummary.text =
            buildSpannedString {
                append(getString(R.string.prep_summary_prep, hero.prepTotalMin))
                append(SEPARATOR)
                append(getString(R.string.prep_summary_buffer, hero.bufferMin))
                if (hero.travelMin > 0) {
                    append(SEPARATOR)
                    append(getString(R.string.prep_summary_travel, hero.travelMin))
                }
                if (hero.departMin != null) {
                    append("\n")
                    bold { append(getString(R.string.prep_depart, PrepRepository.formatTime(hero.departMin))) }
                }
            }
    }

    private fun renderState(state: PrepUiState) {
        isUpdatingFromState = true
        try {
            renderSpeedSegment(state.speedMode)
            renderMinutes(state)
            if (binding.swBufferEnabled.isChecked != state.bufferMin > 0) binding.swBufferEnabled.isChecked = state.bufferMin > 0
            if (binding.swAutoAlarm.isChecked != state.autoAlarmEnabled) binding.swAutoAlarm.isChecked = state.autoAlarmEnabled
        } finally {
            isUpdatingFromState = false
        }
        binding.btnApplyAllDays.isEnabled = !state.isSaving
        binding.btnApplyAllDays.alpha = if (state.isSaving) SAVING_ALPHA else 1f
        binding.btnApplyAllDays.text = if (state.isSaving) getString(R.string.prep_saving) else getString(R.string.prep_apply_all)
    }

    private fun renderMinutes(state: PrepUiState) {
        binding.tvHygieneValue.text = "${state.hygieneMin}p"
        binding.tvOutfitValue.text = "${state.outfitMin}p"
        binding.tvBreakfastValue.text = "${state.breakfastMin}p"
        listOf(
            binding.btnHygieneMinus to state.hygieneMin,
            binding.btnOutfitMinus to state.outfitMin,
            binding.btnBreakfastMinus to state.breakfastMin,
        ).forEach { (button, value) ->
            button.isEnabled = value > 0
            button.alpha = if (value > 0) 1f else DISABLED_ALPHA
        }
    }

    private fun renderSpeedSegment(speedMode: String) {
        styleSegmentButton(binding.btnSpeedFast, speedMode == PrepViewModel.SPEED_FAST)
        styleSegmentButton(binding.btnSpeedNormal, speedMode == PrepViewModel.SPEED_NORMAL)
        styleSegmentButton(binding.btnSpeedSlow, speedMode == PrepViewModel.SPEED_SLOW)
    }

    private fun styleSegmentButton(
        button: MaterialButton,
        selected: Boolean,
    ) {
        val context = requireContext()
        button.backgroundTintList =
            ColorStateList.valueOf(
                if (selected) ContextCompat.getColor(context, R.color.color_bg_surface) else Color.TRANSPARENT,
            )
        button.setTextColor(
            ContextCompat.getColor(context, if (selected) R.color.color_text_primary else R.color.color_text_secondary),
        )
        button.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        button.elevation = if (selected) 2f * resources.displayMetrics.density else 0f
    }

    /** Frame 02: lưu xong hiện thẻ thông báo trên cùng; lỗi hiện Snackbar. */
    private fun showApplied(result: PrepApplied) {
        val days = result.appliedDays
        val text =
            when {
                !result.autoAlarmEnabled -> getString(R.string.prep_saved_auto_off)
                days == null -> getString(R.string.prep_saved)
                result.cancelledDays > 0 -> getString(R.string.prep_applied_cancelled, days, result.cancelledDays)
                else -> getString(R.string.prep_applied_days, days)
            }
        showSuccessBanner(text)
    }

    private fun showEvent(event: UiEvent) {
        val text =
            when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.WriteFailed -> event.text
            }
        binding.root.showSnackbar(text)
    }

    private fun showSuccessBanner(message: String) {
        binding.tvToastMessage.text = message
        binding.cardToastSuccess.isVisible = true
        toastHideJob?.cancel()
        toastHideJob =
            viewLifecycleOwner.lifecycleScope.launch {
                delay(TOAST_BANNER_DURATION_MS)
                _binding?.cardToastSuccess?.isVisible = false
            }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun step(
        current: Int,
        direction: Int,
    ): Int = (current + direction * STEP_MINUTES).coerceIn(0, MAX_MINUTES)

    private data class HeroData(
        val state: PrepUiState,
        val day: Int,
        val firstActivity: Activity?,
        val dayAlarm: TripAlarm?,
        val trip: Trip?,
    )

    private companion object {
        const val SEPARATOR = "  ·  "
        const val STEP_MINUTES = 5
        const val MAX_MINUTES = 600
        const val TOAST_BANNER_DURATION_MS = 2500L
        const val SAVING_ALPHA = 0.7f
        const val DISABLED_ALPHA = 0.4f
    }
}
