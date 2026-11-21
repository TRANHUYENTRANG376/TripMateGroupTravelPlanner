package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R

class WelcomeFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_welcome,
            container,
            false
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val btnStart = view.findViewById<MaterialButton>(
            R.id.btnWelcomeStart
        )

        val btnLogin = view.findViewById<MaterialButton>(
            R.id.btnWelcomeLogin
        )

        btnStart.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    OnboardingFragment()
                )
                .addToBackStack(null)
                .commit()
        }

        btnLogin.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    LoginFragment()
                )
                .addToBackStack(null)
                .commit()
        }
    }
}
