package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemHomePlaceBinding
import vn.udn.ute.tripmate.databinding.ItemHomeSuggestionsBinding
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Thẻ địa điểm cuộn ngang của khối "Gợi ý điểm đến". */
private class HomePlaceAdapter(
    private val onPlaceClick: (Place) -> Unit,
) : ListAdapter<Place, HomePlaceAdapter.PlaceViewHolder>(DIFF_CALLBACK) {
    inner class PlaceViewHolder(
        private val binding: ItemHomePlaceBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(place: Place) {
            val context = binding.root.context
            binding.tvPlaceName.text = place.name
            binding.tvPlaceArea.text = place.address
            binding.tvPlacePrice.text =
                if (place.ticketPrice == 0L) context.getString(R.string.home_place_free) else place.ticketPrice.toCurrencyVn()
            binding.tvPlaceRating.isVisible = place.reviewCount > 0
            binding.tvPlaceRating.text = context.getString(R.string.home_place_rating, place.ratingAvg.toString())
            val fallback = DailyActivityAdapter.categoryThumbRes(place.category.name)
            binding.ivPlaceCover.load(place.imageUrls.firstOrNull()) {
                crossfade(true)
                placeholder(fallback)
                error(fallback)
                fallback(fallback)
            }
            binding.root.setOnClickListener { onPlaceClick(place) }
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): PlaceViewHolder = PlaceViewHolder(ItemHomePlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: PlaceViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    private companion object {
        val DIFF_CALLBACK =
            object : DiffUtil.ItemCallback<Place>() {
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
}

/**
 * Một dòng cuối của danh sách Trang chủ (dùng với ConcatAdapter): tiêu đề "Gợi ý điểm đến", nút "Đã lưu"
 * và danh sách ngang. Không có gợi ý vẫn hiện nút "Đã lưu".
 */
class HomeSuggestionsAdapter(
    private val onSavedClick: () -> Unit,
    onPlaceClick: (Place) -> Unit,
) : RecyclerView.Adapter<HomeSuggestionsAdapter.SectionViewHolder>() {
    private val places = HomePlaceAdapter(onPlaceClick)

    class SectionViewHolder(
        val binding: ItemHomeSuggestionsBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    fun submit(items: List<Place>) {
        places.submitList(items)
    }

    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): SectionViewHolder {
        val binding = ItemHomeSuggestionsBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.rvSuggestions.adapter = places
        binding.btnSavedPlaces.setOnClickListener { onSavedClick() }
        return SectionViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: SectionViewHolder,
        position: Int,
    ) = Unit
}
