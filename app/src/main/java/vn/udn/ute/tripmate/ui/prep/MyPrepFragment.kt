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
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.FragmentMyPrepBinding
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.ui.adapter.applyBrandTint
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.PrepUiState
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class MyPrepFragment : Fragment() {

    private var _binding: FragmentMyPrepBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: PrepViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var isUpdatingFromState = false
    private var toastHideJob: Job? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) _binding?.root?.showSnackbar("Chưa có quyền thông báo nên báo thức sẽ không hiện nội dung chuyến đi")
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMyPrepBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupViews()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTrip.collect(::bindTrip) }
                launch { viewModel.uiState.collect(::renderState) }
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
        binding.btnBack.isVisible = parentFragmentManager.backStackEntryCount > 0
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnOpenAlarms.setOnClickListener {
            if (session.currentTripId.value == null) {
                binding.root.showSnackbar(NO_TRIP_MESSAGE)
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
        binding.btnBreakfastMinus.setOnClickListener { viewModel.updateMinutes(breakfastMin = step(viewModel.uiState.value.breakfastMin, -1)) }
        binding.btnBreakfastPlus.setOnClickListener { viewModel.updateMinutes(breakfastMin = step(viewModel.uiState.value.breakfastMin, 1)) }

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
            if (session.currentTripId.value == null) binding.root.showSnackbar(NO_TRIP_MESSAGE) else viewModel.saveAndApplyToTrip()
        }
    }

    private fun bindTrip(trip: Trip?) {
        viewModel.bind(trip?.id, trip?.title.orEmpty())
        binding.tvFirstActivityInfo.text = if (trip == null) {
            "Chưa có chuyến đi nào · xem trước với hoạt động mẫu 07:30"
        } else {
            "${trip.title} · xem trước với hoạt động mẫu 07:30, đi ${PrepViewModel.REFERENCE_TRAVEL_MIN}p"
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
        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
        val wake = PrepRepository.formatTime(state.previewWakeUpMin)
        binding.tvWakeUpTime.text = if (state.isPreviewWakePrevDay) "Dậy $wake (hôm trước)" else "Dậy $wake"
        binding.tvPrepSummary.text =
            "Chuẩn bị ${prepTotal}p  ·  Đệm ${state.bufferMin}p  ·  Di chuyển ${PrepViewModel.REFERENCE_TRAVEL_MIN}p"
        binding.tvDepartTime.text = "Xuất phát ${PrepRepository.formatTime(state.previewDepartMin)}"
        binding.btnApplyAllDays.isEnabled = !state.isSaving
        binding.btnApplyAllDays.alpha = if (state.isSaving) SAVING_ALPHA else 1f
        binding.btnApplyAllDays.text = if (state.isSaving) "Đang lưu..." else "Lưu và áp dụng cho cả chuyến"
    }

    private fun renderMinutes(state: PrepUiState) {
        binding.tvHygieneValue.text = "${state.hygieneMin}p"
        binding.tvOutfitValue.text = "${state.outfitMin}p"
        binding.tvBreakfastValue.text = "${state.breakfastMin}p"
        listOf(
            binding.btnHygieneMinus to state.hygieneMin,
            binding.btnOutfitMinus to state.outfitMin,
            binding.btnBreakfastMinus to state.breakfastMin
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

    private fun styleSegmentButton(button: MaterialButton, selected: Boolean) {
        val context = requireContext()
        button.backgroundTintList = ColorStateList.valueOf(
            if (selected) ContextCompat.getColor(context, R.color.color_bg_surface) else Color.TRANSPARENT
        )
        button.setTextColor(
            ContextCompat.getColor(context, if (selected) R.color.color_text_primary else R.color.color_text_secondary)
        )
        button.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        button.elevation = if (selected) 2f * resources.displayMetrics.density else 0f
    }

    private fun showEvent(event: UiEvent) {
        when (event) {
            is UiEvent.Message -> showSuccessBanner(event.text)
            is UiEvent.WriteFailed -> binding.root.showSnackbar(event.text)
        }
    }

    private fun showSuccessBanner(message: String) {
        binding.tvToastMessage.text = message
        binding.cardToastSuccess.isVisible = true
        toastHideJob?.cancel()
        toastHideJob = viewLifecycleOwner.lifecycleScope.launch {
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

    private fun step(current: Int, direction: Int): Int = (current + direction * STEP_MINUTES).coerceIn(0, MAX_MINUTES)

    private companion object {
        const val STEP_MINUTES = 5
        const val MAX_MINUTES = 600
        const val TOAST_BANNER_DURATION_MS = 2500L
        const val SAVING_ALPHA = 0.7f
        const val DISABLED_ALPHA = 0.4f
        const val NO_TRIP_MESSAGE = "Chưa có chuyến đi nào"
    }
}
