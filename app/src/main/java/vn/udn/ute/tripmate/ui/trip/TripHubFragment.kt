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

/**
 * Tab 2 của BottomNav (DAC_TA_V7 Mục 3.2): Header + TabLayout + ViewPager2 với 3 tab con trong
 * childFragmentManager. Chưa có chuyến (currentTripId == null) thì hiện layout_state_empty.
 * Màn con mở từ tab (AddPlace, ExpenseDetail...) phải dùng FragmentManager của Activity (Mục 3.3).
 */
class TripHubFragment : Fragment(), TopLevelDestination {

    override val navId: Int = R.id.nav_schedule

    private var _binding: FragmentTripHubBinding? = null
    private val binding get() = _binding!!

    private val session: SessionViewModel by activityViewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    private var tabMediator: TabLayoutMediator? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTripHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.viewPagerHub.adapter = TripHubPagerAdapter(this)
        tabMediator = TabLayoutMediator(binding.tabLayoutHub, binding.viewPagerHub) { tab, position ->
            tab.setText(TripHubPagerAdapter.titleRes(position))
        }.also { it.attach() }
        binding.layoutEmpty.tvEmptyMessage.setText(R.string.state_empty_no_trip)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    session.currentTripId.collect { tripId -> showTripContent(tripId != null) }
                }
                launch {
                    session.currentTrip.collect { trip ->
                        binding.tvTripTitle.text = trip?.title.orEmpty()
                        binding.tvTripDestination.text = trip?.destination.orEmpty()
                    }
                }
            }
        }
    }

    private fun showTripContent(hasTrip: Boolean) {
        binding.layoutHubHeader.isVisible = hasTrip
        binding.tabLayoutHub.isVisible = hasTrip
        binding.viewPagerHub.isVisible = hasTrip
        binding.layoutEmpty.root.isVisible = !hasTrip
    }

    override fun onDestroyView() {
        tabMediator?.detach()
        tabMediator = null
        binding.viewPagerHub.adapter = null // tránh giữ Fragment con sau khi View bị hủy
        _binding = null
        super.onDestroyView()
    }
}
