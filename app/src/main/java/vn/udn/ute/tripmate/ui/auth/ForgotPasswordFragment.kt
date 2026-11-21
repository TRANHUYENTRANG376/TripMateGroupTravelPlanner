package vn.udn.ute.tripmate.ui.auth

import androidx.appcompat.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.factory.AppViewModelFactory
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.ui.common.UiState

class ForgotPasswordFragment : Fragment() {

    private lateinit var authViewModel: AuthViewModel
    private var otpDialog: AlertDialog? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val database = DatabaseProvider.getDatabase(requireContext())
        val repository = AuthRepository(database.usersDao())
        val factory = AppViewModelFactory(repository)

        authViewModel = ViewModelProvider(
            this,
            factory
        )[AuthViewModel::class.java]
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_forgot_password,
            container,
            false
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val edtEmail = view.findViewById<TextInputEditText>(
            R.id.edtForgotEmail
        )

        val btnSendOtp = view.findViewById<MaterialButton>(
            R.id.btnSendOtp
        )

        val btnBackLogin = view.findViewById<MaterialButton>(
            R.id.btnForgotBackLogin
        )

        btnSendOtp.setOnClickListener {
            val email = edtEmail.text?.toString().orEmpty()
            authViewModel.guiMaOtp(email)
        }

        btnBackLogin.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                authViewModel.forgotPasswordState.collect { state ->
                    when (state) {
                        is UiState.Loading -> {
                            btnSendOtp.isEnabled = false
                        }

                        is UiState.Empty -> {
                            btnSendOtp.isEnabled = true
                        }

                        is UiState.Success -> {
                            btnSendOtp.isEnabled = true

                            when (state.data) {
                                "Đã tạo mã OTP" -> {
                                    Toast.makeText(
                                        requireContext(),
                                        "Mã OTP demo: ${authViewModel.layOtpDemo()}",
                                        Toast.LENGTH_LONG
                                    ).show()

                                    hienThiHopThoaiOtp()
                                }

                                "Đặt lại mật khẩu thành công" -> {
                                    otpDialog?.dismiss()
                                    otpDialog = null

                                    Toast.makeText(
                                        requireContext(),
                                        "Đặt lại mật khẩu thành công!",
                                        Toast.LENGTH_LONG
                                    ).show()

                                    parentFragmentManager.popBackStack()
                                }

                                else -> {
                                    Toast.makeText(
                                        requireContext(),
                                        state.data,
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }

                            authViewModel.lamMoiTrangThai()
                        }

                        is UiState.Error -> {
                            btnSendOtp.isEnabled = true

                            Toast.makeText(
                                requireContext(),
                                state.message,
                                Toast.LENGTH_LONG
                            ).show()

                            authViewModel.lamMoiTrangThai()
                        }
                    }
                }
            }
        }
    }

    private fun hienThiHopThoaiOtp() {
        val dialogView = layoutInflater.inflate(
            R.layout.dialog_reset_password,
            null
        )

        val edtOtp = dialogView.findViewById<TextInputEditText>(
            R.id.edtOtp
        )

        val edtNewPassword = dialogView.findViewById<TextInputEditText>(
            R.id.edtNewPassword
        )

        val edtConfirmPassword = dialogView.findViewById<TextInputEditText>(
            R.id.edtConfirmNewPassword
        )

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Xác nhận OTP")
            .setMessage("Nhập mã OTP và mật khẩu mới của bạn.")
            .setView(dialogView)
            .setPositiveButton("Xác nhận", null)
            .setNegativeButton("Hủy", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    authViewModel.datLaiMatKhau(
                        otpNhap = edtOtp.text?.toString().orEmpty(),
                        matKhauMoi = edtNewPassword.text?.toString().orEmpty(),
                        xacNhanMatKhau = edtConfirmPassword.text?.toString().orEmpty()
                    )
                }
        }
        dialog.show()
        otpDialog = dialog
    }
    override fun onDestroyView() {
        otpDialog?.dismiss()
        otpDialog = null
        super.onDestroyView()
    }
}
