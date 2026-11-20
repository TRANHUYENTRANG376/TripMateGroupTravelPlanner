
package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.adapter.ExpenseAdapter
import vn.udn.ute.tripmate.ui.adapter.ExpenseListRow

class ExpenseListFragment :
    Fragment(R.layout.fragment_expense_list) {

    private var recyclerView: RecyclerView? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val rvExpenses = view.findViewById<RecyclerView>(
            R.id.rvExpenses
        )

        val tvEmptyExpenses = view.findViewById<TextView>(
            R.id.tvEmptyExpenses
        )

        recyclerView = rvExpenses

        val expenseAdapter = ExpenseAdapter { expenseId ->
            if (
                childFragmentManager.findFragmentByTag(
                    "expense_detail"
                ) == null
            ) {
                ExpenseDetailFragment.newInstance(expenseId)
                    .show(
                        childFragmentManager,
                        "expense_detail"
                    )
            }
        }

        rvExpenses.layoutManager =
            LinearLayoutManager(requireContext())

        rvExpenses.adapter = expenseAdapter

        // Du lieu mau, se thay bang Room Database
        val sampleExpenses = listOf(
            ExpenseListRow.DayHeader(
                date = "Ngày 1"
            ),
            ExpenseListRow.Item(
                id = 1L,
                title = "Ăn tối hải sản",
                payerName = "Trần Huyền Trang",
                amount = 1_620_000L
            ),
            ExpenseListRow.Item(
                id = 2L,
                title = "Ăn sáng",
                payerName = "Đoàn Thị Mai Hiền",
                amount = 480_000L
            ),
            ExpenseListRow.DayHeader(
                date = "Ngày 2"
            ),
            ExpenseListRow.Item(
                id = 3L,
                title = "Khách sạn Sala",
                payerName = "Hà An Huy",
                amount = 2_100_000L
            )
        )

        showExpenses(
            expenses = sampleExpenses,
            adapter = expenseAdapter,
            recyclerView = rvExpenses,
            emptyView = tvEmptyExpenses
        )
    }

    private fun showExpenses(
        expenses: List<ExpenseListRow>,
        adapter: ExpenseAdapter,
        recyclerView: RecyclerView,
        emptyView: TextView
    ) {
        adapter.submitList(expenses)

        emptyView.isVisible = expenses.isEmpty()
        recyclerView.isVisible = expenses.isNotEmpty()
    }

    override fun onDestroyView() {
        recyclerView?.adapter = null
        recyclerView = null
        super.onDestroyView()
    }
}
