package vn.udn.ute.tripmate.ui.expense

import java.io.OutputStream

/** CSV UTF-8 BOM để Excel trên Windows đọc tiếng Việt. */
object ExpenseCsvWriter {
    data class Row(
        val date: String,
        val title: String,
        val payer: String,
        val category: String,
        val amount: Long,
    )

    const val DEFAULT_HEADER = "Ngày,Tên khoản chi,Người thanh toán,Danh mục,Số tiền (VND)"

    /** @param header dòng tiêu đề (màn Xuất báo cáo truyền R.string.csv_header). */
    fun write(
        output: OutputStream,
        rows: List<Row>,
        header: String = DEFAULT_HEADER,
    ) {
        output.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val lines =
            buildString {
                append(header).append("\r\n")
                rows.forEach { r ->
                    append(
                        listOf(r.date, r.title, r.payer, r.category, r.amount.toString())
                            .joinToString(",") { escapeCsv(it) },
                    )
                    append("\r\n")
                }
            }
        output.write(lines.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun escapeCsv(raw: String): String {
        // Chặn CSV injection khi mở bằng Excel (cột nhập từ người dùng).
        val safe = if (raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'" + raw else raw
        return if (safe.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }
}
