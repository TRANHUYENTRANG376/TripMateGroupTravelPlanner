package vn.udn.ute.tripmate.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.ItemAlarmBinding
import vn.udn.ute.tripmate.model.TripAlarm

fun MaterialSwitch.applyBrandTint() {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    trackTintList = ColorStateList(
        states,
        intArrayOf(ContextCompat.getColor(context, R.color.color_primary), ContextCompat.getColor(context, R.color.color_divider))
    )
    thumbTintList = ColorStateList(
        states,
        intArrayOf(
            ContextCompat.getColor(context, R.color.color_text_on_primary),
            ContextCompat.getColor(context, R.color.color_text_secondary)
        )
    )
}

class TripAlarmAdapter(
    private val onToggle: (TripAlarm, Boolean) -> Unit,
    private val onCustomize: (TripAlarm) -> Unit
) : ListAdapter<TripAlarm, TripAlarmAdapter.AlarmViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlarmViewHolder {
        val binding = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlarmViewHolder(binding, onToggle, onCustomize)
    }

    override fun onBindViewHolder(holder: AlarmViewHolder, position: Int) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(holder: AlarmViewHolder, position: Int, payloads: MutableList<Any>) {
        val changes = payloads.filterIsInstance<AlarmChange>()
        if (changes.isEmpty()) {
            holder.bindFull(getItem(position))
            return
        }
        val item = getItem(position)
        holder.updateItem(item)
        if (changes.any { it.enabledChanged }) holder.bindEnabled(item)
        if (changes.any { it.timeChanged }) holder.bindTime(item)
    }

    data class AlarmChange(val enabledChanged: Boolean, val timeChanged: Boolean)

    class AlarmViewHolder(
        private val binding: ItemAlarmBinding,
        private val onToggle: (TripAlarm, Boolean) -> Unit,
        private val onCustomize: (TripAlarm) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: TripAlarm? = null

        init {
            binding.swAlarmEnabled.applyBrandTint()
            binding.btnCustomizeTime.setOnClickListener { item?.let(onCustomize) }
        }

        fun updateItem(alarm: TripAlarm) {
            item = alarm
        }

        fun bindFull(alarm: TripAlarm) {
            item = alarm
            binding.tvAlarmDay.text = "Ngày ${alarm.dayIndex}"
            binding.tvFirstActivity.text = alarm.firstActivityTitle
            bindTime(alarm)
            bindEnabled(alarm)
        }

        fun bindTime(alarm: TripAlarm) {
            binding.tvAlarmTime.text = PrepRepository.formatTime(alarm.wakeUpTimeMin)
            binding.tvDepartTime.text = "Xuất phát ${PrepRepository.formatTime(alarm.departTimeMin)}"
            binding.tvManualBadge.isVisible = alarm.isManual
        }

        fun bindEnabled(alarm: TripAlarm) {
            binding.swAlarmEnabled.setOnCheckedChangeListener(null)
            binding.swAlarmEnabled.isChecked = alarm.isEnabled
            binding.swAlarmEnabled.contentDescription = "Báo thức Ngày ${alarm.dayIndex}"
            binding.swAlarmEnabled.setOnCheckedChangeListener { _, checked -> item?.let { onToggle(it, checked) } }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TripAlarm>() {
        override fun areItemsTheSame(oldItem: TripAlarm, newItem: TripAlarm): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: TripAlarm, newItem: TripAlarm): Boolean = oldItem == newItem

        override fun getChangePayload(oldItem: TripAlarm, newItem: TripAlarm): Any? {
            val enabledChanged = oldItem.isEnabled != newItem.isEnabled
            val timeChanged = oldItem.wakeUpTimeMin != newItem.wakeUpTimeMin ||
                oldItem.departTimeMin != newItem.departTimeMin ||
                oldItem.isManual != newItem.isManual
            val otherChanged = oldItem.dayIndex != newItem.dayIndex ||
                oldItem.firstActivityTitle != newItem.firstActivityTitle ||
                oldItem.alarmDateMillis != newItem.alarmDateMillis
            if (otherChanged || (!enabledChanged && !timeChanged)) return null
            return AlarmChange(enabledChanged = enabledChanged, timeChanged = timeChanged)
        }
    }
}
