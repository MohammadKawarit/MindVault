package com.mindvault.app.model_management

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mindvault.app.BuildConfig
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.worker.indexing.CalendarIndexingWorker
import com.mindvault.worker.indexing.CallLogIndexingWorker
import com.mindvault.worker.indexing.ContactIndexingWorker
import com.mindvault.worker.indexing.DocumentReindexWorker
import com.mindvault.worker.indexing.ImageIndexingWorker
import com.mindvault.worker.indexing.SmsIndexingWorker
import com.mindvault.worker.indexing.VideoIndexingWorker
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class AiPackAutoInstallWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val modelDownloadManager: ModelDownloadManager by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!BuildConfig.AUTO_DOWNLOAD_AI_PACK) {
            return Result.success()
        }

        val aiPackUrl = BuildConfig.AI_PACK_URL.trim()
        if (aiPackUrl.isBlank()) {
            preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_BASIC)
            preferenceRepository.setString(KEY_AI_PACK_LAST_MESSAGE, "This build is using the built-in basic offline setup.")
            return Result.success()
        }

        val desiredVersion = BuildConfig.AI_PACK_VERSION.trim().ifBlank { "default" }
        val installedVersion = preferenceRepository.getString(KEY_AI_PACK_INSTALLED_VERSION, "")
        if (installedVersion == desiredVersion) {
            val statuses = modelDownloadManager.getAllSlotStatuses()
            val stillReady = statuses.hasUsableOfflineChat() &&
                statuses.any { it.slot == OnDeviceModelSlot.TEXT_EMBEDDER && it.ready } &&
                statuses.any { it.slot == OnDeviceModelSlot.TEXT_VOCAB && it.ready }
            if (stillReady) {
                preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_READY)
                return Result.success()
            }
        }

        preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_DOWNLOADING)
        preferenceRepository.setString(KEY_AI_PACK_LAST_MESSAGE, "Downloading the enhanced offline AI pack in the background.")

        val result = modelDownloadManager.downloadAiPackAndInstall(
            url = aiPackUrl,
            expectedChecksum = BuildConfig.AI_PACK_SHA256.trim()
        )

        return if (result.success) {
            preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_REINDEXING)
            preferenceRepository.setString(KEY_AI_PACK_INSTALLED_VERSION, desiredVersion)
            preferenceRepository.setString(
                KEY_AI_PACK_LAST_MESSAGE,
                if (result.message.isBlank()) {
                    "Enhanced offline AI installed. Re-indexing your data now so search and chat improve."
                } else {
                    "${result.message}\nRe-indexing your data now so search and chat improve."
                }
            )
            enqueuePostInstallReindex()
            preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_READY)
            Result.success()
        } else {
            preferenceRepository.setString(KEY_AI_PACK_STATUS, STATUS_FAILED)
            preferenceRepository.setString(KEY_AI_PACK_LAST_MESSAGE, result.message)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun enqueuePostInstallReindex() {
        val workManager = WorkManager.getInstance(applicationContext)
        workManager.enqueueUniqueWork(
            DocumentReindexWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DocumentReindexWorker>().build()
        )
        workManager.enqueueUniqueWork(
            ImageIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ImageIndexingWorker>().build()
        )
        workManager.enqueueUniqueWork(
            VideoIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<VideoIndexingWorker>().build()
        )
        workManager.enqueueUniqueWork(
            ContactIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ContactIndexingWorker>().build()
        )
        workManager.enqueueUniqueWork(
            SmsIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SmsIndexingWorker>().build()
        )
        workManager.enqueueUniqueWork(
            CalendarIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CalendarIndexingWorker>().build()
        )
        workManager.enqueueUniqueWork(
            CallLogIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CallLogIndexingWorker>().build()
        )
    }

    companion object {
        const val WORK_NAME = "AiPackAutoInstallWork"
        const val KEY_AI_PACK_STATUS = "ai_pack_status"
        const val KEY_AI_PACK_INSTALLED_VERSION = "ai_pack_installed_version"
        const val KEY_AI_PACK_LAST_MESSAGE = "ai_pack_last_message"
        const val STATUS_BASIC = "basic"
        const val STATUS_DOWNLOADING = "downloading"
        const val STATUS_REINDEXING = "reindexing"
        const val STATUS_READY = "ready"
        const val STATUS_FAILED = "failed"

        fun scheduleIfConfigured(context: Context, force: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<AiPackAutoInstallWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    private fun List<OnDeviceModelStatus>.hasUsableOfflineChat(): Boolean {
        val packagedChatReady = any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                (
                    it.resolvedFileName?.endsWith(".task", ignoreCase = true) == true ||
                        it.resolvedFileName?.endsWith(".litertlm", ignoreCase = true) == true
                    )
        }
        val legacyChatReady = any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                it.resolvedFileName?.endsWith(".onnx", ignoreCase = true) == true
        } && any { it.slot == OnDeviceModelSlot.CHAT_TOKENIZER && it.ready }
        return packagedChatReady || legacyChatReady
    }
}
