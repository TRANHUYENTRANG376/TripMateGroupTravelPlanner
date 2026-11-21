package vn.udn.ute.tripmate.ui.expense

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Recompute balances from ALL APPROVED members, including inactive historical members. */
class DebtSplitFragment : DialogFragment() {
    companion object {
        fun newInstance(tripId: Long) = DebtSplitFragment().apply { arguments = FinanceTripArgs.of(tripId) }
    }

    private var content: LinearLayout? = null

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val d = resources.displayMetrics.density
        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (16 * d).toInt(), (20 * d).toInt(), (16 * d).toInt())
        }
        content = layout
        return ScrollView(requireContext()).apply { addView(layout) }
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        render()
    }

    private fun render() {
        val id = FinanceTripArgs.get(this)
        val layout = content ?: return
        layout.removeAllViews()
        if (id == null) { message("Thiếu tripId của chuyến đi"); return }
        message("Công nợ chuyến đi (Room)", 22f)
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = ExpenseRoomRepository(requireContext())
            runCatching { repo.snapshot(id) }.onSuccess { snapshot ->
                val names = snapshot.memberNames
                val balances = try { snapshot.balances() } catch (e: Exception) {
                    message("Không tính được công nợ: ${e.message}")
                    return@onSuccess
                }
                val suggested = DebtSimplifier.simplifyDebts(balances)
                if (snapshot.expenses.isEmpty()) message("Chưa có khoản chi nào.")
                if (suggested.isEmpty()) message("Không còn khoản nợ cần thanh toán")
                val qrByTx = mutableMapOf<DebtSimplifier.DebtTx, String>()
                suggested.forEach { tx ->
                    message("${names[tx.fromMemberId] ?: "#${tx.fromMemberId}"} → ${names[tx.toMemberId] ?: "#${tx.toMemberId}"}: ${tx.amount.toCurrencyVn()}")
                    val button = Button(requireContext()).apply { text = "Đã chuyển tiền (lưu Room)" }
                    layout.addView(button)
                    button.setOnClickListener {
                        button.isEnabled = false
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching { repo.markCompleted(id, tx, qrByTx[tx]) }.onSuccess { render() }
                                .onFailure {
                                    button.isEnabled = true
                                    errorToast(it.message)
                                }
                        }
                    }
                    val qrButton = Button(requireContext()).apply { text = "Hiển thị VietQR chuyển khoản" }
                    layout.addView(qrButton)
                    qrButton.setOnClickListener {
                        qrButton.isEnabled = false
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching {
                                val bank = repo.bankDestination(id, tx.toMemberId)
                                    ?: error("Người nhận chưa có mã BIN ngân hàng 6 số và số tài khoản hợp lệ")
                                bank to VietQrPayload.transfer(bank.bin, bank.account, tx.amount)
                            }.onSuccess { (bank, payload) ->
                                qrByTx[tx] = payload
                                showVietQr(payload, bank.holderName, tx.amount)
                            }.onFailure { errorToast(it.message) }
                            qrButton.isEnabled = true
                        }
                    }
                }
                val finished = snapshot.settlements.filter { it.status == "COMPLETED" }
                if (finished.isNotEmpty()) message("Giao dịch đã hoàn thành — có thể hoàn tác", 18f)
                finished.forEach { tx ->
                    val button = Button(requireContext()).apply {
                        text = "Hoàn tác ${names[tx.fromMemberId] ?: "#${tx.fromMemberId}"} → ${names[tx.toMemberId] ?: "#${tx.toMemberId}"} (${tx.amount.toCurrencyVn()})"
                    }
                    layout.addView(button)
                    button.setOnClickListener {
                        button.isEnabled = false
                        viewLifecycleOwner.lifecycleScope.launch {
                            runCatching { repo.undoSettlement(id, tx.settlementId) }.onSuccess { render() }
                                .onFailure {
                                    button.isEnabled = true
                                    errorToast(it.message)
                                }
                        }
                    }
                }
                message("VietQR dùng tài khoản người nhận trong Room; nhấn 'Đã chuyển tiền' sau khi thực sự thanh toán. Ứng dụng không tự xác nhận ngân hàng.", 12f)
            }.onFailure { message("Lỗi tải công nợ Room: ${it.message}") }
        }
    }

    private fun showVietQr(payload: String, accountName: String, amount: Long) {
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 400, 400)
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
        }
        val image = ImageView(requireContext()).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            setPadding(12, 12, 12, 12)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("VietQR: $accountName – ${amount.toCurrencyVn()}")
            .setView(image)
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun message(value: String, size: Float = 16f) {
        content?.addView(TextView(requireContext()).apply {
            text = value
            textSize = size
            setPadding(0, 8, 0, 8)
        })
    }

    private fun errorToast(value: String?) {
        if (isAdded) Toast.makeText(requireContext(), "Lỗi Room: $value", Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        content = null
        super.onDestroyView()
    }
}
