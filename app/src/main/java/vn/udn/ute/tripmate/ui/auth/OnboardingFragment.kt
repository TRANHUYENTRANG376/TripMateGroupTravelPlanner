package vn.udn.ute.tripmate.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import androidx.fragment.app.Fragment
import vn.udn.ute.tripmate.R

class OnboardingFragment : Fragment() {

    private var currentPage = 0

    private val titles = arrayOf(
        "Khám phá hành trình",
        "Lên kế hoạch dễ dàng",
        "Đồng hành cùng bạn bè"
    )

    private val descriptions = arrayOf(
        "Khám phá những địa điểm thú vị và tạo nên hành trình đáng nhớ cùng bạn bè.",
        "Sắp xếp lịch trình, quản lý hoạt động và theo dõi chi phí chuyến đi.",
        "Kết nối các thành viên và cùng nhau lưu giữ những kỷ niệm tuyệt vời."
    )

    private val icons = arrayOf("✈", "🗺", "👥")
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("current_page", currentPage)
    }
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.fragment_onboarding,
            container,
            false
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tvIcon = view.findViewById<TextView>(R.id.tvOnboardingIcon)
        val tvTitle = view.findViewById<TextView>(R.id.tvOnboardingTitle)
        val tvDescription = view.findViewById<TextView>(R.id.tvOnboardingDescription)
        val tvPage = view.findViewById<TextView>(R.id.tvOnboardingPage)

        val btnNext = view.findViewById<MaterialButton>(
            R.id.btnOnboardingNext
        )

        val btnSkip = view.findViewById<MaterialButton>(
            R.id.btnOnboardingSkip
        )
        currentPage = savedInstanceState?.getInt("current_page") ?: 0
        fun updatePage() {
            tvIcon.text = icons[currentPage]
            tvTitle.text = titles[currentPage]
            tvDescription.text = descriptions[currentPage]
            tvPage.text = "${currentPage + 1} / 3"

            btnNext.text = if (currentPage == 2) {
                "Bắt đầu"
            } else {
                "Tiếp tục"
            }
        }

        fun chuyenDenDangNhap() {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    LoginFragment()
                )
                .commit()
        }

        btnNext.setOnClickListener {
            if (currentPage < 2) {
                currentPage++
                updatePage()
            } else {
                chuyenDenDangNhap()
            }
        }

        btnSkip.setOnClickListener {
            chuyenDenDangNhap()
        }

        updatePage()
    }
}
