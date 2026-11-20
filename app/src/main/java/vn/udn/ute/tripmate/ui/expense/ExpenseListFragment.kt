package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.adapter.ExpenseAdapter
import vn.udn.ute.tripmate.ui.adapter.ExpenseListRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** H-01: đọc khoản chi cục bộ đã lưu, không còn 3 khoản chi giả cố định. */
class ExpenseListFragment : DialogFragment(R.layout.fragment_expense_list) {
    companion object {
        const val CHANGED_RESULT = "expense_changed"
    }

    private var recyclerView: RecyclerView? = null
    private var listAdapter: ExpenseAdapter? = null
    private var emptyView: TextView? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val rv = view.findViewById<RecyclerView>(R.id.rvExpenses)
        val empty = view.findViewById<TextView>(R.id.tvEmptyExpenses)
        recyclerView = rv
        emptyView = empty

        val adapter = ExpenseAdapter { id ->
            if (childFragmentManager.findFragmentByTag("expense_detail") == null) {
                ExpenseDetailFragment.newInstance(id)
                    .show(childFragmentManager, "expense_detail")
            }
        }
        listAdapter = adapter
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = adapter
        view.findViewById<Button>(R.id.btnAddExpenseFromList).setOnClickListener {
            if (childFragmentManager.findFragmentByTag("add_expense") == null) {
                AddExpenseFragment.newInstance().show(childFragmentManager, "add_expense")
            }
        }

        childFragmentManager.setFragmentResultListener(
            AddExpenseFragment.RESULT_KEY, viewLifecycleOwner
        ) { _, _ -> changed() }
        childFragmentManager.setFragmentResultListener(
            ExpenseDetailFragment.RESULT_KEY, viewLifecycleOwner
        ) { _, _ -> changed() }

        refresh()
    }

    private fun changed() {
        refresh()
        parentFragmentManager.setFragmentResult(CHANGED_RESULT, Bundle())
    }

    private fun refresh() {
        val items = ExpenseDraftStore.all(requireContext())
        val names = ExpenseDraftStore.demoMembers().associate { it.id to it.name }
        val dateFormat = SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("vi", "VN"))
        val grouping = items.groupBy { dateFormat.format(Date(it.expenseDate)) }
        val rows = grouping.flatMap { (date, dayItems) ->
            listOf<ExpenseListRow>(ExpenseListRow.DayHeader(date)) +
                dayItems.map { item ->
                    ExpenseListRow.Item(
                        id = item.id,
                        title = item.title,
                        payerName = names[item.payerMemberId] ?: "Thành viên #${item.payerMemberId}",
                        amount = item.amount
                    )
                }
        }
        listAdapter?.submitList(rows)
        emptyView?.isVisible = rows.isEmpty()
        recyclerView?.isVisible = rows.isNotEmpty()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onDestroyView() {
        recyclerView?.adapter = null
        recyclerView = null
        listAdapter = null
        emptyView = null
        super.onDestroyView()
    }
}
