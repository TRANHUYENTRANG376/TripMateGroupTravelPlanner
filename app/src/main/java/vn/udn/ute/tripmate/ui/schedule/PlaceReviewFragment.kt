package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.databinding.FragmentPlaceReviewBinding
import vn.udn.ute.tripmate.ui.adapter.PlaceReviewAdapter
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel

class PlaceReviewFragment : Fragment() {

    private var _binding: FragmentPlaceReviewBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ScheduleViewModel
    private lateinit var reviewAdapter: PlaceReviewAdapter

    private var placeId: Long = DEFAULT_PLACE_ID
    private var userId: Long = DEFAULT_USER_ID
    private var selectedRating: Int = DEFAULT_RATING

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlaceReviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        placeId = arguments?.getLong(ARG_PLACE_ID, DEFAULT_PLACE_ID) ?: DEFAULT_PLACE_ID
        userId = arguments?.getLong(ARG_USER_ID, DEFAULT_USER_ID) ?: DEFAULT_USER_ID
        viewModel = ViewModelProvider(requireActivity(), ScheduleViewModel.factory(requireContext()))[ScheduleViewModel::class.java]

        setupViews()
        observeState()
        viewModel.observePlaceReviews(placeId)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvReviews.adapter = null
        _binding = null
    }

    private fun setupViews() {
        reviewAdapter = PlaceReviewAdapter()
        binding.rvReviews.layoutManager = LinearLayoutManager(requireContext())
        binding.rvReviews.adapter = reviewAdapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        val starButtons = starButtons()
        starButtons.forEachIndexed { index, button ->
            button.setOnClickListener {
                selectedRating = index + 1
                renderStars()
            }
        }
        renderStars()

        styleHighlightChips()

        binding.edtReviewComment.doAfterTextChanged {
            binding.tilReviewComment.error = null
        }

        binding.btnSubmitReview.setOnClickListener {
            submitReview()
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.selectedPlace.collect { place ->
                        if (place != null) {
                            binding.tvReviewPlaceName.text = place.name
                        }
                    }
                }
                launch {
                    viewModel.reviews.collect { reviews ->
                        binding.tvRecentReviewsHeader.text = "Đánh giá gần đây (${reviews.size})"
                        val isEmpty = reviews.isEmpty()
                        binding.rvReviews.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        binding.tvEmptyReviews.visibility = if (isEmpty) View.VISIBLE else View.GONE
                        reviewAdapter.submitList(reviews)
                    }
                }
                launch {
                    viewModel.isSubmitting.collect { submitting ->
                        binding.btnSubmitReview.isEnabled = !submitting
                        binding.btnSubmitReview.text =
                            if (submitting) "Đang gửi..." else "Gửi đánh giá"
                    }
                }
                launch {
                    viewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            binding.edtReviewComment.setText("")
                            binding.cgHighlightTags.clearCheck()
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

    private fun submitReview() {
        val comment = binding.edtReviewComment.text?.toString()?.trim().orEmpty()
        if (comment.isEmpty()) {
            binding.tilReviewComment.error = "Vui lòng nhập nhận xét của bạn"
            return
        }
        val selectedTags =
            highlightChips()
                .filter { it.isChecked }
                .map { it.text.toString().trim() }
                .filter { it.isNotEmpty() }
                .joinToString(", ")

        viewModel.addReview(
            placeId = placeId,
            userId = userId,
            rating = selectedRating,
            comment = comment,
            highlightTags = selectedTags
        )
    }

    private fun renderStars() {
        val buttons = starButtons()
        buttons.forEachIndexed { index, button ->
            val isSelected = index < selectedRating
            button.setTextColor(if (isSelected) COLOR_PRIMARY else COLOR_STAR_INACTIVE)
        }
    }

    private fun starButtons(): List<MaterialButton> =
        listOf(
            binding.btnStar1,
            binding.btnStar2,
            binding.btnStar3,
            binding.btnStar4,
            binding.btnStar5
        )

    private fun highlightChips(): List<Chip> =
        listOf(
            binding.chipTagScenic,
            binding.chipTagBreezy,
            binding.chipTagEasyAccess,
            binding.chipTagFreeEntry,
            binding.chipTagPhotogenic
        )

    private fun styleHighlightChips() {
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf()
        val bgColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(COLOR_PRIMARY, 0xFFF2F2F7.toInt())
            )
        val textColors =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF0F172A.toInt())
            )
        for (chip in highlightChips()) {
            chip.chipBackgroundColor = bgColors
            chip.setTextColor(textColors)
            chip.chipStrokeWidth = 0f
            chip.chipCornerRadius = 18f * resources.displayMetrics.density
        }
    }

    companion object {
        private const val ARG_PLACE_ID = "arg_place_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_PLACE_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val DEFAULT_RATING = 5
        private const val COLOR_PRIMARY = 0xFF0F7A63.toInt()
        private const val COLOR_STAR_INACTIVE = 0xFFD1D5DB.toInt()

        fun newInstance(
            placeId: Long,
            userId: Long
        ): PlaceReviewFragment =
            PlaceReviewFragment().apply {
                arguments =
                    bundleOf(
                        ARG_PLACE_ID to placeId,
                        ARG_USER_ID to userId
                    )
            }
    }
}
