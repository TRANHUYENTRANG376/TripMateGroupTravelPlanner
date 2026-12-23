package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentLoginBinding
import vn.udn.ute.tripmate.viewmodel.AuthEvent
import vn.udn.ute.tripmate.viewmodel.AuthField
import vn.udn.ute.tripmate.viewmodel.AuthFormState
import vn.udn.ute.tripmate.viewmodel.AuthViewModel

/**
 * Frame 06 Đăng nhập (DAC_TA_V7 Mục 6, Mục 1.2): Email/Mật khẩu và Google qua Credential Manager.
 * Không có nút Apple. Google cần SHA-1 và OAuth client (Web) trong dự án Firebase.
 */
class LoginFragment : Fragment() {
    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.tilEmail.clearErrorOnEdit(viewModel, AuthField.EMAIL)
        binding.tilPassword.clearErrorOnEdit(viewModel, AuthField.PASSWORD)

        binding.btnLogin.setOnClickListener {
            viewModel.login(
                binding.edtEmail.text
                    ?.toString()
                    .orEmpty(),
                binding.edtPassword.text
                    ?.toString()
                    .orEmpty(),
            )
        }
        binding.btnGoogle.setOnClickListener { requestGoogleIdToken() }
        binding.btnForgotPassword.setOnClickListener {
            openAuthScreen(
                ForgotPasswordFragment.newInstance(
                    binding.edtEmail.text
                        ?.toString()
                        .orEmpty(),
                ),
            )
        }
        binding.btnGoRegister.setOnClickListener { openAuthScreen(RegisterFragment()) }

        collectAuth(viewModel, ::render) { event ->
            when (event) {
                AuthEvent.SignedIn -> onSignedIn()
                is AuthEvent.Failure -> showAuthFailure(event)
                AuthEvent.PasswordResetSent -> Unit
            }
        }
    }

    private fun render(state: AuthFormState) {
        binding.tilEmail.bindFieldError(AuthField.EMAIL, state)
        binding.tilPassword.bindFieldError(AuthField.PASSWORD, state)
        binding.progressAuth.isVisible = state.isLoading
        binding.btnLogin.isEnabled = !state.isLoading
        binding.btnGoogle.isEnabled = !state.isLoading
    }

    /** Credential Manager lấy ID token Google rồi đổi sang Firebase credential ở AuthRepository (Mục 1.2). */
    private fun requestGoogleIdToken() {
        val activity = requireActivity()
        val googleIdOption =
            GetGoogleIdOption
                .Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(getString(R.string.default_web_client_id))
                .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val credential = CredentialManager.create(activity).getCredential(activity, request).credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    viewModel.signInWithGoogle(GoogleIdTokenCredential.createFrom(credential.data).idToken)
                } else {
                    viewModel.onGoogleSignInFailed()
                }
            } catch (e: GetCredentialCancellationException) {
                // Người dùng đóng hộp chọn tài khoản: không báo lỗi.
            } catch (e: GetCredentialException) {
                viewModel.onGoogleSignInFailed()
            } catch (e: GoogleIdTokenParsingException) {
                viewModel.onGoogleSignInFailed()
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
