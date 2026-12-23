package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import vn.udn.ute.tripmate.di.AppContainer
import vn.udn.ute.tripmate.ui.trip.TripViewModel
import vn.udn.ute.tripmate.utils.appPreferences

class AppViewModelFactory(
    private val c: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        when {
            modelClass.isAssignableFrom(SessionViewModel::class.java) ->
                SessionViewModel(c.appContext, c.authRepository, c.tripRepository, c.prepRepository, c.receiptUploadQueue, c.clock)
            modelClass.isAssignableFrom(AuthViewModel::class.java) ->
                AuthViewModel(c.authRepository)
            modelClass.isAssignableFrom(TripViewModel::class.java) ->
                TripViewModel(c.authRepository, c.tripRepository, c.cloudFunctions, c.placeRepository, c.weatherApi, c.clock)
            modelClass.isAssignableFrom(ScheduleViewModel::class.java) ->
                ScheduleViewModel(c.scheduleRepository, c.placeRepository)
            modelClass.isAssignableFrom(MapViewModel::class.java) ->
                MapViewModel(c.scheduleRepository, c.routesApi, c.clock, c.routesDiskCache)
            modelClass.isAssignableFrom(PrepViewModel::class.java) ->
                PrepViewModel(c.prepRepository)
            modelClass.isAssignableFrom(ProfileViewModel::class.java) ->
                ProfileViewModel(c.userRepository, c.appContext.appPreferences(), c.placeRepository)
            modelClass.isAssignableFrom(ExpenseViewModel::class.java) ->
                ExpenseViewModel(c.expenseRepository, c.scheduleRepository, c.receiptUploadQueue)
            modelClass.isAssignableFrom(MemberViewModel::class.java) ->
                MemberViewModel(c.tripMemberDataSource, c.pollRepository)
            modelClass.isAssignableFrom(NoticeViewModel::class.java) ->
                NoticeViewModel(c.noticeDataSource, c.appContext.appPreferences())
            modelClass.isAssignableFrom(SqlStatsViewModel::class.java) ->
                SqlStatsViewModel(c.sqlStatsRepository)
            else -> throw IllegalArgumentException("ViewModel không hợp lệ: ${modelClass.name}")
        } as T
}
