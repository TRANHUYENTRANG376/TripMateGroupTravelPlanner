package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentTermsBinding
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding

/** Điều khoản và Chính sách (văn bản tĩnh của ứng dụng học tập). */
class TermsFragment : Fragment() {
    private var _binding: FragmentTermsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTermsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.terms_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
