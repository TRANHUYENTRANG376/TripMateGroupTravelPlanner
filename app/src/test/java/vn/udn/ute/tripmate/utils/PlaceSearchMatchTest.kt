package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.data.repository.PlaceRepository
import java.text.Normalizer

class PlaceSearchMatchTest {
    @Test
    fun keywordInMiddleOfName_matches() {
        assertTrue(PlaceSearchMatch.nameMatches("Hồ Xuân Hương", "ho xuan huong", "xuân hương".toSearchKey()))
        assertTrue(PlaceSearchMatch.nameMatches("Hồ Xuân Hương", "", "xuan huong"))
        assertFalse(PlaceSearchMatch.nameMatches("Chợ đêm Đà Lạt", "cho dem da lat", "xuan huong"))
        assertTrue(PlaceSearchMatch.nameMatches("Bất kỳ", "bat ky", ""))
    }

    @Test
    fun destinationTypedDifferently_stillMatches() {
        listOf("Đà Lạt", "Da Lat", "dalat", "TP. Đà Lạt", "Đà Lạt, Lâm Đồng", "  ĐÀ  LẠT ").forEach {
            assertTrue(it, PlaceSearchMatch.destinationMatches("Đà Lạt", it))
        }
        assertFalse(PlaceSearchMatch.destinationMatches("Đà Lạt", "Đà Nẵng"))
        assertFalse(PlaceSearchMatch.destinationMatches("Đà Lạt", ""))
        assertFalse(PlaceSearchMatch.destinationMatches("", "Đà Lạt"))
    }

    @Test
    fun destinationVariants_includeComposedForm_forUnikeyDecomposedInput() {
        val decomposed = Normalizer.normalize("Đà Lạt", Normalizer.Form.NFD)
        val variants = PlaceRepository.destinationVariants(decomposed).orEmpty()
        assertTrue(variants.contains("Đà Lạt"))
        assertTrue(variants.contains("da lat"))
        assertEquals(null, PlaceRepository.destinationVariants("   "))
    }

    @Test
    fun destinationVariants_includeTitleCase_forTripTypedInLowercase() {
        listOf("Đà lạt", "đà lạt", "ĐÀ LẠT", "  đà   lạt ").forEach {
            assertTrue(it, PlaceRepository.destinationVariants(it).orEmpty().contains("Đà Lạt"))
        }
        assertEquals("Phú Quốc", PlaceRepository.titleCase("phú quốc"))
    }
}
