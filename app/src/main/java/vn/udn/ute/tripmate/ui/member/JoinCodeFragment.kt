package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentJoinCodeBinding
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.viewmodel.JoinState
import vn.udn.ute.tripmate.viewmodel.MemberViewModel

/**
 * Frame 30 Nhập mã (Hiền, H-05): gọi joinTripByCode tạo yêu cầu PENDING. Mở từ Trang chủ.
 * Nhận mã từ ScanQrFragment bằng Fragment Result trên parentFragmentManager (cả hai cùng ở FragmentManager của
 * Activity, DAC_TA_V7 Mục 3.3), đăng ký trong onViewCreated với viewLifecycleOwner.
 */
class JoinCodeFragment : Fragment() {
    private var _binding: FragmentJoinCodeBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: MemberViewModel by activityViewModels { factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) viewModel.resetJoin()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentJoinCodeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutJoinRoot.applySystemInsetsPadding(bottom = true, includeIme = true)
        binding.header.tvHeaderTitle.setText(R.string.join_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.edtTripCode.doAfterTextChanged { binding.tilTripCode.error = null }
        binding.edtTripCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) submit()
            actionId == EditorInfo.IME_ACTION_DONE
        }
        binding.btnJoinTrip.setOnClickListener { submit() }
        if (savedInstanceState == null) {
            arguments?.getString(ARG_CODE)?.let { code -> binding.edtTripCode.setText(code) }
        }
        binding.btnScanQr.setOnClickListener { openTripScreen(ScanQrFragment.newInstance()) }

        requireActivity().supportFragmentManager.setFragmentResultListener(ScanQrFragment.REQ_KEY_SCAN_QR, viewLifecycleOwner) { _, bundle ->
            bundle.getString(ScanQrFragment.BUNDLE_TRIP_CODE)?.let { code ->
                binding.edtTripCode.setText(code)
                submit()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.joinState.collect(::render)
            }
        }
    }

    private fun submit() {
        viewModel.join(
            binding.edtTripCode.text
                ?.toString()
                .orEmpty(),
        )
    }

    private fun render(state: JoinState) {
        val loading = state is JoinState.Loading
        binding.progressJoin.isVisible = loading
        binding.btnJoinTrip.isEnabled = !loading && state !is JoinState.Sent
        binding.btnScanQr.isEnabled = !loading && state !is JoinState.Sent
        binding.edtTripCode.isEnabled = !loading && state !is JoinState.Sent
        binding.tilTripCode.error = (state as? JoinState.Failed)?.message
        binding.tvJoinResult.isVisible = state is JoinState.Sent
        if (state is JoinState.Sent) {
            binding.tvJoinResult.text =
                if (state.tripName.isBlank()) {
                    getString(R.string.join_sent)
                } else {
                    getString(R.string.join_sent_named, state.tripName)
                }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_CODE = "arg_code"

        fun newInstance(code: String? = null) =
            JoinCodeFragment().apply { if (code != null) arguments = Bundle().apply { putString(ARG_CODE, code) } }
    }
}
