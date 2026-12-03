package com.mindvault.worker.indexing

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

class AppUsageIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("app_usage")) {
            Log.d(TAG, "App Usage indexing is disabled by user preference.")
            return Result.success()
        }

        val usageStatsManager = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        if (!hasUsageStatsPermission(applicationContext)) {
            Log.w(TAG, "App does not have USAGE_STATS permission. Cannot index app usage.")
            return Result.failure(workDataOf("error" to "USAGE_STATS permission not granted."))
        }

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("app_usage")
        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            val usageStats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                lastIndexedTimestamp,
                currentRunTimestamp
            )

            usageStats.forEach { usageStat ->
                if (usageStat.totalTimeInForeground > 0) {
                    val packageName = usageStat.packageName
                    val appName = try {
                        applicationContext.packageManager.getApplicationLabel(applicationContext.packageManager.getApplicationInfo(packageName, 0)).toString()
                    } catch (e: PackageManager.NameNotFoundException) {
                        packageName
                    }

                    val usageText = "App Usage: App '$appName' ($packageName) used for ${usageStat.totalTimeInForeground / 1000} seconds. Last used: ${usageStat.lastTimeUsed}"

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = Uri.parse("app://${packageName}"),
                        name = appName,
                        mimeType = "application/x-android-app-usage",
                        size = usageText.length.toLong(),
                        lastModified = usageStat.lastTimeUsed,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val embedding = embeddingService.generateEmbedding(usageText)
                        .copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                }
            }
            preferenceRepository.setLastIndexedTimestamp("app_usage", currentRunTimestamp)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing app usage", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown app usage indexing error")))
        }
    }

    private fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = appOps.checkOpNoThrow(
            "android:get_usage_stats",
            android.os.Process.myUid(),
            context.packageName
        )
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    companion object {
        const val WORK_NAME = "AppUsageIndexingWork"
        private const val TAG = "AppUsageIndexingWorker"
    }
}
