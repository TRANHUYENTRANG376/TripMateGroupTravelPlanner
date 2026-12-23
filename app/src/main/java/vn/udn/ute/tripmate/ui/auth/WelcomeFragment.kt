package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.databinding.FragmentWelcomeBinding

/**
 * Frame 04 Màn hình chào (DAC_TA_V7 Mục 6). MainActivity nạp màn này khi FirebaseAuth.currentUser == null
 * và sau khi đăng xuất (Mục 3.1); tiếp theo là Onboarding hoặc Login.
 */
class WelcomeFragment : Fragment() {
    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnGetStarted.setOnClickListener { openAuthScreen(OnboardingFragment()) }
        binding.btnHaveAccount.setOnClickListener { openAuthScreen(LoginFragment()) }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
