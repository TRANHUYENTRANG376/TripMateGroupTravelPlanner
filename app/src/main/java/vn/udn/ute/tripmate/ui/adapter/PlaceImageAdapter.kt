package vn.udn.ute.tripmate.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.data.local.entity.PlaceImagesEntity
import vn.udn.ute.tripmate.databinding.ItemPlaceImageBinding

class PlaceImageAdapter(
    private val onImageClick: (PlaceImagesEntity, Int) -> Unit = { _, _ -> }
) : ListAdapter<PlaceImagesEntity, PlaceImageAdapter.PlaceImageViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): PlaceImageViewHolder {
        val binding = ItemPlaceImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlaceImageViewHolder(binding, onImageClick)
    }

    override fun onBindViewHolder(
        holder: PlaceImageViewHolder,
        position: Int
    ) {
        holder.bind(getItem(position))
    }

    class PlaceImageViewHolder(
        private val binding: ItemPlaceImageBinding,
        private val onImageClick: (PlaceImagesEntity, Int) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var item: PlaceImagesEntity? = null

        init {
            binding.cardPlaceImage.setOnClickListener {
                val current = item ?: return@setOnClickListener
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onImageClick(current, pos)
                }
            }
        }

        fun bind(image: PlaceImagesEntity) {
            item = image
            val drawableResId = resolveDrawableResId(image.imageResOrPath)
            if (drawableResId != 0) {
                binding.ivPlaceImage.setImageResource(drawableResId)
                binding.ivPlaceImagePlaceholder.visibility = View.GONE
            } else {
                binding.ivPlaceImage.setImageDrawable(null)
                binding.ivPlaceImage.setBackgroundColor(COLOR_PLACEHOLDER_BG)
                binding.ivPlaceImagePlaceholder.visibility = View.VISIBLE
            }
        }

        private fun resolveDrawableResId(rawPath: String): Int {
            val cleaned =
                rawPath
                    .trim()
                    .removePrefix("@drawable/")
                    .removePrefix("drawable/")
            if (cleaned.isEmpty() || cleaned.contains("/") || cleaned.contains(":")) {
                return 0
            }
            val resourceName = cleaned.substringBeforeLast(".")
            if (resourceName.isEmpty()) return 0
            val context = binding.root.context
            return context.resources.getIdentifier(resourceName, "drawable", context.packageName)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PlaceImagesEntity>() {
        override fun areItemsTheSame(
            oldItem: PlaceImagesEntity,
            newItem: PlaceImagesEntity
        ): Boolean =
            if (oldItem.imageId != 0L && newItem.imageId != 0L) {
                oldItem.imageId == newItem.imageId
            } else {
                oldItem.placeId == newItem.placeId &&
                    oldItem.sortOrder == newItem.sortOrder &&
                    oldItem.imageResOrPath == newItem.imageResOrPath
            }

        override fun areContentsTheSame(
            oldItem: PlaceImagesEntity,
            newItem: PlaceImagesEntity
        ): Boolean = oldItem == newItem
    }

    companion object {
        private const val COLOR_PLACEHOLDER_BG = 0xFFEAF5F2.toInt()
    }
}
