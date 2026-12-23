package vn.udn.ute.tripmate.ui.auth

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.ItemOnboardingSlideBinding

data class OnboardingSlide(
    @DrawableRes val iconRes: Int,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    /** Ảnh minh họa; 0 thì hiện icon (Figma mới chỉ có ảnh cho slide 1). */
    @DrawableRes val photoRes: Int = 0,
)

/** Adapter 3 slide của OnboardingFragment (ListAdapter + DiffUtil theo quy tắc chung). */
class OnboardingSlideAdapter : ListAdapter<OnboardingSlide, OnboardingSlideAdapter.SlideViewHolder>(DIFF) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): SlideViewHolder = SlideViewHolder(ItemOnboardingSlideBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: SlideViewHolder,
        position: Int,
    ) = holder.bind(getItem(position), itemCount)

    class SlideViewHolder(
        private val binding: ItemOnboardingSlideBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            slide: OnboardingSlide,
            itemCount: Int,
        ) {
            val hasPhoto = slide.photoRes != 0
            binding.cardSlidePhoto.isVisible = hasPhoto
            binding.ivSlideIcon.isVisible = !hasPhoto
            if (hasPhoto) {
                binding.ivSlidePhoto.setImageResource(slide.photoRes)
                binding.tvSlideBadge.text =
                    itemView.context.getString(R.string.auth_onboarding_photo_badge, bindingAdapterPosition + 1, itemCount)
            } else {
                binding.ivSlideIcon.setImageResource(slide.iconRes)
            }
            binding.tvSlideTitle.setText(slide.titleRes)
            binding.tvSlideBody.setText(slide.bodyRes)
            bindDots(bindingAdapterPosition, itemCount)
        }

        /** Chấm chỉ trang nằm ngay dưới mô tả: chấm của trang hiện tại dạng viên 24x8. */
        private fun bindDots(
            position: Int,
            count: Int,
        ) {
            val density = itemView.resources.displayMetrics.density
            binding.layoutDots.children.forEachIndexed { index, dot ->
                dot.setBackgroundResource(
                    if (index == position) R.drawable.bg_onboarding_dot_selected else R.drawable.bg_onboarding_dot_idle,
                )
                // View trơn không tự lấy kích thước theo drawable nên đặt chiều rộng ở đây.
                dot.updateLayoutParams { width = ((if (index == position) DOT_SELECTED_DP else DOT_DP) * density).toInt() }
            }
            binding.layoutDots.contentDescription =
                itemView.context.getString(R.string.auth_onboarding_page_indicator, position + 1, count)
        }
    }

    private companion object {
        const val DOT_DP = 8
        const val DOT_SELECTED_DP = 24
        val DIFF =
            object : DiffUtil.ItemCallback<OnboardingSlide>() {
                override fun areItemsTheSame(
                    oldItem: OnboardingSlide,
                    newItem: OnboardingSlide,
                ) = oldItem.titleRes == newItem.titleRes

                override fun areContentsTheSame(
                    oldItem: OnboardingSlide,
                    newItem: OnboardingSlide,
                ) = oldItem == newItem
            }
    }
}
