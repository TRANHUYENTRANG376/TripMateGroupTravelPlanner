package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.local.entity.TripsEntity
import vn.udn.ute.tripmate.databinding.ItemTripBinding
import java.text.NumberFormat
import java.util.Locale

class TripAdapter :
    ListAdapter<TripsEntity, TripAdapter.TripViewHolder>(DIFF_CALLBACK) {

    inner class TripViewHolder(
        private val binding: ItemTripBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(trip: TripsEntity) {
            binding.tvTripTitle.text = trip.title
            binding.tvTripDestination.text = "📍 ${trip.destination}"
            binding.tvTripCode.text = "Mã chuyến đi: ${trip.tripCode}"

            val dinhDangTien = NumberFormat.getNumberInstance(
                Locale("vi", "VN")
            )

            binding.tvTripBudget.text =
                "Ngân sách: ${dinhDangTien.format(trip.totalBudget)} VNĐ"

            binding.tvTripStatus.text = when (trip.status.toString()) {
                "PLANNING" -> "Đang lên kế hoạch"
                "ONGOING" -> "Đang diễn ra"
                "COMPLETED" -> "Đã hoàn thành"
                "CANCELLED" -> "Đã hủy"
                else -> trip.status.toString()
            }
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): TripViewHolder {
        val binding = ItemTripBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TripViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: TripViewHolder,
        position: Int
    ) {
        holder.bind(getItem(position))
    }

    companion object {
        private val DIFF_CALLBACK =
            object : DiffUtil.ItemCallback<TripsEntity>() {

                override fun areItemsTheSame(
                    oldItem: TripsEntity,
                    newItem: TripsEntity
                ): Boolean {
                    return oldItem.tripId == newItem.tripId
                }

                override fun areContentsTheSame(
                    oldItem: TripsEntity,
                    newItem: TripsEntity
                ): Boolean {
                    return oldItem == newItem
                }
            }
    }
}
