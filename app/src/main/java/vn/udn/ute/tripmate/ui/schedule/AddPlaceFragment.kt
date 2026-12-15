package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentAddPlaceBinding
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.PlaceAdapter
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Thêm địa điểm (K-01, K-09, frame 16): tìm theo tiền tố searchKey (debounce, limit 20), lọc loại và điểm đến
 * của chuyến. Chọn thì trả placeId qua Fragment Result trên requireActivity().supportFragmentManager.
 */
class AddPlaceFragment : Fragment() {
    private var _binding: FragmentAddPlaceBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAddPlaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val dayIndex = (arguments?.getInt(ARG_DAY_INDEX, 1) ?: 1).coerceAtLeast(1)
        binding.tvSuggestedHeader.text = getString(R.string.add_place_suggested_header, dayIndex)
        viewModel.setSearchDestination(session.currentTrip.value?.destination)

        val adapter =
            PlaceAdapter(
                onSelectPlace = ::returnPickedPlace,
                onItemClick = { place -> openTripScreen(PlaceDetailFragment.newInstance(place.id)) },
            )
        // Máy tính bảng: lưới 2 cột (values-sw600dp/integers.xml), điện thoại: danh sách 1 cột.
        binding.rvPlaces.layoutManager = GridLayoutManager(requireContext(), resources.getInteger(R.integer.place_list_columns))
        binding.rvPlaces.adapter = adapter

        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.edtSearchPlace.doAfterTextChanged { viewModel.updateSearchQuery(it?.toString().orEmpty()) }
        styleCategoryChips()
        binding.cgPlaceCategories.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.selectCategory(categoryOf(checkedIds.firstOrNull()))
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.searchResults.collect { renderResults(it, adapter) }
            }
        }
    }

    override fun onDestroyView() {
        binding.rvPlaces.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun renderResults(
        state: UiState<List<Place>>,
        adapter: PlaceAdapter,
    ) {
        binding.rvPlaces.isVisible = state is UiState.Success
        binding.layoutEmptyPlaces.isVisible = state is UiState.Empty || state is UiState.Error
        when (state) {
            is UiState.Success -> adapter.submitList(state.data)
            is UiState.Empty -> {
                adapter.submitList(emptyList())
                binding.tvEmptyPlacesTitle.text = getString(R.string.place_not_found_title)
                binding.tvEmptyPlacesSubtitle.text = getString(R.string.add_place_empty_subtitle)
            }
            is UiState.Error -> {
                adapter.submitList(emptyList())
                binding.tvEmptyPlacesTitle.text = getString(R.string.add_place_error_title)
                binding.tvEmptyPlacesSubtitle.text = state.message
            }
            UiState.Loading -> Unit
        }
    }

    private fun categoryOf(chipId: Int?): PlaceCategory? =
        when (chipId) {
            R.id.chipCategorySightseeing -> PlaceCategory.SIGHTSEEING
            R.id.chipCategoryFood -> PlaceCategory.FOOD
            R.id.chipCategoryBeach -> PlaceCategory.BEACH
            R.id.chipCategoryCafe -> PlaceCategory.CAFE
            R.id.chipCategoryHotel -> PlaceCategory.HOTEL
            R.id.chipCategoryNightMarket -> PlaceCategory.NIGHT_MARKET
            else -> null
        }

    private fun styleCategoryChips() {
        val context = requireContext()
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val primary = ContextCompat.getColor(context, R.color.color_primary)
        val bgColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_bg_surface)))
        val textColors =
            ColorStateList(
                states,
                intArrayOf(
                    ContextCompat.getColor(context, R.color.color_text_on_button_primary),
                    ContextCompat.getColor(context, R.color.color_text_primary),
                ),
            )
        val strokeColors = ColorStateList(states, intArrayOf(primary, ContextCompat.getColor(context, R.color.color_divider)))
        val density = resources.displayMetrics.density
        listOf(
            binding.chipCategoryAll,
            binding.chipCategorySightseeing,
            binding.chipCategoryFood,
            binding.chipCategoryBeach,
            binding.chipCategoryCafe,
            binding.chipCategoryHotel,
            binding.chipCategoryNightMarket,
        ).forEach { chip ->
            chip.chipBackgroundColor = bgColors
            chip.setTextColor(textColors)
            chip.chipStrokeColor = strokeColors
            chip.chipStrokeWidth = density
            chip.chipCornerRadius = CHIP_RADIUS_DP * density
        }
    }

    private fun returnPickedPlace(place: Place) {
        requireActivity().supportFragmentManager.setFragmentResult(
            ScheduleViewModel.REQ_KEY_PICK_PLACE,
            Bundle().apply { putString(ScheduleViewModel.BUNDLE_PLACE_ID, place.id) },
        )
        parentFragmentManager.popBackStack()
    }

    companion object {
        private const val ARG_DAY_INDEX = "arg_day_index"
        private const val CHIP_RADIUS_DP = 18f

        fun newInstance(dayIndex: Int): AddPlaceFragment =
            AddPlaceFragment().apply {
                arguments = Bundle().apply { putInt(ARG_DAY_INDEX, dayIndex) }
            }
    }
}
