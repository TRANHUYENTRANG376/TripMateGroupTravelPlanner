package vn.udn.ute.tripmate

import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.data.remote.sql.FirebaseTokenInterceptor
import vn.udn.ute.tripmate.data.remote.sql.SqlApi
import vn.udn.ute.tripmate.data.remote.sql.SqlExpenseSummary
import vn.udn.ute.tripmate.data.remote.sql.SqlHealth
import vn.udn.ute.tripmate.data.remote.sql.SqlReport
import vn.udn.ute.tripmate.data.remote.sql.SqlReportExpense
import vn.udn.ute.tripmate.data.remote.sql.SqlReportMember
import vn.udn.ute.tripmate.data.remote.sql.SqlReportTrip
import vn.udn.ute.tripmate.data.remote.sql.SqlStats
import vn.udn.ute.tripmate.data.repository.SqlStatsRepository
import vn.udn.ute.tripmate.utils.SqlReportCsv
import java.io.IOException

class SqlStatsTest {
    private class FakeApi(
        private val failure: Exception? = null,
    ) : SqlApi {
        var calls = 0

        private fun <T> answer(value: T): T {
            calls++
            failure?.let { throw it }
            return value
        }

        override suspend fun health() = answer(SqlHealth(ok = true))

        override suspend fun myStats() = answer(SqlStats(trips = 2, favorites = 3, reviews = 1))

        override suspend fun expenseSummary(tripId: String) = answer(SqlExpenseSummary(totalSpent = 10L))

        override suspend fun report(tripId: String) = answer(SqlReport())
    }

    @Test
    fun serverAnswers_valuesArePassedThrough() =
        runTest {
            val repository = SqlStatsRepository(FakeApi())
            assertTrue(repository.isAvailable())
            assertEquals(SqlStats(2, 3, 1), repository.myStats())
            assertEquals(10L, repository.expenseSummary("t1")?.totalSpent)
        }

    @Test
    fun serverDown_everythingIsNullWithoutThrowing() =
        runTest {
            val repository = SqlStatsRepository(FakeApi(IOException("tắt")))
            assertEquals(false, repository.isAvailable())
            assertNull(repository.myStats())
            assertNull(repository.expenseSummary("t1"))
            assertNull(repository.report("t1"))
        }

    @Test
    fun blankTripId_doesNotCallServer() =
        runTest {
            val api = FakeApi()
            assertNull(SqlStatsRepository(api).expenseSummary(""))
            assertNull(SqlStatsRepository(api).report(""))
            assertEquals(0, api.calls)
        }

    @Test(expected = CancellationException::class)
    fun cancellation_isNotSwallowed() =
        runTest {
            SqlStatsRepository(FakeApi(CancellationException())).myStats()
        }

    @Test
    fun serverJson_parsesAndMissingFieldsKeepDefaults() {
        val json =
            """{"totalBudget":5000000,"totalSpent":400000,"expenseCount":2,
            "categories":[{"category":"FOOD","total":300000,"count":1}],
            "balances":[{"name":"Bình","paid":100000,"share":200000,"balance":-100000}]}"""
        val summary = Gson().fromJson(json, SqlExpenseSummary::class.java)
        assertEquals(5_000_000L, summary.totalBudget)
        assertEquals("FOOD", summary.categories.single().category)
        assertEquals(-100_000L, summary.balances.single().balance)

        val empty = Gson().fromJson("{}", SqlReport::class.java)
        assertTrue(empty.members.isEmpty())
        assertEquals("", empty.trip.title)
    }

    @Test
    fun interceptor_addsBearerTokenOnlyWhenSignedIn() {
        assertEquals("Bearer abc", sentAuthorization { "abc" })
        assertNull(sentAuthorization { null })
    }

    private fun sentAuthorization(token: () -> String?): String? {
        var sent: String? = null
        val answerLocally =
            Interceptor { chain ->
                sent = chain.request().header("Authorization")
                Response
                    .Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
        OkHttpClient
            .Builder()
            .addInterceptor(FirebaseTokenInterceptor(token))
            .addInterceptor(answerLocally)
            .build()
            .newCall(Request.Builder().url("http://10.0.2.2:3000/health").build())
            .execute()
            .close()
        return sent
    }

    @Test
    fun csv_keepsNegativeNumbersAndBlocksFormulas() {
        val report =
            SqlReport(
                trip = SqlReportTrip(code = "TRIP-AB12", title = "Đà Lạt, 3 ngày"),
                members = listOf(SqlReportMember(name = "=HYPERLINK(1)", role = "MEMBER", balance = -60_000L)),
                expenses = listOf(SqlReportExpense(date = 1_797_724_800_000L, title = "Lẩu", amount = 300_000L)),
            )
        val csv = SqlReportCsv.build(report, SqlReportCsv.Headers("chuyen", "thanhvien", "hoatdong", "khoanchi"))
        assertTrue(csv.startsWith("﻿chuyen\r\n"))
        assertTrue(csv.contains("\"Đà Lạt, 3 ngày\""))
        assertTrue(csv.contains("'=HYPERLINK(1),MEMBER,0,0,-60000"))
        assertTrue(csv.contains("20/12/2026,Lẩu,,,300000"))
    }
}
