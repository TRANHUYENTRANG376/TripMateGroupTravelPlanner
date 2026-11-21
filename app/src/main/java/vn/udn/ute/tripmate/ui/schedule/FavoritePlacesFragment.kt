package vn.udn.ute.tripmate.ui.schedule

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.databinding.FragmentFavoritePlacesBinding
import vn.udn.ute.tripmate.ui.adapter.FavoritePlaceAdapter
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

class FavoritePlacesFragment : Fragment() {

    private var _binding: FragmentFavoritePlacesBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ScheduleViewModel
    private lateinit var favoriteAdapter: FavoritePlaceAdapter

    private var userId: Long = DEFAULT_USER_ID

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFavoritePlacesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        userId = arguments?.getLong(ARG_USER_ID, DEFAULT_USER_ID) ?: DEFAULT_USER_ID
        viewModel = ViewModelProvider(requireActivity(), ScheduleViewModel.factory(requireContext()))[ScheduleViewModel::class.java]

        setupViews()
        observeState()
        viewModel.observeFavoritePlaces(userId)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvFavoritePlaces.adapter = null
        _binding = null
    }

    private fun setupViews() {
        favoriteAdapter =
            FavoritePlaceAdapter(
                onToggleFavorite = { item ->
                    viewModel.toggleFavorite(userId, item.place.placeId)
                }
            )

        binding.rvFavoritePlaces.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFavoritePlaces.adapter = favoriteAdapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.favoritePlaces.collect { favorites ->
                        val isEmpty = favorites.isEmpty()
                        binding.rvFavoritePlaces.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        binding.layoutEmptyFavorites.visibility = if (isEmpty) View.VISIBLE else View.GONE
                        favoriteAdapter.submitList(favorites)
                    }
                }
                launch {
                    viewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeToast()
                        }
                    }
                }
                launch {
                    viewModel.errorMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_USER_ID = 1L

        fun newInstance(userId: Long): FavoritePlacesFragment =
            FavoritePlacesFragment().apply {
                arguments = bundleOf(ARG_USER_ID to userId)
            }
    }
}
