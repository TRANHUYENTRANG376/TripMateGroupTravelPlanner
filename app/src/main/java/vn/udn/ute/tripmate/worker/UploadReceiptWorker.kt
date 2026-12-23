package vn.udn.ute.tripmate.worker

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.utils.CrashReporter
import java.io.File

/**
 * Tải ảnh hóa đơn đang chờ lên Storage rồi gắn receiptUrl/thumbUrl vào khoản chi (Hiền, H-08, H-10).
 * WorkManager chỉ chạy khi có mạng và tự thử lại theo backoff; quá MAX_ATTEMPTS thì bỏ ảnh tạm.
 * Nén, sửa hướng EXIF và bản thu nhỏ 400 px do StorageUploader của Core làm. Ghi receiptUrl không await.
 */
class UploadReceiptWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? TripMateApplication ?: return Result.failure()
        val tripId = inputData.getString(KEY_TRIP_ID) ?: return Result.failure()
        val expenseId = inputData.getString(KEY_EXPENSE_ID) ?: return Result.failure()
        val file = inputData.getString(KEY_FILE_PATH)?.let(::File)?.takeIf { it.isFile } ?: return Result.failure()
        val repository = app.container.expenseRepository
        // Đã đăng xuất: Storage Rules sẽ từ chối, bỏ ảnh tạm thay vì thử lại mãi.
        if (repository.currentUid == null) {
            file.delete()
            return Result.failure()
        }
        return try {
            val image = repository.uploadReceipt(tripId, expenseId, Uri.fromFile(file))
            repository.setReceipt(tripId, expenseId, image)
            file.delete()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashReporter.recordNonFatal(e)
            if (runAttemptCount + 1 < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                file.delete()
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_TRIP_ID = "tripId"
        const val KEY_EXPENSE_ID = "expenseId"
        const val KEY_FILE_PATH = "filePath"
        private const val MAX_ATTEMPTS = 5
    }
}
