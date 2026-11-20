
package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentExpenseOverviewBinding
import vn.udn.ute.tripmate.utils.toCurrencyVn

class ExpenseOverviewFragment : Fragment() {

    private var _binding: FragmentExpenseOverviewBinding? = null

    private val binding: FragmentExpenseOverviewBinding
        get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentExpenseOverviewBinding.inflate(
            inflater,
            container,
            false
        )

        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        // Du lieu mau, sau nay se lay tu Room Database
        displayBudget(
            totalBudget = 5_000_000L,
            totalSpent = 4_200_000L
        )
    }

    private fun displayBudget(
        totalBudget: Long,
        totalSpent: Long
    ) {

        // Tinh toan ngan sach
        val summary = ExpenseBudgetCalculator.calculate(
            totalBudget = totalBudget,
            totalSpent = totalSpent
        )

        // Hien thi tong tien da chi
        binding.tvTotalExpense.text =
            summary.totalSpent.toCurrencyVn()

        // Hien thi tong ngan sach
        binding.tvTotalBudget.text = getString(
            R.string.expense_budget_label,
            summary.totalBudget.toCurrencyVn()
        )

        // Hien thi ngan sach con lai hoac vuot ngan sach
        binding.tvRemainingBudget.text =
            if (summary.isOverBudget) {
                getString(
                    R.string.expense_over_budget,
                    (-summary.remaining).toCurrencyVn()
                )
            } else {
                getString(
                    R.string.expense_remaining_budget,
                    summary.remaining.toCurrencyVn()
                )
            }

        // Cap nhat thanh tien do ngan sach
        binding.progressBudget.progress =
            summary.usedPercent
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
