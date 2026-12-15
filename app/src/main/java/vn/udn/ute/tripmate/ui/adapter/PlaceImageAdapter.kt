package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemPlaceImageBinding

/** Ảnh địa điểm từ imageUrls (phần tử đầu là ảnh bìa), nạp bằng Coil (K-02, frame 17). */
class PlaceImageAdapter(
    private val onImageClick: (String, Int) -> Unit = { _, _ -> },
) : ListAdapter<String, PlaceImageAdapter.PlaceImageViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): PlaceImageViewHolder {
        val binding = ItemPlaceImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlaceImageViewHolder(binding, onImageClick)
    }

    override fun onBindViewHolder(
        holder: PlaceImageViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    class PlaceImageViewHolder(
        private val binding: ItemPlaceImageBinding,
        private val onImageClick: (String, Int) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: String? = null

        init {
            binding.cardPlaceImage.setOnClickListener {
                val url = item ?: return@setOnClickListener
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onImageClick(url, pos)
            }
        }

        fun bind(url: String) {
            item = url
            binding.ivPlaceImagePlaceholder.isVisible = true
            binding.ivPlaceImage.load(url) {
                crossfade(true)
                placeholder(R.color.color_primary_tint_2)
                error(R.color.color_primary_tint_2)
                listener(
                    onSuccess = { _, _ -> binding.ivPlaceImagePlaceholder.isVisible = false },
                    onError = { _, _ -> binding.ivPlaceImagePlaceholder.isVisible = true },
                )
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<String>() {
        override fun areItemsTheSame(
            oldItem: String,
            newItem: String,
        ): Boolean = oldItem == newItem

        override fun areContentsTheSame(
            oldItem: String,
            newItem: String,
        ): Boolean = oldItem == newItem
    }
}
