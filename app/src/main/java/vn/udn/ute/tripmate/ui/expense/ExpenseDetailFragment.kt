package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExpenseDetailFragment : DialogFragment(R.layout.fragment_expense_detail) {
    companion object {
        private const val ARG_EXPENSE_ID = "expense_id"
        const val RESULT_KEY = "expense_detail_changed"
        fun newInstance(tripId: Long, expenseId: Long) = ExpenseDetailFragment().apply {
            arguments = FinanceTripArgs.of(tripId).apply { putLong(ARG_EXPENSE_ID, expenseId) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val tripId = FinanceTripArgs.get(this) ?: return
        val expenseId = requireArguments().getLong(ARG_EXPENSE_ID)
        val deleteButton = view.findViewById<MaterialButton>(R.id.btnDeleteExpense)
        val editButton = view.findViewById<MaterialButton>(R.id.btnEditExpense)
        deleteButton.isEnabled = false
        editButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val repository = ExpenseRoomRepository(requireContext())
            runCatching { repository.snapshot(tripId) }.onSuccess { snapshot ->
                val expense = snapshot.expenses.firstOrNull { it.id == expenseId }
                if (expense == null) {
                    view.findViewById<TextView>(R.id.tvDetailExpenseName).text = "Khoản chi không tồn tại"
                    return@onSuccess
                }
                view.findViewById<TextView>(R.id.tvDetailExpenseName).text = expense.title
                view.findViewById<TextView>(R.id.tvDetailAmount).text = expense.amount.toCurrencyVn()
                view.findViewById<TextView>(R.id.tvDetailPayer).text = snapshot.memberNames[expense.payerMemberId]
                    ?: "Thành viên #${expense.payerMemberId}"
                view.findViewById<TextView>(R.id.tvDetailDate).text =
                    SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN")).format(Date(expense.expenseDate))
                view.findViewById<TextView>(R.id.tvDetailCategory).text = expense.category
                view.findViewById<TextView>(R.id.tvDetailNote).text = expense.note.ifBlank { "Không có ghi chú" }
                editButton.isEnabled = true
                deleteButton.isEnabled = true
                editButton.setOnClickListener {
                    AddExpenseFragment.newInstance(tripId, expenseId).show(parentFragmentManager, "edit_expense")
                    dismiss()
                }
                deleteButton.setOnClickListener {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.expense_confirm_delete_title)
                        .setMessage(R.string.expense_confirm_delete_message)
                        .setNegativeButton(R.string.expense_cancel, null)
                        .setPositiveButton(R.string.expense_confirm_delete) { _, _ ->
                            val host = requireActivity()
                            val manager = parentFragmentManager
                            host.lifecycleScope.launch {
                                runCatching { repository.delete(tripId, expenseId) }.onSuccess { removed ->
                                    if (removed == null) return@onSuccess
                                    manager.setFragmentResult(RESULT_KEY, Bundle())
                                    dismissAllowingStateLoss()
                                    Snackbar.make(host.findViewById(android.R.id.content), "Đã xóa khoản chi", Snackbar.LENGTH_LONG)
                                        .setAction(R.string.expense_undo) {
                                            host.lifecycleScope.launch {
                                                runCatching { repository.undoDelete(removed) }
                                                    .onSuccess { manager.setFragmentResult(RESULT_KEY, Bundle()) }
                                                    .onFailure { Toast.makeText(host, "Hoàn tác thất bại: ${it.message}", Toast.LENGTH_LONG).show() }
                                            }
                                        }.show()
                                }.onFailure { Toast.makeText(host, "Xóa thất bại: ${it.message}", Toast.LENGTH_LONG).show() }
                            }
                        }.show()
                }
            }.onFailure {
                view.findViewById<TextView>(R.id.tvDetailExpenseName).text = "Không tải được Room: ${it.message}"
            }
        }
    }
}
