package com.mindvault.worker.indexing

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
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
import com.mindvault.domain.subscription.SubscriptionStatus
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException

class VideoIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()
    private val subscriptionStatus: SubscriptionStatus by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("videos")) {
            Log.d(TAG, "Video indexing is disabled by user preference.")
            return Result.success()
        }

        if (!subscriptionStatus.isProUser()) {
            val currentCount = documentRepository.getDocumentCount()
            if (currentCount >= subscriptionStatus.getDocumentLimit()) {
                Log.d(TAG, "Video indexing skipped: Free tier document limit reached.")
                return Result.failure(workDataOf("error" to "Free tier document limit reached."))
            }
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("videos")
        val selection = "${MediaStore.Video.Media.DATE_MODIFIED} > ?"
        val selectionArgs = arrayOf((lastIndexedTimestamp / 1000).toString())
        val cursor = contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()
        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameColumn = it.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeColumn = it.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateModifiedColumn = it.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val durationColumn = it.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                var processed = 0

                while (it.moveToNext()) {
                    if (processed >= MAX_ITEMS_PER_RUN) {
                        Log.w(TAG, "Video indexing cap reached ($MAX_ITEMS_PER_RUN). Remaining items deferred to next run.")
                        break
                    }
                    val id = it.getLong(idColumn)
                    val name = it.getString(nameColumn)
                    val size = it.getLong(sizeColumn)
                    val dateModified = it.getLong(dateModifiedColumn)
                    val durationMs = it.getLong(durationColumn)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val mimeType = contentResolver.getType(contentUri) ?: "video/*"

                    val document = Document(
                        id = UUID.randomUUID().toString(),
                        uri = contentUri,
                        name = name,
                        mimeType = mimeType,
                        size = size,
                        lastModified = dateModified,
                        indexedAt = null,
                        status = DocumentStatus.PENDING
                    )
                    documentRepository.addDocument(document)

                    val metadataText = buildVideoSearchText(contentUri, name, dateModified, durationMs, mimeType)
                    val embedding = embeddingService.generateEmbedding(metadataText).copy(documentId = document.id)
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                    documentRepository.updateDocument(
                        document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis())
                    )
                    processed++
                }
            }

            preferenceRepository.setLastIndexedTimestamp("videos", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            Log.i(TAG, "Video indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing videos", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown video indexing error")))
        }
    }

    private fun buildVideoSearchText(
        contentUri: android.net.Uri,
        displayName: String,
        dateModifiedSeconds: Long,
        durationMs: Long,
        mimeType: String
    ): String {
        val normalizedName = displayName
            .lowercase(Locale.getDefault())
            .replace('_', ' ')
            .replace('-', ' ')
        val parts = mutableListOf<String>()
        parts.add("video")
        parts.add("filename $displayName")
        parts.add("keywords $normalizedName")
        parts.add("mimeType $mimeType")
        parts.add("durationMs $durationMs")
        parts.add("modifiedAt ${dateModifiedSeconds * 1000}")
        readVideoLocationSummary(contentUri)?.let { parts.add(it) }
        return parts.joinToString(". ")
    }

    private fun readVideoLocationSummary(contentUri: android.net.Uri): String? {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(applicationContext, contentUri)
            val location = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)
            retriever.release()
            if (location.isNullOrBlank()) return null

            val coords = parseIso6709(location)
            if (coords != null) {
                "location latitude ${coords.first} longitude ${coords.second}"
            } else {
                "location $location"
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIso6709(value: String): Pair<Double, Double>? {
        return try {
            val trimmed = value.trim().removeSuffix("/")
            if (trimmed.length < 3) return null
            val secondSignIndex = (1 until trimmed.length).firstOrNull { trimmed[it] == '+' || trimmed[it] == '-' }
                ?: return null
            val lat = trimmed.substring(0, secondSignIndex).toDouble()
            val lon = trimmed.substring(secondSignIndex).toDouble()
            Pair(lat, lon)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val WORK_NAME = "VideoIndexingWork"
        private const val TAG = "VideoIndexingWorker"
        private const val MAX_ITEMS_PER_RUN = 120
    }
}
