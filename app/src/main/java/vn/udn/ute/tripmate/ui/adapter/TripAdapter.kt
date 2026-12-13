package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemTripBinding
import vn.udn.ute.tripmate.ui.trip.TripListItem
import vn.udn.ute.tripmate.ui.trip.labelRes
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Danh sách chuyến của Trang chủ (frame 09): model miền Trip từ Firestore thay cho TripsEntity của Room. */
class TripAdapter(
    private val onTripClick: (TripListItem) -> Unit
) : ListAdapter<TripListItem, TripAdapter.TripViewHolder>(DIFF_CALLBACK) {

    inner class TripViewHolder(
        private val binding: ItemTripBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: TripListItem) {
            val context = binding.root.context
            val trip = item.trip
            binding.tvTripTitle.text = trip.title
            binding.tvTripDestination.text = context.getString(R.string.trip_item_destination, trip.destination)
            binding.tvTripCode.text = context.getString(R.string.trip_item_code, trip.tripCode)
            binding.tvTripBudget.text = context.getString(R.string.trip_item_budget, trip.totalBudget.toCurrencyVn())
            binding.tvTripStatus.setText(item.status.labelRes())
            binding.root.setOnClickListener { onTripClick(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TripViewHolder =
        TripViewHolder(ItemTripBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: TripViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TripListItem>() {
            override fun areItemsTheSame(oldItem: TripListItem, newItem: TripListItem): Boolean =
                oldItem.trip.id == newItem.trip.id

            override fun areContentsTheSame(oldItem: TripListItem, newItem: TripListItem): Boolean =
                oldItem == newItem
        }
    }
}
