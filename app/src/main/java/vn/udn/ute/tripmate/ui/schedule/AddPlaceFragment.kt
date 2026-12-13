package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.databinding.FragmentAddPlaceBinding
import vn.udn.ute.tripmate.ui.adapter.PlaceAdapter
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

class AddPlaceFragment : Fragment() {

    private var _binding: FragmentAddPlaceBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ScheduleViewModel
    private lateinit var placeAdapter: PlaceAdapter

    private var dayIndex: Int = DEFAULT_DAY_INDEX

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAddPlaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        dayIndex = (arguments?.getInt(ARG_DAY_INDEX, DEFAULT_DAY_INDEX) ?: DEFAULT_DAY_INDEX).coerceAtLeast(1)
        viewModel = ViewModelProvider(requireActivity(), ScheduleViewModel.factory(requireContext()))[ScheduleViewModel::class.java]

        setupViews()
        observePlaces()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvPlaces.adapter = null
        _binding = null
    }

    private fun setupViews() {
        binding.tvSuggestedHeader.text = "Gợi ý phù hợp cho Ngày $dayIndex"

        placeAdapter =
            PlaceAdapter(
                onSelectPlace = { place ->
                    returnPickedPlace(place)
                },
                onItemClick = { place ->
                    returnPickedPlace(place)
                }
            )

        binding.rvPlaces.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPlaces.adapter = placeAdapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.edtSearchPlace.doAfterTextChanged { editable ->
            viewModel.updateSearchQuery(editable?.toString().orEmpty())
        }

        styleCategoryChips()

        binding.cgPlaceCategories.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val category =
                when (checkedId) {
                    R.id.chipCategorySightseeing -> "SIGHTSEEING"
                    R.id.chipCategoryFood -> "FOOD"
                    R.id.chipCategoryBeach -> "BEACH"
                    R.id.chipCategoryCafe -> "CAFE"
                    R.id.chipCategoryHotel -> "HOTEL"
                    R.id.chipCategoryNightMarket -> "NIGHT_MARKET"
                    else -> null
                }
            viewModel.selectCategory(category)
        }
    }

    private fun styleCategoryChips() {
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf()
        val bgColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFF0F7A63.toInt(), 0xFFFFFFFF.toInt())
            )
        val textColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF0F172A.toInt())
            )
        val strokeColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFF0F7A63.toInt(), 0xFFE5E7EB.toInt())
            )

        val chips =
            listOf(
                binding.chipCategoryAll,
                binding.chipCategorySightseeing,
                binding.chipCategoryFood,
                binding.chipCategoryBeach,
                binding.chipCategoryCafe,
                binding.chipCategoryHotel,
                binding.chipCategoryNightMarket
            )
        for (chip: Chip in chips) {
            chip.chipBackgroundColor = bgColors
            chip.setTextColor(textColors)
            chip.chipStrokeColor = strokeColors
            chip.chipStrokeWidth = resources.displayMetrics.density
            chip.chipCornerRadius = 18f * resources.displayMetrics.density
        }
    }

    private fun observePlaces() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.places.collect { places ->
                    val isEmpty = places.isEmpty()
                    binding.rvPlaces.visibility = if (isEmpty) View.GONE else View.VISIBLE
                    binding.layoutEmptyPlaces.visibility = if (isEmpty) View.VISIBLE else View.GONE
                    placeAdapter.submitList(places)
                }
            }
        }
    }

    private fun returnPickedPlace(place: PlacesEntity) {
        requireActivity().supportFragmentManager.setFragmentResult(
            ScheduleViewModel.REQ_KEY_PICK_PLACE,
            bundleOf(ScheduleViewModel.BUNDLE_PLACE_ID to place.placeId)
        )
        parentFragmentManager.popBackStack()
    }

    companion object {
        private const val ARG_DAY_INDEX = "arg_day_index"
        private const val DEFAULT_DAY_INDEX = 1

        fun newInstance(dayIndex: Int): AddPlaceFragment =
            AddPlaceFragment().apply {
                arguments = bundleOf(ARG_DAY_INDEX to dayIndex)
            }
    }
}
