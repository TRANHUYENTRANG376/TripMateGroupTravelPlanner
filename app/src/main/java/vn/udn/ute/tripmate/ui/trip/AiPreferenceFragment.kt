package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.databinding.FragmentAiPreferenceBinding

class AiPreferenceFragment : Fragment() {

    private var _binding: FragmentAiPreferenceBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiPreferenceBinding.inflate(
            inflater,
            container,
            false
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnGenerateTrip.setOnClickListener {
            xuLyTaoLichTrinh()
        }
    }

    private fun xuLyTaoLichTrinh() {
        val danhSachSoThich = mutableListOf<String>()

        if (binding.cbFood.isChecked) {
            danhSachSoThich.add("FOOD")
        }

        if (binding.cbNature.isChecked) {
            danhSachSoThich.add("NATURE")
        }

        if (binding.cbCulture.isChecked) {
            danhSachSoThich.add("CULTURE")
        }

        if (binding.cbShopping.isChecked) {
            danhSachSoThich.add("SHOPPING")
        }

        if (binding.cbPhotography.isChecked) {
            danhSachSoThich.add("PHOTOGRAPHY")
        }

        if (binding.cbAdventure.isChecked) {
            danhSachSoThich.add("ADVENTURE")
        }

        if (binding.cbRelax.isChecked) {
            danhSachSoThich.add("RELAX")
        }

        if (binding.cbNightlife.isChecked) {
            danhSachSoThich.add("NIGHTLIFE")
        }

        if (danhSachSoThich.isEmpty()) {
            Toast.makeText(
                requireContext(),
                "Vui lòng chọn ít nhất một sở thích",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val ghiChu = binding.edtAdditionalPreference.text
            .toString()
            .trim()

        val ketQua = Bundle().apply {
            putStringArrayList(
                "preferred_topics",
                ArrayList(danhSachSoThich)
            )
            putString("additional_preference", ghiChu)
        }

        parentFragmentManager.setFragmentResult(
            "AI_PREFERENCE_RESULT",
            ketQua
        )

        parentFragmentManager.beginTransaction()
            .replace(
                (requireView().parent as ViewGroup).id,
                GeneratingTripFragment()
            )
            .addToBackStack(null)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
