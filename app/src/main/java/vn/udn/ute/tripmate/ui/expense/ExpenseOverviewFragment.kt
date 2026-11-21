package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentExpenseOverviewBinding
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Use newInstance(realTripId) from the group's trip navigation. */
class ExpenseOverviewFragment : Fragment() {
    companion object {
        fun newInstance(tripId: Long) = ExpenseOverviewFragment().apply { arguments = FinanceTripArgs.of(tripId) }
    }

    private var _binding: FragmentExpenseOverviewBinding? = null
    private val binding get() = _binding!!
    private val tripId get() = FinanceTripArgs.get(this)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExpenseOverviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        childFragmentManager.setFragmentResultListener(AddExpenseFragment.RESULT_KEY, viewLifecycleOwner) { _, _ -> refreshBudget() }
        childFragmentManager.setFragmentResultListener(ExpenseListFragment.CHANGED_RESULT, viewLifecycleOwner) { _, _ -> refreshBudget() }

        val id = tripId
        if (id == null) {
            binding.tvTotalExpense.text = "Chưa chọn chuyến đi"
            binding.tvTotalBudget.text = "Cần truyền tripId từ màn hình chuyến đi"
            binding.tvRemainingBudget.text = ""
            listOf(binding.btnAddExpense, binding.btnExpenseList, binding.btnExpenseStats,
                binding.btnDebtSplit, binding.btnExportReport).forEach { it.isEnabled = false }
            return
        }
        binding.btnAddExpense.setOnClickListener {
            AddExpenseFragment.newInstance(id).show(childFragmentManager, "add_expense")
        }
        binding.btnExpenseList.setOnClickListener {
            ExpenseListFragment.newInstance(id).show(childFragmentManager, "expense_list")
        }
        binding.btnExpenseStats.setOnClickListener {
            ExpenseStatsFragment.newInstance(id).show(childFragmentManager, "expense_stats")
        }
        binding.btnDebtSplit.setOnClickListener {
            DebtSplitFragment.newInstance(id).show(childFragmentManager, "debt_split")
        }
        binding.btnExportReport.setOnClickListener {
            ExportReportFragment.newInstance(id).show(childFragmentManager, "export_report")
        }
        refreshBudget()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && tripId != null) refreshBudget()
    }

    private fun refreshBudget() {
        val id = tripId ?: return
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            runCatching {
                val snapshot = ExpenseRoomRepository(requireContext()).snapshot(id)
                val spent = snapshot.expenses.sumOf { it.amount }
                ExpenseBudgetCalculator.calculate(snapshot.trip.totalBudget, spent)
            }.onSuccess { summary ->
                if (_binding == null) return@onSuccess
                binding.tvTotalExpense.text = summary.totalSpent.toCurrencyVn()
                binding.tvTotalBudget.text = getString(R.string.expense_budget_label, summary.totalBudget.toCurrencyVn())
                binding.tvRemainingBudget.text = if (summary.isOverBudget) {
                    getString(R.string.expense_over_budget, (-summary.remaining).toCurrencyVn())
                } else getString(R.string.expense_remaining_budget, summary.remaining.toCurrencyVn())
                binding.progressBudget.progress = summary.usedPercent
            }.onFailure { if (isAdded) Toast.makeText(requireContext(), "Lỗi Room: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
