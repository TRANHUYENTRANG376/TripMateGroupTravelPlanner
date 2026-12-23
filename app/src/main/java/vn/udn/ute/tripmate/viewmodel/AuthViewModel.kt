package vn.udn.ute.tripmate.viewmodel

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PhoneAlreadyUsedException
import vn.udn.ute.tripmate.utils.FormValidator

enum class AuthField { FULL_NAME, EMAIL, PHONE, PASSWORD }

/** Trạng thái form Auth: đang gửi và lỗi theo từng ô (TextInputLayout). */
data class AuthFormState(
    val isLoading: Boolean = false,
    val fieldErrors: Map<AuthField, Int> = emptyMap(),
)

/** Sự kiện một lần: điều hướng hoặc báo lỗi bằng Snackbar. */
sealed interface AuthEvent {
    data object SignedIn : AuthEvent

    data object PasswordResetSent : AuthEvent

    data class Failure(
        @StringRes val messageRes: Int,
    ) : AuthEvent
}

/**
 * ViewModel cho 5 màn Auth (DAC_TA_V7 Mục 6 frame 04 đến 08; Mục 1.2; Mục 3.1).
 * Đăng nhập, đăng ký và gửi email đặt lại là thao tác bắt buộc có mạng (Mục 12.2):
 * AuthRepository chờ có thời hạn 15 giây; token FCM được đăng ký trong AuthRepository sau khi thành công.
 */
class AuthViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AuthFormState())
    val state: StateFlow<AuthFormState> = _state.asStateFlow()

    /** Channel giữ sự kiện đến khi màn thu thập lại (xoay màn giữa lúc đăng nhập không làm mất SignedIn). */
    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events: Flow<AuthEvent> = _events.receiveAsFlow()

    /** Gọi từ doAfterTextChanged để xóa lỗi của ô đang sửa. */
    fun clearFieldError(field: AuthField) {
        if (field in _state.value.fieldErrors) {
            _state.update { it.copy(fieldErrors = it.fieldErrors - field) }
        }
    }

    fun login(
        email: String,
        password: String,
    ) {
        val errors =
            buildMap {
                if (!FormValidator.validateEmail(email)) put(AuthField.EMAIL, R.string.auth_error_email_invalid)
                if (!FormValidator.validatePassword(password)) put(AuthField.PASSWORD, R.string.auth_error_password_short)
            }
        submit(errors, AuthEvent.SignedIn) { authRepository.signIn(email.trim(), password) }
    }

    /** SĐT không bắt buộc (users.phoneNumber có thể null, Mục 5.3); có nhập thì chuẩn hóa rồi kiểm tra. */
    fun register(
        fullName: String,
        email: String,
        phone: String,
        password: String,
    ) {
        val phoneOrNull = phone.takeIf { it.isNotBlank() }?.let(FormValidator::normalizePhone)
        val errors =
            buildMap {
                if (fullName.isBlank()) put(AuthField.FULL_NAME, R.string.auth_error_full_name_required)
                if (!FormValidator.validateEmail(email)) put(AuthField.EMAIL, R.string.auth_error_email_invalid)
                if (phoneOrNull != null && !FormValidator.validatePhone(phoneOrNull)) {
                    put(AuthField.PHONE, R.string.auth_error_phone_invalid)
                }
                if (!FormValidator.validatePassword(password)) put(AuthField.PASSWORD, R.string.auth_error_password_short)
            }
        submit(errors, AuthEvent.SignedIn) {
            authRepository.register(email.trim(), password, fullName.trim(), phoneOrNull)
        }
    }

    fun signInWithGoogle(idToken: String) {
        submit(emptyMap(), AuthEvent.SignedIn) { authRepository.signInWithGoogle(idToken) }
    }

    /** Lỗi từ Credential Manager (không có tài khoản Google, thiếu cấu hình OAuth...). */
    fun onGoogleSignInFailed() {
        _events.trySend(AuthEvent.Failure(R.string.auth_error_google_failed))
    }

    fun sendPasswordReset(email: String) {
        val errors =
            buildMap {
                if (!FormValidator.validateEmail(email)) put(AuthField.EMAIL, R.string.auth_error_email_invalid)
            }
        submit(errors, AuthEvent.PasswordResetSent) { authRepository.sendPasswordReset(email.trim()) }
    }

    private fun submit(
        errors: Map<AuthField, Int>,
        onSuccess: AuthEvent,
        action: suspend () -> Unit,
    ) {
        if (_state.value.isLoading) return
        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors) }
            return
        }
        _state.value = AuthFormState(isLoading = true)
        viewModelScope.launch {
            val result =
                try {
                    action()
                    onSuccess
                } catch (e: TimeoutCancellationException) {
                    logError(e)
                    AuthEvent.Failure(R.string.auth_error_no_connection)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError(e)
                    AuthEvent.Failure(errorMessageRes(e))
                }
            _state.update { it.copy(isLoading = false) }
            _events.send(result)
        }
    }

    /** Logcat tag AuthError: loại exception, mã lỗi Firebase và stack trace để biết nguyên nhân thật. */
    private fun logError(e: Exception) {
        val code =
            when (e) {
                is FirebaseAuthException -> e.errorCode
                is FirebaseFirestoreException -> e.code.name
                else -> null
            }
        Log.e(LOG_TAG, "${e.javaClass.name} code=$code", e)
    }

    @StringRes
    private fun errorMessageRes(e: Exception): Int =
        when (e) {
            is PhoneAlreadyUsedException -> R.string.auth_error_phone_in_use
            is FirebaseAuthUserCollisionException -> R.string.auth_error_email_in_use
            // Lớp con của InvalidCredentials nên phải xét trước.
            is FirebaseAuthWeakPasswordException -> R.string.auth_error_password_short
            is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException ->
                R.string.auth_error_invalid_credentials
            is FirebaseTooManyRequestsException -> R.string.auth_error_too_many_requests
            is FirebaseNetworkException -> R.string.auth_error_no_connection
            is FirebaseFirestoreException ->
                when (e.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> R.string.auth_error_permission_denied
                    FirebaseFirestoreException.Code.UNAVAILABLE -> R.string.auth_error_no_connection
                    else -> R.string.auth_error_generic
                }
            else -> R.string.auth_error_generic
        }

    private companion object {
        const val LOG_TAG = "AuthError"
    }
}
