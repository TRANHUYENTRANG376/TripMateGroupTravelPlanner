package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import coil.transform.CircleCropTransformation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.api.WeatherNow
import vn.udn.ute.tripmate.databinding.FragmentHomeBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.ui.adapter.HomeSuggestionsAdapter
import vn.udn.ute.tripmate.ui.adapter.TripAdapter
import vn.udn.ute.tripmate.ui.adapter.TripCard
import vn.udn.ute.tripmate.ui.member.JoinCodeFragment
import vn.udn.ute.tripmate.ui.member.NotificationsFragment
import vn.udn.ute.tripmate.ui.member.ScanQrFragment
import vn.udn.ute.tripmate.ui.schedule.FavoritePlacesFragment
import vn.udn.ute.tripmate.ui.schedule.PlaceDetailFragment
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.TripStatus
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Frame 09 Trang chủ (DAC_TA_V7 Mục 6, T-07): chuyến của tôi theo thời gian thực, tìm theo tiền tố có
 * debounce 300ms, thời tiết từ WeatherApi theo chuyến đang chọn. Tab 1 của BottomNav.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeFragment :
    Fragment(),
    TopLevelDestination {
    override val navId: Int = R.id.nav_home

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val tripViewModel: TripViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }
    private val prepViewModel: PrepViewModel by viewModels { factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val tripAdapter =
            TripAdapter(
                today = ::today,
                onTripClick = { openDetail(it.trip.id) },
                onScheduleClick = {
                    session.selectTrip(it.trip.id)
                    openTripHubTab()
                },
            )
        val suggestionsAdapter =
            HomeSuggestionsAdapter(
                onSavedClick = { openTripScreen(FavoritePlacesFragment.newInstance()) },
                onPlaceClick = { openTripScreen(PlaceDetailFragment.newInstance(it.id)) },
            )
        binding.rvTrips.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTrips.adapter = ConcatAdapter(tripAdapter, suggestionsAdapter)

        binding.edtSearchTrip.doAfterTextChanged { tripViewModel.searchTrips(it?.toString().orEmpty()) }
        binding.edtSearchTrip.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.layoutHomeHeader.setExpanded(false, true)
        }
        binding.edtSearchTrip.setOnClickListener {
            binding.layoutHomeHeader.setExpanded(false, true)
        }
        binding.btnCreateTrip.setOnClickListener { openTripScreen(CreateTripFragment()) }
        binding.btnJoinTrip.setOnClickListener { openTripScreen(JoinCodeFragment.newInstance()) }
        binding.layoutError.btnRetry.setOnClickListener { tripViewModel.retryTrips() }
        binding.layoutEmptyTrips.btnEmptyJoin.setOnClickListener { openTripScreen(JoinCodeFragment.newInstance()) }
        binding.tvWeatherLine.setOnClickListener { tripViewModel.retryWeather() }
        binding.ivHomeAvatar.setOnClickListener { (requireActivity() as? MainActivity)?.openTab(R.id.nav_profile) }
        binding.btnQuickPrep.setOnClickListener { (requireActivity() as? MainActivity)?.openTab(R.id.nav_prep) }
        binding.btnQuickExpense.setOnClickListener {
            requireActivity().supportFragmentManager.setFragmentResult(
                REQ_KEY_HUB_TAB,
                Bundle().apply { putInt(BUNDLE_HUB_TAB, TripHubPagerAdapter.TAB_EXPENSE) },
            )
            openTripHubTab()
        }
        // Quét xong, ScanQrFragment trả mã về JoinCodeFragment nên mở JoinCode trước rồi mở máy quét.
        binding.btnHomeQr.setOnClickListener {
            openTripScreen(JoinCodeFragment.newInstance())
            openTripScreen(ScanQrFragment.newInstance())
        }
        binding.btnHomeNotify.setOnClickListener { openTripScreen(NotificationsFragment()) }
        binding.btnTripDetail.setOnClickListener { session.currentTripId.value?.let(::openDetail) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(tripViewModel.tripsState, tripViewModel.suggestions) { state, places -> state to places }
                        .collect { (state, places) -> renderTrips(state, places.isNotEmpty()) }
                }
                launch {
                    val wakeTimes =
                        tripViewModel.tripsState
                            .map { state -> (state as? UiState.Success)?.data.orEmpty() }
                            .map { items -> items.filter { it.status != TripStatus.CANCELLED }.map { it.trip } }
                            .distinctUntilChanged()
                            .flatMapLatest { prepViewModel.wakeTimes(it, today()) }
                    combine(tripViewModel.tripsState, tripViewModel.homeMembers, wakeTimes) { state, members, wake ->
                        (state as? UiState.Success)
                            ?.data
                            .orEmpty()
                            .sortedWith(upcomingFirst)
                            .map { TripCard(it, members[it.trip.id].orEmpty(), wake[it.trip.id]) }
                    }.collect(tripAdapter::submitList)
                }
                launch { tripViewModel.suggestions.collect(suggestionsAdapter::submit) }
                launch { session.currentUser.collect { renderUser(it?.fullName, it?.avatarUrl) } }
                launch { session.currentTripId.collect { binding.btnTripDetail.isVisible = it != null } }
                launch { session.currentTrip.collect { tripViewModel.showWeatherFor(it) } }
                launch { tripViewModel.weatherState.collect(::renderWeather) }
            }
        }
    }

    private fun today(): LocalDate = LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))

    private fun openDetail(tripId: String) {
        session.selectTrip(tripId)
        openTripScreen(TripDetailFragment.newInstance(tripId))
    }

    private fun renderUser(
        fullName: String?,
        avatarUrl: String?,
    ) {
        // Gọi tên thân mật (tối đa 2 từ cuối như "Chào Huyền Trang" theo Figma).
        val words = fullName?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
        val name = words.takeLast(2).joinToString(" ")
        binding.tvHomeGreeting.text =
            if (name.isEmpty()) getString(R.string.home_greeting_default) else getString(R.string.home_greeting, name)
        binding.ivHomeAvatar.load(avatarUrl) {
            transformations(CircleCropTransformation())
            placeholder(R.drawable.ic_person)
            error(R.drawable.ic_person)
            fallback(R.drawable.ic_person)
        }
    }

    private fun renderTrips(
        state: UiState<List<TripListItem>>,
        hasPlaceMatches: Boolean = false,
    ) {
        val searching = !binding.edtSearchTrip.text.isNullOrBlank()
        val showPlaceOnly = state is UiState.Empty && searching && hasPlaceMatches
        binding.stateSkeleton.root.isVisible = state is UiState.Loading
        binding.scrollHome.isVisible = state is UiState.Success || showPlaceOnly
        binding.layoutUpcomingHeader.isVisible = state is UiState.Success
        renderEmpty(state is UiState.Empty && !showPlaceOnly)
        binding.layoutError.root.isVisible = state is UiState.Error
        if (state is UiState.Error) binding.layoutError.tvErrorMessage.text = state.message
    }

    /**
     * Danh sách rỗng vì chưa có chuyến thì hiện trạng thái rỗng toàn màn. Rỗng vì tìm không ra thì giữ phần
     * đầu Trang chủ để còn sửa được từ khóa.
     */
    private fun renderEmpty(isEmpty: Boolean) {
        val searching = !binding.edtSearchTrip.text.isNullOrBlank()
        val noTrips = isEmpty && !searching
        binding.layoutHomeHeader.isVisible = !noTrips
        val empty = binding.layoutEmptyTrips
        empty.root.isVisible = isEmpty
        empty.layoutEmptyHeader.isVisible = noTrips
        empty.btnEmptyJoin.isVisible = noTrips
        if (noTrips) {
            empty.bindNoTrip { openTripScreen(CreateTripFragment()) }
        } else {
            empty.tvEmptyMessage.setText(R.string.state_empty_no_match)
            empty.tvEmptyDescription.isVisible = false
            empty.btnEmptyAction.isVisible = false
        }
    }

    /** Chưa có chuyến hoặc chưa có tọa độ nơi lưu trú thì ẩn dòng thời tiết. Mất mạng hiện số đệm kèm giờ cập nhật. */
    private fun renderWeather(state: UiState<WeatherNow>) {
        val trip = session.currentTrip.value
        binding.tvWeatherLine.isVisible = state !is UiState.Empty && trip != null
        val detail =
            when (state) {
                is UiState.Success -> {
                    val weather = state.data
                    val text =
                        getString(R.string.trip_weather_temperature, weather.temperatureC.roundToInt()) +
                            "C " + getString(weatherDescriptionRes(weather.weatherCode))
                    if (weather.isStale) {
                        getString(R.string.trip_weather_updated_at, text, formatTime(weather.fetchedAtMillis))
                    } else {
                        text
                    }
                }
                is UiState.Loading -> getString(R.string.state_loading)
                is UiState.Error -> getString(R.string.trip_weather_unavailable)
                UiState.Empty -> return
            }
        binding.tvWeatherLine.text = getString(R.string.home_weather_line, trip?.destination.orEmpty(), detail)
    }

    private fun formatTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.of(Constants.TIME_ZONE_ID)).format(TIME_FORMAT)

    override fun onDestroyView() {
        binding.rvTrips.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /** Đang diễn ra và sắp đi trước (gần nhất trước), chuyến đã xong hoặc đã hủy xuống cuối. */
        val upcomingFirst: Comparator<TripListItem> =
            compareBy<TripListItem> {
                it.status == TripStatus.COMPLETED || it.status == TripStatus.CANCELLED
            }.thenBy { it.trip.startDate }
    }
}
