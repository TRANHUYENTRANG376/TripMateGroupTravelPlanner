package vn.udn.ute.tripmate.worker

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Hàng đợi ảnh hóa đơn (Hiền, H-08; DAC_TA_V7 Mục 12 bảng ngoại tuyến): khoản chi được lưu trước, ảnh chép vào
 * filesDir/pending_receipts rồi UploadReceiptWorker tải lên khi có mạng (tự thử lại). Trong lúc chờ, tác giả thấy
 * ảnh từ tệp tạm này (pendingFile). Chép ra tệp riêng vì quyền đọc URI của bộ chọn ảnh không còn sau khi đóng màn.
 */
class ReceiptUploadQueue(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val dir: File get() = File(appContext.filesDir, DIR)

    fun pendingFile(
        tripId: String,
        expenseId: String,
    ): File? = file(tripId, expenseId).takeIf { it.isFile && it.length() > 0L }

    /** Chép ảnh vào hàng chờ và xếp lịch tải lên. Ảnh cũ đang chờ của cùng khoản chi bị thay. */
    suspend fun enqueue(
        tripId: String,
        expenseId: String,
        source: Uri,
    ) {
        val target = file(tripId, expenseId)
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val input = appContext.contentResolver.openInputStream(source) ?: throw IOException("Không mở được ảnh")
            input.use { inp -> target.outputStream().use { inp.copyTo(it) } }
        }
        val request =
            OneTimeWorkRequestBuilder<UploadReceiptWorker>()
                .setInputData(
                    workDataOf(
                        UploadReceiptWorker.KEY_TRIP_ID to tripId,
                        UploadReceiptWorker.KEY_EXPENSE_ID to expenseId,
                        UploadReceiptWorker.KEY_FILE_PATH to target.absolutePath,
                    ),
                ).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(TAG)
                .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(workName(tripId, expenseId), ExistingWorkPolicy.REPLACE, request)
    }

    /** Bỏ ảnh đang chờ (người dùng gỡ ảnh hoặc xóa khoản chi). */
    fun cancel(
        tripId: String,
        expenseId: String,
    ) {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(tripId, expenseId))
        file(tripId, expenseId).delete()
    }

    /** Đăng xuất: hủy mọi lượt tải và xóa ảnh chờ của tài khoản cũ. */
    fun cancelAll() {
        WorkManager.getInstance(appContext).cancelAllWorkByTag(TAG)
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(
        tripId: String,
        expenseId: String,
    ) = File(dir, fileName(tripId, expenseId))

    companion object {
        private const val DIR = "pending_receipts"
        private const val TAG = "upload_receipt"
        private const val BACKOFF_SECONDS = 30L

        /** ID Firestore không chứa "/" nên ghép bằng "_" là duy nhất cho mỗi khoản chi. */
        internal fun fileName(
            tripId: String,
            expenseId: String,
        ) = "${tripId}_$expenseId.jpg"

        internal fun workName(
            tripId: String,
            expenseId: String,
        ) = "receipt_${tripId}_$expenseId"
    }
}
