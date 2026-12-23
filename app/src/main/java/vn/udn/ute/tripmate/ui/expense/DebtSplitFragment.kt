package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.WriterException
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.DialogVietqrBinding
import vn.udn.ute.tripmate.databinding.FragmentDebtSplitBinding
import vn.udn.ute.tripmate.model.PaymentMethod
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.DebtAdapter
import vn.udn.ute.tripmate.ui.adapter.DebtRow
import vn.udn.ute.tripmate.ui.member.QrCodes
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 26 Chia tiền và dư nợ (Hiền, H-03; DAC_TA_V7 Mục 7.2). Số dư tính lại trên máy từ toàn bộ thành viên
 * APPROVED; isBalanced = false hiện UiState.Error. "Đã trả" tạo settlement, "Hoàn tác" xóa settlement.
 * VietQR dùng tài khoản người nhận (BIN 6 số) và ZXing; người dùng tự xác nhận đã chuyển.
 */
class DebtSplitFragment : Fragment() {
    private var _binding: FragmentDebtSplitBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var latest: ExpenseOverview? = null

    /** Payload VietQR đã hiện cho từng gợi ý: bấm "Đã trả" sau đó thì lưu phương thức VIETQR kèm payload. */
    private val shownQr = mutableMapOf<String, String>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentDebtSplitBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutDebtRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.debt_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }

        val adapter = DebtAdapter(onShowQr = ::showVietQr, onMarkPaid = ::markPaid, onUndo = ::undoSettlement)
        binding.rvDebts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDebts.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.debts.collect { render(it, adapter) } }
                launch { viewModel.events.collect(::showExpenseEvent) }
            }
        }
    }

    private fun render(
        state: UiState<ExpenseOverview>,
        adapter: DebtAdapter,
    ) {
        latest = (state as? UiState.Success)?.data
        val data = latest
        adapter.submitList(data?.let(::toRows).orEmpty())
        binding.cardDebtHero.isVisible = data != null
        binding.rvDebts.isVisible = data != null
        binding.stateError.root.isVisible = state is UiState.Error || state is UiState.Empty
        binding.stateError.btnRetry.isVisible = state is UiState.Error
        if (data != null) renderHero(data)
        when (state) {
            is UiState.Error -> binding.stateError.tvErrorMessage.text = state.message
            UiState.Empty -> binding.stateError.tvErrorMessage.setText(R.string.state_empty_no_trip)
            else -> Unit
        }
    }

    private fun renderHero(data: ExpenseOverview) {
        val memberCount =
            data.members
                .count { it.isActive && it.joinStatus == vn.udn.ute.tripmate.model.JoinStatus.APPROVED }
                .coerceAtLeast(1)
        val perPerson = data.budget.totalSpent / memberCount
        val uid = viewModel.currentUid
        val myPaid = if (uid != null) data.expenses.filter { it.payerId == uid }.sumOf { it.amount } else 0L
        val myNet = if (uid != null) data.netBalances[uid] ?: 0L else 0L
        binding.tvDebtAvgPerPerson.text = perPerson.toCurrencyVn()
        binding.tvDebtMySpent.text = getString(R.string.debt_my_paid, myPaid.toCurrencyVn())
        binding.tvDebtMyBalance.text =
            when {
                myNet > 0L -> getString(R.string.debt_my_receive, myNet.toCurrencyVn())
                myNet < 0L -> getString(R.string.debt_my_owe, (-myNet).toCurrencyVn())
                else -> getString(R.string.debt_my_even)
            }
    }

    private fun toRows(data: ExpenseOverview): List<DebtRow> {
        val uid = viewModel.currentUid
        val rows = mutableListOf<DebtRow>()
        val memberById = data.members.associateBy { it.uid }
        rows += DebtRow.Header(getString(R.string.debt_section_suggestions))
        if (data.suggestions.isEmpty()) rows += DebtRow.Note(getString(R.string.debt_none))
        data.suggestions.forEach { tx ->
            val receiver = memberById[tx.toId]
            val bin = VietQrPayload.resolveBin(receiver?.bankCode)
            val acct = receiver?.bankAccountNo?.trim().orEmpty()
            val hasBank = bin != null && acct.matches(Regex("[0-9A-Za-z]{3,30}"))
            rows +=
                DebtRow.Suggestion(
                    tx = tx,
                    fromName = data.memberName(tx.fromId),
                    toName = data.memberName(tx.toId),
                    canSettle = ExpenseViewModel.canSettle(uid, tx.fromId, tx.toId, data.leaderId),
                    fromAvatarUrl = memberById[tx.fromId]?.avatarUrl,
                    hasReceiverBank = hasBank,
                )
        }
        if (data.settlements.isNotEmpty()) {
            rows += DebtRow.Header(getString(R.string.debt_section_settled))
            data.settlements.sortedByDescending { it.settledAtMillis }.forEach { s ->
                val who = getString(R.string.debt_from_to, data.memberName(s.fromId), data.memberName(s.toId))
                val detail = getString(R.string.debt_done_transfer, s.amount.toCurrencyVn())
                rows +=
                    DebtRow.Settled(
                        settlementId = s.id,
                        text = who,
                        canUndo = ExpenseViewModel.canSettle(uid, s.fromId, s.toId, data.leaderId),
                        subText = "$detail · ${getString(methodLabel(s.paymentMethod))}",
                        fromAvatarUrl = memberById[s.fromId]?.avatarUrl,
                    )
            }
        }
        rows += DebtRow.Header(getString(R.string.debt_section_balances))
        data.netBalances.entries.sortedBy { data.memberName(it.key).lowercase() }.forEach { (id, amount) ->
            rows += DebtRow.Balance(id, data.memberName(id), amount)
        }
        rows += DebtRow.Note(getString(R.string.debt_note))
        return rows
    }

    private fun methodLabel(method: PaymentMethod): Int =
        when (method) {
            PaymentMethod.VIETQR -> R.string.debt_method_vietqr
            PaymentMethod.BANK_TRANSFER -> R.string.debt_method_bank
            PaymentMethod.CASH -> R.string.debt_method_cash
        }

    private fun markPaid(row: DebtRow.Suggestion) {
        if (!row.canSettle) {
            toast(R.string.debt_no_permission)
            return
        }
        val payload = shownQr[row.key]
        val method = if (payload != null) PaymentMethod.VIETQR else PaymentMethod.CASH
        val id = viewModel.markPaid(row.tx, method, payload) ?: return
        binding.root.showSnackbar(getString(R.string.debt_settled_done), getString(R.string.expense_undo)) {
            viewModel.undoSettlement(id)
        }
    }

    private fun undoSettlement(settlementId: String) {
        viewModel.undoSettlement(settlementId)
        binding.root.showSnackbar(getString(R.string.debt_settlement_undone))
    }

    private fun showVietQr(row: DebtRow.Suggestion) {
        val receiver = latest?.members?.firstOrNull { it.uid == row.tx.toId }
        val payload =
            try {
                VietQrPayload.transfer(
                    VietQrPayload.resolveBin(receiver?.bankCode).orEmpty(),
                    receiver?.bankAccountNo?.trim().orEmpty(),
                    row.tx.amount,
                )
            } catch (e: IllegalArgumentException) {
                toast(R.string.vietqr_no_bank)
                return
            }
        val bitmap =
            try {
                QrCodes.bitmap(payload, QR_SIZE_PX)
            } catch (e: WriterException) {
                toast(R.string.vietqr_no_bank)
                return
            }
        shownQr[row.key] = payload
        val dialog = DialogVietqrBinding.inflate(layoutInflater)
        dialog.ivVietQr.setImageBitmap(bitmap)
        dialog.tvVietQrInfo.text =
            getString(
                R.string.vietqr_info,
                receiver?.bankAccountName ?: row.toName,
                row.tx.amount.toCurrencyVn(),
            )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.vietqr_title, row.toName))
            .setView(dialog.root)
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    private fun toast(res: Int) {
        if (isAdded) Toast.makeText(requireContext(), res, Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        binding.rvDebts.adapter = null
        latest = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val QR_SIZE_PX = 480

        fun newInstance() = DebtSplitFragment()
    }
}
