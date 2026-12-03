package com.mindvault.worker.indexing

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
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

class CalendarIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("calendar")) {
            Log.d(TAG, "Calendar indexing is disabled by user preference.")
            return Result.success()
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.EVENT_LOCATION
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("calendar")
        val selection = "${CalendarContract.Events.DTSTART} > ?"
        val selectionArgs = arrayOf(lastIndexedTimestamp.toString())

        val cursor = contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val titleColumn = it.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val descriptionColumn = it.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)
                val dtStartColumn = it.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val dtEndColumn = it.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
                val locationColumn = it.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)

                val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    val title = it.getString(titleColumn)
                    val description = it.getString(descriptionColumn)
                    val dtStart = it.getLong(dtStartColumn)
                    val dtEnd = it.getLong(dtEndColumn)
                    val location = it.getString(locationColumn)

                    val calendarText = StringBuilder("Calendar Event: $title")
                    if (!description.isNullOrBlank()) {
                        calendarText.append("\nDescription: $description")
                    }
                    calendarText.append("\nStart: ${dateFormat.format(Date(dtStart))}")
                    calendarText.append("\nEnd: ${dateFormat.format(Date(dtEnd))}")
                    if (!location.isNullOrBlank()) {
                        calendarText.append("\nLocation: $location")
                    }

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
                        name = title,
                        mimeType = "vnd.android.cursor.item/event",
                        size = calendarText.length.toLong(),
                        lastModified = dtStart,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val embedding = embeddingService.generateEmbedding(calendarText.toString())
                        .copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
                }
            }
            preferenceRepository.setLastIndexedTimestamp("calendar", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            Log.i(TAG, "Calendar indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing calendar events", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown calendar indexing error")))
        }
    }

    companion object {
        const val WORK_NAME = "CalendarIndexingWork"
        private const val TAG = "CalendarIndexingWorker"
    }
}
