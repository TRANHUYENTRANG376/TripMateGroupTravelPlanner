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
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.FragmentMyPrepBinding
import vn.udn.ute.tripmate.ui.adapter.applyBrandTint
import vn.udn.ute.tripmate.viewmodel.PrepUiState
import vn.udn.ute.tripmate.viewmodel.PrepViewModel

class MyPrepFragment : Fragment() {

    private var _binding: FragmentMyPrepBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: PrepViewModel

    private var tripId: Long = DEFAULT_TRIP_ID
    private var userId: Long = DEFAULT_USER_ID
    private var isUpdatingFromState = false
    private var toastHideJob: Job? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted && _binding != null) {
                Snackbar.make(
                    binding.root,
                    "Chưa có quyền thông báo: báo thức vẫn kêu nhưng không hiện nội dung chuyến đi.",
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMyPrepBinding.inflate(inflater, container, false)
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
        observeState()

        if (savedInstanceState == null) {
            viewModel.loadPrepConfig(tripId, userId)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        toastHideJob?.cancel()
        toastHideJob = null
        _binding = null
    }

    private fun setupViews() {
        binding.swBufferEnabled.applyBrandTint()
        binding.swAutoAlarm.applyBrandTint()

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnOpenAlarms.setOnClickListener {
            openTripAlarms()
        }

        binding.btnSpeedFast.setOnClickListener {
            viewModel.selectSpeedPreset(PrepViewModel.SPEED_FAST)
        }
        binding.btnSpeedNormal.setOnClickListener {
            viewModel.selectSpeedPreset(PrepViewModel.SPEED_NORMAL)
        }
        binding.btnSpeedSlow.setOnClickListener {
            viewModel.selectSpeedPreset(PrepViewModel.SPEED_SLOW)
        }

        binding.btnHygieneMinus.setOnClickListener {
            val next = (viewModel.uiState.value.hygieneMin - STEP_MINUTES).coerceAtLeast(0)
            viewModel.updateMinutes(hygieneMin = next)
        }
        binding.btnHygienePlus.setOnClickListener {
            val next = (viewModel.uiState.value.hygieneMin + STEP_MINUTES).coerceAtMost(MAX_MINUTES)
            viewModel.updateMinutes(hygieneMin = next)
        }

        binding.btnOutfitMinus.setOnClickListener {
            val next = (viewModel.uiState.value.outfitMin - STEP_MINUTES).coerceAtLeast(0)
            viewModel.updateMinutes(outfitMin = next)
        }
        binding.btnOutfitPlus.setOnClickListener {
            val next = (viewModel.uiState.value.outfitMin + STEP_MINUTES).coerceAtMost(MAX_MINUTES)
            viewModel.updateMinutes(outfitMin = next)
        }

        binding.btnBreakfastMinus.setOnClickListener {
            val next = (viewModel.uiState.value.breakfastMin - STEP_MINUTES).coerceAtLeast(0)
            viewModel.updateMinutes(breakfastMin = next)
        }
        binding.btnBreakfastPlus.setOnClickListener {
            val next = (viewModel.uiState.value.breakfastMin + STEP_MINUTES).coerceAtMost(MAX_MINUTES)
            viewModel.updateMinutes(breakfastMin = next)
        }

        binding.swBufferEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                val targetBuffer = if (isChecked) PrepViewModel.DEFAULT_BUFFER_MIN else 0
                viewModel.updateMinutes(bufferMin = targetBuffer)
            }
        }

        binding.swAutoAlarm.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                if (isChecked) requestNotificationPermissionIfNeeded()
                viewModel.toggleAutoAlarm(isChecked)
            }
        }

        binding.btnApplyAllDays.setOnClickListener {
            viewModel.saveAndApplyToTrip(tripId, userId)
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderState(state)
                }
            }
        }
    }

    private fun renderState(state: PrepUiState) {
        isUpdatingFromState = true
        try {
            renderSpeedSegment(state.speedMode)

            binding.tvHygieneValue.text = "${state.hygieneMin}p"
            binding.btnHygieneMinus.isEnabled = state.hygieneMin > 0
            binding.btnHygieneMinus.alpha = if (state.hygieneMin > 0) 1f else 0.4f

            binding.tvOutfitValue.text = "${state.outfitMin}p"
            binding.btnOutfitMinus.isEnabled = state.outfitMin > 0
            binding.btnOutfitMinus.alpha = if (state.outfitMin > 0) 1f else 0.4f

            binding.tvBreakfastValue.text = "${state.breakfastMin}p"
            binding.btnBreakfastMinus.isEnabled = state.breakfastMin > 0
            binding.btnBreakfastMinus.alpha = if (state.breakfastMin > 0) 1f else 0.4f

            val bufferEnabled = state.bufferMin > 0
            if (binding.swBufferEnabled.isChecked != bufferEnabled) {
                binding.swBufferEnabled.isChecked = bufferEnabled
            }
            if (binding.swAutoAlarm.isChecked != state.autoAlarmEnabled) {
                binding.swAutoAlarm.isChecked = state.autoAlarmEnabled
            }
        } finally {
            isUpdatingFromState = false
        }

        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
        val wakeStr = PrepRepository.formatTime(state.previewWakeUpMin)
        val departStr = PrepRepository.formatTime(state.previewDepartMin)

        binding.tvWakeUpTime.text =
            if (state.isPreviewWakePrevDay) {
                "Dậy $wakeStr (hôm trước)"
            } else {
                "Dậy $wakeStr"
            }
        binding.tvPrepSummary.text =
            "Chuẩn bị ${prepTotal}p  ·  Đệm ${state.bufferMin}p  ·  Di chuyển ${PrepViewModel.REFERENCE_TRAVEL_MIN}p"
        binding.tvDepartTime.text = "Xuất phát $departStr"

        binding.btnApplyAllDays.isEnabled = !state.isSaving
        binding.btnApplyAllDays.alpha = if (state.isSaving) 0.7f else 1f
        binding.btnApplyAllDays.text =
            if (state.isSaving) {
                "Đang lưu..."
            } else {
                "Lưu và áp dụng cho cả chuyến"
            }

        state.toastMessage?.let { message ->
            showSuccessBanner(message)
            viewModel.consumeToast()
        }

        state.errorMessage?.let { message ->
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            viewModel.consumeError()
        }
    }

    private fun renderSpeedSegment(speedMode: String) {
        styleSegmentButton(binding.btnSpeedFast, speedMode == PrepViewModel.SPEED_FAST)
        styleSegmentButton(binding.btnSpeedNormal, speedMode == PrepViewModel.SPEED_NORMAL)
        styleSegmentButton(binding.btnSpeedSlow, speedMode == PrepViewModel.SPEED_SLOW)
    }

    private fun styleSegmentButton(
        button: MaterialButton,
        selected: Boolean
    ) {
        button.backgroundTintList =
            ColorStateList.valueOf(if (selected) Color.WHITE else Color.TRANSPARENT)
        button.setTextColor(if (selected) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)
        button.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        button.elevation = if (selected) 2f * resources.displayMetrics.density else 0f
    }

    private fun showSuccessBanner(message: String) {
        binding.tvToastMessage.text = message
        binding.cardToastSuccess.visibility = View.VISIBLE
        toastHideJob?.cancel()
        toastHideJob =
            viewLifecycleOwner.lifecycleScope.launch {
                delay(TOAST_BANNER_DURATION_MS)
                _binding?.cardToastSuccess?.visibility = View.GONE
            }
    }

    private fun openTripAlarms() {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, TripAlarmsFragment.newInstance(tripId, userId))
            addToBackStack(null)
        }
    }

    private inline fun FragmentManager.commit(body: FragmentTransaction.() -> Unit) {
        val transaction = beginTransaction()
        transaction.body()
        transaction.commit()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val STEP_MINUTES = 5
        private const val MAX_MINUTES = 600
        private const val TOAST_BANNER_DURATION_MS = 2500L
        private const val COLOR_TEXT_PRIMARY = 0xFF0F172A.toInt()
        private const val COLOR_TEXT_SECONDARY = 0xFF6B7280.toInt()

        fun newInstance(
            tripId: Long,
            userId: Long
        ): MyPrepFragment =
            MyPrepFragment().apply {
                arguments = bundleOf(ARG_TRIP_ID to tripId, ARG_USER_ID to userId)
            }
    }
}
