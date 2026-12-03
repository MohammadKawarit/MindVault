package com.mindvault.worker.indexing

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mindvault.domain.repository.PreferenceRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Runs periodically (e.g. every 24h) and enqueues one-time indexing workers for each
 * content type that is enabled. Uses charging + device idle to limit battery impact.
 */
class PeriodicFullIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        val workManager = WorkManager.getInstance(applicationContext)
        // Cannot use setBackoffCriteria with setRequiresDeviceIdle(true) — WorkManager throws IllegalArgumentException
        val constraints = Constraints.Builder()
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        if (preferenceRepository.isIndexingEnabled("documents")) {
            val request = OneTimeWorkRequest.Builder(DocumentReindexWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(DocumentReindexWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("images")) {
            val request = OneTimeWorkRequest.Builder(ImageIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(ImageIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("videos")) {
            val request = OneTimeWorkRequest.Builder(VideoIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(VideoIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("contacts")) {
            val request = OneTimeWorkRequest.Builder(ContactIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(ContactIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("sms")) {
            val request = OneTimeWorkRequest.Builder(SmsIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(SmsIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("calendar")) {
            val request = OneTimeWorkRequest.Builder(CalendarIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(CalendarIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("call_log")) {
            val request = OneTimeWorkRequest.Builder(CallLogIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(CallLogIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("browser_history")) {
            val request = OneTimeWorkRequest.Builder(BrowserHistoryIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(BrowserHistoryIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
        if (preferenceRepository.isIndexingEnabled("app_usage")) {
            val request = OneTimeWorkRequest.Builder(AppUsageIndexingWorker::class.java)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(AppUsageIndexingWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        Log.d(TAG, "Periodic full indexing: enqueued workers for enabled content types.")
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "PeriodicFullIndexingWork"
        private const val TAG = "PeriodicFullIndexingWorker"
    }
}
