package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentTripHubBinding
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

const val REQ_KEY_HUB_TAB = "REQ_KEY_HUB_TAB"
const val BUNDLE_HUB_TAB = "BUNDLE_HUB_TAB"

/**
 * Tab 2 của BottomNav (DAC_TA_V7 Mục 3.2): Header + TabLayout + ViewPager2 với 3 tab con trong
 * childFragmentManager. Chưa có chuyến (currentTripId == null) thì hiện layout_state_empty.
 * Màn con mở từ tab (AddPlace, ExpenseDetail...) phải dùng FragmentManager của Activity (Mục 3.3).
 */
class TripHubFragment :
    Fragment(),
    TopLevelDestination {
    override val navId: Int = R.id.nav_schedule

    private var _binding: FragmentTripHubBinding? = null
    private val binding get() = _binding!!

    private val session: SessionViewModel by activityViewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    private var tabMediator: TabLayoutMediator? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTripHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.viewPagerHub.adapter = TripHubPagerAdapter(this)
        tabMediator =
            TabLayoutMediator(binding.tabLayoutHub, binding.viewPagerHub) { tab, position ->
                tab.setText(TripHubPagerAdapter.titleRes(position))
            }.also { it.attach() }
        binding.layoutEmpty.bindNoTrip { openTripScreen(CreateTripFragment()) }
        binding.btnHubBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnHubAdd.setOnClickListener {
            (childFragmentManager.findFragmentByTag("f${binding.viewPagerHub.currentItem}") as? HubAddAction)?.onHubAdd()
        }
        binding.viewPagerHub.registerOnPageChangeCallback(pageCallback)

        // Trang chủ chọn sẵn tab (lối tắt Chi tiêu).
        requireActivity().supportFragmentManager.setFragmentResultListener(REQ_KEY_HUB_TAB, viewLifecycleOwner) { _, result ->
            binding.viewPagerHub.setCurrentItem(result.getInt(BUNDLE_HUB_TAB), false)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    session.currentTripId.collect { tripId -> showTripContent(tripId != null) }
                }
                launch {
                    session.currentTrip.collect { trip ->
                        binding.tvTripTitle.text = trip?.title.orEmpty()
                        renderSubtitle()
                    }
                }
            }
        }
    }

    private val pageCallback =
        object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (_binding != null) renderSubtitle()
            }
        }

    /** Dòng phụ theo Figma: tab Lịch trình "15/07 – 19/07 · 4 thành viên", tab Chi tiêu "Ngân sách nhóm · 4 thành viên". */
    private fun renderSubtitle() {
        val trip = session.currentTrip.value ?: return
        val members = trip.memberIds.size
        binding.tvTripDestination.text =
            if (binding.viewPagerHub.currentItem == 1) {
                getString(R.string.hub_subtitle_budget, members)
            } else {
                val fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM")
                getString(R.string.hub_subtitle_dates, trip.startDate.format(fmt), trip.endDate.format(fmt), members)
            }
    }

    private fun showTripContent(hasTrip: Boolean) {
        binding.layoutHubHeader.isVisible = hasTrip
        binding.tabLayoutHub.isVisible = hasTrip
        binding.viewPagerHub.isVisible = hasTrip
        binding.layoutEmpty.root.isVisible = !hasTrip
    }

    override fun onDestroyView() {
        binding.viewPagerHub.unregisterOnPageChangeCallback(pageCallback)
        tabMediator?.detach()
        tabMediator = null
        binding.viewPagerHub.adapter = null // tránh giữ Fragment con sau khi View bị hủy
        _binding = null
        super.onDestroyView()
    }
}
