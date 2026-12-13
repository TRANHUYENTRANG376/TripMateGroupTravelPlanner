package vn.udn.ute.tripmate.ui.trip

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.LayoutStateEmptyBinding

/**
 * Giữ chỗ cho Tab C của TripHub đến khi có MemberListFragment (Hiền). Chỉ hiện layout_state_empty.
 * Xóa tệp này khi thay xong trong TripHubPagerAdapter.
 */
class MemberTabPlaceholderFragment : Fragment() {

    private var _binding: LayoutStateEmptyBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = LayoutStateEmptyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvEmptyMessage.setText(R.string.state_empty_default)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
