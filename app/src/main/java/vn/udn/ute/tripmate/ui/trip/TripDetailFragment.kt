package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.databinding.FragmentTripDetailBinding

class TripDetailFragment : Fragment() {

    private var _binding: FragmentTripDetailBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTripDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        hienThiLichTrinh()
        xuLyNutChinhSua()
    }

    private fun hienThiLichTrinh() {
        val noiDung = arguments?.getString("itinerary_text")

        binding.tvItineraryContent.text =
            noiDung ?: "Chưa có nội dung lịch trình."

    }

    private fun xuLyNutChinhSua() {
        binding.btnEditItinerary.setOnClickListener {
            Toast.makeText(
                requireContext(),
                "Chức năng chỉnh sửa sẽ được mở ở bước tiếp theo.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
