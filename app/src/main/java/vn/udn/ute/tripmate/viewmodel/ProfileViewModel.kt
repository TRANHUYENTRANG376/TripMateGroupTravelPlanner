package vn.udn.ute.tripmate.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.UsersEntity
import vn.udn.ute.tripmate.data.repository.DemoAccountItem
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.model.UiState

data class ProfileSummary(
    val user: UsersEntity,
    val tripCount: Int,
    val favoriteCount: Int,
    val reviewCount: Int,
    val roleLabel: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(
    private val userRepository: UserRepository
) : ViewModel() {

    private val _currentUserId = MutableStateFlow(userRepository.getCurrentUserId())
    val currentUserId: StateFlow<Long> = _currentUserId.asStateFlow()

    private val _profileState = MutableStateFlow<UiState<ProfileSummary>>(UiState.Loading)
    val profileState: StateFlow<UiState<ProfileSummary>> = _profileState.asStateFlow()

    private val _demoAccounts = MutableStateFlow<List<DemoAccountItem>>(emptyList())
    val demoAccounts: StateFlow<List<DemoAccountItem>> = _demoAccounts.asStateFlow()

    private val _isDarkMode = MutableStateFlow(userRepository.isDarkModeEnabled())
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    private val _isPushNotificationEnabled =
        MutableStateFlow(userRepository.isPushNotificationEnabled())
    val isPushNotificationEnabled: StateFlow<Boolean> = _isPushNotificationEnabled.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _saveSuccess = MutableStateFlow(false)
    val saveSuccess: StateFlow<Boolean> = _saveSuccess.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var hasExplicitLogout = false

    init {
        viewModelScope.launch {
            _currentUserId
                .flatMapLatest { userId ->
                    if (userId <= 0L) {
                        flowOf(UiState.Empty)
                    } else {
                        combine(
                            userRepository.observeUserById(userId),
                            userRepository.observeTripCount(userId),
                            userRepository.observeFavoriteCount(userId),
                            userRepository.observeReviewCount(userId),
                            userRepository.observeMembershipsByUser(userId)
                        ) { user, tripCount, favoriteCount, reviewCount, memberships ->
                            if (user == null) {
                                UiState.Empty
                            } else {
                                UiState.Success(
                                    ProfileSummary(
                                        user = user,
                                        tripCount = tripCount,
                                        favoriteCount = favoriteCount,
                                        reviewCount = reviewCount,
                                        roleLabel = UserRepository.formatMemberRole(memberships.firstOrNull())
                                    )
                                )
                            }
                        }
                    }
                }
                .catch { throwable ->
                    _profileState.value = UiState.Error(throwable.message ?: DEFAULT_ERROR)
                }
                .collect { state ->
                    _profileState.value = state
                }
        }

        viewModelScope.launch {
            _currentUserId
                .flatMapLatest { activeId ->
                    userRepository.observeDemoAccounts(activeId)
                }
                .catch { throwable ->
                    _errorMessage.value = throwable.message ?: DEFAULT_ERROR
                }
                .collect { accounts ->
                    _demoAccounts.value = accounts
                    if (_currentUserId.value <= 0L && !hasExplicitLogout && accounts.isNotEmpty()) {
                        val firstUser = accounts.first().user
                        userRepository.switchCurrentUser(firstUser)
                        _currentUserId.value = firstUser.userId
                    }
                }
        }
    }

    fun ensureActiveUser(explicitUserId: Long = -1L) {
        if (explicitUserId > 0L) {
            hasExplicitLogout = false
            if (_currentUserId.value != explicitUserId) {
                _currentUserId.value = explicitUserId
            }
            return
        }
        val storedId = userRepository.getCurrentUserId()
        if (storedId > 0L) {
            hasExplicitLogout = false
            if (_currentUserId.value != storedId) {
                _currentUserId.value = storedId
            }
        }
    }

    fun updateProfile(
        fullName: String,
        phoneNumber: String,
        avatarPath: String?
    ) {
        val activeUserId = _currentUserId.value
        if (activeUserId <= 0L) {
            _errorMessage.value = "Chưa có tài khoản đang hoạt động"
            return
        }
        val cleanName = fullName.trim().replace(Regex("\\s+"), " ")
        if (cleanName.length < MIN_NAME_LENGTH) {
            _errorMessage.value = "Vui lòng nhập họ và tên hợp lệ"
            return
        }
        val normalizedPhone = UserRepository.normalizePhoneNumber(phoneNumber)
        if (!UserRepository.isValidPhoneNumber(normalizedPhone)) {
            _errorMessage.value = "Số điện thoại không hợp lệ (gồm 9–11 chữ số, bắt đầu bằng 0 hoặc +84)"
            return
        }
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            try {
                userRepository.updateProfile(
                    userId = activeUserId,
                    fullName = cleanName,
                    phoneNumber = normalizedPhone,
                    avatarPath = avatarPath
                )
                _toastMessage.value = "Đã cập nhật hồ sơ thành công"
                _saveSuccess.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: DEFAULT_ERROR
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun copyAvatarToInternalStorage(
        sourceUri: Uri,
        onCopied: (String) -> Unit
    ) {
        val activeUserId = _currentUserId.value.coerceAtLeast(1L)
        viewModelScope.launch {
            try {
                val savedPath = userRepository.copyAvatarToInternalStorage(sourceUri, activeUserId)
                onCopied(savedPath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Không thể lưu ảnh đại diện"
            }
        }
    }

    fun setDarkMode(enabled: Boolean) {
        userRepository.setDarkModeEnabled(enabled)
        _isDarkMode.value = enabled
    }

    fun setPushNotificationEnabled(enabled: Boolean) {
        userRepository.setPushNotificationEnabled(enabled)
        _isPushNotificationEnabled.value = enabled
    }

    fun switchDemoAccount(account: DemoAccountItem) {
        hasExplicitLogout = false
        userRepository.switchCurrentUser(account.user)
        _currentUserId.value = account.user.userId
        _toastMessage.value = "Đã chuyển sang ${account.user.fullName} (${account.joinStatus})"
    }

    fun switchToNextDemoAccount() {
        val list = _demoAccounts.value
        if (list.isEmpty()) {
            _errorMessage.value = "Chưa có tài khoản mẫu để chuyển đổi"
            return
        }
        val currentIdx = list.indexOfFirst { it.user.userId == _currentUserId.value }
        val nextAccount = list[(currentIdx + 1) % list.size]
        switchDemoAccount(nextAccount)
    }

    fun logout() {
        hasExplicitLogout = true
        userRepository.logoutCurrentUser()
        _currentUserId.value = -1L
        _toastMessage.value = "Đã đăng xuất tài khoản"
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun consumeError() {
        _errorMessage.value = null
    }

    fun consumeSaveSuccess() {
        _saveSuccess.value = false
    }

    class Factory(
        private val userRepository: UserRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ProfileViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return ProfileViewModel(userRepository) as T
        }
    }

    companion object {
        private const val MIN_NAME_LENGTH = 2
        private const val DEFAULT_ERROR = "Đã xảy ra lỗi, vui lòng thử lại"

        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            val database = DatabaseProvider.getDatabase(appContext)
            return Factory(UserRepository(appContext, database))
        }
    }
}
