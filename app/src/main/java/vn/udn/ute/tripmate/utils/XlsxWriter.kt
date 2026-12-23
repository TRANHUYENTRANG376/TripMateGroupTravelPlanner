package vn.udn.ute.tripmate.utils

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Ghi tệp Excel .xlsx tối giản (Office Open XML) bằng ZIP + XML, không cần thư viện ngoài:
 * mỗi sheet là danh sách hàng; chữ ghi dạng inlineStr (UTF-8, giữ nguyên dấu tiếng Việt), số ghi dạng số
 * để Excel cộng/lọc được. Hàng đầu mỗi sheet in đậm (style 1).
 */
object XlsxWriter {
    data class Sheet(
        val name: String,
        val rows: List<List<Any?>>,
        /** Độ rộng cột (đơn vị ký tự của Excel); thiếu thì dùng mặc định. */
        val columnWidths: List<Double> = emptyList(),
    )

    fun write(
        output: OutputStream,
        sheets: List<Sheet>,
    ) {
        require(sheets.isNotEmpty()) { "Cần ít nhất một sheet" }
        val zip = ZipOutputStream(output)
        zip.entry("[Content_Types].xml", contentTypes(sheets.size))
        zip.entry("_rels/.rels", ROOT_RELS)
        zip.entry("xl/workbook.xml", workbook(sheets))
        zip.entry("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
        zip.entry("xl/styles.xml", STYLES)
        sheets.forEachIndexed { i, sheet -> zip.entry("xl/worksheets/sheet${i + 1}.xml", sheetXml(sheet)) }
        zip.finish()
    }

    /** Tên sheet hợp lệ cho Excel: tối đa 31 ký tự, bỏ ký tự cấm. */
    fun sheetName(raw: String): String = raw.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().take(MAX_SHEET_NAME).ifEmpty { "Sheet" }

    /** Tên cột Excel từ chỉ số 0: 0 -> A, 25 -> Z, 26 -> AA. */
    fun columnName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % ALPHABET
            sb.insert(0, ('A' + rem))
            n = (n - 1) / ALPHABET
        }
        return sb.toString()
    }

    fun escape(text: String): String =
        buildString(text.length) {
            for (ch in text) {
                when {
                    ch == '&' -> append("&amp;")
                    ch == '<' -> append("&lt;")
                    ch == '>' -> append("&gt;")
                    ch == '"' -> append("&quot;")
                    // Ký tự điều khiển không hợp lệ trong XML 1.0 (trừ tab, xuống dòng).
                    ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r' -> append(' ')
                    else -> append(ch)
                }
            }
        }

    internal fun sheetXml(sheet: Sheet): String =
        buildString {
            append(XML_HEAD)
            append("<worksheet xmlns=\"$NS_MAIN\">")
            if (sheet.columnWidths.isNotEmpty()) {
                append("<cols>")
                sheet.columnWidths.forEachIndexed { i, w ->
                    append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
                }
                append("</cols>")
            }
            append("<sheetData>")
            sheet.rows.forEachIndexed { r, row ->
                val rowNum = r + 1
                append("<row r=\"$rowNum\">")
                row.forEachIndexed { c, value ->
                    val ref = columnName(c) + rowNum
                    val style = if (r == 0) " s=\"1\"" else ""
                    when (value) {
                        null -> Unit
                        is Number -> append("<c r=\"$ref\"$style><v>$value</v></c>")
                        is Boolean -> append("<c r=\"$ref\" t=\"b\"$style><v>${if (value) 1 else 0}</v></c>")
                        else ->
                            append("<c r=\"$ref\" t=\"inlineStr\"$style><is><t xml:space=\"preserve\">")
                                .append(escape(value.toString()))
                                .append("</t></is></c>")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }

    private fun contentTypes(count: Int): String =
        buildString {
            append(XML_HEAD)
            append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            append(
                "<Override PartName=\"/xl/workbook.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>",
            )
            append(
                "<Override PartName=\"/xl/styles.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>",
            )
            for (i in 1..count) {
                append(
                    "<Override PartName=\"/xl/worksheets/sheet$i.xml\" " +
                        "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>",
                )
            }
            append("</Types>")
        }

    private fun workbook(sheets: List<Sheet>): String =
        buildString {
            append(XML_HEAD)
            append("<workbook xmlns=\"$NS_MAIN\" xmlns:r=\"$NS_REL\"><sheets>")
            val used = HashSet<String>()
            sheets.forEachIndexed { i, s ->
                var name = sheetName(s.name)
                if (!used.add(name.lowercase())) name = sheetName("${name.take(MAX_SHEET_NAME - 3)} ${i + 1}").also { used.add(it.lowercase()) }
                append("<sheet name=\"${escape(name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>")
            }
            append("</sheets></workbook>")
        }

    private fun workbookRels(count: Int): String =
        buildString {
            append(XML_HEAD)
            append("<Relationships xmlns=\"$NS_PKG_REL\">")
            for (i in 1..count) {
                append(
                    "<Relationship Id=\"rId$i\" Type=\"$NS_REL/worksheet\" Target=\"worksheets/sheet$i.xml\"/>",
                )
            }
            append("<Relationship Id=\"rId${count + 1}\" Type=\"$NS_REL/styles\" Target=\"styles.xml\"/>")
            append("</Relationships>")
        }

    private fun ZipOutputStream.entry(
        name: String,
        content: String,
    ) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private const val MAX_SHEET_NAME = 31
    private const val ALPHABET = 26
    private const val XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val NS_PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val ROOT_RELS =
        XML_HEAD +
            "<Relationships xmlns=\"$NS_PKG_REL\">" +
            "<Relationship Id=\"rId1\" Type=\"$NS_REL/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>"
    private const val STYLES =
        XML_HEAD +
            "<styleSheet xmlns=\"$NS_MAIN\">" +
            "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
            "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
            "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
            "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs>" +
            "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
            "</styleSheet>"
}
