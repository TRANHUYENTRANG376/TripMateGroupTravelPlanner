package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class XlsxWriterTest {
    @Test fun writesValidZipWithVietnameseText() {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(
            out,
            listOf(XlsxWriter.Sheet("Chi tiêu", listOf(listOf("Mục", "Số tiền"), listOf("Ăn tối & hải sản", 1280000)))),
        )
        val names = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.forEach { names[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
        }
        assertTrue(names.containsKey("xl/workbook.xml"))
        val sheet = names.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Ăn tối &amp; hải sản"))
        assertTrue(sheet.contains("<v>1280000</v>"))
    }

    @Test fun columnNames() {
        assertEquals("A", XlsxWriter.columnName(0))
        assertEquals("AA", XlsxWriter.columnName(26))
    }
}
