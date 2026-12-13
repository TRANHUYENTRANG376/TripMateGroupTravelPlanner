package vn.udn.ute.tripmate.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.utils.CrashReporter

class RescheduleAlarmsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TripMateApplication ?: return Result.failure()
        return try {
            app.container.prepRepository.rescheduleAllFromCache()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashReporter.recordNonFatal(e)
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_NAME = "reschedule_alarms"
        private const val MAX_ATTEMPTS = 3
    }
}
