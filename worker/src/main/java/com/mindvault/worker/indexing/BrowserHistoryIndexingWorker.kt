package com.mindvault.worker.indexing

import android.content.Context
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

class BrowserHistoryIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("browser_history")) {
            Log.d(TAG, "Browser history indexing is disabled by user preference.")
            return Result.success()
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(COL_ID, COL_TITLE, COL_URL, COL_DATE)
        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("browser_history")
        val selection = "$COL_DATE > ?"
        val selectionArgs = arrayOf(lastIndexedTimestamp.toString())
        val cursor = contentResolver.query(
            BOOKMARKS_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(COL_ID)
                val titleColumn = it.getColumnIndexOrThrow(COL_TITLE)
                val urlColumn = it.getColumnIndexOrThrow(COL_URL)
                val dateColumn = it.getColumnIndexOrThrow(COL_DATE)

                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    val title = it.getString(titleColumn)
                    val url = it.getString(urlColumn)
                    val date = it.getLong(dateColumn)

                    val historyText = "Browser History: $title\nURL: $url"

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = android.net.Uri.parse(url),
                        name = title,
                        mimeType = "text/html",
                        size = 0L,
                        lastModified = date,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val embedding = embeddingService.generateEmbedding(historyText)
                        .copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                }
            }
            preferenceRepository.setLastIndexedTimestamp("browser_history", currentRunTimestamp)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing browser history", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown browser history indexing error")))
        }
    }

    companion object {
        const val WORK_NAME = "BrowserHistoryIndexingWork"
        private const val TAG = "BrowserHistoryIndexingWorker"
        private val BOOKMARKS_URI: Uri = Uri.parse("content://browser/bookmarks")
        private const val COL_ID = "_id"
        private const val COL_TITLE = "title"
        private const val COL_URL = "url"
        private const val COL_DATE = "date"
    }
}
