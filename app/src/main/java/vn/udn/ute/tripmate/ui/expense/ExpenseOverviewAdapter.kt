package vn.udn.ute.tripmate.ui.expense

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemExpenseOverviewBinding
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Một dòng khoản chi trên tab Chi tiêu (Figma): chỉ là dữ liệu hiển thị, tính sẵn ở Fragment. */
internal data class ExpenseOverviewRow(
    val id: String,
    val category: ExpenseCategory,
    val title: String,
    val payerName: String,
    val splitCount: Int,
    val amount: Long,
    val dateMillis: Long,
)

@DrawableRes
internal fun ExpenseCategory.iconRes(): Int =
    when (this) {
        ExpenseCategory.LODGING -> R.drawable.ic_cat_lodging
        ExpenseCategory.FOOD -> R.drawable.ic_cat_food
        ExpenseCategory.TRANSPORT -> R.drawable.ic_cat_transport
        ExpenseCategory.TICKET -> R.drawable.ic_cat_ticket
        ExpenseCategory.SHOPPING -> R.drawable.ic_cat_shopping
        ExpenseCategory.OTHER -> R.drawable.ic_cat_other
    }

internal class ExpenseOverviewAdapter(
    private val onClick: (String) -> Unit,
) : ListAdapter<ExpenseOverviewRow, ExpenseOverviewAdapter.Holder>(DIFF) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(ItemExpenseOverviewBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    inner class Holder(
        private val binding: ItemExpenseOverviewBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: ExpenseOverviewRow) {
            val context = binding.root.context
            binding.ivCategory.setImageResource(row.category.iconRes())
            binding.ivCategory.contentDescription = context.getString(row.category.labelRes())
            binding.tvTitle.text = row.title
            binding.tvSub.text = context.getString(R.string.expense_row_sub, row.payerName, row.splitCount)
            binding.tvAmount.text = row.amount.toCurrencyVn()
            binding.tvTime.text = TIME_FORMAT.format(Instant.ofEpochMilli(row.dateMillis))
            binding.root.setOnClickListener { onClick(row.id) }
        }
    }

    private companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM · HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"))

        val DIFF =
            object : DiffUtil.ItemCallback<ExpenseOverviewRow>() {
                override fun areItemsTheSame(
                    oldItem: ExpenseOverviewRow,
                    newItem: ExpenseOverviewRow,
                ) = oldItem.id == newItem.id

                override fun areContentsTheSame(
                    oldItem: ExpenseOverviewRow,
                    newItem: ExpenseOverviewRow,
                ) = oldItem == newItem
            }
    }
}
