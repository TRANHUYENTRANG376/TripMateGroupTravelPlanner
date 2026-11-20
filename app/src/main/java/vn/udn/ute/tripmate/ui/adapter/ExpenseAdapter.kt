
package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.utils.toCurrencyVn

sealed interface ExpenseListRow {

    data class DayHeader(
        val date: String
    ) : ExpenseListRow

    data class Item(
        val id: Long,
        val title: String,
        val payerName: String,
        val amount: Long
    ) : ExpenseListRow
}

class ExpenseAdapter(
    private val onExpenseClick: (Long) -> Unit
) : ListAdapter<ExpenseListRow, RecyclerView.ViewHolder>(
    ExpenseDiffCallback
) {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_EXPENSE = 1

        private val ExpenseDiffCallback =
            object : DiffUtil.ItemCallback<ExpenseListRow>() {

                override fun areItemsTheSame(
                    oldItem: ExpenseListRow,
                    newItem: ExpenseListRow
                ): Boolean {
                    return when {
                        oldItem is ExpenseListRow.DayHeader &&
                                newItem is ExpenseListRow.DayHeader ->
                            oldItem.date == newItem.date

                        oldItem is ExpenseListRow.Item &&
                                newItem is ExpenseListRow.Item ->
                            oldItem.id == newItem.id

                        else -> false
                    }
                }

                override fun areContentsTheSame(
                    oldItem: ExpenseListRow,
                    newItem: ExpenseListRow
                ): Boolean = oldItem == newItem
            }
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is ExpenseListRow.DayHeader -> TYPE_HEADER
            is ExpenseListRow.Item -> TYPE_EXPENSE
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): RecyclerView.ViewHolder {

        val inflater = LayoutInflater.from(parent.context)

        return if (viewType == TYPE_HEADER) {
            val view = inflater.inflate(
                R.layout.item_expense_day_header,
                parent,
                false
            )
            DayHeaderViewHolder(view)
        } else {
            val view = inflater.inflate(
                R.layout.item_expense_row,
                parent,
                false
            )
            ExpenseViewHolder(view)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int
    ) {
        when (val item = getItem(position)) {

            is ExpenseListRow.DayHeader -> {
                (holder as DayHeaderViewHolder).bind(item)
            }

            is ExpenseListRow.Item -> {
                (holder as ExpenseViewHolder).bind(
                    item,
                    onExpenseClick
                )
            }
        }
    }

    class DayHeaderViewHolder(
        view: View
    ) : RecyclerView.ViewHolder(view) {

        private val tvDate: TextView =
            view.findViewById(R.id.tvExpenseDate)

        fun bind(item: ExpenseListRow.DayHeader) {
            tvDate.text = item.date
        }
    }

    class ExpenseViewHolder(
        view: View
    ) : RecyclerView.ViewHolder(view) {

        private val tvTitle: TextView =
            view.findViewById(R.id.tvExpenseTitle)

        private val tvPayer: TextView =
            view.findViewById(R.id.tvExpensePayer)

        private val tvAmount: TextView =
            view.findViewById(R.id.tvExpenseAmount)

        fun bind(
            item: ExpenseListRow.Item,
            onClick: (Long) -> Unit
        ) {
            tvTitle.text = item.title

            tvPayer.text = itemView.context.getString(
                R.string.expense_paid_by,
                item.payerName
            )

            tvAmount.text = item.amount.toCurrencyVn()

            itemView.setOnClickListener {
                onClick(item.id)
            }
        }
    }
}
