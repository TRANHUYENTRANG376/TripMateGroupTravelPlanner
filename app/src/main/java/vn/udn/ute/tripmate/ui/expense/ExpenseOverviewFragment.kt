package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.trip.HubAddAction
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.sql.SqlExpenseSummary
import vn.udn.ute.tripmate.databinding.FragmentExpenseOverviewBinding
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import vn.udn.ute.tripmate.viewmodel.SqlStatsViewModel

/** Chờ server SQL chép xong thay đổi vừa ghi lên Firestore rồi mới tải lại thẻ tổng quan. */
private const val SQL_SYNC_DELAY_MS = 1_500L

/**
 * Tab B Chi tiêu trong TripHub (frame 21, H-01). tripId lấy từ SessionViewModel nên TripHubPagerAdapter
 * không cần truyền tham số. Dữ liệu realtime từ Firestore qua ExpenseViewModel.
 * 5 màn con mở trên FragmentManager của Activity (openTripScreen) và dùng chung ExpenseViewModel (activityViewModels).
 */
class ExpenseOverviewFragment :
    Fragment(),
    HubAddAction {
    private var _binding: FragmentExpenseOverviewBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }
    private val sqlViewModel: SqlStatsViewModel by viewModels { factory }
    private val listAdapter = ExpenseOverviewAdapter { id -> openTripScreen(ExpenseDetailFragment.newInstance(id)) }

    /** Chip lọc danh mục (null = Tất cả); giữ qua xoay màn hình. */
    private var categoryFilter: ExpenseCategory? = null
    private var lastOverview: ExpenseOverview? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExpenseOverviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        categoryFilter = savedInstanceState?.getString(STATE_FILTER)?.let(ExpenseCategory::fromId)
        binding.rvRecentExpenses.adapter = listAdapter
        buildCategoryChips()
        binding.btnAddExpense.setOnClickListener { openTripScreen(AddExpenseFragment.newInstance()) }
        binding.btnExpenseList.setOnClickListener { openTripScreen(ExpenseListFragment.newInstance()) }
        binding.btnExpenseStats.setOnClickListener { openTripScreen(ExpenseStatsFragment.newInstance()) }
        binding.btnDebtSplit.setOnClickListener { openTripScreen(DebtSplitFragment.newInstance()) }
        binding.btnExportReport.setOnClickListener { openTripScreen(ExportReportFragment.newInstance()) }
        binding.tvRemainingBudget.setOnClickListener {
            if (viewModel.overview.value is UiState.Error) viewModel.retry()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.overview.collect(::render) }
                launch { viewModel.events.collect(::showExpenseEvent) }
                // Tải lại thẻ SQL khi đổi chuyến hoặc tổng chi đổi (chờ server chép xong).
                launch {
                    combine(
                        session.currentTripId,
                        viewModel.overview.map { (it as? UiState.Success)?.data?.budget?.totalSpent },
                        ::Pair,
                    ).distinctUntilChanged()
                        .collect { (tripId, _) -> sqlViewModel.loadSummary(tripId.orEmpty(), SQL_SYNC_DELAY_MS) }
                }
                launch { sqlViewModel.summary.collect(::renderSqlSummary) }
            }
        }
    }

    private fun buildCategoryChips() {
        val group = binding.cgExpenseCategory
        group.removeAllViews()
        val options = listOf<ExpenseCategory?>(null) + ExpenseCategory.entries
        options.forEach { category ->
            val chip =
                layoutInflater.inflate(R.layout.item_expense_chip, group, false) as com.google.android.material.chip.Chip
            chip.id = View.generateViewId()
            chip.text = category?.let { getString(it.labelRes()) } ?: getString(R.string.expense_filter_all)
            chip.tag = category?.name
            chip.textSize = FILTER_CHIP_TEXT_SP // Figma: chip 28px x 375/331 = 32dp, chữ 12-13sp
            chip.chipMinHeight = FILTER_CHIP_HEIGHT_DP * resources.displayMetrics.density
            chip.isChecked = category == categoryFilter
            group.addView(chip)
        }
        group.setOnCheckedStateChangeListener { g, ids ->
            val chip = ids.firstOrNull()?.let { g.findViewById<View>(it) }
            categoryFilter = (chip?.tag as? String)?.let(ExpenseCategory::fromId)
            lastOverview?.let(::renderList)
        }
    }

    private fun renderList(data: ExpenseOverview) {
        val rows =
            data.expenses
                .asSequence()
                .filter { categoryFilter == null || ExpenseCategory.fromId(it.categoryId) == categoryFilter }
                .sortedByDescending { it.expenseDateMillis }
                .map {
                    ExpenseOverviewRow(
                        id = it.id,
                        category = ExpenseCategory.fromId(it.categoryId),
                        title = it.title,
                        payerName = data.memberName(it.payerId),
                        splitCount = it.splits.size,
                        amount = it.amount,
                        dateMillis = it.expenseDateMillis,
                    )
                }.toList()
        listAdapter.submitList(rows)
        binding.tvExpenseEmpty.isVisible = rows.isEmpty()
    }

    private fun render(state: UiState<ExpenseOverview>) {
        val ready = state is UiState.Success
        listOf(binding.btnAddExpense, binding.btnExpenseList, binding.btnExpenseStats, binding.btnDebtSplit, binding.btnExportReport)
            .forEach { it.isEnabled = ready }
        when (state) {
            UiState.Loading -> {
                binding.tvTotalExpense.setText(R.string.state_loading)
                binding.tvTotalBudget.text = ""
                binding.tvRemainingBudget.text = ""
                binding.progressBudget.progress = 0
                binding.tvUsedPercent.isVisible = false
                binding.tvPerPerson.text = ""
            }
            UiState.Empty -> {
                binding.tvTotalExpense.setText(R.string.state_empty_no_trip)
                binding.tvTotalBudget.text = ""
                binding.tvRemainingBudget.text = ""
                binding.progressBudget.progress = 0
            }
            is UiState.Error -> {
                binding.tvTotalExpense.setText(R.string.state_error_default)
                binding.tvTotalBudget.text = state.message
                binding.tvRemainingBudget.setText(R.string.expense_tap_to_retry)
                binding.progressBudget.progress = 0
            }
            is UiState.Success -> renderOverview(state.data)
        }
    }

    private fun renderOverview(data: ExpenseOverview) {
        val budget = data.budget
        binding.tvTotalExpense.text = budget.totalSpent.toCurrencyVn()
        binding.tvTotalBudget.text = getString(R.string.expense_budget_short, budget.totalBudget.toCurrencyVn())
        binding.tvUsedPercent.isVisible = budget.totalBudget > 0L
        binding.tvUsedPercent.text = getString(R.string.expense_used_percent, budget.usedPercent)
        val memberCount = data.members.count { it.isActive && it.joinStatus == vn.udn.ute.tripmate.model.JoinStatus.APPROVED }.coerceAtLeast(1)
        binding.tvPerPerson.text = getString(R.string.expense_per_person, shortMoney(budget.totalSpent / memberCount))
        val remaining =
            if (budget.isOverBudget) {
                getString(R.string.expense_over_short, (-budget.remaining).toCurrencyVn())
            } else {
                getString(R.string.expense_remaining_short, budget.remaining.toCurrencyVn())
            }
        binding.tvRemainingBudget.text =
            if (data.invalidExpenseIds.isEmpty()) {
                remaining
            } else {
                remaining + "\n" + getString(R.string.expense_invalid_warning, data.invalidExpenseIds.size)
            }
        binding.progressBudget.progress = budget.usedPercent.coerceIn(0, 100)
        lastOverview = data
        renderList(data)
    }

    /** "1.050k" như Figma cho số tiền mỗi người (làm tròn nghìn). */
    private fun shortMoney(value: Long): String =
        if (value >= 1_000L) {
            java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN")).format(value / 1_000L) + "k"
        } else {
            value.toCurrencyVn()
        }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_FILTER, categoryFilter?.name)
    }

    private fun renderSqlSummary(summary: SqlExpenseSummary?) {
        binding.cardSqlSummary.isVisible = summary != null
        if (summary == null) return
        binding.tvSqlTotal.text = getString(R.string.sql_summary_total, summary.totalSpent.toCurrencyVn(), summary.expenseCount)
        binding.tvSqlCategories.isVisible = summary.categories.isNotEmpty()
        binding.tvSqlCategories.text =
            summary.categories.joinToString("\n") {
                getString(
                    R.string.sql_summary_category_line,
                    getString(ExpenseCategory.fromId(it.category).labelRes()),
                    it.total.toCurrencyVn(),
                )
            }
        binding.tvSqlBalances.text =
            summary.balances
                .filter { it.balance != 0L }
                .joinToString("\n") {
                    if (it.balance > 0L) {
                        getString(R.string.sql_summary_owed, it.name, it.balance.toCurrencyVn())
                    } else {
                        getString(R.string.sql_summary_owes, it.name, (-it.balance).toCurrencyVn())
                    }
                }.ifEmpty { getString(R.string.sql_summary_settled) }
    }

    override fun onHubAdd() {
        openTripScreen(AddExpenseFragment.newInstance())
    }

    override fun onDestroyView() {
        binding.rvRecentExpenses.adapter = null
        lastOverview = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val STATE_FILTER = "expense_category_filter"
        const val FILTER_CHIP_TEXT_SP = 13f
        const val FILTER_CHIP_HEIGHT_DP = 32f
    }
}
