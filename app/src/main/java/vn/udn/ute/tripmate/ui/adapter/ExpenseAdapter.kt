package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemExpenseDayHeaderBinding
import vn.udn.ute.tripmate.databinding.ItemExpenseRowBinding
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.ui.expense.iconRes
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Dòng của Danh sách chi tiêu (H-01): tiêu đề ngày + khoản chi (Multi-ViewType). ID là String (Firestore). */
sealed interface ExpenseListRow {
    data class DayHeader(
        val date: String,
    ) : ExpenseListRow

    data class Item(
        val id: String,
        val title: String,
        val payerName: String,
        val amount: Long,
        /** Ảnh thu nhỏ (danh sách dùng thumbUrl, quy tắc 8). */
        val thumbUrl: String?,
        val isInvalid: Boolean,
        val categoryId: String = ExpenseCategory.OTHER.name,
        val timeText: String = "",
        val isFirst: Boolean = true,
        val isLast: Boolean = true,
    ) : ExpenseListRow
}

class ExpenseAdapter(
    private val onExpenseClick: (String) -> Unit,
) : ListAdapter<ExpenseListRow, RecyclerView.ViewHolder>(DIFF) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is ExpenseListRow.DayHeader -> TYPE_HEADER
            is ExpenseListRow.Item -> TYPE_EXPENSE
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            DayHeaderViewHolder(ItemExpenseDayHeaderBinding.inflate(inflater, parent, false))
        } else {
            ExpenseViewHolder(ItemExpenseRowBinding.inflate(inflater, parent, false), onExpenseClick)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        when (val item = getItem(position)) {
            is ExpenseListRow.DayHeader -> (holder as DayHeaderViewHolder).bind(item)
            is ExpenseListRow.Item -> (holder as ExpenseViewHolder).bind(item)
        }
    }

    class DayHeaderViewHolder(
        private val binding: ItemExpenseDayHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ExpenseListRow.DayHeader) {
            binding.tvDayHeader.text = item.date
        }
    }

    class ExpenseViewHolder(
        private val binding: ItemExpenseRowBinding,
        private val onClick: (String) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ExpenseListRow.Item) {
            binding.tvExpenseTitle.text = item.title
            binding.tvExpensePayer.text =
                if (item.timeText.isNotEmpty()) {
                    binding.root.context.getString(R.string.expense_time_payer, item.timeText, item.payerName)
                } else {
                    binding.root.context.getString(R.string.expense_paid_by, item.payerName)
                }
            binding.tvExpenseAmount.text = item.amount.toCurrencyVn()
            binding.tvExpenseInvalid.isVisible = item.isInvalid
            binding.ivReceiptThumb.isVisible = item.thumbUrl != null
            binding.ivExpenseCategoryIcon.isVisible = item.thumbUrl == null
            if (item.thumbUrl != null) {
                binding.ivReceiptThumb.load(item.thumbUrl) {
                    crossfade(true)
                    placeholder(R.color.color_bg_subtle)
                    error(R.color.color_bg_subtle)
                }
            } else {
                binding.ivExpenseCategoryIcon.setImageResource(ExpenseCategory.fromId(item.categoryId).iconRes())
            }
            binding.viewRowDivider.isVisible = !item.isLast
            binding.root.setBackgroundResource(
                when {
                    item.isFirst && item.isLast -> R.drawable.bg_group_single
                    item.isFirst -> R.drawable.bg_group_top
                    item.isLast -> R.drawable.bg_group_bottom
                    else -> R.drawable.bg_group_middle
                },
            )
            binding.root.setOnClickListener { onClick(item.id) }
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_EXPENSE = 1

        val DIFF =
            object : DiffUtil.ItemCallback<ExpenseListRow>() {
                override fun areItemsTheSame(
                    oldItem: ExpenseListRow,
                    newItem: ExpenseListRow,
                ): Boolean =
                    when {
                        oldItem is ExpenseListRow.DayHeader && newItem is ExpenseListRow.DayHeader -> oldItem.date == newItem.date
                        oldItem is ExpenseListRow.Item && newItem is ExpenseListRow.Item -> oldItem.id == newItem.id
                        else -> false
                    }

                override fun areContentsTheSame(
                    oldItem: ExpenseListRow,
                    newItem: ExpenseListRow,
                ): Boolean = oldItem == newItem
            }
    }
}
