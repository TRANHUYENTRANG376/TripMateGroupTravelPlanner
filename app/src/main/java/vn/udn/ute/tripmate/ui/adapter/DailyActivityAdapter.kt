package vn.udn.ute.tripmate.ui.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.text.NumberFormat
import java.util.Locale
import vn.udn.ute.tripmate.databinding.ItemDailyActivityBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

class DailyActivityAdapter(
    private val onToggleComplete: (Activity) -> Unit,
    private val onEditTime: (Activity) -> Unit,
    private val onDelete: (Activity) -> Unit,
    private val onItemClick: (Activity) -> Unit = {}
) : ListAdapter<Activity, DailyActivityAdapter.ActivityViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ActivityViewHolder {
        val binding = ItemDailyActivityBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ActivityViewHolder(binding, onToggleComplete, onEditTime, onDelete, onItemClick)
    }

    override fun onBindViewHolder(holder: ActivityViewHolder, position: Int) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(holder: ActivityViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_STATUS)) {
            holder.bindStatus(getItem(position))
        } else {
            holder.bindFull(getItem(position))
        }
    }

    class ActivityViewHolder(
        private val binding: ItemDailyActivityBinding,
        private val onToggleComplete: (Activity) -> Unit,
        private val onEditTime: (Activity) -> Unit,
        private val onDelete: (Activity) -> Unit,
        private val onItemClick: (Activity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: Activity? = null

        init {
            binding.cardActivity.setOnClickListener { item?.let(onItemClick) }
            binding.btnEditActivity.setOnClickListener { item?.let(onEditTime) }
            binding.btnDeleteActivity.setOnClickListener { item?.let(onDelete) }
        }

        fun bindFull(activity: Activity) {
            item = activity
            binding.tvActivityStartTime.text = formatMinutes(activity.startTimeMin)
            binding.tvActivityEndTime.text = formatMinutes(activity.endTimeMin)
            binding.tvOrderBadge.text = activity.orderIndex.toString()
            binding.tvActivityCategory.isVisible = false
            binding.tvCostEstimate.isVisible = false
            binding.tvActivityTitle.text = activity.title
            binding.tvActivityLocation.text = activity.location
            binding.tvActivityLocation.isVisible = activity.location.isNotBlank()

            val hasTravel = activity.travelFromPrevMin > 0 || activity.distanceFromPrevKm > 0.0
            binding.layoutTravelLeg.isVisible = hasTravel
            if (hasTravel) binding.tvTravelInfo.text = buildTravelLabel(activity)
            bindStatus(activity)
        }

        fun bindStatus(activity: Activity) {
            item = activity
            val isDone = activity.status == ScheduleViewModel.STATUS_COMPLETED
            binding.cbCompleted.setOnCheckedChangeListener(null)
            binding.cbCompleted.isChecked = isDone
            binding.cbCompleted.setOnCheckedChangeListener { _, _ -> item?.let(onToggleComplete) }
            val flags = binding.tvActivityTitle.paintFlags
            binding.tvActivityTitle.paintFlags =
                if (isDone) flags or Paint.STRIKE_THRU_TEXT_FLAG else flags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.cardActivity.alpha = if (isDone) DONE_ALPHA else 1f
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Activity>() {
        override fun areItemsTheSame(oldItem: Activity, newItem: Activity): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Activity, newItem: Activity): Boolean = oldItem == newItem

        override fun getChangePayload(oldItem: Activity, newItem: Activity): Any? =
            if (oldItem.status != newItem.status && oldItem.copy(status = newItem.status) == newItem) PAYLOAD_STATUS else null
    }

    companion object {
        private const val PAYLOAD_STATUS = "payload_status"
        private const val DONE_ALPHA = 0.72f
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun formatMinutes(minuteOfDay: Int): String {
            val safe = minuteOfDay.coerceIn(0, 1439)
            return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60)
        }

        fun formatCost(cost: Long): String =
            if (cost <= 0L) "Miễn phí" else "${NumberFormat.getNumberInstance(VN_LOCALE).format(cost)}đ"

        fun categoryLabel(category: String): String =
            when (category.uppercase(Locale.ROOT)) {
                "SIGHTSEEING" -> "Tham quan"
                "FOOD" -> "Ẩm thực"
                "BEACH" -> "Tắm biển"
                "CAFE" -> "Cà phê"
                "HOTEL" -> "Khách sạn"
                "NIGHT_MARKET" -> "Chợ đêm"
                else -> category
            }

        private fun buildTravelLabel(activity: Activity): String {
            val parts = mutableListOf<String>()
            if (activity.travelFromPrevMin > 0) parts.add("${activity.travelFromPrevMin}p")
            if (activity.distanceFromPrevKm > 0.0) {
                parts.add("${String.format(VN_LOCALE, "%.1f", activity.distanceFromPrevKm)} km")
            }
            return parts.joinToString(" · ")
        }
    }
}
