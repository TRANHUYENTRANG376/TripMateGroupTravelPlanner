package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentForgotPasswordBinding
import vn.udn.ute.tripmate.viewmodel.AuthEvent
import vn.udn.ute.tripmate.viewmodel.AuthField
import vn.udn.ute.tripmate.viewmodel.AuthFormState
import vn.udn.ute.tripmate.viewmodel.AuthViewModel

/**
 * Frame 08 Đặt lại mật khẩu (DAC_TA_V7 Mục 6, Mục 1.2): gửi email đặt lại thật bằng sendPasswordResetEmail,
 * bỏ OTP Dialog. Thông báo nhắc kiểm tra thư rác (giới hạn ghi ở Mục 1.2).
 */
class ForgotPasswordFragment : Fragment() {
    private var _binding: FragmentForgotPasswordBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentForgotPasswordBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState == null) {
            binding.edtEmail.setText(arguments?.getString(BUNDLE_EMAIL).orEmpty())
        }
        binding.tilEmail.clearErrorOnEdit(viewModel, AuthField.EMAIL)
        binding.btnSendReset.setOnClickListener {
            binding.tvResetSent.isVisible = false
            viewModel.sendPasswordReset(
                binding.edtEmail.text
                    ?.toString()
                    .orEmpty(),
            )
        }
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        collectAuth(viewModel, ::render) { event ->
            when (event) {
                AuthEvent.PasswordResetSent -> binding.tvResetSent.isVisible = true
                is AuthEvent.Failure -> showAuthFailure(event)
                AuthEvent.SignedIn -> Unit
            }
        }
    }

    private fun render(state: AuthFormState) {
        binding.tilEmail.bindFieldError(AuthField.EMAIL, state)
        binding.progressAuth.isVisible = state.isLoading
        binding.btnSendReset.isEnabled = !state.isLoading
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_EMAIL = "BUNDLE_EMAIL"

        /** Mang email đã nhập ở màn Đăng nhập sang để người dùng không phải gõ lại. */
        fun newInstance(email: String) =
            ForgotPasswordFragment().apply {
                arguments = Bundle().apply { putString(BUNDLE_EMAIL, email.trim()) }
            }
    }
}
