package vn.udn.ute.tripmate.ui.trip

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentCreateTripBinding
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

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

    private val paceLevels = PaceLevel.entries
    private val budgetTiers = BudgetTier.entries

    private var shownDatesError: Int? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCreateTripBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.spPaceLevel.adapter = spinnerAdapter(paceLevels.map { getString(it.labelRes()) })
        binding.spPaceLevel.setSelection(paceLevels.indexOf(PaceLevel.BALANCED))
        binding.spBudgetTier.adapter = spinnerAdapter(budgetTiers.map { getString(it.labelRes()) })
        binding.spBudgetTier.setSelection(budgetTiers.indexOf(BudgetTier.MODERATE))

        clearErrorOnEdit(binding.edtTripTitle, TripField.TITLE)
        clearErrorOnEdit(binding.edtDestination, TripField.DESTINATION)
        clearErrorOnEdit(binding.edtLodgingName, TripField.LODGING)
        clearErrorOnEdit(binding.edtTotalBudget, TripField.BUDGET)
        clearErrorOnEdit(binding.edtMemberCount, TripField.MEMBER_COUNT)

        binding.btnStartDate.setOnClickListener {
            val today = LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))
            showDatePicker(viewModel.form.value.startDate ?: today, minDate = today, onPicked = viewModel::setStartDate)
        }
        binding.btnEndDate.setOnClickListener {
            val start = viewModel.form.value.startDate ?: LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))
            showDatePicker(viewModel.form.value.endDate ?: start, minDate = start, onPicked = viewModel::setEndDate)
        }
        binding.btnSaveTrip.setOnClickListener {
            viewModel.createTrip(
                title = binding.edtTripTitle.text.toString(),
                destination = binding.edtDestination.text.toString(),
                lodgingName = binding.edtLodgingName.text.toString(),
                budget = binding.edtTotalBudget.text.toString(),
                memberCount = binding.edtMemberCount.text.toString(),
                paceLevel = paceLevels[binding.spPaceLevel.selectedItemPosition],
                budgetTier = budgetTiers[binding.spBudgetTier.selectedItemPosition]
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.form.collect(::render) }
                launch { viewModel.tripEvents.collect(::onEvent) }
            }
        }
    }

    private fun render(state: TripFormState) {
        binding.btnStartDate.text = state.startDate?.toDisplayDate() ?: getString(R.string.trip_pick_start_date)
        binding.btnEndDate.text = state.endDate?.toDisplayDate() ?: getString(R.string.trip_pick_end_date)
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

    private fun clearErrorOnEdit(editText: EditText, field: TripField) {
        editText.doAfterTextChanged { viewModel.clearFieldError(field) }
    }

    private fun spinnerAdapter(labels: List<String>) =
        ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, labels)

    private fun showDatePicker(initial: LocalDate, minDate: LocalDate, onPicked: (LocalDate) -> Unit) {
        val zone = ZoneId.of(Constants.TIME_ZONE_ID)
        DatePickerDialog(
            requireContext(),
            { _, year, month, day -> onPicked(LocalDate.of(year, month + 1, day)) },
            initial.year, initial.monthValue - 1, initial.dayOfMonth
        ).apply {
            datePicker.minDate = minDate.atStartOfDay(zone).toInstant().toEpochMilli()
        }.show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
