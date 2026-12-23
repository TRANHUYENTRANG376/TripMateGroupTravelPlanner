package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.udn.ute.tripmate.testutil.MiniJson

/** K2: cùng bộ dữ liệu với functions/test/seedPlaces.test.mjs, để app và script nạp dữ liệu không lệch thuật toán. */
class SearchKeyFixtureTest {
    @Test
    fun khopDuLieuDungChungVoiScript() {
        val cases = MiniJson.parse(MiniJson.fixture("test-fixtures/search_key_cases.json").readText()) as List<*>
        cases.map { it as Map<*, *> }.forEach {
            assertEquals(it["input"] as String, it["expected"], (it["input"] as String).toSearchKey())
        }
    }
}
