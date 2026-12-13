package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayoutMediator
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentOnboardingBinding

/** Frame 05 Giới thiệu: ViewPager2 3 slide, không có dữ liệu (DAC_TA_V7 Mục 6). */
class OnboardingFragment : Fragment() {

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!

    private var tabMediator: TabLayoutMediator? = null

    private val slides = listOf(
        OnboardingSlide(R.drawable.ic_nav_calendar, R.string.auth_onboarding_slide1_title, R.string.auth_onboarding_slide1_body),
        OnboardingSlide(R.drawable.ic_person, R.string.auth_onboarding_slide2_title, R.string.auth_onboarding_slide2_body),
        OnboardingSlide(R.drawable.ic_alarm, R.string.auth_onboarding_slide3_title, R.string.auth_onboarding_slide3_body)
    )

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            val isLast = position == slides.lastIndex
            binding.btnNext.setText(if (isLast) R.string.auth_action_get_started else R.string.auth_onboarding_next)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = OnboardingSlideAdapter()
        binding.viewPagerOnboarding.adapter = adapter
        adapter.submitList(slides)
        binding.viewPagerOnboarding.registerOnPageChangeCallback(pageCallback)

        tabMediator = TabLayoutMediator(binding.tabLayoutIndicator, binding.viewPagerOnboarding) { tab, position ->
            tab.contentDescription = getString(R.string.auth_onboarding_page_indicator, position + 1, slides.size)
        }.also { it.attach() }

        binding.btnSkip.setOnClickListener { openAuthScreen(LoginFragment()) }
        binding.btnNext.setOnClickListener {
            val current = binding.viewPagerOnboarding.currentItem
            if (current < slides.lastIndex) {
                binding.viewPagerOnboarding.currentItem = current + 1
            } else {
                openAuthScreen(LoginFragment())
            }
        }
    }

    override fun onDestroyView() {
        binding.viewPagerOnboarding.unregisterOnPageChangeCallback(pageCallback)
        tabMediator?.detach()
        tabMediator = null
        binding.viewPagerOnboarding.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
