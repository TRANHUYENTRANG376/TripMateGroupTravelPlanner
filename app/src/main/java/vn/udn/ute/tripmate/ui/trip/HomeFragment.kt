package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.text.TextWatcher
import android.text.Editable
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentHomeBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.TripAdapter

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var tripViewModel: TripViewModel
    private lateinit var tripAdapter: TripAdapter

    private var textWatcher: TextWatcher? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(
            inflater,
            container,
            false
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        khoiTaoViewModel()
        khoiTaoRecyclerView()
        langNgheTimKiem()
        langNgheDuLieu()
        xuLyNutTaoChuyenDi()
    }

    private fun khoiTaoViewModel() {
        val application =
            requireActivity().application as TripMateApplication

        tripViewModel = ViewModelProvider(
            this,
            application.appViewModelFactory
        )[TripViewModel::class.java]
    }

    private fun khoiTaoRecyclerView() {
        tripAdapter = TripAdapter()

        binding.rvTrips.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = tripAdapter
            setHasFixedSize(true)
        }
    }

    private fun langNgheTimKiem() {
        textWatcher = object : TextWatcher {

            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                tripViewModel.searchTrips(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) = Unit
        }

        binding.edtSearchTrip.addTextChangedListener(textWatcher)
    }

    private fun langNgheDuLieu() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(
                Lifecycle.State.STARTED
            ) {
                tripViewModel.tripsState.collect { state ->

                    when (state) {

                        is UiState.Loading -> {
                            binding.progressHome.visibility = View.VISIBLE
                            binding.rvTrips.visibility = View.GONE
                            binding.layoutEmptyTrips.visibility = View.GONE
                        }

                        is UiState.Success -> {
                            binding.progressHome.visibility = View.GONE
                            binding.layoutEmptyTrips.visibility = View.GONE
                            binding.rvTrips.visibility = View.VISIBLE

                            tripAdapter.submitList(state.data)
                        }

                        is UiState.Empty -> {
                            binding.progressHome.visibility = View.GONE
                            binding.rvTrips.visibility = View.GONE
                            binding.layoutEmptyTrips.visibility = View.VISIBLE

                            tripAdapter.submitList(emptyList())
                        }

                        is UiState.Error -> {
                            binding.progressHome.visibility = View.GONE
                            binding.rvTrips.visibility = View.GONE
                            binding.layoutEmptyTrips.visibility = View.GONE

                            tripAdapter.submitList(emptyList())

                            Toast.makeText(
                                requireContext(),
                                state.message,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    }

    private fun xuLyNutTaoChuyenDi() {
        binding.btnCreateTrip.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    binding.root.parent.let {
                        (it as? ViewGroup)?.id
                            ?: return@setOnClickListener
                    },
                    CreateTripFragment()
                )
                .addToBackStack(null)
                .commit()
        }
    }

    override fun onDestroyView() {
        textWatcher?.let {
            _binding?.edtSearchTrip?.removeTextChangedListener(it)
        }
        textWatcher = null

        binding.rvTrips.adapter = null

        super.onDestroyView()
        _binding = null
    }
}
