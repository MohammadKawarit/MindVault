package com.mindvault.worker.indexing

import android.content.ContentUris
import android.content.Context
import android.provider.CallLog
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException

class CallLogIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("call_log")) {
            Log.d(TAG, "Call Log indexing is disabled by user preference.")
            return Result.success()
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("call_log")
        val selection = "${CallLog.Calls.DATE} > ?"
        val selectionArgs = arrayOf(lastIndexedTimestamp.toString())

        val cursor = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(CallLog.Calls._ID)
                val numberColumn = it.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val nameColumn = it.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val typeColumn = it.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val dateColumn = it.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val durationColumn = it.getColumnIndexOrThrow(CallLog.Calls.DURATION)

                val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    val number = it.getString(numberColumn)
                    val name = it.getString(nameColumn)
                    val type = it.getInt(typeColumn)
                    val date = it.getLong(dateColumn)
                    val duration = it.getLong(durationColumn)

                    val callType = when (type) {
                        CallLog.Calls.INCOMING_TYPE -> "Incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.MISSED_TYPE -> "Missed"
                        CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
                        CallLog.Calls.REJECTED_TYPE -> "Rejected"
                        CallLog.Calls.BLOCKED_TYPE -> "Blocked"
                        else -> "Unknown"
                    }

                    val callText = StringBuilder("Call: $callType")
                    if (!name.isNullOrBlank()) {
                        callText.append(" with $name ($number)")
                    } else {
                        callText.append(" with $number")
                    }
                    callText.append("\nDate: ${dateFormat.format(Date(date))}")
                    callText.append("\nDuration: $duration seconds")

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = ContentUris.withAppendedId(CallLog.Calls.CONTENT_URI, id),
                        name = "Call $callType with ${name ?: number}",
                        mimeType = CallLog.Calls.CONTENT_TYPE,
                        size = callText.length.toLong(),
                        lastModified = date,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val embedding = embeddingService.generateEmbedding(callText.toString())
                        .copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                }
            }
            preferenceRepository.setLastIndexedTimestamp("call_log", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            Log.i(TAG, "Call log indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing call log", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown call log indexing error")))
        }
    }

    companion object {
        const val WORK_NAME = "CallLogIndexingWork"
        private const val TAG = "CallLogIndexingWorker"
    }
}
