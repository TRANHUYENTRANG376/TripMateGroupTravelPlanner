package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemNoticeBinding
import vn.udn.ute.tripmate.ui.member.NoticeItem
import vn.udn.ute.tripmate.ui.member.NoticeKind
import vn.udn.ute.tripmate.utils.AlarmTime
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Một dòng thông báo: nội dung theo loại sự kiện và thời điểm. */
class NoticeAdapter(
    private val onClick: (NoticeItem) -> Unit,
) : ListAdapter<NoticeItem, NoticeAdapter.NoticeViewHolder>(DIFF) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): NoticeViewHolder = NoticeViewHolder(ItemNoticeBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: NoticeViewHolder,
        position: Int,
    ) = holder.bind(getItem(position))

    inner class NoticeViewHolder(
        private val binding: ItemNoticeBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: NoticeItem) {
            val context = binding.root.context
            binding.tvNoticeTitle.text =
                when (item.kind) {
                    NoticeKind.EXPENSE ->
                        context.getString(R.string.notice_expense, item.title, item.amount.toCurrencyVn())
                    NoticeKind.POLL -> context.getString(R.string.notice_poll, item.title)
                    NoticeKind.JOIN_REQUEST -> context.getString(R.string.notice_join, item.title)
                }
            binding.tvNoticeTime.isVisible = item.atMillis > 0
            binding.tvNoticeTime.text = Instant.ofEpochMilli(item.atMillis).atZone(AlarmTime.VN_ZONE).format(TIME)
            binding.root.setOnClickListener { onClick(item) }
        }
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm")

        val DIFF =
            object : DiffUtil.ItemCallback<NoticeItem>() {
                override fun areItemsTheSame(
                    oldItem: NoticeItem,
                    newItem: NoticeItem,
                ) = oldItem.key == newItem.key

                override fun areContentsTheSame(
                    oldItem: NoticeItem,
                    newItem: NoticeItem,
                ) = oldItem == newItem
            }
    }
}
