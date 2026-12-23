package vn.udn.ute.tripmate.ui.trip

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentCreateTripBinding
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.formatAsMoney
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.ZoneId

/**
 * Frame 10 Tạo chuyến đi mới (DAC_TA_V7 Mục 6, T-07): transaction ghi trips, tripCodes và thành viên Trưởng nhóm.
 * Thao tác bắt buộc có mạng (Mục 12.2). Xong thì chọn chuyến mới và sang Thiết lập sở thích AI.
 */
class CreateTripFragment : Fragment() {
    private var _binding: FragmentCreateTripBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: TripViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }


    private var shownDatesError: Int? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentCreateTripBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnBack.setOnClickListener { requireActivity().supportFragmentManager.popBackStack() }

        binding.btnMemberMinus.setOnClickListener {
            val current = binding.edtMemberCount.text.toString().toIntOrNull() ?: 1
            binding.edtMemberCount.setText((current - 1).coerceAtLeast(1).toString())
        }
        binding.btnMemberPlus.setOnClickListener {
            val current = binding.edtMemberCount.text.toString().toIntOrNull() ?: 1
            binding.edtMemberCount.setText((current + 1).coerceAtMost(30).toString())
        }


        clearErrorOnEdit(binding.edtTripTitle, TripField.TITLE)
        clearErrorOnEdit(binding.edtDestination, TripField.DESTINATION)
        clearErrorOnEdit(binding.edtLodgingName, TripField.LODGING)
        clearErrorOnEdit(binding.edtTotalBudget, TripField.BUDGET)
        binding.edtTotalBudget.formatAsMoney()
        clearErrorOnEdit(binding.edtMemberCount, TripField.MEMBER_COUNT)

        binding.btnStartDate.setOnClickListener {
            val today = LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))
            showDatePicker(viewModel.form.value.startDate ?: today, minDate = today, onPicked = viewModel::setStartDate)
        }
        binding.btnEndDate.setOnClickListener {
            val start = viewModel.form.value.startDate ?: LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))
            // Ngày về phải sau ngày đi ít nhất 1 ngày.
            val earliestEnd = start.plusDays(MIN_TRIP_DAYS_AFTER_START)
            showDatePicker(viewModel.form.value.endDate ?: earliestEnd, minDate = earliestEnd, onPicked = viewModel::setEndDate)
        }
        binding.btnSaveTrip.setOnClickListener {
            viewModel.createTrip(
                title = binding.edtTripTitle.text.toString(),
                destination = binding.edtDestination.text.toString(),
                lodgingName = binding.edtLodgingName.text.toString(),
                budget = binding.edtTotalBudget.text.toString(),
                memberCount = binding.edtMemberCount.text.toString(),
                paceLevel = PaceLevel.BALANCED, // nhịp độ chọn ở màn Sở thích ngay sau đó
                budgetTier = selectedBudgetTier(),
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.form.collect(::render) }
                launch { viewModel.popularDestinations.collect(::renderPopularDestinations) }
                launch { viewModel.tripEvents.collect(::onEvent) }
            }
        }
    }

    /** Chip gợi ý điểm đến từ dữ liệu thật; chỉ điền ô Điểm đến, không đụng tới tên chuyến người dùng nhập. */
    private fun renderPopularDestinations(destinations: List<String>) {
        binding.layoutPopularDestinations.isVisible = destinations.isNotEmpty()
        binding.chipGroupPopular.removeAllViews()
        destinations.forEach { name ->
            val chip =
                Chip(requireContext()).apply {
                    text = name
                    isCheckable = false
                    chipBackgroundColor = ContextCompat.getColorStateList(requireContext(), R.color.color_bg_surface)
                    chipStrokeColor = ContextCompat.getColorStateList(requireContext(), R.color.color_border_card)
                    chipStrokeWidth = resources.displayMetrics.density
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_primary))
                    setOnClickListener { binding.edtDestination.setText(name) }
                }
            binding.chipGroupPopular.addView(chip)
        }
    }

    private fun render(state: TripFormState) {
        binding.btnStartDate.text = state.startDate?.toDisplayDate() ?: getString(R.string.trip_pick_start_date)
        binding.btnEndDate.text = state.endDate?.toDisplayDate() ?: getString(R.string.trip_pick_end_date)
        renderNights(state)
        binding.edtTripTitle.error = state.fieldErrors[TripField.TITLE]?.let(::getString)
        binding.edtDestination.error = state.fieldErrors[TripField.DESTINATION]?.let(::getString)
        binding.edtLodgingName.error = state.fieldErrors[TripField.LODGING]?.let(::getString)
        binding.edtTotalBudget.error = state.fieldErrors[TripField.BUDGET]?.let(::getString)
        binding.edtMemberCount.error = state.fieldErrors[TripField.MEMBER_COUNT]?.let(::getString)
        // Lỗi ngày không gắn được vào nút: báo bằng Snackbar một lần cho mỗi lỗi mới.
        val datesError = state.fieldErrors[TripField.DATES]
        if (datesError != null && datesError != shownDatesError) binding.root.showSnackbar(getString(datesError))
        shownDatesError = datesError
        binding.btnSaveTrip.isEnabled = !state.isSaving
    }

    /** Nhãn "N đêm" giữa hai ô ngày (Figma); ẩn khi chưa chọn đủ ngày. */
    private fun renderNights(state: TripFormState) {
        val start = state.startDate
        val end = state.endDate
        val nights = if (start != null && end != null) ChronoUnit.DAYS.between(start, end) else 0L
        binding.tvNights.isInvisible = nights <= 0L
        if (nights > 0L) binding.tvNights.text = getString(R.string.trip_nights_pill, nights.toInt())
    }

    private fun selectedBudgetTier(): BudgetTier =
        when (binding.cgBudgetTier.checkedChipId) {
            R.id.chipTierEconomy -> BudgetTier.ECONOMY
            R.id.chipTierLuxury -> BudgetTier.LUXURY
            else -> BudgetTier.MODERATE
        }

    private fun onEvent(event: TripEvent) {
        when (event) {
            is TripEvent.Created -> {
                session.selectTrip(event.tripId)
                // Bỏ màn Tạo khỏi back stack: Back từ Sở thích về Trang chủ, không tạo chuyến lần nữa.
                requireActivity().supportFragmentManager.popBackStack()
                openTripScreen(AiPreferenceFragment.newInstance(event.tripId))
            }
            is TripEvent.Failure -> binding.root.showSnackbar(getString(event.messageRes))
            else -> Unit
        }
    }

    private fun clearErrorOnEdit(
        editText: EditText,
        field: TripField,
    ) {
        editText.doAfterTextChanged { viewModel.clearFieldError(field) }
    }


    private fun showDatePicker(
        initial: LocalDate,
        minDate: LocalDate,
        onPicked: (LocalDate) -> Unit,
    ) {
        val zone = ZoneId.of(Constants.TIME_ZONE_ID)
        DatePickerDialog(
            requireContext(),
            { _, year, month, day -> onPicked(LocalDate.of(year, month + 1, day)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        ).apply {
            datePicker.minDate = minDate.atStartOfDay(zone).toInstant().toEpochMilli()
        }.show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
