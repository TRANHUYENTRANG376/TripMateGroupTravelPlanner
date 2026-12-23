package vn.udn.ute.tripmate.data.repository

import kotlinx.coroutines.CancellationException
import vn.udn.ute.tripmate.data.remote.sql.SqlApi
import vn.udn.ute.tripmate.data.remote.sql.SqlExpenseSummary
import vn.udn.ute.tripmate.data.remote.sql.SqlReport
import vn.udn.ute.tripmate.data.remote.sql.SqlStats

/**
 * Số liệu từ bản sao SQL. Đây là phần phụ: mọi lỗi (server tắt, hết thời gian, 401/403/404, JSON sai,
 * HTTP bị chặn) đều trả null để màn hình ẩn phần liên quan. Không báo lỗi, không làm crash.
 */
class SqlStatsRepository(
    private val api: SqlApi,
) {
    suspend fun isAvailable(): Boolean = quietly { api.health() }?.ok == true

    suspend fun myStats(): SqlStats? = quietly { api.myStats() }

    suspend fun expenseSummary(tripId: String): SqlExpenseSummary? = if (tripId.isBlank()) null else quietly { api.expenseSummary(tripId) }

    suspend fun report(tripId: String): SqlReport? = if (tripId.isBlank()) null else quietly { api.report(tripId) }

    private suspend fun <T> quietly(call: suspend () -> T): T? =
        try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}
