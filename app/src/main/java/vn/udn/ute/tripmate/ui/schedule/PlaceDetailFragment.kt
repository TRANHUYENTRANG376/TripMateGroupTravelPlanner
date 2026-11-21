package vn.udn.ute.tripmate.ui.schedule

import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.PlaceImagesEntity
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.data.local.repository.PlaceRepository
import vn.udn.ute.tripmate.databinding.FragmentPlaceDetailBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DailyActivityAdapter
import vn.udn.ute.tripmate.ui.adapter.PlaceImageAdapter
import vn.udn.ute.tripmate.viewmodel.ScheduleViewModel
import java.text.NumberFormat
import java.util.Locale

class PlaceDetailFragment : Fragment() {

    private var _binding: FragmentPlaceDetailBinding? = null
    private val binding get() = _binding!!

    private lateinit var detailViewModel: PlaceDetailViewModel
    private lateinit var scheduleViewModel: ScheduleViewModel
    private lateinit var imageAdapter: PlaceImageAdapter

    private var pagerSnapHelper: PagerSnapHelper? = null
    private var imageScrollListener: RecyclerView.OnScrollListener? = null
    private var currentPlace: PlacesEntity? = null

    private var placeId: Long = DEFAULT_PLACE_ID
    private var tripId: Long = DEFAULT_TRIP_ID
    private var userId: Long = DEFAULT_USER_ID

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlaceDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        placeId = arguments?.getLong(ARG_PLACE_ID, DEFAULT_PLACE_ID) ?: DEFAULT_PLACE_ID
        tripId = arguments?.getLong(ARG_TRIP_ID, DEFAULT_TRIP_ID) ?: DEFAULT_TRIP_ID
        userId = arguments?.getLong(ARG_USER_ID, DEFAULT_USER_ID) ?: DEFAULT_USER_ID

        detailViewModel =
            ViewModelProvider(
                this,
                PlaceDetailViewModel.factory(requireContext())
            )[PlaceDetailViewModel::class.java]
        scheduleViewModel =
            ViewModelProvider(
                requireActivity(),
                ScheduleViewModel.factory(requireContext())
            )[ScheduleViewModel::class.java]

        setupViews()
        observeState()
        detailViewModel.observePlaceDetail(placeId, userId)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        imageScrollListener?.let { binding.rvPlaceImages.removeOnScrollListener(it) }
        imageScrollListener = null
        pagerSnapHelper?.attachToRecyclerView(null)
        pagerSnapHelper = null
        binding.rvPlaceImages.adapter = null
        _binding = null
    }

    private fun setupViews() {
        imageAdapter = PlaceImageAdapter()
        val layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvPlaceImages.layoutManager = layoutManager
        binding.rvPlaceImages.adapter = imageAdapter

        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(binding.rvPlaceImages)
        pagerSnapHelper = snapHelper

        val scrollListener =
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int
                ) {
                    updateImageCounter()
                }

                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        updateImageCounter()
                    }
                }
            }
        binding.rvPlaceImages.addOnScrollListener(scrollListener)
        imageScrollListener = scrollListener

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnShare.setOnClickListener {
            shareCurrentPlace()
        }

        binding.btnFavorite.setOnClickListener {
            detailViewModel.toggleFavorite(userId, placeId)
        }

        binding.cardRatingSummary.setOnClickListener {
            openPlaceReviews()
        }

        binding.btnOpenReviews.setOnClickListener {
            openPlaceReviews()
        }

        binding.btnDirections.setOnClickListener {
            openGoogleMapsForPlace()
        }

        binding.btnAddToSchedule.setOnClickListener {
            if (tripId <= 0L) {
                Toast.makeText(requireContext(), "Chưa chọn chuyến đi để thêm địa điểm", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            scheduleViewModel.addPlaceToSelectedDay(tripId, placeId)
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    detailViewModel.uiState.collect { state ->
                        renderUiState(state)
                    }
                }
                launch {
                    detailViewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            detailViewModel.consumeToast()
                        }
                    }
                }
                launch {
                    detailViewModel.errorMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            detailViewModel.consumeError()
                        }
                    }
                }
                launch {
                    scheduleViewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            scheduleViewModel.consumeToast()
                        }
                    }
                }
                launch {
                    scheduleViewModel.errorMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            scheduleViewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    private fun renderUiState(state: UiState<PlaceDetailData>) {
        when (state) {
            is UiState.Loading -> {
                binding.layoutPlaceEmpty.visibility = View.GONE
            }
            is UiState.Empty -> {
                currentPlace = null
                binding.nsvPlaceDetail.visibility = View.GONE
                binding.layoutPlaceEmpty.visibility = View.VISIBLE
                binding.cardPlaceCategory.visibility = View.GONE
                binding.btnDirections.isEnabled = false
                binding.btnAddToSchedule.isEnabled = false
                binding.btnFavorite.isEnabled = false
                binding.btnShare.isEnabled = false
                imageAdapter.submitList(emptyList()) {
                    if (_binding != null) {
                        updateImageCounter()
                    }
                }
            }
            is UiState.Error -> {
                currentPlace = null
                binding.nsvPlaceDetail.visibility = View.GONE
                binding.layoutPlaceEmpty.visibility = View.VISIBLE
                binding.tvPlaceEmptyTitle.text = "Không thể tải địa điểm"
                binding.tvPlaceEmptySubtitle.text = state.message
                binding.cardPlaceCategory.visibility = View.GONE
                binding.btnDirections.isEnabled = false
                binding.btnAddToSchedule.isEnabled = false
            }
            is UiState.Success -> {
                val data = state.data
                currentPlace = data.place
                binding.nsvPlaceDetail.visibility = View.VISIBLE
                binding.layoutPlaceEmpty.visibility = View.GONE
                binding.cardPlaceCategory.visibility = View.VISIBLE
                binding.btnFavorite.isEnabled = true
                binding.btnShare.isEnabled = true
                binding.btnAddToSchedule.isEnabled = true
                renderPlaceDetails(data.place, data.isFavorite)
                renderPlaceImages(data.images)
            }
        }
    }

    private fun renderPlaceDetails(
        place: PlacesEntity,
        isFavorite: Boolean
    ) {
        binding.tvPlaceCategory.text = DailyActivityAdapter.categoryLabel(place.category)
        binding.tvPlaceName.text = place.name
        binding.tvPlaceAddress.text = place.address.ifBlank { "Đang cập nhật địa chỉ" }

        binding.tvRatingScore.text = String.format(Locale.US, "%.1f/5", place.ratingAvg)
        binding.tvRatingLabel.text = ratingAdjective(place.ratingAvg)
        binding.tvReviewCount.text =
            if (place.reviewCount > 0) {
                val formattedCount = NumberFormat.getNumberInstance(VN_LOCALE).format(place.reviewCount)
                "Từ $formattedCount đánh giá đã xác thực"
            } else {
                "Hãy là người đầu tiên đánh giá"
            }

        binding.tvOpenHoursValue.text = place.openHours.ifBlank { "Cả ngày" }
        binding.tvDurationValue.text = formatSuggestedDuration(place.suggestedDurationMin)
        binding.tvTicketPriceValue.text = DailyActivityAdapter.formatCost(place.ticketPrice)
        binding.btnDirections.isEnabled = hasValidCoordinates(place)

        renderFavoriteButton(isFavorite)
        renderHighlights(place.highlightsNote)
    }

    private fun renderFavoriteButton(isFavorite: Boolean) {
        binding.btnFavorite.text = if (isFavorite) "♥" else "♡"
        binding.btnFavorite.backgroundTintList =
            ColorStateList.valueOf(if (isFavorite) COLOR_PRIMARY else COLOR_OVERLAY_DARK)
        binding.btnFavorite.contentDescription =
            if (isFavorite) "Bỏ yêu thích" else "Lưu yêu thích"
    }

    private fun renderPlaceImages(images: List<PlaceImagesEntity>) {
        binding.ivEmptyPlaceImage.visibility = if (images.isEmpty()) View.VISIBLE else View.GONE
        imageAdapter.submitList(images) {
            if (_binding != null) {
                updateImageCounter()
            }
        }
        updateImageCounter(images.size)
    }

    private fun renderHighlights(highlightsNote: String) {
        val items =
            highlightsNote
                .split("\n", ";", "•")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        binding.layoutHighlightsList.removeAllViews()
        if (items.isEmpty()) {
            binding.layoutHighlightsList.visibility = View.GONE
            binding.tvHighlightsEmpty.visibility = View.VISIBLE
            return
        }

        binding.layoutHighlightsList.visibility = View.VISIBLE
        binding.tvHighlightsEmpty.visibility = View.GONE

        val density = resources.displayMetrics.density
        val context = requireContext()

        items.forEachIndexed { index, note ->
            val row =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams =
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (index > 0) {
                                topMargin = (8 * density).toInt()
                            }
                        }
                }

            val isAdviceNote =
                note.startsWith("Lưu ý", ignoreCase = true) ||
                    note.startsWith("Nên", ignoreCase = true)

            val bulletView =
                TextView(context).apply {
                    text = if (isAdviceNote) "ⓘ" else "✓"
                    textSize = 14f
                    setTextColor(if (isAdviceNote) COLOR_TEXT_SECONDARY else COLOR_PRIMARY)
                    layoutParams =
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = (8 * density).toInt()
                        }
                }

            val textView =
                TextView(context).apply {
                    text = note
                    textSize = 13f
                    setTextColor(COLOR_TEXT_BODY)
                    setLineSpacing(3 * density, 1f)
                    layoutParams =
                        LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                }

            row.addView(bulletView)
            row.addView(textView)
            binding.layoutHighlightsList.addView(row)
        }
    }

    private fun updateImageCounter(explicitTotal: Int? = null) {
        val totalCount = explicitTotal ?: imageAdapter.itemCount
        if (totalCount <= 0) {
            binding.tvImageCounter.text = "0 / 0 ảnh"
            return
        }
        val layoutManager = binding.rvPlaceImages.layoutManager as? LinearLayoutManager
        val snappedPosition =
            if (layoutManager != null) {
                val snappedView = pagerSnapHelper?.findSnapView(layoutManager)
                val snapPos =
                    if (snappedView != null) {
                        layoutManager.getPosition(snappedView)
                    } else {
                        RecyclerView.NO_POSITION
                    }
                when {
                    snapPos != RecyclerView.NO_POSITION -> snapPos
                    layoutManager.findFirstCompletelyVisibleItemPosition() != RecyclerView.NO_POSITION ->
                        layoutManager.findFirstCompletelyVisibleItemPosition()
                    layoutManager.findFirstVisibleItemPosition() != RecyclerView.NO_POSITION ->
                        layoutManager.findFirstVisibleItemPosition()
                    else -> 0
                }
            } else {
                0
            }
        val safePosition = snappedPosition.coerceIn(0, totalCount - 1)
        binding.tvImageCounter.text = "${safePosition + 1} / $totalCount ảnh"
    }

    private fun openGoogleMapsForPlace() {
        val place = currentPlace
        if (place == null || !hasValidCoordinates(place)) {
            Toast.makeText(requireContext(), "Địa điểm chưa có tọa độ bản đồ", Toast.LENGTH_SHORT).show()
            return
        }
        val uri =
            Uri.parse(
                "geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}(${Uri.encode(place.name)})"
            )
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                requireContext(),
                "Không tìm thấy ứng dụng bản đồ để chỉ đường",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun shareCurrentPlace() {
        val place = currentPlace ?: return
        val shareText =
            buildString {
                append(place.name)
                if (place.address.isNotBlank()) {
                    append("\nĐịa chỉ: ")
                    append(place.address)
                }
                if (place.openHours.isNotBlank()) {
                    append("\nGiờ mở cửa: ")
                    append(place.openHours)
                }
                append("\nVé tham quan: ")
                append(DailyActivityAdapter.formatCost(place.ticketPrice))
            }
        val shareIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, place.name)
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
        try {
            startActivity(Intent.createChooser(shareIntent, "Chia sẻ địa điểm"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Không có ứng dụng hỗ trợ chia sẻ", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openPlaceReviews() {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, PlaceReviewFragment.newInstance(placeId, userId))
            addToBackStack(null)
        }
    }

    private fun hasValidCoordinates(place: PlacesEntity): Boolean =
        place.latitude in -90.0..90.0 &&
            place.longitude in -180.0..180.0 &&
            (place.latitude != 0.0 || place.longitude != 0.0)

    private fun ratingAdjective(ratingAvg: Double): String =
        when {
            ratingAvg >= 4.5 -> "Tuyệt vời"
            ratingAvg >= 4.0 -> "Rất tốt"
            ratingAvg >= 3.0 -> "Khá tốt"
            ratingAvg > 0.0 -> "Bình thường"
            else -> "Chưa có đánh giá"
        }

    private fun formatSuggestedDuration(durationMin: Int): String =
        when {
            durationMin <= 0 -> "Linh hoạt"
            durationMin < 60 -> "Khoảng $durationMin phút"
            durationMin % 60 == 0 -> "Khoảng ${durationMin / 60} giờ"
            else -> "Khoảng ${durationMin / 60}g ${durationMin % 60}p"
        }

    private inline fun FragmentManager.commit(body: FragmentTransaction.() -> Unit) {
        val transaction = beginTransaction()
        transaction.body()
        transaction.commit()
    }

    data class PlaceDetailData(
        val place: PlacesEntity,
        val images: List<PlaceImagesEntity>,
        val isFavorite: Boolean
    )

    class PlaceDetailViewModel(
        private val placeRepository: PlaceRepository
    ) : ViewModel() {

        private val _uiState = MutableStateFlow<UiState<PlaceDetailData>>(UiState.Loading)
        val uiState: StateFlow<UiState<PlaceDetailData>> = _uiState.asStateFlow()

        private val _toastMessage = MutableStateFlow<String?>(null)
        val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

        private val _errorMessage = MutableStateFlow<String?>(null)
        val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

        private var observeJob: Job? = null

        fun observePlaceDetail(
            placeId: Long,
            userId: Long
        ) {
            if (placeId <= 0L || userId <= 0L) {
                _uiState.value = UiState.Empty
                return
            }
            observeJob?.cancel()
            _uiState.value = UiState.Loading
            observeJob =
                viewModelScope.launch {
                    combine(
                        placeRepository.observePlaceById(placeId),
                        placeRepository.observeImagesByPlace(placeId),
                        placeRepository.observeIsFavorite(userId, placeId)
                    ) { place, images, isFavorite ->
                        if (place == null) {
                            UiState.Empty
                        } else {
                            UiState.Success(
                                PlaceDetailData(
                                    place = place,
                                    images = images,
                                    isFavorite = isFavorite
                                )
                            )
                        }
                    }
                        .catch { throwable ->
                            _uiState.value = UiState.Error(throwable.message ?: DEFAULT_ERROR)
                        }
                        .collect { state ->
                            _uiState.value = state
                        }
                }
        }

        fun toggleFavorite(
            userId: Long,
            placeId: Long
        ) {
            if (userId <= 0L || placeId <= 0L) return
            viewModelScope.launch {
                try {
                    val isNowFavorite = placeRepository.toggleFavorite(userId, placeId)
                    _toastMessage.value =
                        if (isNowFavorite) {
                            "Đã lưu vào địa điểm yêu thích"
                        } else {
                            "Đã bỏ khỏi địa điểm yêu thích"
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _errorMessage.value = e.message ?: DEFAULT_ERROR
                }
            }
        }

        fun consumeToast() {
            _toastMessage.value = null
        }

        fun consumeError() {
            _errorMessage.value = null
        }

        class Factory(
            private val placeRepository: PlaceRepository
        ) : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(PlaceDetailViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return PlaceDetailViewModel(placeRepository) as T
            }
        }

        companion object {
            private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"

            fun factory(context: Context): ViewModelProvider.Factory {
                val database = DatabaseProvider.getDatabase(context.applicationContext)
                return Factory(PlaceRepository(database))
            }
        }
    }

    companion object {
        private const val ARG_PLACE_ID = "arg_place_id"
        private const val ARG_TRIP_ID = "arg_trip_id"
        private const val ARG_USER_ID = "arg_user_id"
        private const val DEFAULT_PLACE_ID = 1L
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
        private const val COLOR_PRIMARY = 0xFF0F7A63.toInt()
        private const val COLOR_OVERLAY_DARK = 0x73000000
        private const val COLOR_TEXT_BODY = 0xFF1E293B.toInt()
        private const val COLOR_TEXT_SECONDARY = 0xFF6B7280.toInt()
        private val VN_LOCALE: Locale = Locale.forLanguageTag("vi-VN")

        fun newInstance(
            placeId: Long,
            tripId: Long = DEFAULT_TRIP_ID,
            userId: Long = DEFAULT_USER_ID
        ): PlaceDetailFragment =
            PlaceDetailFragment().apply {
                arguments =
                    bundleOf(
                        ARG_PLACE_ID to placeId,
                        ARG_TRIP_ID to tripId,
                        ARG_USER_ID to userId
                    )
            }
    }
}
