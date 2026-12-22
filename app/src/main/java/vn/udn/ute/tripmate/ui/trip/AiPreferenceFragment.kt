package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import com.google.android.material.chip.ChipGroup
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.chip.Chip
import com.google.android.material.shape.ShapeAppearanceModel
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
    private var preselected = false

    private val session: SessionViewModel by activityViewModels {
        (requireActivity().application as TripMateApplication).viewModelFactory
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preselected = savedInstanceState?.getBoolean(STATE_PRESELECTED, false) ?: false
        savedInstanceState
            ?.getStringArrayList(STATE_TOPICS)
            ?.mapNotNull { name -> PlaceCategory.entries.firstOrNull { it.name == name } }
            ?.let(selectedTopics::addAll)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAiPreferenceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        equalizeChips(binding.cgPrefPace)
        equalizeChips(binding.cgPrefBudget)
        binding.btnBack.setOnClickListener { requireActivity().supportFragmentManager.popBackStack() }
        val chipBg = ContextCompat.getColorStateList(requireContext(), R.color.selector_chip_bg)
        val chipText = ContextCompat.getColorStateList(requireContext(), R.color.selector_chip_text)
        val pillShape = ShapeAppearanceModel.builder().setAllCornerSizes(resources.getDimension(R.dimen.figma_chip_radius)).build()
        PlaceCategory.entries.forEach { topic ->
            val chip =
                Chip(requireContext()).apply {
                    setText(topic.topicLabelRes())
                    isCheckable = true
                    isCheckedIconVisible = false
                    isChecked = topic in selectedTopics
                    chipBackgroundColor = chipBg
                    setTextColor(chipText)
                    chipStrokeWidth = 0f
                    chipMinHeight = 42f * resources.displayMetrics.density
                    textSize = 14f
                    shapeAppearanceModel = pillShape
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
            viewModel.savePreferences(tripId, topics, selectedPace(), selectedBudgetTier())
            openTripScreen(GeneratingTripFragment.newInstance(tripId, topics))
        }

        // Nhịp độ và mức chi lấy từ chuyến thật (đã nhập ở màn Tạo chuyến), chỉ chọn sẵn một lần.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.currentTrip.collect { trip ->
                    if (trip == null || trip.id != tripId || preselected) return@collect
                    preselected = true
                    val paceId =
                        when (trip.paceLevel) {
                            PaceLevel.RELAXED -> R.id.chipPaceRelaxed
                            PaceLevel.BALANCED -> R.id.chipPaceBalanced
                            PaceLevel.EXPLORE -> R.id.chipPaceExplore
                        }
                    val tierId =
                        when (trip.budgetTier) {
                            BudgetTier.ECONOMY -> R.id.chipBudgetEconomy
                            BudgetTier.MODERATE -> R.id.chipBudgetModerate
                            BudgetTier.LUXURY -> R.id.chipBudgetLuxury
                        }
                    binding.cgPrefPace.check(paceId)
                    binding.cgPrefBudget.check(tierId)
                }
            }
        }

        // CHẾ ĐỘ SPARK (S4): vẫn lưu chủ đề đã chọn rồi mở chuyến để tự thêm hoạt động.
        binding.btnManualPlan.setOnClickListener {
            if (selectedTopics.isNotEmpty()) {
                viewModel.savePreferences(tripId, selectedTopics.map { it.name }, selectedPace(), selectedBudgetTier())
            }
            backToHome()
            openTripScreen(TripDetailFragment.newInstance(tripId))
        }
    }

    private fun selectedPace(): PaceLevel? =
        when (binding.cgPrefPace.checkedChipId) {
            R.id.chipPaceRelaxed -> PaceLevel.RELAXED
            R.id.chipPaceBalanced -> PaceLevel.BALANCED
            R.id.chipPaceExplore -> PaceLevel.EXPLORE
            else -> null
        }

    private fun selectedBudgetTier(): BudgetTier? =
        when (binding.cgPrefBudget.checkedChipId) {
            R.id.chipBudgetEconomy -> BudgetTier.ECONOMY
            R.id.chipBudgetModerate -> BudgetTier.MODERATE
            R.id.chipBudgetLuxury -> BudgetTier.LUXURY
            else -> null
        }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_TOPICS, ArrayList(selectedTopics.map { it.name }))
        outState.putBoolean(STATE_PRESELECTED, preselected)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        /** Chip còn đệm chữ ngầm (cạnh chip, viền); trừ bớt để chữ không bị cắt khi căn giữa. */
        private const val CHIP_CENTER_SLACK_DP = 10f

        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"
        private const val STATE_TOPICS = "STATE_TOPICS"
        private const val STATE_PRESELECTED = "STATE_PRESELECTED"

        fun newInstance(tripId: String) =
            AiPreferenceFragment().apply {
                arguments = Bundle().apply { putString(BUNDLE_TRIP_ID, tripId) }
            }
    }

    /** Figma: các chip Nhịp độ / Mức chi tiêu chia đều chiều ngang thẻ. */
    private fun equalizeChips(group: ChipGroup) {
        group.doOnLayout {
            val count = group.childCount
            if (count == 0) return@doOnLayout
            val gap = resources.getDimensionPixelSize(R.dimen.chip_row_gap)
            val width = (group.width - group.paddingLeft - group.paddingRight - gap * (count - 1)) / count
            group.children.forEach { child ->
                child.updateLayoutParams { this.width = width }
                // Chip dựng chữ từ mép trái: bù đệm hai bên để chữ nằm giữa chip rộng.
                (child as? Chip)?.let { chip ->
                    val pad = ((width - chip.paint.measureText(chip.text.toString())) / 2f - chip.chipStartPadding - CHIP_CENTER_SLACK_DP * resources.displayMetrics.density).coerceAtLeast(0f)
                    chip.textStartPadding = pad
                    chip.textEndPadding = pad
                }
            }
        }
    }
}
