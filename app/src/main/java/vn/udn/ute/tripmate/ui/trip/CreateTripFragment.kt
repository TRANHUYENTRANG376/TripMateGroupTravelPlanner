package vn.udn.ute.tripmate.ui.trip

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.databinding.FragmentCreateTripBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class CreateTripFragment : Fragment() {

    private var _binding: FragmentCreateTripBinding? = null
    private val binding get() = _binding!!

    private val dinhDangNgay =
        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    private var ngayBatDau: Long = 0L
    private var ngayKetThuc: Long = 0L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCreateTripBinding.inflate(
            inflater,
            container,
            false
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        khoiTaoSpinner()
        langNgheChonNgay()

        binding.btnSaveTrip.setOnClickListener {
            kiemTraThongTin()
        }
    }

    private fun khoiTaoSpinner() {
        val danhSachNhipDo = listOf(
            "Thư giãn",
            "Cân bằng",
            "Khám phá"
        )

        val danhSachNganSach = listOf(
            "Tiết kiệm",
            "Trung bình",
            "Cao cấp"
        )

        binding.spPaceLevel.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            danhSachNhipDo
        )

        binding.spBudgetTier.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            danhSachNganSach
        )
    }

    private fun langNgheChonNgay() {
        binding.btnStartDate.setOnClickListener {
            hienDatePicker(true)
        }

        binding.btnEndDate.setOnClickListener {
            hienDatePicker(false)
        }
    }

    private fun hienDatePicker(laNgayBatDau: Boolean) {
        val calendar = Calendar.getInstance()

        if (!laNgayBatDau && ngayBatDau > 0L) {
            calendar.timeInMillis = ngayBatDau
        }

        val picker = DatePickerDialog(
            requireContext(),
            { _, year, month, day ->

                calendar.set(year, month, day, 0, 0, 0)
                calendar.set(Calendar.MILLISECOND, 0)

                val thoiGian = calendar.timeInMillis
                val ngayHienThi = dinhDangNgay.format(calendar.time)

                if (laNgayBatDau) {
                    ngayBatDau = thoiGian
                    binding.btnStartDate.text = ngayHienThi
                } else {
                    ngayKetThuc = thoiGian
                    binding.btnEndDate.text = ngayHienThi
                }
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )

        if (laNgayBatDau) {
            picker.datePicker.minDate = System.currentTimeMillis()
        } else if (ngayBatDau > 0L) {
            picker.datePicker.minDate = ngayBatDau
        }

        picker.show()
    }

    private fun kiemTraThongTin() {
        val tenChuyenDi = binding.edtTripTitle.text.toString().trim()
        val diemDen = binding.edtDestination.text.toString().trim()
        val nganSach = binding.edtTotalBudget.text.toString().toLongOrNull()
        val soThanhVien = binding.edtMemberCount.text.toString().toIntOrNull()

        if (tenChuyenDi.isBlank()) {
            binding.edtTripTitle.error = "Vui lòng nhập tên chuyến đi"
            return
        }

        if (diemDen.isBlank()) {
            binding.edtDestination.error = "Vui lòng nhập điểm đến"
            return
        }

        if (nganSach == null || nganSach <= 0L) {
            binding.edtTotalBudget.error = "Ngân sách không hợp lệ"
            return
        }

        if (soThanhVien == null || soThanhVien <= 0) {
            binding.edtMemberCount.error = "Số thành viên không hợp lệ"
            return
        }

        if (ngayBatDau == 0L || ngayKetThuc == 0L) {
            Toast.makeText(
                requireContext(),
                "Vui lòng chọn ngày bắt đầu và kết thúc",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (ngayKetThuc < ngayBatDau) {
            Toast.makeText(
                requireContext(),
                "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        Toast.makeText(
            requireContext(),
            "Thông tin hợp lệ. Tiếp tục kết nối lưu chuyến đi.",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
