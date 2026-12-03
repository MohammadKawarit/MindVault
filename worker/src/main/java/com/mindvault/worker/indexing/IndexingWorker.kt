package com.mindvault.worker.indexing

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mindvault.domain.subscription.SubscriptionStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.usecase.document.IndexDocumentUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class IndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val indexDocumentUseCase: IndexDocumentUseCase by inject()
    private val documentRepository: DocumentRepository by inject()
    private val preferenceRepository: PreferenceRepository by inject()
    private val subscriptionStatus: SubscriptionStatus by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("documents")) {
            Log.d(TAG, "Document indexing is disabled by user preference.")
            return Result.success()
        }

        // Check subscription limits
        if (!subscriptionStatus.isProUser()) {
            val currentDocumentCount = documentRepository.getDocumentCount()
            if (currentDocumentCount >= subscriptionStatus.getDocumentLimit()) {
                Log.d(TAG, "Document indexing skipped: Free tier document limit (${subscriptionStatus.getDocumentLimit()}) reached.")
                return Result.failure(workDataOf("error" to "Free tier document limit reached."))
            }
        }

        val documentUriString = inputData.getString(KEY_DOCUMENT_URI)
            ?: return Result.failure(workDataOf("error" to "Document URI not provided."))

        val documentUri = Uri.parse(documentUriString)

        return try {
            val document = documentRepository.addDocumentFromUri(documentUri)
            indexDocumentUseCase.execute(document)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing document: ${documentUri.lastPathSegment}", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown indexing error")))
        }
    }

    companion object {
        const val KEY_DOCUMENT_URI = "KEY_DOCUMENT_URI"
        const val WORK_NAME = "DocumentIndexingWork"
        private const val TAG = "IndexingWorker"
    }
}
