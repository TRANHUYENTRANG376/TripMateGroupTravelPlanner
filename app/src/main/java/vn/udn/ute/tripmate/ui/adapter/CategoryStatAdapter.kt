package vn.udn.ute.tripmate.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemCategoryStatBinding
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Một dòng chú thích ở màn Thống kê (H-03): màu khớp lát Donut. */
data class CategoryStatRow(
    val categoryId: String,
    val label: String,
    val amount: Long,
    val percent: Int,
    val colorRes: Int,
    val isFirst: Boolean = true,
    val isLast: Boolean = true,
)

class CategoryStatAdapter : ListAdapter<CategoryStatRow, CategoryStatAdapter.Holder>(DIFF) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ItemCategoryStatBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ItemCategoryStatBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: CategoryStatRow) {
            val context = binding.root.context
            binding.viewColorDot.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, row.colorRes))
            binding.tvCategoryName.text = row.label
            binding.tvCategoryPercent.text = context.getString(R.string.stats_percent, row.percent)
            binding.tvCategoryAmount.text = row.amount.toCurrencyVn()
            binding.viewStatDivider.isVisible = !row.isLast
            binding.root.setBackgroundResource(
                when {
                    row.isFirst && row.isLast -> R.drawable.bg_group_single
                    row.isFirst -> R.drawable.bg_group_top
                    row.isLast -> R.drawable.bg_group_bottom
                    else -> R.drawable.bg_group_middle
                },
            )
        }
    }

    private companion object {
        val DIFF =
            object : DiffUtil.ItemCallback<CategoryStatRow>() {
                override fun areItemsTheSame(
                    oldItem: CategoryStatRow,
                    newItem: CategoryStatRow,
                ) = oldItem.categoryId == newItem.categoryId

                override fun areContentsTheSame(
                    oldItem: CategoryStatRow,
                    newItem: CategoryStatRow,
                ) = oldItem == newItem
            }
    }
}
