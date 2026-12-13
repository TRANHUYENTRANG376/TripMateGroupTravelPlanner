package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.chip.Chip
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentAiPreferenceBinding
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.utils.showSnackbar

/**
 * Frame 11 Thiết lập sở thích AI (DAC_TA_V7 Mục 6): chọn chủ đề theo PlaceCategory, nhập tại chỗ.
 * Lưu trips.preferredTopics (không chờ lệnh ghi) rồi sang màn Đang tạo; nhịp độ và mức chi đã chọn ở frame 10.
 */
class AiPreferenceFragment : Fragment() {

    private var _binding: FragmentAiPreferenceBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TripViewModel by viewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    private val tripId: String get() = requireArguments().getString(BUNDLE_TRIP_ID).orEmpty()

    /** Chip tạo bằng mã nên tự giữ lựa chọn khi xoay màn. */
    private val selectedTopics = linkedSetOf<PlaceCategory>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList(STATE_TOPICS)
            ?.mapNotNull { name -> PlaceCategory.entries.firstOrNull { it.name == name } }
            ?.let(selectedTopics::addAll)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAiPreferenceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        PlaceCategory.entries.forEach { topic ->
            val chip = Chip(requireContext()).apply {
                setText(topic.topicLabelRes())
                isCheckable = true
                isChecked = topic in selectedTopics
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedTopics += topic else selectedTopics -= topic
                }
            }
            binding.chipGroupTopics.addView(chip)
        }

        binding.btnGenerateTrip.setOnClickListener {
            if (selectedTopics.isEmpty()) {
                binding.root.showSnackbar(getString(R.string.trip_error_topics_required))
                return@setOnClickListener
            }
            val topics = selectedTopics.map { it.name }
            viewModel.savePreferredTopics(tripId, topics)
            openTripScreen(GeneratingTripFragment.newInstance(tripId, topics))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_TOPICS, ArrayList(selectedTopics.map { it.name }))
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"
        private const val STATE_TOPICS = "STATE_TOPICS"

        fun newInstance(tripId: String) = AiPreferenceFragment().apply {
            arguments = Bundle().apply { putString(BUNDLE_TRIP_ID, tripId) }
        }
    }
}
