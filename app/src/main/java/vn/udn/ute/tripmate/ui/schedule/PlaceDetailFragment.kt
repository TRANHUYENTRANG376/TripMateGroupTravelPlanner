package vn.udn.ute.tripmate.ui.schedule

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.repository.RatingSummary
import vn.udn.ute.tripmate.databinding.FragmentPlaceDetailBinding
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.ui.adapter.PlaceImageAdapter
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.text.NumberFormat
import java.util.Locale

/**
 * Chi tiết địa điểm (K-02, frame 17): ảnh imageUrls "1 / N ảnh" (Coil), điểm tính ở client từ đánh giá
 * (gói Spark), yêu thích, chỉ đường bằng google.navigation: (bọc try/catch), thêm vào ngày đang chọn.
 */
class PlaceDetailFragment : Fragment() {
    private var _binding: FragmentPlaceDetailBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var snapHelper: PagerSnapHelper? = null
    private var currentPlace: Place? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPlaceDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val placeId = arguments?.getString(ARG_PLACE_ID).orEmpty()
        if (placeId.isNotEmpty()) viewModel.openPlace(placeId)

        val imageAdapter = PlaceImageAdapter()
        binding.rvPlaceImages.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvPlaceImages.adapter = imageAdapter
        snapHelper = PagerSnapHelper().also { it.attachToRecyclerView(binding.rvPlaceImages) }
        binding.rvPlaceImages.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) updateImageCounter()
                }
            },
        )

        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnShare.setOnClickListener { currentPlace?.let(::sharePlace) }
        binding.btnFavorite.setOnClickListener { currentPlace?.let { viewModel.toggleFavorite(it.id) } }
        binding.cardRatingSummary.setOnClickListener { openReviews() }
        binding.btnOpenReviews.setOnClickListener { openReviews() }
        binding.btnDirections.setOnClickListener { currentPlace?.let(::openNavigation) }
        binding.btnAddToSchedule.setOnClickListener {
            val place = currentPlace ?: return@setOnClickListener
            if (session.currentTripId.value == null) {
                binding.root.showSnackbar(getString(R.string.place_no_trip))
            } else {
                viewModel.bind(session.currentTripId.value)
                if (!viewModel.addPlaceToSelectedDay(place)) {
                    binding.root.showSnackbar(getString(R.string.state_empty_no_trip))
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.placeDetail.collect { renderPlace(it, imageAdapter) } }
                launch { viewModel.placeRating.collect(::renderRating) }
                launch {
                    viewModel.favoriteIds.collect { ids -> renderFavoriteButton(currentPlace?.id in ids) }
                }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onDestroyView() {
        snapHelper?.attachToRecyclerView(null)
        snapHelper = null
        binding.rvPlaceImages.clearOnScrollListeners()
        binding.rvPlaceImages.adapter = null
        super.onDestroyView()
        _binding = null
    }

    private fun renderPlace(
        state: UiState<Place>,
        imageAdapter: PlaceImageAdapter,
    ) {
        val place = (state as? UiState.Success)?.data
        currentPlace = place
        binding.nsvPlaceDetail.isVisible = place != null
        binding.cardPlaceCategory.isVisible = place != null
        binding.layoutPlaceEmpty.isVisible = state is UiState.Empty || state is UiState.Error
        listOf(binding.btnShare, binding.btnFavorite, binding.btnAddToSchedule).forEach { it.isEnabled = place != null }
        binding.btnDirections.isEnabled = place?.let(::hasValidCoordinates) == true
        when {
            place != null -> {
                binding.tvPlaceCategory.text = DailyActivityAdapter.categoryLabel(place.category.name)
                binding.tvPlaceName.text = place.name
                binding.tvPlaceAddress.text = place.address.ifBlank { getString(R.string.place_address_pending) }
                binding.tvOpenHoursValue.text = place.openHours.ifBlank { getString(R.string.place_open_all_day) }
                binding.tvDurationValue.text = formatSuggestedDuration(place.suggestedDurationMin)
                binding.tvTicketPriceValue.text = DailyActivityAdapter.formatCost(place.ticketPrice)
                renderFavoriteButton(place.id in viewModel.favoriteIds.value)
                renderHighlights(place.highlightsNote)
                binding.ivEmptyPlaceImage.isVisible = place.imageUrls.isEmpty()
                if (place.imageUrls.isEmpty()) {
                    binding.ivEmptyPlaceImage.setImageResource(DailyActivityAdapter.categoryThumbRes(place.category.name))
                }
                imageAdapter.submitList(place.imageUrls) { if (_binding != null) updateImageCounter() }
            }
            state is UiState.Error -> {
                binding.tvPlaceEmptyTitle.text = getString(R.string.place_error_title)
                binding.tvPlaceEmptySubtitle.text = state.message
                imageAdapter.submitList(emptyList())
            }
            state is UiState.Empty -> {
                binding.tvPlaceEmptyTitle.text = getString(R.string.place_not_found_title)
                binding.tvPlaceEmptySubtitle.text = getString(R.string.place_not_found_subtitle)
                imageAdapter.submitList(emptyList())
            }
        }
    }

    private fun renderRating(summary: RatingSummary?) {
        val rating = summary ?: return
        binding.tvRatingScore.text = String.format(Locale.US, "%.1f/5", rating.average)
        binding.tvRatingLabel.text = ratingAdjective(rating.count, rating.average)
        val count = NumberFormat.getNumberInstance(VN_LOCALE).format(rating.count)
        binding.tvReviewCount.text =
            when {
                rating.count <= 0 -> getString(R.string.rating_first)
                rating.isPartial -> getString(R.string.rating_recent_count, count)
                else -> getString(R.string.rating_total_count, count)
            }
    }

    private fun renderFavoriteButton(isFavorite: Boolean) {
        val context = context ?: return
        binding.btnFavorite.text = if (isFavorite) "♥" else "♡"
        binding.btnFavorite.backgroundTintList =
            ColorStateList.valueOf(
                if (isFavorite) ContextCompat.getColor(context, R.color.color_primary) else COLOR_OVERLAY_DARK,
            )
        binding.btnFavorite.contentDescription =
            if (isFavorite) getString(R.string.favorite_remove_desc) else getString(R.string.favorite_add_desc)
    }

    private fun renderHighlights(highlightsNote: String) {
        val items = highlightsNote.split("\n", ";", "•").map { it.trim() }.filter { it.isNotEmpty() }
        binding.layoutHighlightsList.removeAllViews()
        binding.layoutHighlightsList.isVisible = items.isNotEmpty()
        binding.tvHighlightsEmpty.isVisible = items.isEmpty()
        val context = requireContext()
        val density = resources.displayMetrics.density
        val primary = ContextCompat.getColor(context, R.color.color_primary)
        val secondary = ContextCompat.getColor(context, R.color.color_text_secondary)
        val body = ContextCompat.getColor(context, R.color.color_text_body)
        items.forEachIndexed { index, note ->
            val isAdvice = note.startsWith("Lưu ý", ignoreCase = true) || note.startsWith("Nên", ignoreCase = true)
            val row =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams =
                        LinearLayout
                            .LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            ).apply { if (index > 0) topMargin = (8 * density).toInt() }
                }
            row.addView(
                TextView(context).apply {
                    text = if (isAdvice) "ⓘ" else "✓"
                    textSize = 14f
                    setTextColor(if (isAdvice) secondary else primary)
                    layoutParams =
                        LinearLayout
                            .LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            ).apply { marginEnd = (8 * density).toInt() }
                },
            )
            row.addView(
                TextView(context).apply {
                    text = note
                    textSize = 13f
                    setTextColor(body)
                    setLineSpacing(3 * density, 1f)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            binding.layoutHighlightsList.addView(row)
        }
    }

    private fun updateImageCounter() {
        val total = binding.rvPlaceImages.adapter?.itemCount ?: 0
        if (total <= 0) {
            binding.tvImageCounter.text = getString(R.string.place_image_counter, 0, 0)
            return
        }
        val layoutManager = binding.rvPlaceImages.layoutManager as? LinearLayoutManager
        val snapped = layoutManager?.let { lm -> snapHelper?.findSnapView(lm)?.let(lm::getPosition) }
        val position = (snapped ?: layoutManager?.findFirstVisibleItemPosition() ?: 0).coerceIn(0, total - 1)
        binding.tvImageCounter.text = getString(R.string.place_image_counter, position + 1, total)
    }

    /** Dẫn đường: google.navigation trong app Google Maps, không có app thì mở Maps URLs trên trình duyệt. */
    private fun openNavigation(place: Place) {
        if (!hasValidCoordinates(place)) {
            Toast.makeText(requireContext(), getString(R.string.place_no_coordinates), Toast.LENGTH_SHORT).show()
            return
        }
        val target = vn.udn.ute.tripmate.utils.MapsDirections.Point(place.latitude, place.longitude)
        if (!vn.udn.ute.tripmate.utils.MapsDirections.navigateTo(requireContext(), target)) {
            Toast.makeText(requireContext(), getString(R.string.place_no_maps_app), Toast.LENGTH_SHORT).show()
        }
    }

    private fun sharePlace(place: Place) {
        val text =
            buildString {
                append(place.name)
                if (place.address.isNotBlank()) append(getString(R.string.share_label_address)).append(place.address)
                if (place.openHours.isNotBlank()) append(getString(R.string.share_label_hours)).append(place.openHours)
                append(getString(R.string.share_label_ticket)).append(DailyActivityAdapter.formatCost(place.ticketPrice))
            }
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, place.name)
                putExtra(Intent.EXTRA_TEXT, text)
            }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), getString(R.string.share_no_app), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openReviews() {
        currentPlace?.let { openTripScreen(PlaceReviewFragment.newInstance(it.id)) }
    }

    private fun showEvent(event: UiEvent) {
        val text =
            when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.WriteFailed -> event.text
            }
        binding.root.showSnackbar(text)
    }

    private fun hasValidCoordinates(place: Place): Boolean =
        place.latitude in -90.0..90.0 &&
            place.longitude in -180.0..180.0 &&
            (place.latitude != 0.0 || place.longitude != 0.0)

    private fun ratingAdjective(
        count: Long,
        average: Double,
    ): String =
        when {
            count <= 0 || average <= 0.0 -> getString(R.string.rating_label_none)
            average >= 4.5 -> getString(R.string.rating_label_excellent)
            average >= 4.0 -> getString(R.string.rating_label_very_good)
            average >= 3.0 -> getString(R.string.rating_label_good)
            else -> getString(R.string.rating_label_normal)
        }

    private fun formatSuggestedDuration(durationMin: Int): String =
        when {
            durationMin <= 0 -> getString(R.string.duration_flexible)
            durationMin < 60 -> getString(R.string.duration_minutes, durationMin)
            durationMin % 60 == 0 -> getString(R.string.duration_hours, durationMin / 60)
            else -> getString(R.string.duration_hours_minutes, durationMin / 60, durationMin % 60)
        }

    companion object {
        private const val ARG_PLACE_ID = "arg_place_id"
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val COLOR_OVERLAY_DARK = 0x73000000
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(placeId: String): PlaceDetailFragment =
            PlaceDetailFragment().apply {
                arguments = Bundle().apply { putString(ARG_PLACE_ID, placeId) }
            }
    }
}
