package vn.udn.ute.tripmate.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import vn.udn.ute.tripmate.data.local.entity.PlaceReviewsEntity
import vn.udn.ute.tripmate.databinding.ItemPlaceReviewBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlaceReviewAdapter : ListAdapter<PlaceReviewsEntity, PlaceReviewAdapter.ReviewViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ReviewViewHolder {
        val binding = ItemPlaceReviewBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ReviewViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: ReviewViewHolder,
        position: Int
    ) {
        holder.bind(getItem(position))
    }

    class ReviewViewHolder(
        private val binding: ItemPlaceReviewBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(review: PlaceReviewsEntity) {
            binding.tvReviewerInitial.text = "U${review.userId}"
            binding.tvReviewerName.text = "Thành viên #${review.userId}"
            binding.tvReviewDate.text = formatDate(review.createdAt)
            binding.tvReviewRating.text = buildStars(review.rating)
            binding.tvReviewComment.text = review.comment

            val tags =
                review.highlightTags
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }

            binding.cgReviewTags.removeAllViews()
            if (tags.isEmpty()) {
                binding.cgReviewTags.visibility = View.GONE
            } else {
                binding.cgReviewTags.visibility = View.VISIBLE
                val context = binding.root.context
                for (tag in tags) {
                    val chip =
                        Chip(context).apply {
                            text = tag
                            isClickable = false
                            isCheckable = false
                            setTextColor(0xFF0F7A63.toInt())
                            chipBackgroundColor = ColorStateList.valueOf(0xFFF0F7F5.toInt())
                            chipStrokeWidth = 0f
                            textSize = 12f
                            setEnsureMinTouchTargetSize(false)
                        }
                    binding.cgReviewTags.addView(chip)
                }
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PlaceReviewsEntity>() {
        override fun areItemsTheSame(
            oldItem: PlaceReviewsEntity,
            newItem: PlaceReviewsEntity
        ): Boolean = oldItem.reviewId == newItem.reviewId

        override fun areContentsTheSame(
            oldItem: PlaceReviewsEntity,
            newItem: PlaceReviewsEntity
        ): Boolean = oldItem == newItem
    }

    companion object {
        private fun buildStars(rating: Int): String {
            val safe = rating.coerceIn(1, 5)
            return "★".repeat(safe) + "☆".repeat(5 - safe)
        }

        private fun formatDate(timestamp: Long): String {
            if (timestamp <= 0L) return ""
            return SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")).format(Date(timestamp))
        }
    }
}
