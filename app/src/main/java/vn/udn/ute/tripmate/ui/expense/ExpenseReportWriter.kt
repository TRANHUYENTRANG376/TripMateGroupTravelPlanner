package vn.udn.ute.tripmate.ui.expense

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.utils.XlsxWriter
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import java.io.OutputStream
import java.util.Locale

/**
 * Báo cáo chuyến đi (Hiền, H-04): PDF bằng PdfDocument, Excel .xlsx (XlsxWriter, ZIP + XML) và CSV UTF-8 BOM.
 * Các phần lịch trình / chi tiêu + dư nợ / ảnh hóa đơn theo công tắc ở màn Xuất báo cáo (Options).
 * Chữ lấy từ @string. Trang A4 595x842 pt; phông hệ thống hiển thị đủ dấu tiếng Việt.
 */
internal class ExpenseReportWriter(
    private val context: Context,
) {
    data class Options(
        val includeSchedule: Boolean = true,
        val includeExpenses: Boolean = true,
        val includeReceipts: Boolean = true,
    )

    fun writeCsv(
        output: OutputStream,
        data: ExpenseOverview,
    ) {
        ExpenseCsvWriter.write(output, csvRows(data), context.getString(R.string.csv_header))
    }

    fun csvRows(data: ExpenseOverview): List<ExpenseCsvWriter.Row> =
        data.expenses.map {
            ExpenseCsvWriter.Row(
                date = ExpenseDates.format(it.expenseDateMillis),
                title = it.title,
                payer = data.memberName(it.payerId),
                category = context.getString(ExpenseCategory.fromId(it.categoryId).labelRes()),
                amount = it.amount,
            )
        }

    /** Excel: sheet Tổng quan luôn có; Chi tiêu, Dư nợ, Lịch trình theo Options. Số tiền ghi dạng số. */
    fun writeXlsx(
        output: OutputStream,
        data: ExpenseOverview,
        activities: List<Activity>,
        options: Options = Options(),
    ) {
        val sheets = mutableListOf<XlsxWriter.Sheet>()
        val trip = data.trip
        sheets +=
            XlsxWriter.Sheet(
                context.getString(R.string.report_sheet_overview),
                listOf(
                    listOf(context.getString(R.string.report_col_item), context.getString(R.string.report_col_value)),
                    listOf(context.getString(R.string.report_col_trip), trip?.title.orEmpty()),
                    listOf(context.getString(R.string.report_col_destination), trip?.destination.orEmpty()),
                    listOf(context.getString(R.string.report_col_code), trip?.tripCode.orEmpty()),
                    listOf(context.getString(R.string.report_col_members), data.approvedMemberCount()),
                    listOf(context.getString(R.string.report_col_total_spent), data.budget.totalSpent),
                    listOf(context.getString(R.string.report_col_expense_count), data.expenses.size),
                ),
                listOf(26.0, 40.0),
            )
        if (options.includeExpenses) {
            val header = context.getString(R.string.csv_header).split(',')
            sheets +=
                XlsxWriter.Sheet(
                    context.getString(R.string.report_expenses),
                    listOf(header) + csvRows(data).map { listOf(it.date, it.title, it.payer, it.category, it.amount) },
                    listOf(14.0, 36.0, 22.0, 16.0, 16.0),
                )
            sheets +=
                XlsxWriter.Sheet(
                    context.getString(R.string.report_debts),
                    listOf(
                        listOf(
                            context.getString(R.string.report_col_from),
                            context.getString(R.string.report_col_to),
                            context.getString(R.string.report_col_amount),
                        ),
                    ) + data.suggestions.map { listOf(data.memberName(it.fromId), data.memberName(it.toId), it.amount) },
                    listOf(24.0, 24.0, 16.0),
                )
        }
        if (options.includeSchedule) {
            sheets +=
                XlsxWriter.Sheet(
                    context.getString(R.string.report_schedule),
                    listOf(
                        listOf(
                            context.getString(R.string.report_col_day),
                            context.getString(R.string.report_col_start),
                            context.getString(R.string.report_col_end),
                            context.getString(R.string.report_col_activity),
                            context.getString(R.string.report_col_place),
                        ),
                    ) +
                        sortedActivities(activities).map {
                            listOf(it.dayIndex, clock(it.startTimeMin), clock(it.endTimeMin), it.title, it.location)
                        },
                    listOf(8.0, 10.0, 10.0, 36.0, 36.0),
                )
        }
        XlsxWriter.write(output, sheets)
    }

    /** @param receipts ảnh hóa đơn đã tải về theo expenseId (thiếu ảnh nào thì bỏ qua ảnh đó). */
    fun writePdf(
        output: OutputStream,
        data: ExpenseOverview,
        activities: List<Activity>,
        receipts: Map<String, Bitmap>,
        options: Options = Options(),
    ) {
        val pdf = PdfDocument()
        try {
            Pages(pdf, context.getColor(R.color.color_primary))
                .apply {
                    val trip = data.trip
                    banner(
                        context.getString(R.string.report_heading),
                        trip?.let { context.getString(R.string.report_trip, it.title, it.destination) }.orEmpty(),
                    )
                    trip?.tripCode?.takeIf { it.isNotBlank() }?.let { muted(context.getString(R.string.report_code_line, it)) }
                    muted(context.getString(R.string.report_members_line, data.approvedMemberCount(), data.budget.totalSpent.toCurrencyVn()))

                    if (options.includeSchedule) {
                        section(context.getString(R.string.report_schedule))
                        if (activities.isEmpty()) muted(context.getString(R.string.report_no_activity))
                        var lastDay = -1
                        sortedActivities(activities).forEach { a ->
                            if (a.dayIndex != lastDay) {
                                lastDay = a.dayIndex
                                subheading(context.getString(R.string.day_label, a.dayIndex))
                            }
                            row("${clock(a.startTimeMin)} - ${clock(a.endTimeMin)}   ${a.title}", a.location)
                        }
                    }

                    if (options.includeExpenses) {
                        section(context.getString(R.string.report_expenses))
                        val rows = csvRows(data)
                        if (rows.isEmpty()) muted(context.getString(R.string.expense_list_empty))
                        rows.forEach { r ->
                            row("${r.date}   ${r.title}", r.amount.toCurrencyVn(), bold = true)
                            muted(context.getString(R.string.report_expense_sub, r.payer, r.category))
                        }
                        divider()
                        row(context.getString(R.string.report_total_label), data.budget.totalSpent.toCurrencyVn(), bold = true)
                        if (data.invalidExpenseIds.isNotEmpty()) {
                            muted(context.getString(R.string.expense_invalid_warning, data.invalidExpenseIds.size))
                        }

                        section(context.getString(R.string.report_debts))
                        if (data.suggestions.isEmpty()) muted(context.getString(R.string.debt_none))
                        data.suggestions.forEach { tx ->
                            row(
                                context.getString(R.string.debt_from_to, data.memberName(tx.fromId), data.memberName(tx.toId)),
                                tx.amount.toCurrencyVn(),
                            )
                        }
                    }

                    if (options.includeReceipts) {
                        data.expenses.forEach { e ->
                            val bitmap = receipts[e.id] ?: return@forEach
                            image(context.getString(R.string.report_receipt, e.title), bitmap)
                        }
                    }
                    footer(context.getString(R.string.report_footer))
                }.finish()
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private fun sortedActivities(activities: List<Activity>) = activities.sortedWith(compareBy({ it.dayIndex }, { it.orderIndex }))

    private fun clock(minutes: Int): String = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

    /** Trình bày từng dòng, tự sang trang khi hết chỗ; có dải tiêu đề, tiêu đề mục, hàng hai cột (tiền căn phải). */
    private class Pages(
        private val pdf: PdfDocument,
        private val accent: Int,
    ) {
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private var page: PdfDocument.Page? = null
        private var number = 0
        private var y = 0f

        private fun newPage() {
            page?.let(pdf::finishPage)
            number++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, number).create())
            y = TOP
        }

        private fun ensure(space: Float) {
            if (page == null || y + space > BOTTOM) newPage()
        }

        private fun fit(
            value: String,
            maxWidth: Float,
        ): String {
            if (text.measureText(value) <= maxWidth) return value
            var shown = value
            while (shown.isNotEmpty() && text.measureText("$shown…") > maxWidth) shown = shown.dropLast(1)
            return "$shown…"
        }

        fun banner(
            title: String,
            subtitle: String,
        ) {
            ensure(BANNER_H)
            val canvas = page?.canvas ?: return
            fill.color = accent
            canvas.drawRoundRect(RectF(LEFT, y - 25f, RIGHT, y - 25f + BANNER_H), 12f, 12f, fill)
            text.color = Color.WHITE
            text.typeface = Typeface.DEFAULT_BOLD
            text.textSize = 20f
            canvas.drawText(fit(title, RIGHT - LEFT - 32f), LEFT + 16f, y + 4f, text)
            text.typeface = Typeface.DEFAULT
            text.textSize = 12f
            canvas.drawText(fit(subtitle, RIGHT - LEFT - 32f), LEFT + 16f, y + 26f, text)
            text.color = INK
            y += BANNER_H - 6f
        }

        fun section(title: String) {
            ensure(SECTION_SPACE)
            y += 10f
            text.typeface = Typeface.DEFAULT_BOLD
            text.textSize = 15f
            text.color = accent
            page?.canvas?.drawText(fit(title, RIGHT - LEFT), LEFT, y, text)
            fill.color = accent
            page?.canvas?.drawRect(LEFT, y + 6f, RIGHT, y + 7.5f, fill)
            text.color = INK
            text.typeface = Typeface.DEFAULT
            y += 24f
        }

        fun subheading(value: String) {
            ensure(20f)
            text.typeface = Typeface.DEFAULT_BOLD
            text.textSize = 12f
            page?.canvas?.drawText(fit(value, RIGHT - LEFT), LEFT, y, text)
            text.typeface = Typeface.DEFAULT
            y += 17f
        }

        fun row(
            left: String,
            right: String,
            bold: Boolean = false,
        ) {
            ensure(18f)
            val canvas = page?.canvas ?: return
            text.textSize = 11f
            text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val rightWidth = text.measureText(right)
            canvas.drawText(fit(left, RIGHT - LEFT - rightWidth - 16f), LEFT, y, text)
            canvas.drawText(right, RIGHT - rightWidth, y, text)
            text.typeface = Typeface.DEFAULT
            y += 16f
        }

        fun muted(value: String) {
            ensure(16f)
            text.textSize = 10f
            text.color = MUTED
            page?.canvas?.drawText(fit(value, RIGHT - LEFT), LEFT, y, text)
            text.color = INK
            y += 15f
        }

        fun divider() {
            ensure(10f)
            fill.color = RULE
            page?.canvas?.drawRect(LEFT, y - 6f, RIGHT, y - 5f, fill)
            y += 8f
        }

        fun image(
            caption: String,
            bitmap: Bitmap,
        ) {
            if (page == null || y > IMAGE_BREAK) newPage()
            subheading(caption)
            val scale = minOf(IMAGE_W / bitmap.width, IMAGE_H / bitmap.height)
            val target = RectF(LEFT, y, LEFT + bitmap.width * scale, y + bitmap.height * scale)
            page?.canvas?.drawBitmap(bitmap, null, target, text)
            y = target.bottom + 20f
        }

        fun footer(value: String) {
            ensure(30f)
            y += 14f
            muted(value)
        }

        fun finish() {
            if (page == null) newPage()
            page?.let(pdf::finishPage)
            page = null
        }

        private companion object {
            const val PAGE_W = 595
            const val PAGE_H = 842
            const val LEFT = 40f
            const val RIGHT = 555f
            const val TOP = 60f
            const val BOTTOM = 800f
            const val IMAGE_BREAK = 550f
            const val BANNER_H = 64f
            const val SECTION_SPACE = 60f
            const val IMAGE_W = 450f
            const val IMAGE_H = 200f
            val INK = Color.rgb(15, 23, 42)
            val MUTED = Color.rgb(107, 114, 128)
            val RULE = Color.rgb(229, 231, 235)
        }
    }
}

/** Số thành viên thật của chuyến: chỉ người đã duyệt và còn trong nhóm (cùng cách đếm với màn Tổng quan chi tiêu). */
private fun ExpenseOverview.approvedMemberCount(): Int =
    members.count { it.isActive && it.joinStatus == vn.udn.ute.tripmate.model.JoinStatus.APPROVED }
