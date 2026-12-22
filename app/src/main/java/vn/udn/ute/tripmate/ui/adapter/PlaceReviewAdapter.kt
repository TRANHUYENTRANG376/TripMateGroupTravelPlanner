package vn.udn.ute.tripmate.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.chip.Chip
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemPlaceReviewBinding
import vn.udn.ute.tripmate.model.PlaceReview
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Đánh giá gần đây của một địa điểm (K-02, frame 18). Mỗi người một đánh giá nên khóa so sánh là uid. */
class PlaceReviewAdapter(
    private val onLongClick: (PlaceReview) -> Unit = {},
) : ListAdapter<PlaceReview, PlaceReviewAdapter.ReviewViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ReviewViewHolder {
        val binding = ItemPlaceReviewBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ReviewViewHolder(binding, onLongClick)
    }

    override fun onBindViewHolder(
        holder: ReviewViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    class ReviewViewHolder(
        private val binding: ItemPlaceReviewBinding,
        private val onLongClick: (PlaceReview) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(review: PlaceReview) {
            val name = review.authorName.ifBlank { "Thành viên TripMate" }
            binding.tvReviewerName.text = name
            binding.tvReviewerInitial.text = name.trim().take(1).uppercase()
            val avatarUrl = review.authorAvatarUrl.orEmpty()
            val hasAvatar = avatarUrl.isNotBlank()
            binding.tvReviewerInitial.isVisible = !hasAvatar
            binding.ivReviewerAvatar.isVisible = hasAvatar
            binding.ivReviewerAvatar.contentDescription = "Ảnh đại diện của $name"
            if (hasAvatar) {
                binding.ivReviewerAvatar.load(avatarUrl) {
                    crossfade(true)
                    placeholder(R.color.color_primary_tint_2)
                    error(R.color.color_primary_tint_2)
                }
            }
            binding.tvReviewDate.text = formatDate(review.createdAtMillis)
            binding.tvReviewRating.text = buildStars(review.rating)
            binding.tvReviewComment.text = review.comment
            binding.tvReviewComment.isVisible = review.comment.isNotBlank()
            bindTags(review.highlightTags)
            binding.root.setOnLongClickListener {
                onLongClick(review)
                true
            }
        }

        private fun bindTags(tags: List<String>) {
            val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }
            binding.cgReviewTags.removeAllViews()
            binding.cgReviewTags.isVisible = cleaned.isNotEmpty()
            if (cleaned.isEmpty()) return
            val context = binding.root.context
            val textColor = ContextCompat.getColor(context, R.color.color_primary)
            val bgColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.color_primary_tint))
            for (tag in cleaned) {
                binding.cgReviewTags.addView(
                    Chip(context).apply {
                        text = tag
                        isClickable = false
                        isCheckable = false
                        setTextColor(textColor)
                        chipBackgroundColor = bgColor
                        chipStrokeWidth = 0f
                        textSize = 12f
                        setEnsureMinTouchTargetSize(false)
                    },
                )
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PlaceReview>() {
        override fun areItemsTheSame(
            oldItem: PlaceReview,
            newItem: PlaceReview,
        ): Boolean = oldItem.uid == newItem.uid && oldItem.placeId == newItem.placeId

        override fun areContentsTheSame(
            oldItem: PlaceReview,
            newItem: PlaceReview,
        ): Boolean = oldItem == newItem
    }

    companion object {
        fun buildStars(rating: Int): String {
            val safe = rating.coerceIn(1, 5)
            return "★".repeat(safe) + "☆".repeat(5 - safe)
        }

        private fun formatDate(millis: Long): String =
            if (millis <= 0L) "" else SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")).format(Date(millis))
    }
}
