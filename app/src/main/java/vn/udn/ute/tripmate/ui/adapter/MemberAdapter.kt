package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemExpenseDayHeaderBinding
import vn.udn.ute.tripmate.databinding.ItemMemberBinding
import vn.udn.ute.tripmate.model.TripMember

/** Dòng màn Thành viên (frame 28): tiêu đề mục, thành viên đã duyệt, yêu cầu chờ duyệt. */
sealed interface MemberRow {
    val key: String

    data class Header(
        val title: String,
    ) : MemberRow {
        override val key get() = "h:$title"
    }

    data class Member(
        val member: TripMember,
        val displayName: String,
        val status: String,
        val isPending: Boolean,
        /** Trưởng nhóm thấy nút Duyệt/Từ chối ở mục chờ duyệt. */
        val canReview: Boolean,
        val isBusy: Boolean,
        val isMe: Boolean = false,
        /** Vị trí trong thẻ trắng: quyết định bo góc và đường kẻ. */
        val isFirst: Boolean = true,
        val isLast: Boolean = true,
    ) : MemberRow {
        override val key get() = "m:${member.uid}"
    }
}

class MemberAdapter(
    private val onReview: (TripMember, Boolean) -> Unit,
) : ListAdapter<MemberRow, RecyclerView.ViewHolder>(DIFF) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is MemberRow.Header -> TYPE_HEADER
            is MemberRow.Member -> TYPE_MEMBER
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ItemExpenseDayHeaderBinding.inflate(inflater, parent, false))
        } else {
            MemberHolder(ItemMemberBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        when (val row = getItem(position)) {
            is MemberRow.Header -> (holder as HeaderHolder).binding.tvDayHeader.text = row.title
            is MemberRow.Member -> (holder as MemberHolder).bind(row)
        }
    }

    /** Payload: chỉ trạng thái "đang xử lý" đổi thì bật/tắt nút, không nạp lại ảnh đại diện. */
    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        val row = getItem(position)
        if (payloads.contains(PAYLOAD_BUSY) && holder is MemberHolder && row is MemberRow.Member) {
            holder.bindBusy(row)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    class HeaderHolder(
        val binding: ItemExpenseDayHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    inner class MemberHolder(
        private val binding: ItemMemberBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: MemberRow.Member) {
            binding.tvMemberName.text = row.displayName
            binding.tvMemberStatus.text = row.status
            binding.tvMemberMe.isVisible = row.isMe
            binding.viewMemberDivider.isVisible = !row.isLast
            binding.root.setBackgroundResource(
                when {
                    row.isFirst && row.isLast -> R.drawable.bg_group_single
                    row.isFirst -> R.drawable.bg_group_top
                    row.isLast -> R.drawable.bg_group_bottom
                    else -> R.drawable.bg_group_middle
                },
            )
            // Mục chờ duyệt không hiện ảnh để đủ chỗ cho tên và hai nút.
            binding.ivMemberAvatar.isVisible = !row.isPending
            binding.ivMemberAvatar.load(row.member.avatarUrl) {
                crossfade(true)
                transformations(CircleCropTransformation())
                placeholder(R.drawable.ic_person)
                error(R.drawable.ic_person)
                fallback(R.drawable.ic_person)
            }
            binding.layoutReviewActions.isVisible = row.isPending && row.canReview
            binding.btnApproveMember.setOnClickListener { onReview(row.member, true) }
            binding.btnRejectMember.setOnClickListener { onReview(row.member, false) }
            bindBusy(row)
        }

        fun bindBusy(row: MemberRow.Member) {
            binding.btnApproveMember.isEnabled = !row.isBusy
            binding.btnRejectMember.isEnabled = !row.isBusy
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_MEMBER = 1
        const val PAYLOAD_BUSY = "busy"

        val DIFF =
            object : DiffUtil.ItemCallback<MemberRow>() {
                override fun areItemsTheSame(
                    oldItem: MemberRow,
                    newItem: MemberRow,
                ) = oldItem.key == newItem.key

                override fun areContentsTheSame(
                    oldItem: MemberRow,
                    newItem: MemberRow,
                ) = oldItem == newItem

                override fun getChangePayload(
                    oldItem: MemberRow,
                    newItem: MemberRow,
                ): Any? =
                    if (oldItem is MemberRow.Member &&
                        newItem is MemberRow.Member &&
                        oldItem.copy(isBusy = newItem.isBusy) == newItem
                    ) {
                        PAYLOAD_BUSY
                    } else {
                        null
                    }
            }
    }
}
