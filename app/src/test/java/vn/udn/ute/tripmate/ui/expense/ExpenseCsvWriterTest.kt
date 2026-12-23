package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class ExpenseCsvWriterTest {
    @Test fun csvEscapesAndContainsUtf8Bom() {
        val output = ByteArrayOutputStream()
        ExpenseCsvWriter.write(
            output,
            listOf(
                ExpenseCsvWriter.Row("21/11/2026", "Ăn \"tối\", nhóm", "Mai Hiền", "Ăn uống", 500_000L),
                ExpenseCsvWriter.Row("22/11/2026", "=2+3", "Trang", "Khác", 100L),
            ),
        )
        val bytes = output.toByteArray()
        assertEquals(0xEF, bytes[0].toInt() and 0xFF)
        assertEquals(0xBB, bytes[1].toInt() and 0xFF)
        assertEquals(0xBF, bytes[2].toInt() and 0xFF)
        val text = bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8)
        assertTrue(text.contains("\"Ăn \"\"tối\"\", nhóm\""))
        assertTrue(text.contains("'=2+3"))
    }
}
