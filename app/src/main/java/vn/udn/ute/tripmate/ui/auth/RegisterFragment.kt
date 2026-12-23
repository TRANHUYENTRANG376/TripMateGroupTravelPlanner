package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentRegisterBinding
import vn.udn.ute.tripmate.viewmodel.AuthEvent
import vn.udn.ute.tripmate.viewmodel.AuthField
import vn.udn.ute.tripmate.viewmodel.AuthFormState
import vn.udn.ute.tripmate.viewmodel.AuthViewModel

/**
 * Frame 07 Tạo tài khoản (DAC_TA_V7 Mục 6, T-06): tạo Auth, rồi users/{uid} và phoneIndex/{số} trong một batch
 * (AuthRepository.register). SĐT trùng thì báo lỗi và tài khoản Auth vừa tạo bị xóa.
 */
class RegisterFragment : Fragment() {
    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentRegisterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.tilFullName.clearErrorOnEdit(viewModel, AuthField.FULL_NAME)
        binding.tilEmail.clearErrorOnEdit(viewModel, AuthField.EMAIL)
        binding.tilPhone.clearErrorOnEdit(viewModel, AuthField.PHONE)
        binding.tilPassword.clearErrorOnEdit(viewModel, AuthField.PASSWORD)

        binding.tvTermsNotice.text =
            buildSpannedString {
                append(getString(R.string.auth_terms_notice))
                append(' ')
                color(ContextCompat.getColor(requireContext(), R.color.color_primary)) {
                    bold { append(getString(R.string.auth_terms_link)) }
                }
            }
        binding.tvTermsNotice.setOnClickListener { openAuthScreen(TermsFragment()) }
        binding.btnRegister.setOnClickListener {
            viewModel.register(
                fullName =
                    binding.edtFullName.text
                        ?.toString()
                        .orEmpty(),
                email =
                    binding.edtEmail.text
                        ?.toString()
                        .orEmpty(),
                phone =
                    binding.edtPhone.text
                        ?.toString()
                        .orEmpty(),
                password =
                    binding.edtPassword.text
                        ?.toString()
                        .orEmpty(),
            )
        }
        // Đăng ký thường mở từ Login: quay lại thay vì chồng thêm một Login mới.
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        collectAuth(viewModel, ::render) { event ->
            when (event) {
                AuthEvent.SignedIn -> onSignedIn()
                is AuthEvent.Failure -> showAuthFailure(event)
                AuthEvent.PasswordResetSent -> Unit
            }
        }
    }

    private fun render(state: AuthFormState) {
        binding.tilFullName.bindFieldError(AuthField.FULL_NAME, state)
        binding.tilEmail.bindFieldError(AuthField.EMAIL, state)
        binding.tilPhone.bindFieldError(AuthField.PHONE, state)
        binding.tilPassword.bindFieldError(AuthField.PASSWORD, state)
        binding.progressAuth.isVisible = state.isLoading
        binding.btnRegister.isEnabled = !state.isLoading
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
