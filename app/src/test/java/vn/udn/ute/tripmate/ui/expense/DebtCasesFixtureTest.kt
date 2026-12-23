package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.testutil.MiniJson

/**
 * TC-20 (DAC_TA_V7 Mục 9): đọc test-fixtures/debt_cases.json, cùng tệp mà test Cloud Function (balance.ts, leaveTrip)
 * đọc, để logic Kotlin và logic server cho cùng số dư ròng.
 */
@Suppress("UNCHECKED_CAST")
class DebtCasesFixtureTest {
    private val root = MiniJson.parse(MiniJson.fixture("test-fixtures/debt_cases.json").readText()) as Map<String, Any?>
    private val members = root["members"] as List<String>
    private val expenses =
        (root["expenses"] as List<Map<String, Any?>>).map {
            DebtSimplifier.ExpenseRecord(it["payerId"] as String, it["amount"] as Long, longMap(it["splits"]))
        }
    private val cases = root["cases"] as List<Map<String, Any?>>

    private fun longMap(raw: Any?): Map<String, Long> = (raw as Map<String, Any?>).mapValues { it.value as Long }

    private fun txs(raw: Any?): List<DebtSimplifier.DebtTx> =
        (raw as List<Map<String, Any?>>).map {
            DebtSimplifier.DebtTx(it["fromId"] as String, it["toId"] as String, it["amount"] as Long)
        }

    @Test fun fixtureCoversTc01ToTc05() {
        assertEquals(listOf("TC-01", "TC-02", "TC-03", "TC-04", "TC-05"), cases.map { it["id"] })
    }

    @Test fun netBalanceCasesMatch() {
        cases.filter { it["kind"] == "netBalances" }.forEach { c ->
            val net = DebtSimplifier.computeNetBalances(members, expenses, txs(c["settlements"]))
            assertEquals(c["id"].toString(), longMap(c["expectedNet"]), net)
            assertTrue(DebtSimplifier.isBalanced(net))
            c["expectedTransactions"]?.let { assertEquals(c["id"].toString(), txs(it), DebtSimplifier.simplifyDebts(net)) }
        }
    }

    @Test fun simplifyCaseMatches() {
        cases.filter { it["kind"] == "simplify" }.forEach { c ->
            assertEquals(c["id"].toString(), txs(c["expectedTransactions"]), DebtSimplifier.simplifyDebts(longMap(c["net"])))
        }
    }

    @Test fun splitEquallyCaseMatches() {
        cases.filter { it["kind"] == "splitEqually" }.forEach { c ->
            val result = DebtSimplifier.splitEqually(c["amount"] as Long, c["memberIds"] as List<String>)
            assertEquals(c["id"].toString(), longMap(c["expectedSplits"]), result)
        }
    }
}
