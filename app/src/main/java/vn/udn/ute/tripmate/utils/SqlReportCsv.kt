package vn.udn.ute.tripmate.utils

import vn.udn.ute.tripmate.data.remote.sql.SqlReport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Hàm thuần: báo cáo SQL -> CSV có BOM (Excel đọc đúng tiếng Việt). */
object SqlReportCsv {
    /** Mỗi dòng tiêu đề là danh sách tên cột cách nhau bằng dấu phẩy, lấy từ strings. */
    data class Headers(
        val trip: String,
        val members: String,
        val activities: String,
        val expenses: String,
    )

    private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of(Constants.TIME_ZONE_ID))

    fun build(
        report: SqlReport,
        headers: Headers,
    ): String =
        buildString {
            append('\uFEFF')
            val t = report.trip
            line(headers.trip)
            row(t.code, t.title, t.destination, date(t.startDate), date(t.endDate), t.totalBudget, t.totalSpent, t.memberCount)
            line("")
            line(headers.members)
            report.members.forEach { row(it.name, it.role, it.paid, it.share, it.balance) }
            line("")
            line(headers.activities)
            report.activities.forEach { row(it.day, clock(it.startMin), clock(it.endMin), it.title, it.location, it.cost) }
            line("")
            line(headers.expenses)
            report.expenses.forEach { row(date(it.date), it.title, it.payer, it.category, it.amount) }
        }

    private fun date(millis: Long): String = DATE.format(Instant.ofEpochMilli(millis))

    private fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    private fun StringBuilder.line(text: String) {
        append(text).append("\r\n")
    }

    private fun StringBuilder.row(vararg cells: Any) = line(cells.joinToString(",") { cell(it) })

    /** Số giữ nguyên (kể cả số âm). Chữ do người dùng nhập thì chặn công thức Excel (CSV injection). */
    private fun cell(value: Any): String {
        if (value is Number) return value.toString()
        val raw = value.toString()
        val safe = if (raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$raw" else raw
        return if (safe.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }
}
