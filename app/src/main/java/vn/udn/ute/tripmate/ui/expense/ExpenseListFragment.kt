package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.adapter.ExpenseAdapter
import vn.udn.ute.tripmate.ui.adapter.ExpenseListRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExpenseListFragment : DialogFragment(R.layout.fragment_expense_list) {
    companion object {
        const val CHANGED_RESULT = "expense_changed"
        fun newInstance(tripId: Long) = ExpenseListFragment().apply { arguments = FinanceTripArgs.of(tripId) }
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
        val tripId = FinanceTripArgs.get(this)
        val adapter = ExpenseAdapter { id ->
            if (tripId != null) ExpenseDetailFragment.newInstance(tripId, id)
                .show(childFragmentManager, "expense_detail")
        }
        listAdapter = adapter
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = adapter
        view.findViewById<Button>(R.id.btnAddExpenseFromList).apply {
            isEnabled = tripId != null
            setOnClickListener {
                if (tripId != null) AddExpenseFragment.newInstance(tripId)
                    .show(childFragmentManager, "add_expense")
            }
        }
        childFragmentManager.setFragmentResultListener(AddExpenseFragment.RESULT_KEY, viewLifecycleOwner) { _, _ -> changed() }
        childFragmentManager.setFragmentResultListener(ExpenseDetailFragment.RESULT_KEY, viewLifecycleOwner) { _, _ -> changed() }
        if (tripId == null) empty.text = "Chưa chọn chuyến đi (thiếu tripId)" else refresh()
    }

    private fun changed() {
        refresh()
        parentFragmentManager.setFragmentResult(CHANGED_RESULT, Bundle())
    }

    private fun refresh() {
        val tripId = FinanceTripArgs.get(this) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { ExpenseRoomRepository(requireContext()).snapshot(tripId) }
                .onSuccess { snapshot ->
                    val names = snapshot.memberNames
                    val date = SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("vi", "VN"))
                    val rows = snapshot.expenses.groupBy { date.format(Date(it.expenseDate)) }
                        .flatMap { (day, items) ->
                            listOf<ExpenseListRow>(ExpenseListRow.DayHeader(day)) + items.map {
                                ExpenseListRow.Item(it.id, it.title, names[it.payerMemberId] ?: "Thành viên #${it.payerMemberId}", it.amount)
                            }
                        }
                    listAdapter?.submitList(rows)
                    emptyView?.isVisible = rows.isEmpty()
                    recyclerView?.isVisible = rows.isNotEmpty()
                }.onFailure {
                    emptyView?.text = "Không tải được Room: ${it.message}"
                    emptyView?.isVisible = true
                    recyclerView?.isVisible = false
                }
        }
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
