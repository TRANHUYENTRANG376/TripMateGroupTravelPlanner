package vn.udn.ute.tripmate.ui.expense

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentExpenseDetailBinding
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 24 Chi tiết khoản chi (Hiền, H-01). Ảnh hóa đơn đầy đủ qua Coil. Xóa: Dialog xác nhận (không hủy được
 * bằng chạm ngoài), xóa bằng một lệnh Firestore, ViewModel giữ bản sao; Danh sách hiện Snackbar HOÀN TÁC.
 * Chỉ người tạo hoặc Trưởng nhóm thấy nút Sửa/Xóa (khớp Rules).
 */
class ExpenseDetailFragment : Fragment() {
    private var _binding: FragmentExpenseDetailBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val expenseId: String get() = requireArguments().getString(ARG_EXPENSE_ID).orEmpty()
    private var current: Expense? = null
    private var deleting = false
    private var shownImage: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExpenseDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutExpenseDetailRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.expense_detail_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnEditExpense.setOnClickListener { openTripScreen(AddExpenseFragment.newInstance(expenseId)) }
        binding.btnDeleteExpense.setOnClickListener { confirmDelete() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.overview.collect(::render) }
                launch { viewModel.events.collect(::showExpenseEvent) }
            }
        }
    }

    private fun render(state: UiState<ExpenseOverview>) {
        val data = (state as? UiState.Success)?.data
        val expense = data?.expenses?.firstOrNull { it.id == expenseId }
        current = expense
        if (data == null || expense == null) {
            binding.layoutDetailActions.isVisible = false
            binding.ivDetailReceipt.isVisible = false
            if (state is UiState.Success && !deleting) binding.tvDetailExpenseName.setText(R.string.expense_not_found)
            if (state is UiState.Error) binding.tvDetailExpenseName.text = state.message
            return
        }
        val cat = ExpenseCategory.fromId(expense.categoryId)
        binding.ivDetailCategoryIcon.setImageResource(cat.iconRes())
        binding.tvDetailExpenseName.text = expense.title
        binding.tvDetailAmount.text = expense.amount.toCurrencyVn()
        binding.tvDetailPayer.text = data.memberName(expense.payerId)
        binding.tvDetailDate.text = ExpenseDates.format(expense.expenseDateMillis)
        binding.tvDetailCategory.setText(cat.labelRes())
        binding.tvDetailSplits.text =
            expense.splits.entries
                .sortedBy { data.memberName(it.key).lowercase() }
                .joinToString("\n") { getString(R.string.expense_detail_split_line, data.memberName(it.key), it.value.toCurrencyVn()) }
        binding.tvDetailInvalid.isVisible = expense.id in data.invalidExpenseIds

        val canEdit = ExpenseViewModel.canEditExpense(viewModel.currentUid, expense, data.leaderId)
        binding.layoutDetailActions.isVisible = canEdit
        binding.tvDetailPermission.isVisible = !canEdit

        // Màn chi tiết dùng ảnh đầy đủ; chỉ nạp lại khi URL đổi (snapshot phát lại không làm nháy ảnh).
        // Chưa có URL mà máy này còn ảnh tạm chờ tải (tác giả, H-08) thì hiện ảnh tạm.
        val image = expense.receiptUrl ?: expense.thumbUrl ?: viewModel.pendingReceipt(expense)?.let { Uri.fromFile(it).toString() }
        binding.ivDetailReceipt.isVisible = image != null
        if (image != null && image != shownImage) {
            shownImage = image
            binding.ivDetailReceipt.load(image) {
                crossfade(true)
                placeholder(R.color.color_bg_subtle)
                error(R.color.color_bg_subtle)
            }
        }
    }

    private fun confirmDelete() {
        val expense = current ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.expense_confirm_delete_title)
            .setMessage(R.string.expense_confirm_delete_message)
            .setCancelable(false)
            .setNegativeButton(R.string.expense_cancel, null)
            .setPositiveButton(R.string.expense_confirm_delete) { _, _ ->
                deleting = true
                viewModel.deleteExpense(expense)
                requireActivity().supportFragmentManager.setFragmentResult(
                    RESULT_DELETED,
                    Bundle().apply { putString(ARG_EXPENSE_ID, expense.id) },
                )
                parentFragmentManager.popBackStack()
            }.show()
    }

    override fun onDestroyView() {
        shownImage = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_EXPENSE_ID = "BUNDLE_EXPENSE_ID"

        /** Gửi trên requireActivity().supportFragmentManager; ExpenseListFragment nhận và hiện HOÀN TÁC. */
        const val RESULT_DELETED = "REQ_KEY_EXPENSE_DELETED"

        fun newInstance(expenseId: String) =
            ExpenseDetailFragment().apply {
                arguments = Bundle().apply { putString(ARG_EXPENSE_ID, expenseId) }
            }
    }
}
