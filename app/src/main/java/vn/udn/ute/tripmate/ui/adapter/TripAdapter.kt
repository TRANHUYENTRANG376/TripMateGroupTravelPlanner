package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemTripBinding
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.ui.trip.TripListItem
import vn.udn.ute.tripmate.ui.trip.countdownText
import vn.udn.ute.tripmate.ui.trip.dayCount
import vn.udn.ute.tripmate.utils.AlarmTime
import vn.udn.ute.tripmate.utils.WakeTimes
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Một thẻ chuyến ở Trang chủ: chuyến kèm thành viên để vẽ avatar. */
data class TripCard(
    val item: TripListItem,
    val members: List<TripMember>,
    val wake: WakeTimes? = null,
)

/** Danh sách chuyến của Trang chủ (frame 09). */
class TripAdapter(
    private val today: () -> LocalDate,
    private val onTripClick: (TripListItem) -> Unit,
    private val onScheduleClick: (TripListItem) -> Unit,
) : ListAdapter<TripCard, TripAdapter.TripViewHolder>(DIFF_CALLBACK) {
    inner class TripViewHolder(
        private val binding: ItemTripBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(card: TripCard) {
            val context = binding.root.context
            val trip = card.item.trip
            binding.tvTripTitle.text = trip.title
            binding.tvTripCode.text = trip.tripCode
            val days = card.item.dayCount()
            binding.tvTripDates.text =
                context.getString(
                    R.string.home_trip_dates,
                    trip.startDate.format(SHORT_DATE),
                    trip.endDate.format(FULL_DATE),
                    days,
                    (days - 1).coerceAtLeast(0),
                )
            binding.tvTripWake.isInvisible = card.wake == null
            binding.tvTripWake.text =
                card.wake?.let {
                    context.getString(
                        R.string.trip_wake_line,
                        AlarmTime.formatTime(it.wakeMin),
                        AlarmTime.formatTime(it.departMin),
                    )
                }
            binding.tvTripStatus.text = card.item.countdownText(context, today())
            binding.ivTripCover.load(trip.coverImageUrl) { crossfade(true) }
            bindAvatar(binding.ivMember1, card.members.getOrNull(0))
            bindAvatar(binding.ivMember2, card.members.getOrNull(1))
            val more = card.members.size - AVATAR_LIMIT
            binding.tvMemberMore.isVisible = more > 0
            binding.tvMemberMore.text = context.getString(R.string.home_member_more, more)
            binding.root.setOnClickListener { onTripClick(card.item) }
            binding.btnTripSchedule.setOnClickListener { onScheduleClick(card.item) }
        }

        private fun bindAvatar(
            view: ImageView,
            member: TripMember?,
        ) {
            view.isVisible = member != null
            view.load(member?.avatarUrl) {
                transformations(CircleCropTransformation())
                placeholder(R.drawable.ic_person)
                error(R.drawable.ic_person)
                fallback(R.drawable.ic_person)
            }
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): TripViewHolder = TripViewHolder(ItemTripBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: TripViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    companion object {
        private const val AVATAR_LIMIT = 2
        private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
        private val FULL_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        private val DIFF_CALLBACK =
            object : DiffUtil.ItemCallback<TripCard>() {
                override fun areItemsTheSame(
                    oldItem: TripCard,
                    newItem: TripCard,
                ): Boolean = oldItem.item.trip.id == newItem.item.trip.id

                override fun areContentsTheSame(
                    oldItem: TripCard,
                    newItem: TripCard,
                ): Boolean = oldItem == newItem
            }
    }
}
