package vn.udn.ute.tripmate.ui.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.data.local.repository.PlaceRepository
import vn.udn.ute.tripmate.databinding.ItemDailyActivityBinding
import java.text.NumberFormat
import java.util.Locale

class DailyActivityAdapter(
    private val onToggleComplete: (TripActivitiesEntity) -> Unit,
    private val onEditTime: (TripActivitiesEntity) -> Unit,
    private val onDelete: (TripActivitiesEntity) -> Unit,
    private val onItemClick: (TripActivitiesEntity) -> Unit = {}
) : ListAdapter<TripActivitiesEntity, DailyActivityAdapter.ActivityViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ActivityViewHolder {
        val binding = ItemDailyActivityBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ActivityViewHolder(binding, onToggleComplete, onEditTime, onDelete, onItemClick)
    }

    override fun onBindViewHolder(
        holder: ActivityViewHolder,
        position: Int
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: ActivityViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_STATUS)) {
            val item = getItem(position)
            holder.updateItem(item)
            holder.bindStatus(item)
            return
        }
        holder.bindFull(getItem(position))
    }

    class ActivityViewHolder(
        private val binding: ItemDailyActivityBinding,
        private val onToggleComplete: (TripActivitiesEntity) -> Unit,
        private val onEditTime: (TripActivitiesEntity) -> Unit,
        private val onDelete: (TripActivitiesEntity) -> Unit,
        private val onItemClick: (TripActivitiesEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: TripActivitiesEntity? = null

        init {
            binding.cardActivity.setOnClickListener {
                item?.let(onItemClick)
            }
            binding.btnEditActivity.setOnClickListener {
                item?.let(onEditTime)
            }
            binding.btnDeleteActivity.setOnClickListener {
                item?.let(onDelete)
            }
        }

        fun updateItem(activity: TripActivitiesEntity) {
            item = activity
        }

        fun bindFull(activity: TripActivitiesEntity) {
            item = activity
            binding.tvActivityStartTime.text = formatMinutes(activity.startTimeMin)
            binding.tvActivityEndTime.text = formatMinutes(activity.endTimeMin)
            binding.tvOrderBadge.text = activity.orderIndex.toString()
            binding.tvActivityCategory.text = categoryLabel(activity.category)
            binding.tvCostEstimate.text = formatCost(activity.costEstimate)
            binding.tvActivityTitle.text = activity.title
            binding.tvActivityLocation.text =
                activity.note?.takeIf { it.isNotBlank() } ?: activity.location

            val hasTravel = activity.travelFromPrevMin > 0 || activity.distanceFromPrevKm > 0.0
            binding.layoutTravelLeg.visibility = if (hasTravel) View.VISIBLE else View.GONE
            if (hasTravel) {
                binding.tvTravelInfo.text = buildTravelLabel(activity)
            }
            bindStatus(activity)
        }

        fun bindStatus(activity: TripActivitiesEntity) {
            val isDone = activity.status == PlaceRepository.STATUS_COMPLETED
            binding.cbCompleted.setOnCheckedChangeListener(null)
            binding.cbCompleted.isChecked = isDone
            binding.cbCompleted.setOnCheckedChangeListener { _, _ ->
                item?.let(onToggleComplete)
            }
            val flags = binding.tvActivityTitle.paintFlags
            binding.tvActivityTitle.paintFlags =
                if (isDone) {
                    flags or Paint.STRIKE_THRU_TEXT_FLAG
                } else {
                    flags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                }
            binding.cardActivity.alpha = if (isDone) 0.72f else 1f
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TripActivitiesEntity>() {
        override fun areItemsTheSame(
            oldItem: TripActivitiesEntity,
            newItem: TripActivitiesEntity
        ): Boolean = oldItem.activityId == newItem.activityId

        override fun areContentsTheSame(
            oldItem: TripActivitiesEntity,
            newItem: TripActivitiesEntity
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: TripActivitiesEntity,
            newItem: TripActivitiesEntity
        ): Any? {
            val onlyStatusChanged =
                oldItem.status != newItem.status &&
                    oldItem.copy(status = newItem.status, updatedAt = newItem.updatedAt) == newItem
            return if (onlyStatusChanged) PAYLOAD_STATUS else null
        }
    }

    companion object {
        private const val PAYLOAD_STATUS = "payload_status"
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun formatMinutes(minuteOfDay: Int): String {
            val safe = minuteOfDay.coerceIn(0, 1439)
            return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60)
        }

        fun formatCost(cost: Long): String =
            if (cost <= 0L) {
                "Miễn phí"
            } else {
                "${NumberFormat.getNumberInstance(VN_LOCALE).format(cost)}đ"
            }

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

        private fun buildTravelLabel(activity: TripActivitiesEntity): String {
            val parts = mutableListOf<String>()
            val mode = activity.transportMode?.trim().orEmpty()
            if (mode.isNotEmpty()) parts.add(mode)
            if (activity.travelFromPrevMin > 0) parts.add("${activity.travelFromPrevMin}p")
            if (activity.distanceFromPrevKm > 0.0) {
                parts.add("${String.format(VN_LOCALE, "%.1f", activity.distanceFromPrevKm)} km")
            }
            return parts.joinToString(" · ")
        }
    }
}
