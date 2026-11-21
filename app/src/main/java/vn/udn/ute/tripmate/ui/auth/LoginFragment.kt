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
import vn.udn.ute.tripmate.data.session.SessionManager
import vn.udn.ute.tripmate.utils.FormValidator

class LoginFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_login,
            container,
            false
        )
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val edtEmail = view.findViewById<TextInputEditText>(
            R.id.edtLoginEmail
        )

        val edtPassword = view.findViewById<TextInputEditText>(
            R.id.edtLoginPassword
        )

        val btnLogin = view.findViewById<MaterialButton>(
            R.id.btnLogin
        )

        val tvGoRegister = view.findViewById<TextView>(
            R.id.tvGoRegister
        )
        val tvForgotPassword = view.findViewById<TextView>(
            R.id.tvForgotPassword
        )
        val usersDao = DatabaseProvider
            .getDatabase(requireContext())
            .usersDao()

        val authRepository = AuthRepository(usersDao)

        tvGoRegister.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    RegisterFragment()
                )
                .addToBackStack(null)
                .commit()
        }
        tvForgotPassword.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    ForgotPasswordFragment()
                )
                .addToBackStack(null)
                .commit()
        }
        btnLogin.setOnClickListener {

            val email = edtEmail.text.toString().trim()
            val matKhau = edtPassword.text.toString()

            if (email.isEmpty() || matKhau.isEmpty()) {
                Toast.makeText(
                    requireContext(),
                    "Vui lòng nhập email và mật khẩu",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            if (!FormValidator.validateEmail(email)) {
                edtEmail.error = "Email không hợp lệ"
                return@setOnClickListener
            }

            btnLogin.isEnabled = false
            btnLogin.text = "Đang đăng nhập..."

            viewLifecycleOwner.lifecycleScope.launch {

                val ketQua = authRepository.dangNhap(
                    email = email,
                    matKhau = matKhau
                )

                if (!isAdded) return@launch

                btnLogin.isEnabled = true
                btnLogin.text = "Đăng nhập"

                ketQua.onSuccess { nguoiDung ->

                    val sessionManager = SessionManager(
                        requireContext()
                    )

                    sessionManager.luuPhienDangNhap(
                        userId = nguoiDung.userId,
                        hoTen = nguoiDung.fullName,
                        email = nguoiDung.email
                    )

                    Toast.makeText(
                        requireContext(),
                        "Xin chào ${nguoiDung.fullName}!",
                        Toast.LENGTH_LONG
                    ).show()
                }

                ketQua.onFailure { loi ->
                    Toast.makeText(
                        requireContext(),
                        loi.message ?: "Đăng nhập thất bại",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}
