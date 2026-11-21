package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.utils.FormValidator

class RegisterFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_register,
            container,
            false
        )
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val edtName = view.findViewById<TextInputEditText>(
            R.id.edtRegisterName
        )
        val edtEmail = view.findViewById<TextInputEditText>(
            R.id.edtRegisterEmail
        )
        val edtPhone = view.findViewById<TextInputEditText>(
            R.id.edtRegisterPhone
        )
        val edtPassword = view.findViewById<TextInputEditText>(
            R.id.edtRegisterPassword
        )
        val edtConfirmPassword = view.findViewById<TextInputEditText>(
            R.id.edtRegisterConfirmPassword
        )
        val btnRegister = view.findViewById<MaterialButton>(
            R.id.btnRegister
        )
        val tvBack = view.findViewById<TextView>(
            R.id.tvRegisterBack
        )
        val tvGoLogin = view.findViewById<TextView>(
            R.id.tvRegisterGoLogin
        )

        val usersDao = DatabaseProvider
            .getDatabase(requireContext())
            .usersDao()

        val authRepository = AuthRepository(usersDao)

        fun chuyenDenDangNhap() {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    LoginFragment()
                )
                .addToBackStack(null)
                .commit()
        }

        tvBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        tvGoLogin.setOnClickListener {
            chuyenDenDangNhap()
        }

        btnRegister.setOnClickListener {
            val hoTen = edtName.text.toString().trim()
            val email = edtEmail.text.toString().trim()
            val soDienThoai = FormValidator.normalizePhone(
                edtPhone.text.toString()
            )
            val matKhau = edtPassword.text.toString()
            val xacNhanMatKhau = edtConfirmPassword.text.toString()

            edtName.error = null
            edtEmail.error = null
            edtPhone.error = null
            edtPassword.error = null
            edtConfirmPassword.error = null

            if (hoTen.isEmpty()) {
                edtName.error = "Vui lòng nhập họ tên"
                return@setOnClickListener
            }

            if (!FormValidator.validateEmail(email)) {
                edtEmail.error = "Email không hợp lệ"
                return@setOnClickListener
            }

            if (soDienThoai.isNotEmpty() &&
                !FormValidator.validatePhone(soDienThoai)
            ) {
                edtPhone.error = "Số điện thoại không hợp lệ"
                return@setOnClickListener
            }

            if (!FormValidator.validatePassword(matKhau)) {
                edtPassword.error = "Mật khẩu phải có ít nhất 6 ký tự"
                return@setOnClickListener
            }

            if (!FormValidator.validateConfirmPassword(
                    matKhau,
                    xacNhanMatKhau
                )
            ) {
                edtConfirmPassword.error = "Mật khẩu xác nhận không khớp"
                return@setOnClickListener
            }

            btnRegister.isEnabled = false
            btnRegister.text = "Đang đăng ký..."

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val ketQua = authRepository.dangKy(
                        hoTen = hoTen,
                        email = email,
                        soDienThoai = soDienThoai,
                        matKhau = matKhau
                    )

                    ketQua.onSuccess {
                        if (!isAdded) return@onSuccess

                        Toast.makeText(
                            requireContext(),
                            "Đăng ký tài khoản thành công!",
                            Toast.LENGTH_SHORT
                        ).show()

                        chuyenDenDangNhap()
                    }

                    ketQua.onFailure { loi ->
                        if (!isAdded) return@onFailure

                        Toast.makeText(
                            requireContext(),
                            loi.message ?: "Đăng ký thất bại",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            e.message ?: "Đã xảy ra lỗi",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } finally {
                    if (isAdded) {
                        btnRegister.isEnabled = true
                        btnRegister.text = "Đăng ký"
                    }
                }
            }
        }
    }
}
