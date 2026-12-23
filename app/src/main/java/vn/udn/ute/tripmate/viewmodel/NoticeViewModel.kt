package vn.udn.ute.tripmate.viewmodel

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import vn.udn.ute.tripmate.data.repository.NoticeDataSource
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.member.NoticeItem
import vn.udn.ute.tripmate.ui.member.NoticeLogic
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.CrashReporter

/**
 * Thông báo trong app (CHẾ ĐỘ SPARK S3). Mốc đã xem lưu trên máy theo uid + chuyến, nên mở lại app thì nhận
 * một câu tóm tắt những gì mới trong lúc đóng. Flow lạnh: Activity thu thập khi STARTED.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NoticeViewModel(
    private val dataSource: NoticeDataSource,
    private val prefs: SharedPreferences,
) : ViewModel() {
    /** Câu thông báo cho chuyến đang chọn; lỗi (ví dụ không còn trong chuyến) thì im lặng, không crash. */
    fun notices(tripIds: Flow<String?>): Flow<String> =
        tripIds.flatMapLatest { tripId ->
            val uid = dataSource.currentUid
            if (tripId == null || uid == null) {
                emptyFlow()
            } else {
                val key = "$PREF_SEEN_PREFIX${uid}_$tripId"
                dataSource
                    .observeItems(tripId, uid)
                    .mapNotNull { items ->
                        val result = NoticeLogic.diff(prefs.getStringSet(key, null)?.toSet(), items)
                        prefs.edit().putStringSet(key, result.seen).apply()
                        result.message
                    }.catch { CrashReporter.recordNonFatal(it) }
            }
        }

    /**
     * Danh sách thông báo của một chuyến, mới nhất trước. Nguồn chỉ nhận dữ liệu từ server nên quá thời gian chờ
     * mà chưa có gì thì báo lỗi (thường là mất mạng); dữ liệu đến sau vẫn thay thế lỗi.
     */
    fun inbox(tripId: String?): Flow<UiState<List<NoticeItem>>> {
        val uid = dataSource.currentUid
        if (tripId == null || uid == null) return flowOf(UiState.Empty)
        val data: Flow<UiState<List<NoticeItem>>?> =
            dataSource
                .observeItems(tripId, uid)
                .map<List<NoticeItem>, UiState<List<NoticeItem>>> { items ->
                    val list = items.filter { it.notify }.sortedByDescending { it.atMillis }
                    if (list.isEmpty()) UiState.Empty else UiState.Success(list)
                }.catch {
                    CrashReporter.recordNonFatal(it)
                    emit(UiState.Error(it.message.orEmpty()))
                }
        val timeout: Flow<UiState<List<NoticeItem>>?> =
            flow {
                delay(Constants.NETWORK_TIMEOUT_MS)
                emit(null)
            }
        return merge(data, timeout).runningFold(UiState.Loading as UiState<List<NoticeItem>>) { current, next ->
            next ?: if (current is UiState.Loading) UiState.Error("") else current
        }
    }

    private companion object {
        const val PREF_SEEN_PREFIX = "notice_seen_"
    }
}
