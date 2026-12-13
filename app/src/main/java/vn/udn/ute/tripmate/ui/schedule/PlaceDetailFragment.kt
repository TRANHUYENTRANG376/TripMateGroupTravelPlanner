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
import java.text.NumberFormat
import java.util.Locale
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

class PlaceDetailFragment : Fragment() {

    private var _binding: FragmentPlaceDetailBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ScheduleViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var snapHelper: PagerSnapHelper? = null
    private var currentPlace: Place? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPlaceDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val placeId = arguments?.getString(ARG_PLACE_ID).orEmpty()
        if (placeId.isNotEmpty()) viewModel.openPlace(placeId)

        val imageAdapter = PlaceImageAdapter()
        binding.rvPlaceImages.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvPlaceImages.adapter = imageAdapter
        snapHelper = PagerSnapHelper().also { it.attachToRecyclerView(binding.rvPlaceImages) }
        binding.rvPlaceImages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) updateImageCounter()
            }
        })

        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnShare.setOnClickListener { currentPlace?.let(::sharePlace) }
        binding.btnFavorite.setOnClickListener { currentPlace?.let { viewModel.toggleFavorite(it.id) } }
        binding.cardRatingSummary.setOnClickListener { openReviews() }
        binding.btnOpenReviews.setOnClickListener { openReviews() }
        binding.btnDirections.setOnClickListener { currentPlace?.let(::openNavigation) }
        binding.btnAddToSchedule.setOnClickListener {
            val place = currentPlace ?: return@setOnClickListener
            if (session.currentTripId.value == null) {
                binding.root.showSnackbar("Chưa chọn chuyến đi để thêm địa điểm")
            } else {
                viewModel.bind(session.currentTripId.value)
                viewModel.addPlaceToSelectedDay(place)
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

    private fun renderPlace(state: UiState<Place>, imageAdapter: PlaceImageAdapter) {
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
                binding.tvPlaceAddress.text = place.address.ifBlank { "Đang cập nhật địa chỉ" }
                binding.tvOpenHoursValue.text = place.openHours.ifBlank { "Cả ngày" }
                binding.tvDurationValue.text = formatSuggestedDuration(place.suggestedDurationMin)
                binding.tvTicketPriceValue.text = DailyActivityAdapter.formatCost(place.ticketPrice)
                renderFavoriteButton(place.id in viewModel.favoriteIds.value)
                renderHighlights(place.highlightsNote)
                binding.ivEmptyPlaceImage.isVisible = place.imageUrls.isEmpty()
                imageAdapter.submitList(place.imageUrls) { if (_binding != null) updateImageCounter() }
            }
            state is UiState.Error -> {
                binding.tvPlaceEmptyTitle.text = "Không thể tải địa điểm"
                binding.tvPlaceEmptySubtitle.text = state.message
                imageAdapter.submitList(emptyList())
            }
            state is UiState.Empty -> {
                binding.tvPlaceEmptyTitle.text = "Không tìm thấy địa điểm"
                binding.tvPlaceEmptySubtitle.text = "Địa điểm có thể đã bị gỡ khỏi danh sách"
                imageAdapter.submitList(emptyList())
            }
        }
    }

    private fun renderRating(summary: RatingSummary?) {
        val rating = summary ?: return
        binding.tvRatingScore.text = String.format(Locale.US, "%.1f/5", rating.average)
        binding.tvRatingLabel.text = ratingAdjective(rating.count, rating.average)
        val count = NumberFormat.getNumberInstance(VN_LOCALE).format(rating.count)
        binding.tvReviewCount.text = when {
            rating.count <= 0 -> "Hãy là người đầu tiên đánh giá"
            rating.isPartial -> "Tính từ $count đánh giá gần nhất"
            else -> "Từ $count đánh giá"
        }
    }

    private fun renderFavoriteButton(isFavorite: Boolean) {
        val context = context ?: return
        binding.btnFavorite.text = if (isFavorite) "♥" else "♡"
        binding.btnFavorite.backgroundTintList = ColorStateList.valueOf(
            if (isFavorite) ContextCompat.getColor(context, R.color.color_primary) else COLOR_OVERLAY_DARK
        )
        binding.btnFavorite.contentDescription = if (isFavorite) "Bỏ yêu thích" else "Lưu yêu thích"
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
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = (8 * density).toInt() }
            }
            row.addView(
                TextView(context).apply {
                    text = if (isAdvice) "ⓘ" else "✓"
                    textSize = 14f
                    setTextColor(if (isAdvice) secondary else primary)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (8 * density).toInt() }
                }
            )
            row.addView(
                TextView(context).apply {
                    text = note
                    textSize = 13f
                    setTextColor(body)
                    setLineSpacing(3 * density, 1f)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            binding.layoutHighlightsList.addView(row)
        }
    }

    private fun updateImageCounter() {
        val total = binding.rvPlaceImages.adapter?.itemCount ?: 0
        if (total <= 0) {
            binding.tvImageCounter.text = "0 / 0 ảnh"
            return
        }
        val layoutManager = binding.rvPlaceImages.layoutManager as? LinearLayoutManager
        val snapped = layoutManager?.let { lm -> snapHelper?.findSnapView(lm)?.let(lm::getPosition) }
        val position = (snapped ?: layoutManager?.findFirstVisibleItemPosition() ?: 0).coerceIn(0, total - 1)
        binding.tvImageCounter.text = "${position + 1} / $total ảnh"
    }

    private fun openNavigation(place: Place) {
        if (!hasValidCoordinates(place)) {
            Toast.makeText(requireContext(), "Địa điểm chưa có tọa độ bản đồ", Toast.LENGTH_SHORT).show()
            return
        }
        val navigation = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${place.latitude},${place.longitude}"))
            .setPackage(GOOGLE_MAPS_PACKAGE)
        val geo = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}(${Uri.encode(place.name)})")
        )
        try {
            startActivity(navigation)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(geo)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(requireContext(), "Không tìm thấy ứng dụng bản đồ để chỉ đường", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sharePlace(place: Place) {
        val text = buildString {
            append(place.name)
            if (place.address.isNotBlank()) append("\nĐịa chỉ: ").append(place.address)
            if (place.openHours.isNotBlank()) append("\nGiờ mở cửa: ").append(place.openHours)
            append("\nVé tham quan: ").append(DailyActivityAdapter.formatCost(place.ticketPrice))
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, place.name)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(intent, "Chia sẻ địa điểm"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Không có ứng dụng hỗ trợ chia sẻ", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openReviews() {
        currentPlace?.let { openTripScreen(PlaceReviewFragment.newInstance(it.id)) }
    }

    private fun showEvent(event: UiEvent) {
        val text = when (event) {
            is UiEvent.Message -> event.text
            is UiEvent.WriteFailed -> event.text
        }
        binding.root.showSnackbar(text)
    }

    private fun hasValidCoordinates(place: Place): Boolean =
        place.latitude in -90.0..90.0 && place.longitude in -180.0..180.0 &&
            (place.latitude != 0.0 || place.longitude != 0.0)

    private fun ratingAdjective(count: Long, average: Double): String = when {
        count <= 0 || average <= 0.0 -> "Chưa có đánh giá"
        average >= 4.5 -> "Tuyệt vời"
        average >= 4.0 -> "Rất tốt"
        average >= 3.0 -> "Khá tốt"
        else -> "Bình thường"
    }

    private fun formatSuggestedDuration(durationMin: Int): String = when {
        durationMin <= 0 -> "Linh hoạt"
        durationMin < 60 -> "Khoảng $durationMin phút"
        durationMin % 60 == 0 -> "Khoảng ${durationMin / 60} giờ"
        else -> "Khoảng ${durationMin / 60}g ${durationMin % 60}p"
    }

    companion object {
        private const val ARG_PLACE_ID = "arg_place_id"
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val COLOR_OVERLAY_DARK = 0x73000000
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(placeId: String): PlaceDetailFragment = PlaceDetailFragment().apply {
            arguments = Bundle().apply { putString(ARG_PLACE_ID, placeId) }
        }
    }
}
