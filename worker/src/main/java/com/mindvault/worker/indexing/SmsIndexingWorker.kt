package com.mindvault.worker.indexing

import android.content.Context
import android.provider.Telephony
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
import kotlinx.coroutines.CancellationException

class SmsIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("sms")) {
            Log.d(TAG, "SMS indexing is disabled by user preference.")
            return Result.success()
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("sms")
        val selection = "${Telephony.Sms.DATE} > ?"
        val selectionArgs = arrayOf(lastIndexedTimestamp.toString())

        val cursor = contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addressColumn = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyColumn = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateColumn = it.getColumnIndexOrThrow(Telephony.Sms.DATE)

                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    val address = it.getString(addressColumn)
                    val body = it.getString(bodyColumn)
                    val date = it.getLong(dateColumn)

                    val smsText = "SMS from: $address\n$body"

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = Telephony.Sms.CONTENT_URI.buildUpon().appendPath(id.toString()).build(),
                        name = "SMS from $address",
                        mimeType = "vnd.android-dir/mms-sms",
                        size = body.length.toLong(),
                        lastModified = date,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val embedding = embeddingService.generateEmbedding(smsText)
                        .copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                }
            }
            preferenceRepository.setLastIndexedTimestamp("sms", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            Log.i(TAG, "SMS indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing SMS", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown SMS indexing error")))
        }
    }

    companion object {
        const val WORK_NAME = "SmsIndexingWork"
        private const val TAG = "SmsIndexingWorker"
    }
}
