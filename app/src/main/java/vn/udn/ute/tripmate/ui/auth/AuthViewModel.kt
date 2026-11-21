package vn.udn.ute.tripmate.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.ui.common.UiState
import vn.udn.ute.tripmate.utils.FormValidator

class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _forgotPasswordState =
        MutableStateFlow<UiState<String>>(UiState.Empty)

    val forgotPasswordState: StateFlow<UiState<String>> =
        _forgotPasswordState.asStateFlow()

    private var emailDangDatLai = ""
    private var otpHienTai = ""
    private var thoiGianHetHan = 0L
    private var soLanNhapSai = 0
    private var dangXuLy = false

    fun guiMaOtp(email: String) {
        if (dangXuLy) return

        val emailChuanHoa = email.trim().lowercase()

        if (!FormValidator.validateEmail(emailChuanHoa)) {
            _forgotPasswordState.value =
                UiState.Error("Địa chỉ email không hợp lệ")
            return
        }

        viewModelScope.launch {
            dangXuLy = true
            _forgotPasswordState.value = UiState.Loading

            try {
                val ketQua =
                    authRepository.layNguoiDungTheoEmail(emailChuanHoa)

                ketQua.onSuccess {
                    emailDangDatLai = emailChuanHoa
                    otpHienTai = (100000..999999).random().toString()
                    thoiGianHetHan =
                        System.currentTimeMillis() + 5 * 60 * 1000L
                    soLanNhapSai = 0

                    _forgotPasswordState.value =
                        UiState.Success("Đã tạo mã OTP")
                }.onFailure { loi ->
                    _forgotPasswordState.value =
                        UiState.Error(
                            loi.message ?: "Không thể tạo mã OTP"
                        )
                }
            } catch (loi: Exception) {
                _forgotPasswordState.value =
                    UiState.Error(
                        loi.message ?: "Không thể tạo mã OTP"
                    )
            } finally {
                dangXuLy = false
            }
        }
    }

    fun layOtpDemo(): String = otpHienTai

    fun xacMinhOtp(otpNhap: String): Boolean {
        if (otpHienTai.isEmpty()) return false

        if (System.currentTimeMillis() >= thoiGianHetHan) {
            voHieuHoaOtp()
            return false
        }

        if (soLanNhapSai >= 5) {
            voHieuHoaOtp()
            return false
        }

        if (otpNhap.trim() != otpHienTai) {
            soLanNhapSai++

            if (soLanNhapSai >= 5) {
                voHieuHoaOtp()
            }

            return false
        }

        return true
    }

    fun datLaiMatKhau(
        otpNhap: String,
        matKhauMoi: String,
        xacNhanMatKhau: String
    ) {
        if (dangXuLy) return

        if (!xacMinhOtp(otpNhap)) {
            _forgotPasswordState.value =
                UiState.Error("Mã OTP không đúng, đã hết hạn hoặc vượt quá số lần thử")
            return
        }

        if (!FormValidator.validatePassword(matKhauMoi)) {
            _forgotPasswordState.value =
                UiState.Error("Mật khẩu phải có ít nhất 6 ký tự")
            return
        }

        if (matKhauMoi != xacNhanMatKhau) {
            _forgotPasswordState.value =
                UiState.Error("Mật khẩu xác nhận không khớp")
            return
        }

        viewModelScope.launch {
            dangXuLy = true
            _forgotPasswordState.value = UiState.Loading

            try {
                val ketQua = authRepository.capNhatMatKhau(
                    email = emailDangDatLai,
                    matKhauMoi = matKhauMoi
                )

                ketQua.onSuccess {
                    voHieuHoaOtp()
                    emailDangDatLai = ""

                    _forgotPasswordState.value =
                        UiState.Success("Đặt lại mật khẩu thành công")
                }.onFailure { loi ->
                    _forgotPasswordState.value =
                        UiState.Error(
                            loi.message ?: "Không thể cập nhật mật khẩu"
                        )
                }
            } catch (loi: Exception) {
                _forgotPasswordState.value =
                    UiState.Error(
                        loi.message ?: "Không thể cập nhật mật khẩu"
                    )
            } finally {
                dangXuLy = false
            }
        }
    }

    private fun voHieuHoaOtp() {
        otpHienTai = ""
        thoiGianHetHan = 0L
        soLanNhapSai = 0
    }

    fun lamMoiTrangThai() {
        if (!dangXuLy) {
            _forgotPasswordState.value = UiState.Empty
        }
    }
}
