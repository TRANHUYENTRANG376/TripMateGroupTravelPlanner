package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentTripDetailBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.applyVisibility
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 13 Chi tiết chuyến đi (DAC_TA_V7 Mục 6): trips theo thời gian thực. "Mở lịch trình" chọn chuyến trong
 * SessionViewModel rồi mở tab TripHub. Chỉ Trưởng nhóm thấy nút Chỉnh sửa (Rules chỉ cho Trưởng nhóm sửa trips).
 */
class TripDetailFragment : Fragment() {

    private var _binding: FragmentTripDetailBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: TripViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val tripId: String get() = requireArguments().getString(BUNDLE_TRIP_ID).orEmpty()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTripDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.bind(tripId)
        binding.layoutEmpty.tvEmptyMessage.setText(R.string.state_empty_default)
        binding.layoutError.btnRetry.setOnClickListener { viewModel.retryTrip() }
        binding.btnOpenSchedule.setOnClickListener {
            session.selectTrip(tripId)
            openTripHubTab()
        }
        binding.btnEditTrip.setOnClickListener { openTripScreen(EditTripFragment.newInstance(tripId)) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.tripState.collect(::render)
            }
        }
    }

    private fun render(state: UiState<TripListItem>) {
        state.applyVisibility(
            content = binding.scrollTripDetail,
            skeleton = binding.layoutSkeleton.root,
            empty = binding.layoutEmpty.root,
            error = binding.layoutError.root
        )
        when (state) {
            is UiState.Error -> binding.layoutError.tvErrorMessage.text = state.message
            is UiState.Success -> bindTrip(state.data)
            else -> Unit
        }
    }

    private fun bindTrip(item: TripListItem) {
        val trip = item.trip
        binding.chipTripStatus.setText(item.status.labelRes())
        binding.tvTripTitle.text = trip.title
        binding.tvTripDestination.text = getString(R.string.trip_item_destination, trip.destination)
        binding.tvTripDates.text =
            getString(R.string.trip_dates_range, trip.startDate.toDisplayDate(), trip.endDate.toDisplayDate())
        binding.tvTripLodging.text = getString(R.string.trip_detail_lodging, trip.lodgingName)
        binding.tvTripMembers.text = getString(R.string.trip_detail_members, trip.memberIds.size)
        binding.tvTripBudget.text = getString(R.string.trip_item_budget, trip.totalBudget.toCurrencyVn())
        binding.tvTripPaceBudget.text = getString(
            R.string.trip_detail_pace_budget, getString(trip.paceLevel.labelRes()), getString(trip.budgetTier.labelRes())
        )
        binding.tvTripCode.text = getString(R.string.trip_item_code, trip.tripCode)
        binding.btnEditTrip.isVisible = trip.createdBy == viewModel.currentUid
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"

        fun newInstance(tripId: String) = TripDetailFragment().apply {
            arguments = Bundle().apply { putString(BUNDLE_TRIP_ID, tripId) }
        }
    }
}
