package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.databinding.FragmentGeneratingTripBinding
import vn.udn.ute.tripmate.domain.generator.LocalItineraryGenerator

class GeneratingTripFragment : Fragment() {

    private var _binding: FragmentGeneratingTripBinding? = null
    private val binding get() = _binding!!

    private var danhSachChuDe = arrayListOf<String>()
    private var lichTrinhText = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        parentFragmentManager.setFragmentResultListener(
            "AI_PREFERENCE_RESULT",
            this
        ) { _, ketQua ->
            danhSachChuDe = ketQua.getStringArrayList(
                "preferred_topics"
            ) ?: arrayListOf()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGeneratingTripBinding.inflate(
            inflater,
            container,
            false
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnViewItinerary.setOnClickListener {
            hienThiKetQua()
        }

        taoLichTrinh()
    }

    private fun taoLichTrinh() {
        viewLifecycleOwner.lifecycleScope.launch {

            val cacMoc = listOf(
                "Đang phân tích sở thích...",
                "Đang lựa chọn địa điểm...",
                "Đang sắp xếp lịch trình...",
                "Đang hoàn thiện kế hoạch..."
            )

            for (i in cacMoc.indices) {
                binding.tvGeneratingDescription.text = cacMoc[i]

                val phanTram = (i + 1) * 25
                binding.progressGeneratingPercent.progress = phanTram
                binding.tvGeneratingPercent.text = "$phanTram%"

                delay(500)
            }

            val ketQua = LocalItineraryGenerator.taoLichTrinh(
                soNgay = 3,
                danhSachChuDe = danhSachChuDe,
                mucChiPhi = "MODERATE"
            )

            lichTrinhText = buildString {
                ketQua.forEach { ngay ->
                    append("NGÀY ${ngay.ngay}\n")

                    ngay.danhSachHoatDong.forEach { hoatDong ->
                        append("${hoatDong.buoi}: ")
                        append("${hoatDong.tenDiaDiem}\n")
                        append("${hoatDong.moTa}\n\n")
                    }

                    append("\n")
                }
            }

            binding.tvGeneratingTitle.text = "Đã tạo lịch trình!"
            binding.tvGeneratingDescription.text =
                "Lịch trình mẫu đã sẵn sàng. Bạn có thể xem kết quả."

            binding.progressGenerating.visibility = View.GONE
            binding.btnViewItinerary.isEnabled = true
        }
    }

    private fun hienThiKetQua() {
        val ketQua = Bundle().apply {
            putString("itinerary_text", lichTrinhText)
        }

        parentFragmentManager.setFragmentResult(
            "GENERATED_ITINERARY_RESULT",
            ketQua
        )

        val fragment = TripDetailFragment().apply {
            arguments = ketQua
        }

        val containerId = (requireView().parent as? ViewGroup)?.id

        if (containerId != null && containerId != View.NO_ID) {
            parentFragmentManager.beginTransaction()
                .replace(containerId, fragment)
                .addToBackStack(null)
                .commit()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
