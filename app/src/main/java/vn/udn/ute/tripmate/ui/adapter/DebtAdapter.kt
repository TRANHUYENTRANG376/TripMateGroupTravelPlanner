package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemDebtBalanceBinding
import vn.udn.ute.tripmate.databinding.ItemDebtNoteBinding
import vn.udn.ute.tripmate.databinding.ItemDebtSuggestionBinding
import vn.udn.ute.tripmate.databinding.ItemExpenseDayHeaderBinding
import vn.udn.ute.tripmate.databinding.ItemSettlementDoneBinding
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.utils.toSignedCurrencyVn

/** Dòng của màn Chia tiền và dư nợ (H-03), Multi-ViewType. */
sealed interface DebtRow {
    val key: String

    data class Header(
        val title: String,
    ) : DebtRow {
        override val key get() = "h:$title"
    }

    data class Note(
        val text: String,
    ) : DebtRow {
        override val key get() = "n:$text"
    }

    data class Balance(
        val uid: String,
        val name: String,
        val amount: Long,
    ) : DebtRow {
        override val key get() = "b:$uid"
    }

    data class Suggestion(
        val tx: DebtSimplifier.DebtTx,
        val fromName: String,
        val toName: String,
        val canSettle: Boolean,
        val fromAvatarUrl: String? = null,
        val hasReceiverBank: Boolean = true,
    ) : DebtRow {
        override val key get() = "s:${tx.fromId}>${tx.toId}"
    }

    data class Settled(
        val settlementId: String,
        val text: String,
        val canUndo: Boolean,
        val subText: String = "",
        val fromAvatarUrl: String? = null,
    ) : DebtRow {
        override val key get() = "d:$settlementId"
    }
}

class DebtAdapter(
    private val onShowQr: (DebtRow.Suggestion) -> Unit,
    private val onMarkPaid: (DebtRow.Suggestion) -> Unit,
    private val onUndo: (String) -> Unit,
) : ListAdapter<DebtRow, RecyclerView.ViewHolder>(DIFF) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is DebtRow.Header -> TYPE_HEADER
            is DebtRow.Note -> TYPE_NOTE
            is DebtRow.Balance -> TYPE_BALANCE
            is DebtRow.Suggestion -> TYPE_SUGGESTION
            is DebtRow.Settled -> TYPE_SETTLED
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(ItemExpenseDayHeaderBinding.inflate(inflater, parent, false))
            TYPE_NOTE -> NoteHolder(ItemDebtNoteBinding.inflate(inflater, parent, false))
            TYPE_BALANCE -> BalanceHolder(ItemDebtBalanceBinding.inflate(inflater, parent, false))
            TYPE_SUGGESTION -> SuggestionHolder(ItemDebtSuggestionBinding.inflate(inflater, parent, false))
            else -> SettledHolder(ItemSettlementDoneBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) {
        when (val row = getItem(position)) {
            is DebtRow.Header -> (holder as HeaderHolder).binding.tvDayHeader.text = row.title
            is DebtRow.Note -> (holder as NoteHolder).binding.tvDebtNote.text = row.text
            is DebtRow.Balance -> (holder as BalanceHolder).bind(row)
            is DebtRow.Suggestion -> (holder as SuggestionHolder).bind(row)
            is DebtRow.Settled -> (holder as SettledHolder).bind(row)
        }
    }

    class HeaderHolder(
        val binding: ItemExpenseDayHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    class NoteHolder(
        val binding: ItemDebtNoteBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    class BalanceHolder(
        private val binding: ItemDebtBalanceBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: DebtRow.Balance) {
            binding.tvBalanceName.text = row.name
            binding.tvBalanceAmount.text = row.amount.toSignedCurrencyVn()
            val color =
                when {
                    row.amount > 0L -> R.color.color_primary
                    row.amount < 0L -> R.color.color_error_danger
                    else -> R.color.color_text_secondary
                }
            binding.tvBalanceAmount.setTextColor(ContextCompat.getColor(binding.root.context, color))
        }
    }

    inner class SuggestionHolder(
        private val binding: ItemDebtSuggestionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: DebtRow.Suggestion) {
            val ctx = binding.root.context
            binding.ivDebtFromAvatar.load(row.fromAvatarUrl) {
                crossfade(true)
                transformations(CircleCropTransformation())
                placeholder(R.drawable.ic_person)
                error(R.drawable.ic_person)
                fallback(R.drawable.ic_person)
            }
            binding.tvDebtFromTo.text = ctx.getString(R.string.debt_from_to, row.fromName, row.toName)
            binding.tvDebtAmount.text = ctx.getString(R.string.debt_need_transfer, row.tx.amount.toCurrencyVn())
            binding.btnShowVietQr.isVisible = row.hasReceiverBank
            binding.btnMarkPaid.isEnabled = row.canSettle
            binding.btnShowVietQr.setOnClickListener { onShowQr(row) }
            binding.btnMarkPaid.setOnClickListener { onMarkPaid(row) }
        }
    }

    inner class SettledHolder(
        private val binding: ItemSettlementDoneBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: DebtRow.Settled) {
            binding.ivSettledFromAvatar.load(row.fromAvatarUrl) {
                crossfade(true)
                transformations(CircleCropTransformation())
                placeholder(R.drawable.ic_person)
                error(R.drawable.ic_person)
                fallback(R.drawable.ic_person)
            }
            binding.tvSettlementInfo.text = row.text
            binding.tvSettlementSub.isVisible = row.subText.isNotEmpty()
            binding.tvSettlementSub.text = row.subText
            binding.btnUndoSettlement.isEnabled = row.canUndo
            binding.btnUndoSettlement.setOnClickListener { onUndo(row.settlementId) }
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_NOTE = 1
        const val TYPE_BALANCE = 2
        const val TYPE_SUGGESTION = 3
        const val TYPE_SETTLED = 4

        val DIFF =
            object : DiffUtil.ItemCallback<DebtRow>() {
                override fun areItemsTheSame(
                    oldItem: DebtRow,
                    newItem: DebtRow,
                ) = oldItem.key == newItem.key

                override fun areContentsTheSame(
                    oldItem: DebtRow,
                    newItem: DebtRow,
                ) = oldItem == newItem
            }
    }
}
