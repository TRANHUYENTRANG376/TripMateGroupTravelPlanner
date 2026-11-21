package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.databinding.ItemFavoritePlaceBinding
import java.util.Locale

data class FavoritePlaceItem(
    val place: PlacesEntity,
    val isFavorite: Boolean = true
)

class FavoritePlaceAdapter(
    private val onToggleFavorite: (FavoritePlaceItem) -> Unit,
    private val onItemClick: (PlacesEntity) -> Unit = {}
) : ListAdapter<FavoritePlaceItem, FavoritePlaceAdapter.FavoriteViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): FavoriteViewHolder {
        val binding = ItemFavoritePlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return FavoriteViewHolder(binding, onToggleFavorite, onItemClick)
    }

    override fun onBindViewHolder(
        holder: FavoriteViewHolder,
        position: Int
    ) {
        holder.bindFull(getItem(position))
    }

    override fun onBindViewHolder(
        holder: FavoriteViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.contains(PAYLOAD_FAVORITE)) {
            val item = getItem(position)
            holder.updateItem(item)
            holder.bindFavorite(item.isFavorite)
            return
        }
        holder.bindFull(getItem(position))
    }

    class FavoriteViewHolder(
        private val binding: ItemFavoritePlaceBinding,
        private val onToggleFavorite: (FavoritePlaceItem) -> Unit,
        private val onItemClick: (PlacesEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: FavoritePlaceItem? = null

        init {
            binding.cardFavoritePlace.setOnClickListener {
                item?.let { onItemClick(it.place) }
            }
            binding.btnFavorite.setOnClickListener {
                item?.let(onToggleFavorite)
            }
        }

        fun updateItem(favoriteItem: FavoritePlaceItem) {
            item = favoriteItem
        }

        fun bindFull(favoriteItem: FavoritePlaceItem) {
            item = favoriteItem
            val place = favoriteItem.place
            binding.tvFavoriteName.text = place.name
            binding.tvFavoriteAddress.text = place.address
            val ratingText = String.format(Locale.US, "%.1f ★", place.ratingAvg)
            val priceText = DailyActivityAdapter.formatCost(place.ticketPrice)
            binding.tvFavoriteRatingPrice.text = "$ratingText · $priceText"
            bindFavorite(favoriteItem.isFavorite)
        }

        fun bindFavorite(isFavorite: Boolean) {
            binding.btnFavorite.text = if (isFavorite) "♥" else "♡"
            binding.btnFavorite.setTextColor(
                if (isFavorite) COLOR_PRIMARY else COLOR_MUTED
            )
            binding.btnFavorite.contentDescription =
                if (isFavorite) "Bỏ yêu thích" else "Lưu yêu thích"
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FavoritePlaceItem>() {
        override fun areItemsTheSame(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem
        ): Boolean = oldItem.place.placeId == newItem.place.placeId

        override fun areContentsTheSame(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem
        ): Boolean = oldItem == newItem

        override fun getChangePayload(
            oldItem: FavoritePlaceItem,
            newItem: FavoritePlaceItem
        ): Any? {
            if (oldItem.place == newItem.place && oldItem.isFavorite != newItem.isFavorite) {
                return PAYLOAD_FAVORITE
            }
            return null
        }
    }

    companion object {
        private const val PAYLOAD_FAVORITE = "payload_favorite"
        private const val COLOR_PRIMARY = 0xFF0F7A63.toInt()
        private const val COLOR_MUTED = 0xFF9CA3AF.toInt()
    }
}
