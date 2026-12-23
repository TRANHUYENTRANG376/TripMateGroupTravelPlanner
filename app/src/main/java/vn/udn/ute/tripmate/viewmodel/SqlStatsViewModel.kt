package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.sql.SqlExpenseSummary
import vn.udn.ute.tripmate.data.remote.sql.SqlReport
import vn.udn.ute.tripmate.data.remote.sql.SqlStats
import vn.udn.ute.tripmate.data.repository.SqlStatsRepository

/** Số liệu SQL cho Hồ sơ, Chi tiêu và Chi tiết chuyến. null nghĩa là không có: màn hình ẩn phần đó. */
class SqlStatsViewModel(
    private val repository: SqlStatsRepository,
) : ViewModel() {
    private val _stats = MutableStateFlow<SqlStats?>(null)
    val stats: StateFlow<SqlStats?> = _stats.asStateFlow()

    private val _summary = MutableStateFlow<SqlExpenseSummary?>(null)
    val summary: StateFlow<SqlExpenseSummary?> = _summary.asStateFlow()

    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private val _exporting = MutableStateFlow(false)
    val exporting: StateFlow<Boolean> = _exporting.asStateFlow()

    /** Một lần cho mỗi lần bấm xuất; null nghĩa là không lấy được báo cáo. */
    private val _reports = Channel<SqlReport?>(Channel.BUFFERED)
    val reports: Flow<SqlReport?> = _reports.receiveAsFlow()

    private var summaryJob: Job? = null
    private var summaryTripId: String? = null

    fun loadStats() {
        viewModelScope.launch { _stats.value = repository.myStats() }
    }

    /** delayMillis: chờ server chép xong thay đổi vừa ghi lên Firestore. */
    fun loadSummary(
        tripId: String,
        delayMillis: Long = 0L,
    ) {
        summaryJob?.cancel()
        if (tripId != summaryTripId) _summary.value = null
        summaryTripId = tripId
        summaryJob =
            viewModelScope.launch {
                delay(delayMillis)
                _summary.value = repository.expenseSummary(tripId)
            }
    }

    fun checkAvailable() {
        viewModelScope.launch { _available.value = repository.isAvailable() }
    }

    fun requestReport(tripId: String) {
        if (_exporting.value) return
        _exporting.value = true
        viewModelScope.launch {
            try {
                _reports.send(repository.report(tripId))
            } finally {
                _exporting.value = false
            }
        }
    }
}
