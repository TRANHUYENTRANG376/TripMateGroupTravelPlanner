package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.databinding.ItemPlaceBinding
import java.util.Locale

class PlaceAdapter(
    private val onSelectPlace: (PlacesEntity) -> Unit,
    private val onItemClick: (PlacesEntity) -> Unit = {}
) : ListAdapter<PlacesEntity, PlaceAdapter.PlaceViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): PlaceViewHolder {
        val binding = ItemPlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlaceViewHolder(binding, onSelectPlace, onItemClick)
    }

    override fun onBindViewHolder(
        holder: PlaceViewHolder,
        position: Int
    ) {
        holder.bind(getItem(position))
    }

    class PlaceViewHolder(
        private val binding: ItemPlaceBinding,
        private val onSelectPlace: (PlacesEntity) -> Unit,
        private val onItemClick: (PlacesEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: PlacesEntity? = null

        init {
            binding.cardPlace.setOnClickListener {
                item?.let(onItemClick)
            }
            binding.btnSelectPlace.setOnClickListener {
                item?.let(onSelectPlace)
            }
        }

        fun bind(place: PlacesEntity) {
            item = place
            binding.tvPlaceName.text = place.name
            val categoryText = DailyActivityAdapter.categoryLabel(place.category)
            val detailText =
                if (place.openHours.isNotBlank()) {
                    "$categoryText · ${place.openHours}"
                } else {
                    "$categoryText · ${place.address}"
                }
            binding.tvPlaceAddress.text = detailText
            val ratingText = String.format(Locale.US, "%.1f ★", place.ratingAvg)
            val priceText = DailyActivityAdapter.formatCost(place.ticketPrice)
            binding.tvPlaceRatingPrice.text = "$ratingText · $priceText"
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PlacesEntity>() {
        override fun areItemsTheSame(
            oldItem: PlacesEntity,
            newItem: PlacesEntity
        ): Boolean = oldItem.placeId == newItem.placeId

        override fun areContentsTheSame(
            oldItem: PlacesEntity,
            newItem: PlacesEntity
        ): Boolean = oldItem == newItem
    }
}
