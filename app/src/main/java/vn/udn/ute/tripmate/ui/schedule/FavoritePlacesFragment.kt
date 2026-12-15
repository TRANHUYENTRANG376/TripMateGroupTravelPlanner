package vn.udn.ute.tripmate.ui.schedule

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
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentFavoritePlacesBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.FavoritePlaceAdapter
import vn.udn.ute.tripmate.ui.adapter.FavoritePlaceItem
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

/** Địa điểm yêu thích của người đang đăng nhập (K-02, frame 19): users/{uid}/favorites. */
class FavoritePlacesFragment : Fragment() {
    private var _binding: FragmentFavoritePlacesBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentFavoritePlacesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val adapter =
            FavoritePlaceAdapter(
                onToggleFavorite = { item ->
                    viewModel.toggleFavorite(item.place.id)
                    if (item.isFavorite) {
                        binding.root.showSnackbar(
                            getString(R.string.favorite_removed, item.place.name),
                            getString(R.string.action_undo_upper),
                        ) {
                            viewModel.toggleFavorite(item.place.id)
                        }
                    }
                },
                onItemClick = { place -> openTripScreen(PlaceDetailFragment.newInstance(place.id)) },
            )
        binding.rvFavoritePlaces.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFavoritePlaces.adapter = adapter
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(viewModel.favoritePlaces, viewModel.favoriteIds) { state, ids -> state to ids }
                        .collect { (state, ids) ->
                            val items =
                                (state as? UiState.Success)
                                    ?.data
                                    .orEmpty()
                                    .map { FavoritePlaceItem(it, isFavorite = it.id in ids) }
                            binding.rvFavoritePlaces.isVisible = items.isNotEmpty()
                            binding.layoutEmptyFavorites.isVisible = items.isEmpty() && state !is UiState.Loading
                            binding.tvEmptyFavoritesSubtitle.text =
                                if (state is UiState.Error) {
                                    state.message
                                } else {
                                    getString(R.string.favorite_empty_hint)
                                }
                            adapter.submitList(items)
                        }
                }
                launch {
                    viewModel.events.collect { event ->
                        val text =
                            when (event) {
                                is UiEvent.Message -> event.text
                                is UiEvent.WriteFailed -> event.text
                            }
                        binding.root.showSnackbar(text)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        binding.rvFavoritePlaces.adapter = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(): FavoritePlacesFragment = FavoritePlacesFragment()
    }
}
