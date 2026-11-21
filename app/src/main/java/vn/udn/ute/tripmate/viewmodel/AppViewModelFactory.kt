package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.ui.trip.TripViewModel

class AppViewModelFactory(
    private val tripRepository: TripRepository,
    private val userId: Long
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TripViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TripViewModel(
                tripRepository,
                userId
            ) as T
        }

        throw IllegalArgumentException("ViewModel không hợp lệ")
    }
}
