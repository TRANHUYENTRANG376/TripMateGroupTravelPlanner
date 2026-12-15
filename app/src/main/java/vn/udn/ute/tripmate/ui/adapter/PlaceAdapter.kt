package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemPlaceBinding
import vn.udn.ute.tripmate.model.Place
import java.util.Locale

/** Kết quả tìm địa điểm (K-01, frame 16). Ảnh bìa = imageUrls[0], nạp bằng Coil. */
class PlaceAdapter(
    private val onSelectPlace: (Place) -> Unit,
    private val onItemClick: (Place) -> Unit = {},
) : ListAdapter<Place, PlaceAdapter.PlaceViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): PlaceViewHolder {
        val binding = ItemPlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlaceViewHolder(binding, onSelectPlace, onItemClick)
    }

    override fun onBindViewHolder(
        holder: PlaceViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    class PlaceViewHolder(
        private val binding: ItemPlaceBinding,
        private val onSelectPlace: (Place) -> Unit,
        private val onItemClick: (Place) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: Place? = null

        init {
            binding.cardPlace.setOnClickListener { item?.let(onItemClick) }
            binding.btnSelectPlace.setOnClickListener { item?.let(onSelectPlace) }
        }

        fun bind(place: Place) {
            item = place
            binding.tvPlaceName.text = place.name
            val category = DailyActivityAdapter.categoryLabel(place.category.name)
            binding.tvPlaceAddress.text =
                if (place.openHours.isNotBlank()) "$category · ${place.openHours}" else "$category · ${place.address}"
            val rating = if (place.reviewCount > 0) String.format(Locale.US, "%.1f ★", place.ratingAvg) else "Chưa có đánh giá"
            binding.tvPlaceRatingPrice.text = "$rating · ${DailyActivityAdapter.formatCost(place.ticketPrice)}"
            binding.ivPlaceThumb.contentDescription = place.name
            val fallback = DailyActivityAdapter.categoryThumbRes(place.category.name)
            binding.ivPlaceThumb.load(place.imageUrls.firstOrNull()) {
                crossfade(true)
                placeholder(fallback)
                error(fallback)
                fallback(fallback)
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Place>() {
        override fun areItemsTheSame(
            oldItem: Place,
            newItem: Place,
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: Place,
            newItem: Place,
        ): Boolean = oldItem == newItem
    }
}
