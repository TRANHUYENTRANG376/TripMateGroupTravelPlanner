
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

class ExpenseDetailFragment :
    DialogFragment(R.layout.fragment_expense_detail) {

    companion object {
        private const val ARG_EXPENSE_ID = "expense_id"

        fun newInstance(expenseId: Long): ExpenseDetailFragment {
            return ExpenseDetailFragment().apply {
                arguments = Bundle().apply {
                    putLong(ARG_EXPENSE_ID, expenseId)
                }
            }
        }
    }

    private data class DemoExpense(
        val name: String,
        val amount: Long,
        val payer: String,
        val date: String,
        val category: String,
        val note: String
    )

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val expenseId = arguments?.getLong(
            ARG_EXPENSE_ID, 1L
        ) ?: 1L

        val expense = getDemoExpense(expenseId)

        displayExpense(view, expense)
        setupDeleteButton(view)
    }

    private fun getDemoExpense(id: Long): DemoExpense {
        return when (id) {
            2L -> DemoExpense(
                name = "Ăn sáng",
                amount = 480_000L,
                payer = "Đoàn Thị Mai Hiền",
                date = "21/11/2026",
                category = "Ăn uống",
                note = "Ăn sáng cùng cả nhóm"
            )

            3L -> DemoExpense(
                name = "Khách sạn Sala",
                amount = 2_100_000L,
                payer = "Hà An Huy",
                date = "22/11/2026",
                category = "Lưu trú",
                note = "Chi phí khách sạn của nhóm"
            )

            else -> DemoExpense(
                name = "Ăn tối hải sản",
                amount = 1_620_000L,
                payer = "Trần Huyền Trang",
                date = "21/11/2026",
                category = "Ăn uống",
                note = "Ăn tối cùng cả nhóm"
            )
        }
    }

    private fun displayExpense(
        view: View,
        expense: DemoExpense
    ) {
        view.findViewById<TextView>(
            R.id.tvDetailExpenseName
        ).text = expense.name

        view.findViewById<TextView>(
            R.id.tvDetailAmount
        ).text = expense.amount.toCurrencyVn()

        view.findViewById<TextView>(
            R.id.tvDetailPayer
        ).text = expense.payer

        view.findViewById<TextView>(
            R.id.tvDetailDate
        ).text = expense.date

        view.findViewById<TextView>(
            R.id.tvDetailCategory
        ).text = expense.category

        view.findViewById<TextView>(
            R.id.tvDetailNote
        ).text = expense.note
    }

    private fun setupDeleteButton(view: View) {
        val deleteButton = view.findViewById<MaterialButton>(
            R.id.btnDeleteExpense
        )

        deleteButton.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.expense_confirm_delete_title)
                .setMessage(R.string.expense_confirm_delete_message)
                .setNegativeButton(
                    R.string.expense_cancel,
                    null
                )
                .setPositiveButton(
                    R.string.expense_confirm_delete
                ) { _, _ ->

                    // Chi mo phong xoa tren giao dien.
                    // Chua xoa du lieu trong Room.

                    val detailContent =
                        view.findViewById<TextView>(
                            R.id.tvDetailExpenseName
                        ).parent as View

                    detailContent.alpha = 0.35f
                    deleteButton.isEnabled = false

                    Snackbar.make(
                        view,
                        R.string.expense_demo_deleted,
                        Snackbar.LENGTH_LONG
                    )
                        .setAction(R.string.expense_undo) {
                            detailContent.alpha = 1f
                            deleteButton.isEnabled = true
                        }
                        .show()
                }
                .show()
        }
    }
}
