package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentExpenseOverviewBinding
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Tổng quan của nguồn dữ liệu bản nháp; không giả định số tiền đã chi là 4.200.000đ. */
class ExpenseOverviewFragment : Fragment() {
    private var _binding: FragmentExpenseOverviewBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExpenseOverviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        childFragmentManager.setFragmentResultListener(
            AddExpenseFragment.RESULT_KEY, viewLifecycleOwner
        ) { _, _ -> refreshBudget() }
        childFragmentManager.setFragmentResultListener(
            ExpenseListFragment.CHANGED_RESULT, viewLifecycleOwner
        ) { _, _ -> refreshBudget() }

        binding.btnAddExpense.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("add_expense") == null) {
                AddExpenseFragment.newInstance().show(childFragmentManager, "add_expense")
            }
        }
        binding.btnExpenseList.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("expense_list") == null) {
                ExpenseListFragment().show(childFragmentManager, "expense_list")
            }
        }
        binding.btnExpenseStats.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("expense_stats") == null) {
                ExpenseStatsFragment().show(childFragmentManager, "expense_stats")
            }
        }
        binding.btnDebtSplit.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("debt_split") == null) {
                DebtSplitFragment().show(childFragmentManager, "debt_split")
            }
        }
        binding.btnExportReport.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("export_report") == null) {
                ExportReportFragment().show(childFragmentManager, "export_report")
            }
        }
        refreshBudget()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) refreshBudget()
    }

    private fun refreshBudget() {
        val spent = ExpenseDraftStore.all(requireContext()).sumOf { it.amount }
        // Chưa có ngân sách của chuyến đi từ Room: 5 triệu chỉ là giá trị DEMO.
        val budget = 5_000_000L
        val summary = ExpenseBudgetCalculator.calculate(budget, spent)
        binding.tvTotalExpense.text = summary.totalSpent.toCurrencyVn()
        binding.tvTotalBudget.text = getString(
            R.string.expense_budget_label, summary.totalBudget.toCurrencyVn()
        )
        binding.tvRemainingBudget.text = if (summary.isOverBudget) {
            getString(R.string.expense_over_budget, (-summary.remaining).toCurrencyVn())
        } else {
            getString(R.string.expense_remaining_budget, summary.remaining.toCurrencyVn())
        }
        binding.progressBudget.progress = summary.usedPercent
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
