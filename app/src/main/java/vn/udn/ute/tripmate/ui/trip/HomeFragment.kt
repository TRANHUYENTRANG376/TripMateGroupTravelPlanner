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
import androidx.recyclerview.widget.LinearLayoutManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.api.WeatherNow
import vn.udn.ute.tripmate.databinding.FragmentHomeBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.ui.adapter.TripAdapter
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 09 Trang chủ (DAC_TA_V7 Mục 6, T-07): chuyến của tôi theo thời gian thực, tìm theo tiền tố có
 * debounce 300ms, thời tiết từ WeatherApi theo chuyến đang chọn. Tab 1 của BottomNav.
 */
class HomeFragment : Fragment(), TopLevelDestination {

    override val navId: Int = R.id.nav_home

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val tripViewModel: TripViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val tripAdapter = TripAdapter { item ->
            session.selectTrip(item.trip.id)
            openTripScreen(TripDetailFragment.newInstance(item.trip.id))
        }
        binding.rvTrips.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTrips.adapter = tripAdapter

        binding.edtSearchTrip.doAfterTextChanged { tripViewModel.searchTrips(it?.toString().orEmpty()) }
        binding.btnCreateTrip.setOnClickListener { openTripScreen(CreateTripFragment()) }
        binding.layoutError.btnRetry.setOnClickListener { tripViewModel.retryTrips() }
        binding.layoutWeather.setOnClickListener { tripViewModel.retryWeather() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { tripViewModel.tripsState.collect { renderTrips(it, tripAdapter) } }
                launch { session.currentTrip.collect { tripViewModel.showWeatherFor(it) } }
                launch { tripViewModel.weatherState.collect(::renderWeather) }
            }
        }
    }

    private fun renderTrips(state: UiState<List<TripListItem>>, adapter: TripAdapter) {
        binding.progressHome.isVisible = state is UiState.Loading
        binding.rvTrips.isVisible = state is UiState.Success
        binding.layoutEmptyTrips.isVisible = state is UiState.Empty
        binding.layoutError.root.isVisible = state is UiState.Error
        when (state) {
            is UiState.Success -> adapter.submitList(state.data)
            is UiState.Error -> binding.layoutError.tvErrorMessage.text = state.message
            else -> adapter.submitList(emptyList())
        }
    }

    /** Chưa có chuyến hoặc chưa có tọa độ nơi lưu trú thì ẩn ô thời tiết. Mất mạng hiện số đệm kèm giờ cập nhật. */
    private fun renderWeather(state: UiState<WeatherNow>) {
        val trip = session.currentTrip.value
        binding.layoutWeather.isVisible = state !is UiState.Empty && trip != null
        binding.tvWeatherLocation.text = trip?.destination.orEmpty()
        when (state) {
            is UiState.Success -> {
                val weather = state.data
                val description = getString(weatherDescriptionRes(weather.weatherCode))
                binding.tvWeatherTemperature.text =
                    getString(R.string.trip_weather_temperature, weather.temperatureC.roundToInt())
                binding.tvWeatherDescription.text = if (weather.isStale) {
                    getString(R.string.trip_weather_updated_at, description, formatTime(weather.fetchedAtMillis))
                } else {
                    description
                }
            }
            is UiState.Loading -> {
                binding.tvWeatherTemperature.text = ""
                binding.tvWeatherDescription.setText(R.string.state_loading)
            }
            is UiState.Error -> {
                binding.tvWeatherTemperature.text = ""
                binding.tvWeatherDescription.setText(R.string.trip_weather_unavailable)
            }
            UiState.Empty -> Unit
        }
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
    }
}
