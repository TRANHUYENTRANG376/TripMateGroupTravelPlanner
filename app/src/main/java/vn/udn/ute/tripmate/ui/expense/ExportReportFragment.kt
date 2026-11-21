package vn.udn.ute.tripmate.ui.expense

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExportReportFragment : DialogFragment() {
    companion object {
        fun newInstance(tripId: Long) = ExportReportFragment().apply { arguments = FinanceTripArgs.of(tripId) }
    }

    private var loaded: ExpenseRoomRepository.Snapshot? = null
    private var csvButton: Button? = null
    private var pdfButton: Button? = null


    private var lastUri: Uri? = null
    private var lastMime = "application/pdf"

    // Xuat file CSV
    private val exportCsv = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val output = requireContext()
                    .contentResolver
                    .openOutputStream(uri)
                    ?: error("Không mở được tệp CSV")

                output.use { stream ->
                    ExpenseCsvWriter.write(
                        stream,
                        expenseRows()
                    )
                }

                lastUri = uri
                lastMime = "text/csv"
                toast("Đã xuất CSV thành công")

            }.onFailure {
                toast("Lỗi xuất CSV: ${it.message}")
            }
        }
    }

    // Xuat file PDF
    private val exportPdf = registerForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/pdf"
        )
    ) { uri ->
        if (uri != null) {
            runCatching {
                val output = requireContext()
                    .contentResolver
                    .openOutputStream(uri)
                    ?: error("Không mở được tệp PDF")

                output.use { stream ->
                    val pdf = createPdf()

                    try {
                        pdf.writeTo(stream)
                    } finally {
                        pdf.close()
                    }
                }

                lastUri = uri
                lastMime = "application/pdf"
                toast("Đã xuất PDF thành công")

            }.onFailure {
                toast("Lỗi xuất PDF: ${it.message}")
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        parent: ViewGroup?,
        state: Bundle?
    ): View {

        val context = requireContext()
        val density = resources.displayMetrics.density

        val paddingHorizontal = (20 * density).toInt()
        val paddingVertical = (16 * density).toInt()

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                paddingHorizontal,
                paddingVertical,
                paddingHorizontal,
                paddingVertical
            )
        }

        // Tieu de
        layout.addView(
            TextView(context).apply {
                text = "Xuất báo cáo chuyến đi"
                textSize = 22f
                setTextColor(Color.rgb(15, 122, 99))
            }
        )

        // Mo ta
        layout.addView(
            TextView(context).apply {
                text = """
                    Xuất thông tin chi tiêu của chuyến đi.

                    Dữ liệu lấy từ Room của chuyến đi đang chọn.
                    Gồm lịch trình, khoản chi, công nợ và ảnh hóa đơn.
                """.trimIndent()

                textSize = 14f
            }
        )

        // Nut xuat CSV
        layout.addView(
            Button(context).apply {
                text = "Xuất CSV cho Excel"
                isEnabled = false
                csvButton = this
                setOnClickListener {
                    exportCsv.launch(
                        "TripMate_ChiTieu.csv"
                    )
                }
            }
        )

        // Nut xuat PDF
        layout.addView(
            Button(context).apply {
                text = "Xuất báo cáo PDF"
                isEnabled = false
                pdfButton = this
                setOnClickListener {
                    exportPdf.launch(
                        "TripMate_BaoCao.pdf"
                    )
                }
            }
        )

        // Nut chia se
        layout.addView(
            Button(context).apply {
                text = "Chia sẻ tệp vừa xuất"

                setOnClickListener {
                    shareLatest()
                }
            }
        )

        return ScrollView(context).apply {
            addView(layout)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadSnapshot()
    }

    override fun onResume() {
        super.onResume()
        if (view != null) loadSnapshot()
    }

    private fun loadSnapshot() {
        val tripId = FinanceTripArgs.get(this)
        if (tripId == null) {
            toast("Thiếu tripId của chuyến đi")
            return
        }
        csvButton?.isEnabled = false
        pdfButton?.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { ExpenseRoomRepository(requireContext()).snapshot(tripId) }
                .onSuccess {
                    loaded = it
                    csvButton?.isEnabled = true
                    pdfButton?.isEnabled = true
                }.onFailure { toast("Không tải được dữ liệu Room: ${it.message}") }
        }
    }

    private fun expenseRows(): List<ExpenseCsvWriter.Row> {
        val snapshot = requireNotNull(loaded) { "Chưa tải xong dữ liệu Room" }
        val formatter = SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))
        return snapshot.expenses.map { expense ->
            ExpenseCsvWriter.Row(
                formatter.format(Date(expense.expenseDate)),
                expense.title,
                snapshot.memberNames[expense.payerMemberId] ?: "Thành viên #${expense.payerMemberId}",
                expense.category,
                expense.amount
            )
        }
    }

    // Tao tai lieu PDF
    private fun createPdf(): PdfDocument {
        val snapshot = requireNotNull(loaded) { "Chưa tải xong dữ liệu Room" }

        val pdf = PdfDocument()

        val paint = Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color = Color.BLACK
            textSize = 13f
        }

        var pageNumber = 0
        var currentPage: PdfDocument.Page? = null
        var y = 0f

        // Tao trang moi
        fun startPage() {

            currentPage?.let { page ->
                pdf.finishPage(page)
            }

            pageNumber++

            currentPage = pdf.startPage(
                PdfDocument.PageInfo.Builder(
                    595,
                    842,
                    pageNumber
                ).create()
            )

            y = 45f
        }

        // Viet mot dong trong PDF
        fun drawLine(
            content: String,
            fontSize: Float = 13f
        ) {

            if (
                currentPage == null ||
                y > 785f
            ) {
                startPage()
            }

            paint.textSize = fontSize
            paint.color = Color.BLACK

            val maxWidth = 510f
            var displayedText = content

            while (
                displayedText.isNotEmpty() &&
                paint.measureText(
                    displayedText
                ) > maxWidth
            ) {
                displayedText =
                    displayedText.dropLast(1)
            }

            currentPage?.canvas?.drawText(
                displayedText,
                40f,
                y,
                paint
            )

            y += fontSize + 10f
        }

        startPage()

        // Thong tin bao cao
        drawLine(
            "TripMate - Bao cao chuyen di",
            22f
        )

        drawLine("Chuyen di: ${snapshot.trip.title} - ${snapshot.trip.destination}")
        drawLine("Lich trinh", 18f)
        if (snapshot.activities.isEmpty()) drawLine("Chua co hoat dong trong lich trinh")
        snapshot.activities.forEach { activity ->
            val start = "%02d:%02d".format(Locale.US, activity.startTimeMin / 60, activity.startTimeMin % 60)
            val end = "%02d:%02d".format(Locale.US, activity.endTimeMin / 60, activity.endTimeMin % 60)
            drawLine("Ngay ${activity.dayIndex} | $start - $end | ${activity.title} (${activity.location})", 11f)
        }

        drawLine("Danh sach chi tieu", 18f)

        val rows = expenseRows()
        if (rows.isEmpty()) drawLine("Chua co khoan chi nao.")

        rows.forEach { expense ->

            drawLine(
                "${expense.date} | " +
                        "${expense.title}: " +
                        expense.amount.toCurrencyVn()
            )

            drawLine(
                "Nguoi tra: ${expense.payer} | " +
                        expense.category,
                11f
            )
        }

        // Tong chi tieu
        val totalAmount = rows.sumOf {
            it.amount
        }

        drawLine(
            "Tong chi: " +
                    totalAmount.toCurrencyVn(),
            18f
        )

        drawLine("Cong no nhom", 18f)
        val balances = snapshot.balances()
        val recommendations = DebtSimplifier.simplifyDebts(balances)
        if (recommendations.isEmpty()) drawLine("Khong con cong no can thanh toan")
        recommendations.forEach { tx ->
            drawLine("${snapshot.memberNames[tx.fromMemberId] ?: "#${tx.fromMemberId}"} -> " +
                "${snapshot.memberNames[tx.toMemberId] ?: "#${tx.toMemberId}"}: ${tx.amount.toCurrencyVn()}", 11f)
        }

        // Include each receipt that exists, not only the first image.
        snapshot.expenses.forEach { expense ->
            val path = expense.receiptImagePath ?: return@forEach
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bitmap = BitmapFactory.decodeFile(path, options) ?: return@forEach
            try {
                if (y > 550f) startPage()
                drawLine("Hoa don: ${expense.title}", 14f)
                val scale = minOf(450f / bitmap.width, 200f / bitmap.height)
                val target = RectF(40f, y, 40f + bitmap.width * scale, y + bitmap.height * scale)
                currentPage?.canvas?.drawBitmap(bitmap, null, target, paint)
                y = target.bottom + 20f
            } finally {
                bitmap.recycle()
            }
        }

        // Hoan tat trang cuoi
        currentPage?.let { page ->
            pdf.finishPage(page)
        }

        return pdf
    }

    override fun onDestroyView() {
        loaded = null
        csvButton = null
        pdfButton = null
        super.onDestroyView()
    }

    // Chia se file da xuat
    private fun shareLatest() {

        val uri = lastUri

        if (uri == null) {
            toast("Hãy xuất tệp trước")
            return
        }

        val intent = Intent(
            Intent.ACTION_SEND
        ).apply {

            type = lastMime

            putExtra(
                Intent.EXTRA_STREAM,
                uri
            )

            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        startActivity(
            Intent.createChooser(
                intent,
                "Chia sẻ báo cáo TripMate"
            )
        )
    }

    // Thong bao
    private fun toast(message: String) {

        if (isAdded) {
            Toast.makeText(
                requireContext(),
                message,
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
