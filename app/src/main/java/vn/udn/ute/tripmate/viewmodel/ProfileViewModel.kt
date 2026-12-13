package vn.udn.ute.tripmate.viewmodel

import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.data.repository.PhoneAlreadyUsedException
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.Constants

class ProfileViewModel(
    private val userRepository: UserRepository,
    private val preferences: SharedPreferences
) : ViewModel() {

    val profile: StateFlow<UiState<UserProfile>> =
        userRepository.observeProfile()
            .map<UserProfile?, UiState<UserProfile>> { it?.let { user -> UiState.Success(user) } ?: UiState.Empty }
            .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    val favoriteCount: StateFlow<Int> =
        userRepository.observeFavoriteCount().catch { emit(0) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), 0)

    private val _isDarkMode = MutableStateFlow(preferences.getBoolean(Constants.PREF_DARK_MODE, false))
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val saved: Flow<Unit> = _saved.asSharedFlow()

    private val _messages = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: Flow<UiEvent> = merge(WriteEvents.events, _messages.asSharedFlow())

    fun setDarkMode(enabled: Boolean) {
        _isDarkMode.value = enabled
        preferences.edit().putBoolean(Constants.PREF_DARK_MODE, enabled).apply()
    }

    fun saveProfile(current: UserProfile, fullName: String, phoneRaw: String?, newAvatar: Uri?) {
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            try {
                if (newAvatar != null && userRepository.uploadAvatar(newAvatar) == null) {
                    _messages.tryEmit(UiEvent.Message(AVATAR_FAILED))
                }
                if (fullName.trim() != current.fullName) userRepository.updateFullName(fullName)
                userRepository.changePhone(current.phoneNumber, phoneRaw)
                _saved.tryEmit(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhoneAlreadyUsedException) {
                _messages.tryEmit(UiEvent.Message(e.message ?: "Số điện thoại đã được sử dụng"))
            } catch (e: Exception) {
                _messages.tryEmit(UiEvent.Message(e.message ?: DEFAULT_ERROR))
            } finally {
                _isSaving.value = false
            }
        }
    }

    companion object {
        const val VERSION_LABEL = "TripMate Android · Phiên bản 1.0.0"
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"
        const val AVATAR_FAILED = "Chưa tải được ảnh, thông tin khác vẫn được lưu"
    }
}
