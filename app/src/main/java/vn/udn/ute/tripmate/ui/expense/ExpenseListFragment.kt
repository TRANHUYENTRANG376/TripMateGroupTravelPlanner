package vn.udn.ute.tripmate.ui.expense

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentExpenseListBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.ExpenseAdapter
import vn.udn.ute.tripmate.ui.adapter.ExpenseListRow
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 22 Danh sách chi tiêu (Hiền, H-01): Multi-ViewType tiêu đề ngày + khoản chi, realtime từ Firestore.
 * Nhận kết quả "đã xóa" từ Chi tiết qua requireActivity().supportFragmentManager rồi hiện Snackbar HOÀN TÁC.
 */
class ExpenseListFragment : Fragment() {
    private var _binding: FragmentExpenseListBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExpenseListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutExpenseListRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.expense_list_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.header.btnHeaderActionText.setText(R.string.expense_header_add)
        binding.header.btnHeaderActionText.setOnClickListener { openTripScreen(AddExpenseFragment.newInstance()) }

        val adapter = ExpenseAdapter { id -> openTripScreen(ExpenseDetailFragment.newInstance(id)) }
        binding.rvExpenses.layoutManager = LinearLayoutManager(requireContext())
        binding.rvExpenses.adapter = adapter
        binding.btnAddExpenseFromList.setOnClickListener { openTripScreen(AddExpenseFragment.newInstance()) }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }

        requireActivity().supportFragmentManager.setFragmentResultListener(
            ExpenseDetailFragment.RESULT_DELETED,
            viewLifecycleOwner,
        ) { _, _ ->
            binding.root.showSnackbar(getString(R.string.expense_deleted), getString(R.string.expense_undo)) {
                viewModel.undoDelete()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.overview.collect { render(it, adapter) } }
                launch { viewModel.events.collect(::showExpenseEvent) }
            }
        }
    }

    private fun render(
        state: UiState<ExpenseOverview>,
        adapter: ExpenseAdapter,
    ) {
        val rows = (state as? UiState.Success)?.data?.let(::toRows).orEmpty()
        adapter.submitList(rows)
        binding.rvExpenses.isVisible = state is UiState.Success && rows.isNotEmpty()
        binding.tvEmptyExpenses.isVisible = (state is UiState.Success && rows.isEmpty()) || state is UiState.Empty
        binding.tvEmptyExpenses.setText(if (state is UiState.Empty) R.string.state_empty_no_trip else R.string.expense_list_empty)
        binding.stateError.root.isVisible = state is UiState.Error
        if (state is UiState.Error) binding.stateError.tvErrorMessage.text = state.message
        binding.btnAddExpenseFromList.isVisible = false
        binding.header.btnHeaderActionText.isVisible = state is UiState.Success
    }

    /** Khoản chi đã sắp mới nhất trước; groupBy giữ thứ tự xuất hiện nên tiêu đề ngày cũng mới nhất trước. */
    private fun toRows(data: ExpenseOverview): List<ExpenseListRow> {
        val invalid = data.invalidExpenseIds.toSet()
        val tripStart = data.trip?.startDate
        val timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        val zone = java.time.ZoneId.of(vn.udn.ute.tripmate.utils.Constants.TIME_ZONE_ID)
        return data.expenses
            .groupBy { ExpenseDates.toLocalDate(it.expenseDateMillis) }
            .flatMap { (date, items) ->
                val header =
                    if (tripStart != null) {
                        val dayIndex = java.time.temporal.ChronoUnit.DAYS.between(tripStart, date).toInt() + 1
                        if (dayIndex >= 1) {
                            getString(R.string.expense_day_number_header, dayIndex, ExpenseDates.format(items.first().expenseDateMillis))
                        } else {
                            ExpenseDates.dayHeader(items.first().expenseDateMillis).uppercase()
                        }
                    } else {
                        ExpenseDates.dayHeader(items.first().expenseDateMillis).uppercase()
                    }
                listOf<ExpenseListRow>(ExpenseListRow.DayHeader(header)) +
                    items.mapIndexed { index, it ->
                        val timeText = java.time.Instant.ofEpochMilli(it.expenseDateMillis).atZone(zone).format(timeFmt)
                        ExpenseListRow.Item(
                            id = it.id,
                            title = it.title,
                            payerName = data.memberName(it.payerId),
                            amount = it.amount,
                            thumbUrl =
                                it.thumbUrl ?: it.receiptUrl ?: viewModel.pendingReceipt(it)?.let { f ->
                                    Uri.fromFile(f).toString()
                                },
                            isInvalid = it.id in invalid,
                            categoryId = it.categoryId,
                            timeText = timeText,
                            isFirst = index == 0,
                            isLast = index == items.lastIndex,
                        )
                    }
            }
    }

    override fun onDestroyView() {
        binding.rvExpenses.adapter = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        fun newInstance() = ExpenseListFragment()
    }
}
