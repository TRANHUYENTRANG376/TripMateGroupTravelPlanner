package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import vn.udn.ute.tripmate.di.AppContainer
import vn.udn.ute.tripmate.ui.trip.TripViewModel
import vn.udn.ute.tripmate.utils.appPreferences

class AppViewModelFactory(private val c: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(SessionViewModel::class.java) ->
            SessionViewModel(c.appContext, c.authRepository, c.tripRepository, c.prepRepository, c.clock)
        modelClass.isAssignableFrom(AuthViewModel::class.java) ->
            AuthViewModel(c.authRepository)
        modelClass.isAssignableFrom(TripViewModel::class.java) ->
            TripViewModel(c.authRepository, c.tripRepository, c.cloudFunctions, c.weatherApi, c.clock)
        // Khuyên (Đợt C):
        modelClass.isAssignableFrom(ScheduleViewModel::class.java) ->
            ScheduleViewModel(c.scheduleRepository, c.placeRepository)
        modelClass.isAssignableFrom(MapViewModel::class.java) ->
            MapViewModel(c.scheduleRepository, c.routesApi, c.clock)
        modelClass.isAssignableFrom(PrepViewModel::class.java) ->
            PrepViewModel(c.prepRepository)
        modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
            ProfileViewModel(c.userRepository, c.appContext.appPreferences())
        // Hiền thêm: ExpenseViewModel, MemberViewModel.
        else -> throw IllegalArgumentException("ViewModel không hợp lệ: ${modelClass.name}")
    } as T
}
