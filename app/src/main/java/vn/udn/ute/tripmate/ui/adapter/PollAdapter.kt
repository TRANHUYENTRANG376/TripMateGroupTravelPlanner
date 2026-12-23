package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemPollFooterBinding
import vn.udn.ute.tripmate.databinding.ItemPollHeaderBinding
import vn.udn.ute.tripmate.databinding.ItemPollOptionBinding

/**
 * Dòng màn Bình chọn nhóm (frame 32). Một bình chọn trải thành Header + các Option + Footer trong MỘT RecyclerView
 * (không lồng RecyclerView). Chữ đã dựng sẵn ở Fragment để Adapter không phụ thuộc tài nguyên chuỗi.
 */
sealed interface PollRow {
    val key: String

    data class Header(
        val pollId: String,
        val question: String,
        val meta: String,
        val badge: String,
        val showClose: Boolean,
    ) : PollRow {
        override val key get() = "h:$pollId"
    }

    data class Option(
        val pollId: String,
        val optionId: String,
        val title: String,
        val subtitle: String,
        val percentLabel: String,
        val percent: Int,
        val isMine: Boolean,
        val isLeading: Boolean,
        val enabled: Boolean,
    ) : PollRow {
        override val key get() = "o:$pollId:$optionId"
    }

    data class Footer(
        val pollId: String,
        val hint: String,
    ) : PollRow {
        override val key get() = "f:$pollId"
    }
}

class PollAdapter(
    private val onVote: (pollId: String, optionId: String) -> Unit,
    private val onClose: (pollId: String) -> Unit,
) : ListAdapter<PollRow, RecyclerView.ViewHolder>(DIFF) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is PollRow.Header -> TYPE_HEADER
            is PollRow.Option -> TYPE_OPTION
            is PollRow.Footer -> TYPE_FOOTER
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(ItemPollHeaderBinding.inflate(inflater, parent, false))
            TYPE_OPTION -> OptionHolder(ItemPollOptionBinding.inflate(inflater, parent, false))
            else -> FooterHolder(ItemPollFooterBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        when (val row = getItem(position)) {
            is PollRow.Header -> (holder as HeaderHolder).bind(row)
            is PollRow.Option -> (holder as OptionHolder).bind(row)
            is PollRow.Footer -> (holder as FooterHolder).bind(row)
        }
    }

    /** Payload: phiếu mới chỉ cập nhật số phiếu, thanh tỉ lệ và dấu tích (Mục 3, H-06). */
    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        val row = getItem(position)
        when {
            payloads.contains(PAYLOAD_RESULT) && holder is OptionHolder && row is PollRow.Option -> holder.bindResult(row)
            payloads.contains(PAYLOAD_RESULT) && holder is HeaderHolder && row is PollRow.Header -> holder.bindResult(row)
            else -> onBindViewHolder(holder, position)
        }
    }

    inner class HeaderHolder(
        private val binding: ItemPollHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: PollRow.Header) {
            binding.tvPollQuestion.text = row.question
            binding.btnClosePoll.setOnClickListener { onClose(row.pollId) }
            bindResult(row)
        }

        fun bindResult(row: PollRow.Header) {
            binding.tvPollMeta.text = row.meta
            binding.tvPollStatus.text = row.badge
            binding.btnClosePoll.isVisible = row.showClose
        }
    }

    inner class OptionHolder(
        private val binding: ItemPollOptionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: PollRow.Option) {
            binding.tvOptionTitle.text = row.title
            binding.layoutOptionBody.setOnClickListener { onVote(row.pollId, row.optionId) }
            bindResult(row)
        }

        fun bindResult(row: PollRow.Option) {
            binding.tvOptionPercent.text = row.percentLabel
            binding.tvOptionSubtitle.text = row.subtitle
            binding.layoutPollOption.setBackgroundResource(
                if (row.isLeading) R.drawable.bg_poll_option_leading else R.drawable.bg_poll_option,
            )
            binding.progressOption.setProgressCompat(row.percent, true)
            binding.ivOptionMine.isVisible = row.isMine
            binding.layoutOptionBody.isEnabled = row.enabled
            binding.layoutOptionBody.isClickable = row.enabled
        }
    }

    inner class FooterHolder(
        private val binding: ItemPollFooterBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: PollRow.Footer) {
            binding.tvPollHint.text = row.hint
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_OPTION = 1
        const val TYPE_FOOTER = 2
        const val PAYLOAD_RESULT = "result"

        val DIFF =
            object : DiffUtil.ItemCallback<PollRow>() {
                override fun areItemsTheSame(
                    oldItem: PollRow,
                    newItem: PollRow,
                ) = oldItem.key == newItem.key

                override fun areContentsTheSame(
                    oldItem: PollRow,
                    newItem: PollRow,
                ) = oldItem == newItem

                /** Chỉ phần kết quả đổi (tiêu đề giữ nguyên) thì trả payload, tránh vẽ lại cả dòng. */
                override fun getChangePayload(
                    oldItem: PollRow,
                    newItem: PollRow,
                ): Any? =
                    when {
                        oldItem is PollRow.Option &&
                            newItem is PollRow.Option &&
                            oldItem.title == newItem.title -> PAYLOAD_RESULT
                        oldItem is PollRow.Header &&
                            newItem is PollRow.Header &&
                            oldItem.question == newItem.question -> PAYLOAD_RESULT
                        else -> null
                    }
            }
    }
}
