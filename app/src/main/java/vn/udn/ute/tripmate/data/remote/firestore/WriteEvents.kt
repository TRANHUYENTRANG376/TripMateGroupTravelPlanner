package vn.udn.ute.tripmate.data.remote.firestore

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import vn.udn.ute.tripmate.utils.CrashReporter

sealed interface UiEvent {
    data class Message(
        val text: String,
    ) : UiEvent

    data class WriteFailed(
        val text: String,
    ) : UiEvent
}

object WriteEvents {
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    fun <T> Task<T>.reportFailure(what: String): Task<T> =
        addOnFailureListener { e ->
            CrashReporter.recordNonFatal(e) // Mục 12.8: non-fatal cho mọi lỗi ghi Firestore
            _events.tryEmit(UiEvent.WriteFailed("$what không đồng bộ được: ${e.message ?: "lỗi không rõ"}"))
        }
}
