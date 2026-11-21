package vn.udn.ute.tripmate.ui.prep

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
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
    private var lastRenderedHygiene: Int? = null
    private var lastRenderedOutfit: Int? = null
    private var lastRenderedBreakfast: Int? = null
    private var lastRenderedBuffer: Int? = null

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
        lastRenderedHygiene = null
        lastRenderedOutfit = null
        lastRenderedBreakfast = null
        lastRenderedBuffer = null
        _binding = null
    }

    private fun setupViews() {
        binding.swAutoAlarm.applyBrandTint()
        applyChipTint(binding.chipSpeedFast)
        applyChipTint(binding.chipSpeedNormal)
        applyChipTint(binding.chipSpeedSlow)

        binding.cgSpeedMode.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isUpdatingFromState) return@setOnCheckedStateChangeListener
            val selectedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val mode =
                when (selectedId) {
                    R.id.chipSpeedFast -> PrepViewModel.SPEED_FAST
                    R.id.chipSpeedNormal -> PrepViewModel.SPEED_NORMAL
                    R.id.chipSpeedSlow -> PrepViewModel.SPEED_SLOW
                    else -> return@setOnCheckedStateChangeListener
                }
            resetRenderedMinutes()
            clearInputErrors()
            viewModel.selectSpeedPreset(mode)
        }

        bindMinuteInput(binding.tilHygieneMin, binding.edtHygieneMin) { minutes ->
            viewModel.updateMinutes(hygieneMin = minutes)
        }
        bindMinuteInput(binding.tilOutfitMin, binding.edtOutfitMin) { minutes ->
            viewModel.updateMinutes(outfitMin = minutes)
        }
        bindMinuteInput(binding.tilBreakfastMin, binding.edtBreakfastMin) { minutes ->
            viewModel.updateMinutes(breakfastMin = minutes)
        }
        bindMinuteInput(binding.tilBufferMin, binding.edtBufferMin) { minutes ->
            viewModel.updateMinutes(bufferMin = minutes)
        }

        binding.swAutoAlarm.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                viewModel.toggleAutoAlarm(isChecked)
            }
        }

        binding.btnApplyAllDays.setOnClickListener {
            if (validateAllInputs()) {
                viewModel.saveAndApplyToTrip(tripId, userId)
            }
        }

        binding.btnOpenAlarms.setOnClickListener {
            openTripAlarms()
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
            val targetChipId =
                when (state.speedMode) {
                    PrepViewModel.SPEED_FAST -> R.id.chipSpeedFast
                    PrepViewModel.SPEED_SLOW -> R.id.chipSpeedSlow
                    else -> R.id.chipSpeedNormal
                }
            if (binding.cgSpeedMode.checkedChipId != targetChipId) {
                binding.cgSpeedMode.check(targetChipId)
            }

            syncMinuteField(binding.tilHygieneMin, binding.edtHygieneMin, state.hygieneMin, lastRenderedHygiene)
            lastRenderedHygiene = state.hygieneMin

            syncMinuteField(binding.tilOutfitMin, binding.edtOutfitMin, state.outfitMin, lastRenderedOutfit)
            lastRenderedOutfit = state.outfitMin

            syncMinuteField(binding.tilBreakfastMin, binding.edtBreakfastMin, state.breakfastMin, lastRenderedBreakfast)
            lastRenderedBreakfast = state.breakfastMin

            syncMinuteField(binding.tilBufferMin, binding.edtBufferMin, state.bufferMin, lastRenderedBuffer)
            lastRenderedBuffer = state.bufferMin

            if (binding.swAutoAlarm.isChecked != state.autoAlarmEnabled) {
                binding.swAutoAlarm.isChecked = state.autoAlarmEnabled
            }
        } finally {
            isUpdatingFromState = false
        }

        val prepTotal = state.hygieneMin + state.outfitMin + state.breakfastMin
        binding.tvWakeUpTime.text = PrepRepository.formatTime(state.previewWakeUpMin)
        binding.tvPrevDayBadge.visibility = if (state.isPreviewWakePrevDay) View.VISIBLE else View.GONE
        binding.tvDepartTime.text =
            "Xuất phát ${PrepRepository.formatTime(state.previewDepartMin)} · Chuẩn bị ${prepTotal}p · Đệm ${state.bufferMin}p"

        binding.btnApplyAllDays.isEnabled = !state.isSaving
        binding.btnApplyAllDays.text =
            if (state.isSaving) {
                "Đang lưu..."
            } else {
                "Lưu và áp dụng cho cả chuyến"
            }

        state.toastMessage?.let { message ->
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            viewModel.consumeToast()
        }

        state.errorMessage?.let { message ->
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            viewModel.consumeError()
        }
    }

    private fun bindMinuteInput(
        layout: TextInputLayout,
        editText: TextInputEditText,
        onValidMinutes: (Int) -> Unit
    ) {
        editText.doAfterTextChanged { editable ->
            if (isUpdatingFromState) return@doAfterTextChanged
            val raw = editable?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) {
                layout.error = "Vui lòng nhập số phút"
                return@doAfterTextChanged
            }
            val parsed = raw.toIntOrNull()
            if (parsed == null || parsed < 0 || parsed > MAX_MINUTES) {
                layout.error = "Nhập số từ 0 đến $MAX_MINUTES"
                return@doAfterTextChanged
            }
            layout.error = null
            onValidMinutes(parsed)
        }
    }

    private fun syncMinuteField(
        layout: TextInputLayout,
        editText: TextInputEditText,
        value: Int,
        lastValue: Int?
    ) {
        if (lastValue == value) return
        val textValue = value.toString()
        if (editText.text?.toString() != textValue) {
            editText.setText(textValue)
            editText.setSelection(textValue.length)
        }
        layout.error = null
    }

    private fun validateAllInputs(): Boolean {
        val hygiene = validateField(binding.tilHygieneMin, binding.edtHygieneMin)
        val outfit = validateField(binding.tilOutfitMin, binding.edtOutfitMin)
        val breakfast = validateField(binding.tilBreakfastMin, binding.edtBreakfastMin)
        val buffer = validateField(binding.tilBufferMin, binding.edtBufferMin)
        return hygiene && outfit && breakfast && buffer
    }

    private fun validateField(
        layout: TextInputLayout,
        editText: TextInputEditText
    ): Boolean {
        val parsed = editText.text?.toString()?.trim()?.toIntOrNull()
        val isValid = parsed != null && parsed in 0..MAX_MINUTES
        layout.error = if (isValid) null else "Nhập số từ 0 đến $MAX_MINUTES"
        return isValid
    }

    private fun clearInputErrors() {
        binding.tilHygieneMin.error = null
        binding.tilOutfitMin.error = null
        binding.tilBreakfastMin.error = null
        binding.tilBufferMin.error = null
    }

    private fun resetRenderedMinutes() {
        lastRenderedHygiene = null
        lastRenderedOutfit = null
        lastRenderedBreakfast = null
        lastRenderedBuffer = null
    }

    private fun applyChipTint(chip: Chip) {
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf()
        chip.chipBackgroundColor =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFFEAF5F2.toInt(), 0xFFFFFFFF.toInt())
            )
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

    companion object {
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val MAX_MINUTES = 600

        fun newInstance(
            tripId: Long,
            userId: Long
        ): MyPrepFragment =
            MyPrepFragment().apply {
                arguments = bundleOf(ARG_TRIP_ID to tripId, ARG_USER_ID to userId)
            }
    }
}
