package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemFavoritePlaceBinding
import vn.udn.ute.tripmate.model.Place
import java.util.Locale

data class FavoritePlaceItem(
    val place: Place,
    val isFavorite: Boolean = true,
)

/** Địa điểm yêu thích (K-02, frame 19). Bấm tim chỉ vẽ lại nút qua getChangePayload (bắt buộc). */
class FavoritePlaceAdapter(
    private val onToggleFavorite: (FavoritePlaceItem) -> Unit,
    private val onItemClick: (Place) -> Unit = {},
) : ListAdapter<FavoritePlaceItem, FavoritePlaceAdapter.FavoriteViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): FavoriteViewHolder {
        val binding = ItemFavoritePlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return FavoriteViewHolder(binding, onToggleFavorite, onItemClick)
    }

    override fun onBindViewHolder(
        holder: FavoriteViewHolder,
        position: Int,
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: FavoriteViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.contains(PAYLOAD_FAVORITE)) {
            val item = getItem(position)
            holder.updateItem(item)
            holder.bindFavorite(item.isFavorite)
        } else {
            holder.bindFull(getItem(position))
        }
    }

    class FavoriteViewHolder(
        private val binding: ItemFavoritePlaceBinding,
        private val onToggleFavorite: (FavoritePlaceItem) -> Unit,
        private val onItemClick: (Place) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: FavoritePlaceItem? = null

        init {
            binding.cardFavoritePlace.setOnClickListener { item?.let { onItemClick(it.place) } }
            binding.btnFavorite.setOnClickListener { item?.let(onToggleFavorite) }
        }

        fun updateItem(favoriteItem: FavoritePlaceItem) {
            item = favoriteItem
        }

        fun bindFull(favoriteItem: FavoritePlaceItem) {
            item = favoriteItem
            val place = favoriteItem.place
            binding.tvFavoriteName.text = place.name
            binding.tvFavoriteAddress.text = place.address
            val rating = if (place.reviewCount > 0) String.format(Locale.US, "%.1f ★", place.ratingAvg) else "Chưa có đánh giá"
            binding.tvFavoriteRatingPrice.text = "$rating · ${DailyActivityAdapter.formatCost(place.ticketPrice)}"
            binding.ivFavoriteThumb.contentDescription = place.name
            val fallback = DailyActivityAdapter.categoryThumbRes(place.category.name)
            binding.ivFavoriteThumb.load(place.imageUrls.firstOrNull()) {
                crossfade(true)
                placeholder(fallback)
                error(fallback)
                fallback(fallback)
            }
            bindFavorite(favoriteItem.isFavorite)
        }

        fun bindFavorite(isFavorite: Boolean) {
            val context = binding.root.context
            binding.btnFavorite.text = if (isFavorite) "♥" else "♡"
            binding.btnFavorite.setTextColor(
                ContextCompat.getColor(context, if (isFavorite) R.color.color_primary else R.color.color_text_hint),
            )
            binding.btnFavorite.contentDescription = if (isFavorite) "Bỏ yêu thích" else "Lưu yêu thích"
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FavoritePlaceItem>() {
        override fun areItemsTheSame(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem,
        ): Boolean = oldItem.place.id == newItem.place.id

        override fun areContentsTheSame(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem,
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem,
        ): Any? = if (oldItem.place == newItem.place && oldItem.isFavorite != newItem.isFavorite) PAYLOAD_FAVORITE else null
    }

    private companion object {
        const val PAYLOAD_FAVORITE = "payload_favorite"
    }
}
