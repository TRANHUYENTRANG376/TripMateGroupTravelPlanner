package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.databinding.FragmentEditTripBinding

class EditTripFragment : Fragment() {

    private var _binding: FragmentEditTripBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditTripBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        xuLyLuuThayDoi()
    }

    private fun xuLyLuuThayDoi() {
        binding.btnUpdateTrip.setOnClickListener {
            val tenChuyenDi = binding.edtEditTripTitle.text.toString().trim()
            val diemDen = binding.edtEditDestination.text.toString().trim()
            val nganSach = binding.edtEditBudget.text.toString().trim()

            if (tenChuyenDi.isEmpty()) {
                binding.edtEditTripTitle.error = "Vui lòng nhập tên chuyến đi"
                return@setOnClickListener
            }

            if (diemDen.isEmpty()) {
                binding.edtEditDestination.error = "Vui lòng nhập điểm đến"
                return@setOnClickListener
            }

            if (nganSach.toLongOrNull() == null || nganSach.toLong() <= 0) {
                binding.edtEditBudget.error = "Ngân sách phải lớn hơn 0"
                return@setOnClickListener
            }

            Toast.makeText(
                requireContext(),
                "Thông tin hợp lệ. Chưa cập nhật vào cơ sở dữ liệu.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
