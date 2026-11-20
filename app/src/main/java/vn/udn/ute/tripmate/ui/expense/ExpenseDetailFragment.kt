package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExpenseDetailFragment : DialogFragment(R.layout.fragment_expense_detail) {
    companion object {
        private const val ARG_EXPENSE_ID = "expense_id"
        const val RESULT_KEY = "expense_detail_changed"

        fun newInstance(expenseId: Long): ExpenseDetailFragment =
            ExpenseDetailFragment().apply {
                arguments = Bundle().apply { putLong(ARG_EXPENSE_ID, expenseId) }
            }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val id = requireArguments().getLong(ARG_EXPENSE_ID)
        val expense = ExpenseDraftStore.find(requireContext(), id)
        val deleteButton = view.findViewById<MaterialButton>(R.id.btnDeleteExpense)
        val editButton = view.findViewById<MaterialButton>(R.id.btnEditExpense)

        if (expense == null) {
            view.findViewById<TextView>(R.id.tvDetailExpenseName).text = "Khoản chi không tồn tại"
            deleteButton.isEnabled = false
            editButton.isEnabled = false
            return
        }
        val payer = ExpenseDraftStore.demoMembers()
            .firstOrNull { it.id == expense.payerMemberId }?.name
            ?: "Thành viên #${expense.payerMemberId}"
        val date = SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))
            .format(Date(expense.expenseDate))
        view.findViewById<TextView>(R.id.tvDetailExpenseName).text = expense.title
        view.findViewById<TextView>(R.id.tvDetailAmount).text = expense.amount.toCurrencyVn()
        view.findViewById<TextView>(R.id.tvDetailPayer).text = payer
        view.findViewById<TextView>(R.id.tvDetailDate).text = date
        view.findViewById<TextView>(R.id.tvDetailCategory).text = expense.category
        view.findViewById<TextView>(R.id.tvDetailNote).text = expense.note.ifBlank { "Không có ghi chú" }

        editButton.setOnClickListener {
            // Open editor on the same FragmentManager used by the parent expense list.
            AddExpenseFragment.newInstance(id).show(parentFragmentManager, "edit_expense")
            dismiss()
        }
        deleteButton.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.expense_confirm_delete_title)
                .setMessage(R.string.expense_confirm_delete_message)
                .setNegativeButton(R.string.expense_cancel, null)
                .setPositiveButton(R.string.expense_confirm_delete) { _, _ ->
                    val context = requireContext().applicationContext
                    val removed = ExpenseDraftStore.delete(context, id) ?: return@setPositiveButton
                    val manager = parentFragmentManager
                    manager.setFragmentResult(RESULT_KEY, Bundle())
                    // Host activity lives beyond this dialog so the Undo action remains visible.
                    val host = requireActivity().findViewById<View>(android.R.id.content)
                    dismiss()
                    Snackbar.make(host, "Đã xóa khoản chi", Snackbar.LENGTH_LONG)
                        .setAction(R.string.expense_undo) {
                            ExpenseDraftStore.save(context, removed)
                            manager.setFragmentResult(RESULT_KEY, Bundle())
                        }.show()
                }.show()
        }
    }
}
