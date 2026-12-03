package com.mindvault.worker.indexing

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.subscription.SubscriptionStatus
import com.mindvault.domain.usecase.document.IndexDocumentUseCase
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Indexes all documents in the repository (e.g. PENDING ones).
 * Use this for "Re-index all" / periodic full index. Single-document indexing still uses [IndexingWorker] with URI input.
 */
class DocumentReindexWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val indexDocumentUseCase: IndexDocumentUseCase by inject()
    private val preferenceRepository: PreferenceRepository by inject()
    private val subscriptionStatus: SubscriptionStatus by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("documents")) {
            Log.d(TAG, "Document indexing is disabled by user preference.")
            return Result.success()
        }

        if (!subscriptionStatus.isProUser()) {
            val currentCount = documentRepository.getDocumentCount()
            val limit = subscriptionStatus.getDocumentLimit()
            if (currentCount >= limit) {
                Log.d(TAG, "Document indexing skipped: Free tier limit ($limit) reached.")
                return Result.success()
            }
        }

        val allDocuments = documentRepository.getAllDocuments().first()
        val toIndex = allDocuments.filter { it.status == DocumentStatus.PENDING }
            .ifEmpty { allDocuments.filter { it.status == DocumentStatus.FAILED } }
            .ifEmpty { allDocuments }

        if (toIndex.isEmpty()) {
            Log.d(TAG, "No documents to index.")
            return Result.success()
        }

        var indexed = 0
        val limit = subscriptionStatus.getDocumentLimit()
        for (document in toIndex) {
            if (!subscriptionStatus.isProUser() && documentRepository.getDocumentCount() >= limit) break
            try {
                indexDocumentUseCase.execute(document)
                indexed++
            } catch (e: Exception) {
                val msg = e.message ?: ""
                if (msg.contains("Text encoder", ignoreCase = true) || msg.contains("tokenizer", ignoreCase = true)) {
                    Log.w(TAG, "Document indexing skipped: embedding model not available.")
                    return Result.success()
                }
                Log.e(TAG, "Error indexing document: ${document.name}", e)
            }
        }
        Log.d(TAG, "Document reindex completed. Indexed $indexed of ${toIndex.size}.")
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "DocumentReindexWork"
        private const val TAG = "DocumentReindexWorker"
    }
}
