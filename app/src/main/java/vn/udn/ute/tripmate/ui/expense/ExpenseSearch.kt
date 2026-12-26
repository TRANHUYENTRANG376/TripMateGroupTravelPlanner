package vn.udn.ute.tripmate.ui.expense

import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.utils.toSearchKey

object ExpenseSearch {
    fun filter (
        expense: List<Expense>,
        keyword:String,
        extraText:(Expense) -> List<String> ={ emptyList()},
    ):List<Expense>
    {
        val key = keyword.toSearchKey()
        if( key.isEmpty()) return expense
        return  expense.filter { expense ->
            (extraText(expense) + expense.title).any{it.toSearchKey().contains(key)}
        }
    }
}
