package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentGeneratingTripBinding

/**
 * Frame 12 Đang tạo (DAC_TA_V7 Mục 6, Mục 5.6, T-07): lập lịch trình rồi ghi activities bằng một batch.
 * Lỗi hiện trạng thái lỗi có nút Thử lại.
 *
 * CHẾ ĐỘ SPARK (S4): lịch do ItineraryPlanner trong app sinh theo luật, không gọi Cloud Function và không dùng
 * LLM; thêm nút "Lập lịch thủ công" để tự thêm hoạt động.
 */
class GeneratingTripFragment : Fragment() {
    private var _binding: FragmentGeneratingTripBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TripViewModel by viewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    private val tripId: String get() = requireArguments().getString(BUNDLE_TRIP_ID).orEmpty()
    private val topics: List<String> get() = requireArguments().getStringArrayList(BUNDLE_TOPICS).orEmpty()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentGeneratingTripBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnViewItinerary.setOnClickListener {
            backToHome()
            openTripScreen(TripDetailFragment.newInstance(tripId))
        }
        binding.btnRetryGenerate.setOnClickListener { viewModel.retryGenerate(tripId, topics) }
        // CHẾ ĐỘ SPARK (S4): mở thẳng chuyến để tự thêm hoạt động, không chờ bộ sinh lịch.
        binding.btnManualPlanGenerating.setOnClickListener {
            backToHome()
            openTripScreen(TripDetailFragment.newInstance(tripId))
        }

        // ViewModel tự bỏ qua nếu đã chạy: xoay màn không gọi Function lần nữa.
        viewModel.generateItinerary(tripId, topics)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.generateState.collect(::render)
            }
        }
    }

    private fun render(state: GenerateState?) {
        val running = state == null || state is GenerateState.Running
        renderProgress(running, state is GenerateState.Done)
        binding.btnViewItinerary.isEnabled = state is GenerateState.Done
        binding.btnRetryGenerate.isVisible = state is GenerateState.Failed
        when (state) {
            null, GenerateState.Running -> {
                binding.tvGeneratingTitle.setText(R.string.trip_generating_title)
                binding.tvGeneratingDescription.setText(R.string.trip_generating_description)
            }
            is GenerateState.Done -> {
                binding.tvGeneratingTitle.setText(R.string.trip_generate_done_title)
                binding.tvGeneratingDescription.text =
                    getString(R.string.trip_generate_done_description, state.activityCount)
            }
            is GenerateState.Failed -> {
                binding.tvGeneratingTitle.setText(R.string.trip_generate_failed_title)
                binding.tvGeneratingDescription.setText(state.messageRes)
            }
        }
    }

    /** Đang chạy: thanh chạy liên tục; xong: đầy thanh và sáng dấu tích; lỗi: ẩn cả hai. */
    private fun renderProgress(
        running: Boolean,
        done: Boolean,
    ) {
        val bar = binding.progressGenerating
        // LinearProgressIndicator chỉ cho đổi lại sang chạy liên tục khi đang ẩn.
        if (running && !bar.isIndeterminate) {
            bar.isVisible = false
            bar.isIndeterminate = true
        }
        bar.isVisible = running || done
        if (done) bar.setProgressCompat(bar.max, false)
        binding.layoutSteps.isVisible = running || done
        listOf(binding.ivStepPlaces, binding.ivStepHours, binding.ivStepSave).forEach {
            it.alpha = if (done) 1f else PENDING_STEP_ALPHA
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"
        private const val BUNDLE_TOPICS = "BUNDLE_TOPICS"
        private const val PENDING_STEP_ALPHA = 0.3f

        fun newInstance(
            tripId: String,
            topics: List<String>,
        ) = GeneratingTripFragment().apply {
            arguments =
                Bundle().apply {
                    putString(BUNDLE_TRIP_ID, tripId)
                    putStringArrayList(BUNDLE_TOPICS, ArrayList(topics))
                }
        }
    }
}
