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
import vn.udn.ute.tripmate.utils.AlarmTime
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Tô Switch theo màu thương hiệu (Light/Dark lấy từ tài nguyên màu). */
fun MaterialSwitch.applyBrandTint() {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    trackTintList =
        ColorStateList(
            states,
            intArrayOf(ContextCompat.getColor(context, R.color.color_primary), ContextCompat.getColor(context, R.color.color_divider)),
        )
    thumbTintList =
        ColorStateList(
            states,
            intArrayOf(
                ContextCompat.getColor(context, R.color.color_text_on_primary),
                ContextCompat.getColor(context, R.color.color_text_secondary),
            ),
        )
}

/** Một dòng báo thức kèm giờ bắt đầu và tên hoạt động đầu ngày hiện tại (null khi ngày đó chưa có). */
data class AlarmRow(
    val alarm: TripAlarm,
    val startTimeMin: Int?,
    val activityTitle: String?,
)

/**
 * Báo thức từng ngày (K-05, frame 03). Model miền TripAlarm của Core (ID "{uid}_{dayIndex}").
 * Bật/tắt Switch và đổi giờ chỉ vẽ lại phần thay đổi qua getChangePayload (bắt buộc).
 */
class TripAlarmAdapter(
    private val onToggle: (TripAlarm, Boolean) -> Unit,
    private val onCustomize: (TripAlarm) -> Unit,
) : ListAdapter<AlarmRow, TripAlarmAdapter.AlarmViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): AlarmViewHolder {
        val binding = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlarmViewHolder(binding, onToggle, onCustomize)
    }

    override fun onBindViewHolder(
        holder: AlarmViewHolder,
        position: Int,
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: AlarmViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        val changes = payloads.filterIsInstance<AlarmChange>()
        if (changes.isEmpty()) {
            holder.bindFull(getItem(position))
            return
        }
        val row = getItem(position)
        holder.updateItem(row)
        if (changes.any { it.enabledChanged }) holder.bindEnabled(row)
        if (changes.any { it.timeChanged }) holder.bindTime(row)
    }

    data class AlarmChange(
        val enabledChanged: Boolean,
        val timeChanged: Boolean,
    )

    class AlarmViewHolder(
        private val binding: ItemAlarmBinding,
        private val onToggle: (TripAlarm, Boolean) -> Unit,
        private val onCustomize: (TripAlarm) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: TripAlarm? = null
        private val dayFormat = DateTimeFormatter.ofPattern("dd/MM")

        init {
            binding.swAlarmEnabled.applyBrandTint()
            binding.cardAlarmItem.setOnClickListener { item?.let(onCustomize) }
        }

        fun updateItem(row: AlarmRow) {
            item = row.alarm
        }

        fun bindFull(row: AlarmRow) {
            item = row.alarm
            val context = binding.root.context
            val date = Instant.ofEpochMilli(row.alarm.alarmDateMillis).atZone(AlarmTime.VN_ZONE)
            binding.tvAlarmDay.text =
                context.getString(R.string.alarm_day_date, row.alarm.dayIndex, dayFormat.format(date))
            bindTime(row)
            bindEnabled(row)
        }

        fun bindTime(row: AlarmRow) {
            val alarm = row.alarm
            binding.tvAlarmTime.text = PrepRepository.formatTime(alarm.wakeUpTimeMin)
            val context = binding.root.context
            val detail =
                listOfNotNull(
                    row.startTimeMin?.let(PrepRepository::formatTime),
                    (row.activityTitle ?: alarm.firstActivityTitle).takeIf { it.isNotBlank() },
                    context.getString(R.string.alarm_depart_short, PrepRepository.formatTime(alarm.departTimeMin)),
                )
            binding.tvFirstActivity.text = detail.joinToString(" · ")
            binding.tvManualBadge.isVisible = alarm.isManual
        }

        fun bindEnabled(row: AlarmRow) {
            val alarm = row.alarm
            binding.swAlarmEnabled.setOnCheckedChangeListener(null)
            binding.swAlarmEnabled.isChecked = alarm.isEnabled
            binding.swAlarmEnabled.contentDescription =
                binding.root.context.getString(R.string.alarm_switch_cd, alarm.dayIndex)
            binding.swAlarmEnabled.setOnCheckedChangeListener { _, checked -> item?.let { onToggle(it, checked) } }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<AlarmRow>() {
        override fun areItemsTheSame(
            oldItem: AlarmRow,
            newItem: AlarmRow,
        ): Boolean = oldItem.alarm.id == newItem.alarm.id

        override fun areContentsTheSame(
            oldItem: AlarmRow,
            newItem: AlarmRow,
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: AlarmRow,
            newItem: AlarmRow,
        ): Any? {
            val old = oldItem.alarm
            val new = newItem.alarm
            val enabledChanged = old.isEnabled != new.isEnabled
            val timeChanged =
                old.wakeUpTimeMin != new.wakeUpTimeMin ||
                    old.departTimeMin != new.departTimeMin ||
                    old.isManual != new.isManual ||
                    old.firstActivityTitle != new.firstActivityTitle ||
                    oldItem.startTimeMin != newItem.startTimeMin ||
                    oldItem.activityTitle != newItem.activityTitle
            val otherChanged = old.dayIndex != new.dayIndex || old.alarmDateMillis != new.alarmDateMillis
            if (otherChanged || (!enabledChanged && !timeChanged)) return null
            return AlarmChange(enabledChanged = enabledChanged, timeChanged = timeChanged)
        }
    }
}
