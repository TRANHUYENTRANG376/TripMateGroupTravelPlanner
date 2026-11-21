package vn.udn.ute.tripmate.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import vn.udn.ute.tripmate.data.local.entity.TripAlarmsEntity
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.databinding.ItemAlarmBinding

fun MaterialSwitch.applyBrandTint() {
    val checked = intArrayOf(android.R.attr.state_checked)
    val unchecked = intArrayOf()
    trackTintList =
        ColorStateList(
            arrayOf(checked, unchecked),
            intArrayOf(0xFF0F7A63.toInt(), 0xFFD1D5DB.toInt())
        )
    thumbTintList =
        ColorStateList(
            arrayOf(checked, unchecked),
            intArrayOf(0xFFFFFFFF.toInt(), 0xFF6B7280.toInt())
        )
}

class TripAlarmAdapter(
    private val onToggle: (TripAlarmsEntity, Boolean) -> Unit,
    private val onCustomize: (TripAlarmsEntity) -> Unit
) : ListAdapter<TripAlarmsEntity, TripAlarmAdapter.AlarmViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): AlarmViewHolder {
        val binding = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlarmViewHolder(binding, onToggle, onCustomize)
    }

    override fun onBindViewHolder(
        holder: AlarmViewHolder,
        position: Int
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: AlarmViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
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

    data class AlarmChange(
        val enabledChanged: Boolean,
        val timeChanged: Boolean
    )

    class AlarmViewHolder(
        private val binding: ItemAlarmBinding,
        private val onToggle: (TripAlarmsEntity, Boolean) -> Unit,
        private val onCustomize: (TripAlarmsEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: TripAlarmsEntity? = null

        init {
            binding.swAlarmEnabled.applyBrandTint()
            binding.btnCustomizeTime.setOnClickListener {
                item?.let(onCustomize)
            }
        }

        fun updateItem(alarm: TripAlarmsEntity) {
            item = alarm
        }

        fun bindFull(alarm: TripAlarmsEntity) {
            item = alarm
            binding.tvAlarmDay.text = "Ngày ${alarm.dayIndex}"
            binding.tvFirstActivity.text = alarm.firstActivityTitle
            bindTime(alarm)
            bindEnabled(alarm)
        }

        fun bindTime(alarm: TripAlarmsEntity) {
            binding.tvAlarmTime.text = PrepRepository.formatTime(alarm.wakeUpTimeMin)
            binding.tvDepartTime.text = "Xuất phát ${PrepRepository.formatTime(alarm.departTimeMin)}"
            binding.tvManualBadge.visibility = if (alarm.isManual) View.VISIBLE else View.GONE
        }

        fun bindEnabled(alarm: TripAlarmsEntity) {
            binding.swAlarmEnabled.setOnCheckedChangeListener(null)
            binding.swAlarmEnabled.isChecked = alarm.isEnabled
            binding.swAlarmEnabled.setOnCheckedChangeListener { _, checked ->
                item?.let { onToggle(it, checked) }
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TripAlarmsEntity>() {
        override fun areItemsTheSame(
            oldItem: TripAlarmsEntity,
            newItem: TripAlarmsEntity
        ): Boolean = oldItem.alarmId == newItem.alarmId

        override fun areContentsTheSame(
            oldItem: TripAlarmsEntity,
            newItem: TripAlarmsEntity
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: TripAlarmsEntity,
            newItem: TripAlarmsEntity
        ): Any? {
            val enabledChanged = oldItem.isEnabled != newItem.isEnabled
            val timeChanged =
                oldItem.wakeUpTimeMin != newItem.wakeUpTimeMin ||
                    oldItem.departTimeMin != newItem.departTimeMin ||
                    oldItem.isManual != newItem.isManual
            val otherChanged =
                oldItem.dayIndex != newItem.dayIndex ||
                    oldItem.firstActivityTitle != newItem.firstActivityTitle ||
                    oldItem.alarmDate != newItem.alarmDate
            if (otherChanged || (!enabledChanged && !timeChanged)) return null
            return AlarmChange(enabledChanged = enabledChanged, timeChanged = timeChanged)
        }
    }
}
