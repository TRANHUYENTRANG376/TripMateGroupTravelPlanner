package vn.udn.ute.tripmate.ui.trip

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentEditTripBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.formatAsMoney
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.utils.toast
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.LocalDate
import java.time.ZoneId

/**
 * Frame 14 Sửa/Xóa chuyến đi (DAC_TA_V7 Mục 6, Mục 5.3, Mục 12.6; T-07). Chỉ Trưởng nhóm.
 * - Lưu: cập nhật trips, không chờ lệnh ghi (Mục 12.2).
 * - Hủy chuyến: Soft Delete, status = CANCELLED.
 * - Xóa vĩnh viễn: Cloud Function deleteTrip; còn số dư thì hỏi lần hai rồi gửi confirmDataLoss = true.
 */
class EditTripFragment : Fragment() {
    private var _binding: FragmentEditTripBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: TripViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val tripId: String get() = requireArguments().getString(BUNDLE_TRIP_ID).orEmpty()

    /** Nạp dữ liệu chuyến vào form một lần; snapshot sau đó không ghi đè chữ người dùng đang sửa. */
    private var prefilled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefilled = savedInstanceState?.getBoolean(STATE_PREFILLED) ?: false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentEditTripBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.bind(tripId)
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        clearErrorOnEdit(binding.edtEditTripTitle, TripField.TITLE)
        clearErrorOnEdit(binding.edtEditDestination, TripField.DESTINATION)
        clearErrorOnEdit(binding.edtEditLodgingName, TripField.LODGING)
        clearErrorOnEdit(binding.edtEditBudget, TripField.BUDGET)
        binding.edtEditBudget.formatAsMoney()

        binding.btnEditStartDate.setOnClickListener {
            val start = viewModel.form.value.startDate ?: today()
            showDatePicker(start, minDate = null, onPicked = viewModel::setStartDate)
        }
        binding.btnEditEndDate.setOnClickListener {
            val earliestEnd = (viewModel.form.value.startDate ?: today()).plusDays(MIN_TRIP_DAYS_AFTER_START)
            showDatePicker(viewModel.form.value.endDate ?: earliestEnd, minDate = earliestEnd, onPicked = viewModel::setEndDate)
        }
        binding.btnUpdateTrip.setOnClickListener {
            viewModel.updateTrip(
                tripId = tripId,
                title = binding.edtEditTripTitle.text.toString(),
                destination = binding.edtEditDestination.text.toString(),
                lodgingName = binding.edtEditLodgingName.text.toString(),
                budget = binding.edtEditBudget.text.toString(),
            )
        }
        binding.btnCancelTrip.setOnClickListener {
            confirm(R.string.trip_confirm_cancel_title, R.string.trip_confirm_cancel_message, R.string.action_confirm) {
                viewModel.cancelTrip(tripId)
            }
        }
        // TODO(Blaze): nút đang ẩn trên Spark. Xóa thật cần Cloud Function deleteTrip (Mục 12.6): client không xóa
        // được subcollection một cách an toàn, và Rules không mở quyền xóa. Khi lên Blaze: triển khai Function rồi hiện nút.
        binding.btnDeleteTrip.setOnClickListener {
            confirm(R.string.trip_confirm_delete_title, R.string.trip_confirm_delete_message, R.string.action_delete) {
                viewModel.deleteTrip(tripId, confirmDataLoss = false)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.tripState.collect(::prefill) }
                launch { viewModel.form.collect(::render) }
                launch { viewModel.tripEvents.collect(::onEvent) }
            }
        }
    }

    private fun prefill(state: UiState<TripListItem>) {
        if (prefilled || state !is UiState.Success) return
        val trip = state.data.trip
        binding.edtEditTripTitle.setText(trip.title)
        binding.edtEditDestination.setText(trip.destination)
        binding.edtEditLodgingName.setText(trip.lodgingName)
        binding.edtEditBudget.setText(trip.totalBudget.toString()) // formatAsMoney() đổi thành 5.000.000
        viewModel.prefillDates(trip.startDate, trip.endDate)
        prefilled = true
    }

    private fun render(state: TripFormState) {
        binding.btnEditStartDate.text = state.startDate?.toDisplayDate() ?: getString(R.string.trip_pick_start_date)
        binding.btnEditEndDate.text = state.endDate?.toDisplayDate() ?: getString(R.string.trip_pick_end_date)
        binding.edtEditTripTitle.error = state.fieldErrors[TripField.TITLE]?.let(::getString)
        binding.edtEditDestination.error = state.fieldErrors[TripField.DESTINATION]?.let(::getString)
        binding.edtEditLodgingName.error = state.fieldErrors[TripField.LODGING]?.let(::getString)
        binding.edtEditBudget.error = state.fieldErrors[TripField.BUDGET]?.let(::getString)
        binding.progressEditTrip.isVisible = state.isSaving
        binding.btnUpdateTrip.isEnabled = !state.isSaving
        binding.btnCancelTrip.isEnabled = !state.isSaving
        binding.btnDeleteTrip.isEnabled = !state.isSaving
    }

    private fun onEvent(event: TripEvent) {
        when (event) {
            TripEvent.Saved -> {
                requireContext().toast(R.string.trip_saved)
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
            TripEvent.Cancelled -> {
                requireContext().toast(R.string.trip_cancelled)
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
            TripEvent.Deleted -> {
                if (session.currentTripId.value == tripId) session.selectTrip(null)
                requireContext().toast(R.string.trip_deleted)
                backToHome()
            }
            TripEvent.DeleteNeedsConfirmation ->
                confirm(
                    R.string.trip_confirm_delete_data_loss_title,
                    R.string.trip_confirm_delete_data_loss_message,
                    R.string.action_delete,
                ) { viewModel.deleteTrip(tripId, confirmDataLoss = true) }
            is TripEvent.Failure -> binding.root.showSnackbar(getString(event.messageRes))
            is TripEvent.Created -> Unit
        }
    }

    /** Hộp thoại xác nhận không đóng khi chạm ngoài (CLAUDE.md quy tắc 10). */
    private fun confirm(
        @StringRes title: Int,
        @StringRes message: Int,
        @StringRes positive: Int,
        onConfirm: () -> Unit,
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(positive) { _, _ -> onConfirm() }
            .show()
    }

    private fun clearErrorOnEdit(
        editText: EditText,
        field: TripField,
    ) {
        editText.doAfterTextChanged { viewModel.clearFieldError(field) }
    }

    private fun today(): LocalDate = LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))

    private fun showDatePicker(
        initial: LocalDate,
        minDate: LocalDate?,
        onPicked: (LocalDate) -> Unit,
    ) {
        DatePickerDialog(
            requireContext(),
            { _, year, month, day -> onPicked(LocalDate.of(year, month + 1, day)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        ).apply {
            minDate?.let {
                datePicker.minDate = it.atStartOfDay(ZoneId.of(Constants.TIME_ZONE_ID)).toInstant().toEpochMilli()
            }
        }.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_PREFILLED, prefilled)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"
        private const val STATE_PREFILLED = "STATE_PREFILLED"

        fun newInstance(tripId: String) =
            EditTripFragment().apply {
                arguments = Bundle().apply { putString(BUNDLE_TRIP_ID, tripId) }
            }
    }
}
