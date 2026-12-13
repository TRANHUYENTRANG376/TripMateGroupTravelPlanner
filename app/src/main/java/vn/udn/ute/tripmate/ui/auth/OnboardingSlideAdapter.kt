package vn.udn.ute.tripmate.ui.auth

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.udn.ute.tripmate.databinding.ItemOnboardingSlideBinding

data class OnboardingSlide(
    @DrawableRes val iconRes: Int,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int
)

/** Adapter 3 slide của OnboardingFragment (ListAdapter + DiffUtil theo quy tắc chung). */
class OnboardingSlideAdapter :
    ListAdapter<OnboardingSlide, OnboardingSlideAdapter.SlideViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlideViewHolder =
        SlideViewHolder(ItemOnboardingSlideBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: SlideViewHolder, position: Int) = holder.bind(getItem(position))

    class SlideViewHolder(private val binding: ItemOnboardingSlideBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(slide: OnboardingSlide) {
            binding.ivSlideIcon.setImageResource(slide.iconRes)
            binding.tvSlideTitle.setText(slide.titleRes)
            binding.tvSlideBody.setText(slide.bodyRes)
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<OnboardingSlide>() {
            override fun areItemsTheSame(oldItem: OnboardingSlide, newItem: OnboardingSlide) =
                oldItem.titleRes == newItem.titleRes

            override fun areContentsTheSame(oldItem: OnboardingSlide, newItem: OnboardingSlide) =
                oldItem == newItem
        }
    }
}
