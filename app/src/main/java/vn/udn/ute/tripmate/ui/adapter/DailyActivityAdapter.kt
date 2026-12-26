package vn.udn.ute.tripmate.ui.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.widget.PopupMenu
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemDailyActivityBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import java.text.NumberFormat
import java.util.Locale

/**
 * Danh sách hoạt động một ngày (K-01). Model Activity V7 (ID String). Đổi trạng thái hoàn thành chỉ vẽ lại
 * phần trạng thái qua getChangePayload. Giao diện theo Figma: nhãn danh mục + chi phí trên tên, mô tả ngắn (note),
 * dòng di chuyển "GrabCar · 12p · 4,8 km"; Hoàn thành / Đổi giờ / Xóa nằm trong menu khi nhấn giữ thẻ.
 */
class DailyActivityAdapter(
    private val onToggleComplete: (Activity) -> Unit,
    private val onEditTime: (Activity) -> Unit,
    private val onDelete: (Activity) -> Unit,
    private val onItemClick: (Activity) -> Unit = {},
) : ListAdapter<Activity, DailyActivityAdapter.ActivityViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ActivityViewHolder {
        val binding = ItemDailyActivityBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ActivityViewHolder(binding, onToggleComplete, onEditTime, onDelete, onItemClick)
    }

    override fun onBindViewHolder(
        holder: ActivityViewHolder,
        position: Int,
    ) {
        val next = if (position + 1 < itemCount) getItem(position + 1) else null
        holder.bindFull(getItem(position), next)
    }

    override fun onBindViewHolder(
        holder: ActivityViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.contains(PAYLOAD_STATUS)) {
            holder.bindStatus(getItem(position))
        } else {
            val next = if (position + 1 < itemCount) getItem(position + 1) else null
            holder.bindFull(getItem(position), next)
        }
    }

    class ActivityViewHolder(
        private val binding: ItemDailyActivityBinding,
        private val onToggleComplete: (Activity) -> Unit,
        private val onEditTime: (Activity) -> Unit,
        private val onDelete: (Activity) -> Unit,
        private val onItemClick: (Activity) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: Activity? = null

        init {
            binding.cardActivity.setOnClickListener { item?.let(onItemClick) }
            binding.btnEditActivity.setOnClickListener { item?.let(onEditTime) }
            binding.btnDeleteActivity.setOnClickListener { item?.let(onDelete) }
            binding.cardActivity.setOnLongClickListener { view ->
                val current = item ?: return@setOnLongClickListener false
                PopupMenu(view.context, view).apply {
                    val done = current.status == ScheduleViewModel.STATUS_COMPLETED
                    menu.add(0, MENU_DONE, 0, if (done) R.string.activity_menu_undone else R.string.activity_menu_done)
                    menu.add(0, MENU_TIME, 1, R.string.activity_menu_time)
                    menu.add(0, MENU_DELETE, 2, R.string.activity_menu_delete)
                    setOnMenuItemClickListener { mi ->
                        when (mi.itemId) {
                            MENU_DONE -> onToggleComplete(current)
                            MENU_TIME -> onEditTime(current)
                            MENU_DELETE -> onDelete(current)
                        }
                        true
                    }
                }.show()
                true
            }
        }

        fun bindFull(
            activity: Activity,
            nextActivity: Activity? = null,
        ) {
            item = activity
            binding.tvActivityStartTime.text = formatMinutes(activity.startTimeMin)
            binding.tvActivityEndTime.text = formatMinutes(activity.endTimeMin)
            binding.tvOrderBadge.text = activity.orderIndex.toString()
            binding.ivActivityThumb.setImageResource(categoryThumbRes(activity.category))
            binding.tvActivityCategory.isVisible = activity.category.isNotBlank()
            binding.tvActivityCategory.text = categoryLabel(activity.category)
            binding.tvCostEstimate.isVisible = true
            binding.tvCostEstimate.text = formatActivityCost(activity.costEstimate, activity.category)
            binding.tvActivityTitle.text = activity.title
            val sub = activity.note?.takeIf { it.isNotBlank() } ?: activity.location
            binding.tvActivityLocation.text = sub
            binding.tvActivityLocation.isVisible = sub.isNotBlank()
            // Thao tác chuyển vào menu nhấn giữ (Figma không có hàng nút trên thẻ).
            binding.viewActivityActionDivider.isVisible = false
            binding.btnEditActivity.isVisible = false
            binding.btnDeleteActivity.isVisible = false

            // Chặng di chuyển từ thẻ này đến thẻ kế tiếp (pill nằm giữa 2 hoạt động như Figma).
            val hasTravel = nextActivity != null && (nextActivity.travelFromPrevMin > 0 || nextActivity.distanceFromPrevKm > 0.0)
            binding.layoutTravelLeg.isVisible = hasTravel
            if (hasTravel && nextActivity != null) binding.tvTravelInfo.text = buildTravelLabel(nextActivity)
            bindStatus(activity)
        }

        fun bindStatus(activity: Activity) {
            item = activity
            val isDone = activity.status == ScheduleViewModel.STATUS_COMPLETED
            binding.cbCompleted.setOnCheckedChangeListener(null)
            binding.cbCompleted.isChecked = isDone
            binding.cbCompleted.setOnCheckedChangeListener { _, _ -> item?.let(onToggleComplete) }
            binding.cbCompleted.setText(
                if (isDone) R.string.activity_status_done else R.string.activity_status_pending,
            )
            binding.cbCompleted.isVisible = true
            val flags = binding.tvActivityTitle.paintFlags
            binding.tvActivityTitle.paintFlags =
                if (isDone) flags or Paint.STRIKE_THRU_TEXT_FLAG else flags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.cardActivity.alpha = if (isDone) DONE_ALPHA else 1f
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Activity>() {
        override fun areItemsTheSame(
            oldItem: Activity,
            newItem: Activity,
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: Activity,
            newItem: Activity,
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: Activity,
            newItem: Activity,
        ): Any? = if (oldItem.status != newItem.status && oldItem.copy(status = newItem.status) == newItem) PAYLOAD_STATUS else null
    }

    companion object {
        private const val PAYLOAD_STATUS = "payload_status"
        private const val DONE_ALPHA = 0.72f
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun formatMinutes(minuteOfDay: Int): String {
            val safe = minuteOfDay.coerceIn(0, 1439)
            return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60)
        }

        fun formatCost(cost: Long): String = if (cost <= 0L) "Miễn phí" else "${NumberFormat.getNumberInstance(VN_LOCALE).format(cost)}đ"

        fun formatActivityCost(
            cost: Long,
            category: String,
        ): String =
            if (cost > 0L && category.equals("FOOD", ignoreCase = true) && cost >= 1_000L) {
                "~${cost / 1_000L}k/ng"
            } else {
                formatCost(cost)
            }

        fun categoryThumbRes(category: String): Int =
            when (category.uppercase(Locale.ROOT)) {
                "BEACH" -> R.drawable.bg_thumb_beach
                "FOOD", "CAFE" -> R.drawable.bg_thumb_food
                "HOTEL" -> R.drawable.bg_thumb_hotel
                "NIGHT_MARKET" -> R.drawable.bg_thumb_night
                else -> R.drawable.bg_thumb_sightseeing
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

        fun transportLabel(mode: String): String =
            when (mode.uppercase(Locale.ROOT)) {
                "GRAB", "GRABCAR", "TAXI" -> "GrabCar"
                "MOTORBIKE", "BIKE" -> "Xe máy"
                "CAR" -> "Ô tô"
                "WALK", "WALKING" -> "Đi bộ"
                "BUS" -> "Xe buýt"
                else -> ""
            }

        private const val MENU_DONE = 1
        private const val MENU_TIME = 2
        private const val MENU_DELETE = 3

        private fun buildTravelLabel(activity: Activity): String {
            val parts = mutableListOf<String>()
            transportLabel(activity.transportMode).takeIf { it.isNotEmpty() }?.let(parts::add)
            if (activity.travelFromPrevMin > 0) parts.add("${activity.travelFromPrevMin}p")
            if (activity.distanceFromPrevKm > 0.0) {
                parts.add("${String.format(VN_LOCALE, "%.1f", activity.distanceFromPrevKm)} km")
            }
            return parts.joinToString(" · ")
        }
    }
}
