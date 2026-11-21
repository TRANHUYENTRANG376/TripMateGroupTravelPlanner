package vn.udn.ute.tripmate.ui.adapter

import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.repository.DemoAccountItem
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.databinding.ItemDemoAccountBinding

class DemoAccountAdapter(
    private val onSelectAccount: (DemoAccountItem) -> Unit
) : ListAdapter<DemoAccountItem, DemoAccountAdapter.DemoAccountViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): DemoAccountViewHolder {
        val binding = ItemDemoAccountBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return DemoAccountViewHolder(binding, onSelectAccount)
    }

    override fun onBindViewHolder(
        holder: DemoAccountViewHolder,
        position: Int
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: DemoAccountViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_ACTIVE)) {
            val item = getItem(position)
            holder.updateItem(item)
            holder.bindActiveState(item.isCurrent)
            return
        }
        holder.bindFull(getItem(position))
    }

    class DemoAccountViewHolder(
        private val binding: ItemDemoAccountBinding,
        private val onSelectAccount: (DemoAccountItem) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: DemoAccountItem? = null

        init {
            binding.cardDemoAccount.setOnClickListener {
                item?.let(onSelectAccount)
            }
        }

        fun updateItem(account: DemoAccountItem) {
            item = account
        }

        fun bindFull(account: DemoAccountItem) {
            item = account
            val isNight = isNightMode()
            binding.tvDemoInitials.text = UserRepository.extractInitials(account.user.fullName)
            binding.tvDemoName.text = account.user.fullName
            binding.tvDemoEmail.text = account.user.email

            val isPending = account.joinStatus.equals(UserRepository.STATUS_PENDING, ignoreCase = true)
            binding.tvDemoRoleStatus.text = "${account.roleLabel} · ${account.joinStatus}"

            binding.cardDemoAvatar.setCardBackgroundColor(if (isNight) COLOR_TINT2_DARK else COLOR_TINT2_LIGHT)
            binding.tvDemoInitials.setTextColor(if (isNight) COLOR_PRIMARY_DARK else COLOR_PRIMARY_LIGHT)
            binding.tvDemoName.setTextColor(if (isNight) COLOR_TEXT_PRIMARY_DARK else COLOR_TEXT_PRIMARY_LIGHT)
            binding.tvDemoEmail.setTextColor(if (isNight) COLOR_TEXT_SECONDARY_DARK else COLOR_TEXT_SECONDARY_LIGHT)
            binding.tvDemoActiveBadge.setTextColor(if (isNight) COLOR_PRIMARY_DARK else COLOR_PRIMARY_LIGHT)

            if (isPending) {
                binding.tvDemoRoleStatus.setBackgroundColor(if (isNight) COLOR_PENDING_BG_DARK else COLOR_PENDING_BG_LIGHT)
                binding.tvDemoRoleStatus.setTextColor(if (isNight) COLOR_PENDING_TEXT_DARK else COLOR_PENDING_TEXT_LIGHT)
            } else {
                binding.tvDemoRoleStatus.setBackgroundColor(if (isNight) COLOR_TINT2_DARK else COLOR_TINT2_LIGHT)
                binding.tvDemoRoleStatus.setTextColor(if (isNight) COLOR_PRIMARY_DARK else COLOR_PRIMARY_LIGHT)
            }

            bindActiveState(account.isCurrent)
        }

        fun bindActiveState(isCurrent: Boolean) {
            val isNight = isNightMode()
            binding.tvDemoActiveBadge.visibility = if (isCurrent) View.VISIBLE else View.GONE
            binding.cardDemoAccount.setCardBackgroundColor(
                when {
                    isCurrent && isNight -> COLOR_TINT_DARK
                    isCurrent -> COLOR_TINT_LIGHT
                    isNight -> COLOR_SURFACE_DARK
                    else -> COLOR_SURFACE_LIGHT
                }
            )
            binding.cardDemoAccount.strokeColor =
                when {
                    isCurrent && isNight -> COLOR_PRIMARY_DARK
                    isCurrent -> COLOR_PRIMARY_LIGHT
                    isNight -> COLOR_DIVIDER_DARK
                    else -> COLOR_DIVIDER_LIGHT
                }
        }

        private fun isNightMode(): Boolean =
            (binding.root.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    private object DiffCallback : DiffUtil.ItemCallback<DemoAccountItem>() {
        override fun areItemsTheSame(
            oldItem: DemoAccountItem,
            newItem: DemoAccountItem
        ): Boolean = oldItem.user.userId == newItem.user.userId

        override fun areContentsTheSame(
            oldItem: DemoAccountItem,
            newItem: DemoAccountItem
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: DemoAccountItem,
            newItem: DemoAccountItem
        ): Any? {
            if (oldItem.user == newItem.user &&
                oldItem.roleLabel == newItem.roleLabel &&
                oldItem.joinStatus == newItem.joinStatus &&
                oldItem.isCurrent != newItem.isCurrent
            ) {
                return PAYLOAD_ACTIVE
            }
            return null
        }
    }

    companion object {
        private const val PAYLOAD_ACTIVE = "payload_active"
        private const val COLOR_PRIMARY_LIGHT = 0xFF0F7A63.toInt()
        private const val COLOR_PRIMARY_DARK = 0xFF2DD4A8.toInt()
        private const val COLOR_TINT_LIGHT = 0xFFF0F7F5.toInt()
        private const val COLOR_TINT_DARK = 0xFF122924.toInt()
        private const val COLOR_TINT2_LIGHT = 0xFFEAF5F2.toInt()
        private const val COLOR_TINT2_DARK = 0xFF16352E.toInt()
        private const val COLOR_SURFACE_LIGHT = 0xFFFFFFFF.toInt()
        private const val COLOR_SURFACE_DARK = 0xFF1A222C.toInt()
        private const val COLOR_DIVIDER_LIGHT = 0xFFE5E7EB.toInt()
        private const val COLOR_DIVIDER_DARK = 0xFF2E3A4A.toInt()
        private const val COLOR_TEXT_PRIMARY_LIGHT = 0xFF0F172A.toInt()
        private const val COLOR_TEXT_PRIMARY_DARK = 0xFFF8FAFC.toInt()
        private const val COLOR_TEXT_SECONDARY_LIGHT = 0xFF6B7280.toInt()
        private const val COLOR_TEXT_SECONDARY_DARK = 0xFF94A3B8.toInt()
        private const val COLOR_PENDING_BG_LIGHT = 0xFFFEF3C7.toInt()
        private const val COLOR_PENDING_BG_DARK = 0xFF3A2D12.toInt()
        private const val COLOR_PENDING_TEXT_LIGHT = 0xFFB45309.toInt()
        private const val COLOR_PENDING_TEXT_DARK = 0xFFFBBF24.toInt()
    }
}
