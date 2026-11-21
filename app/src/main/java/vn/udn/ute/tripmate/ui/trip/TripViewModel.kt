package vn.udn.ute.tripmate.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.model.UiState

@OptIn(FlowPreview::class)
class TripViewModel(
    private val tripRepository: TripRepository,
    private val userId: Long
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    val tripsState = searchQuery
        .debounce(300)
        .flatMapLatest { keyword ->
            if (keyword.isBlank()) {
                tripRepository.getTripsOfUser(userId)
            } else {
                tripRepository.searchTrips(
                    userId,
                    keyword.trim()
                )
            }
        }
        .map { trips ->
            if (trips.isEmpty()) {
                UiState.Empty
            } else {
                UiState.Success(trips)
            }
        }
        .catch { error ->
            emit(
                UiState.Error(
                    error.message ?: "Không thể tải danh sách chuyến đi"
                )
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UiState.Loading
        )

    fun searchTrips(keyword: String) {
        searchQuery.value = keyword
    }
}
