package vn.udn.ute.tripmate.ui.schedule

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentPlaceReviewBinding
import vn.udn.ute.tripmate.model.PlaceReview
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.PlaceReviewAdapter
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Đánh giá địa điểm (K-02, frame 18): 1–5 sao, highlight tags, nhận xét; ghi places/{pid}/reviews/{uid}
 * (mỗi người một đánh giá, gửi lại là sửa). Không ghi ratingAvg/reviewCount ở client.
 */
class PlaceReviewFragment : Fragment() {
    private var _binding: FragmentPlaceReviewBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var placeId: String = ""
    private var selectedRating = DEFAULT_RATING
    private var prefilledFromMyReview = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPlaceReviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        placeId = arguments?.getString(ARG_PLACE_ID).orEmpty()
        selectedRating = savedInstanceState?.getInt(STATE_RATING, DEFAULT_RATING) ?: DEFAULT_RATING
        prefilledFromMyReview = savedInstanceState != null
        if (placeId.isNotEmpty()) viewModel.openPlace(placeId)

        val adapter = PlaceReviewAdapter(::onReviewLongClick)
        binding.rvReviews.layoutManager = LinearLayoutManager(requireContext())
        binding.rvReviews.adapter = adapter

        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        starButtons().forEachIndexed { index, button ->
            button.contentDescription = "${index + 1} sao"
            button.setOnClickListener {
                selectedRating = index + 1
                renderStars()
            }
        }
        renderStars()
        styleHighlightChips()
        binding.edtReviewComment.doAfterTextChanged { binding.tilReviewComment.error = null }
        binding.btnSubmitReview.setOnClickListener { submitReview() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.placeDetail.collect { state ->
                        (state as? UiState.Success)?.data?.let { binding.tvReviewPlaceName.text = it.name }
                    }
                }
                launch { viewModel.reviews.collect { renderReviews(it, adapter) } }
                launch { viewModel.myReview.collect { prefillMyReview(it); notifyIfHidden(it) } }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_RATING, selectedRating)
    }

    override fun onDestroyView() {
        binding.rvReviews.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun renderReviews(
        state: UiState<List<PlaceReview>>,
        adapter: PlaceReviewAdapter,
    ) {
        val list = (state as? UiState.Success)?.data.orEmpty()
        binding.tvRecentReviewsHeader.text = getString(R.string.review_recent_header, list.size)
        binding.rvReviews.isVisible = list.isNotEmpty()
        binding.tvEmptyReviews.isVisible = list.isEmpty() && state !is UiState.Loading
        binding.tvEmptyReviews.text =
            if (state is UiState.Error) state.message else getString(R.string.review_empty)
        adapter.submitList(list)
    }

    /** Nhấn giữ một đánh giá của người khác để báo cáo vi phạm. */
    private fun onReviewLongClick(review: PlaceReview) {
        if (review.uid == session.uid) return
        val reasons = resources.getStringArray(R.array.report_reasons)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.report_title)
            .setItems(reasons) { _, which -> viewModel.reportReview(review.placeId, review.uid, reasons[which]) }
            .setNegativeButton(R.string.report_cancel, null)
            .show()
    }

    private var hiddenNoticeShown = false

    /** Đánh giá của mình bị web admin ẩn: báo lý do và cho phép khiếu nại một lần mỗi lần mở màn hình. */
    private fun notifyIfHidden(review: PlaceReview?) {
        if (review == null || !review.hidden || hiddenNoticeShown) return
        hiddenNoticeShown = true
        val reason = review.hiddenReason.orEmpty().ifBlank { getString(R.string.review_hidden_no_reason) }
        val builder =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.review_hidden_title)
                .setNegativeButton(R.string.report_cancel, null)
        if (review.appeal.isNullOrBlank()) {
            val input = EditText(requireContext()).apply { hint = getString(R.string.review_appeal_hint) }
            builder
                .setMessage(getString(R.string.review_hidden_message, reason))
                .setView(input)
                .setPositiveButton(R.string.review_appeal_send) { _, _ -> viewModel.appealReview(review.placeId, input.text.toString()) }
        } else {
            builder.setMessage(getString(R.string.review_hidden_appealed, reason))
        }
        builder.show()
    }

    /** Đã có đánh giá của mình thì điền sẵn một lần để sửa (ID = uid nên gửi lại là ghi đè). */
    private fun prefillMyReview(review: PlaceReview?) {
        if (review == null || prefilledFromMyReview) return
        prefilledFromMyReview = true
        selectedRating = review.rating.coerceIn(1, 5)
        renderStars()
        binding.edtReviewComment.setText(review.comment)
        highlightChips().forEach { chip -> chip.isChecked = chip.text.toString().trim() in review.highlightTags }
        binding.btnSubmitReview.text = getString(R.string.review_update_button)
    }

    private fun submitReview() {
        if (placeId.isEmpty()) return
        val comment =
            binding.edtReviewComment.text
                ?.toString()
                ?.trim()
                .orEmpty()
        if (comment.isEmpty()) {
            binding.tilReviewComment.error = getString(R.string.review_comment_required)
            return
        }
        if (comment.length > MAX_COMMENT_LENGTH) {
            binding.tilReviewComment.error = getString(R.string.review_comment_max, MAX_COMMENT_LENGTH)
            return
        }
        val tags = highlightChips().filter { it.isChecked }.map { it.text.toString().trim() }.filter { it.isNotEmpty() }
        val user = session.currentUser.value
        viewModel.submitReview(
            placeId = placeId,
            rating = selectedRating,
            highlightTags = tags,
            comment = comment,
            authorName = user?.fullName.orEmpty(),
            authorAvatarUrl = user?.avatarUrl.orEmpty(),
        )
    }

    private fun renderStars() {
        val context = context ?: return
        val active = ContextCompat.getColor(context, R.color.color_primary)
        val inactive = ContextCompat.getColor(context, R.color.color_divider)
        starButtons().forEachIndexed { index, button -> button.setTextColor(if (index < selectedRating) active else inactive) }
    }

    private fun starButtons(): List<MaterialButton> =
        listOf(binding.btnStar1, binding.btnStar2, binding.btnStar3, binding.btnStar4, binding.btnStar5)

    private fun highlightChips(): List<Chip> =
        listOf(
            binding.chipTagScenic,
            binding.chipTagBreezy,
            binding.chipTagEasyAccess,
            binding.chipTagFreeEntry,
            binding.chipTagPhotogenic,
        )

    private fun styleHighlightChips() {
        val context = requireContext()
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val bgColors =
            ColorStateList(
                states,
                intArrayOf(
                    ContextCompat.getColor(context, R.color.color_primary),
                    ContextCompat.getColor(context, R.color.color_bg_screen),
                ),
            )
        val textColors =
            ColorStateList(
                states,
                intArrayOf(
                    ContextCompat.getColor(context, R.color.color_text_on_button_primary),
                    ContextCompat.getColor(context, R.color.color_text_primary),
                ),
            )
        val density = resources.displayMetrics.density
        highlightChips().forEach { chip ->
            chip.chipBackgroundColor = bgColors
            chip.setTextColor(textColors)
            chip.chipStrokeWidth = 0f
            chip.chipCornerRadius = CHIP_RADIUS_DP * density
        }
    }

    private fun showEvent(event: UiEvent) {
        val text =
            when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.WriteFailed -> event.text
            }
        binding.root.showSnackbar(text)
    }

    companion object {
        private const val ARG_PLACE_ID = "arg_place_id"
        private const val STATE_RATING = "state_rating"
        private const val DEFAULT_RATING = 5
        private const val MAX_COMMENT_LENGTH = 1000
        private const val CHIP_RADIUS_DP = 18f

        fun newInstance(placeId: String): PlaceReviewFragment =
            PlaceReviewFragment().apply {
                arguments = Bundle().apply { putString(ARG_PLACE_ID, placeId) }
            }
    }
}
