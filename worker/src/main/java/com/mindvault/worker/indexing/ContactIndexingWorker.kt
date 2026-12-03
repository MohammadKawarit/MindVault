package com.mindvault.worker.indexing

import android.content.Context
import android.provider.ContactsContract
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

class ContactIndexingWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val preferenceRepository: PreferenceRepository by inject()

    override suspend fun doWork(): Result {
        if (!preferenceRepository.isIndexingEnabled("contacts")) {
            Log.d(TAG, "Contact indexing is disabled by user preference.")
            return Result.success()
        }

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP
        )

        val lastIndexedTimestamp = preferenceRepository.getLastIndexedTimestamp("contacts")
        val selection = "${ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP} > ?"
        val selectionArgs = arrayOf(lastIndexedTimestamp.toString())

        val cursor = contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )

        val currentRunTimestamp = System.currentTimeMillis()

        return try {
            cursor?.use {
                val idColumn = it.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val lookupKeyColumn = it.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
                val nameColumn = it.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)

                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    val lookupKey = it.getString(lookupKeyColumn)
                    val name = it.getString(nameColumn) ?: "(unknown)"

                    val contactText = StringBuilder("Contact: $name")

                    val phoneCursor = contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        null,
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id.toString()),
                        null
                    )
                    phoneCursor?.use { pCursor ->
                        val numberColumn = pCursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        while (pCursor.moveToNext()) {
                            val number = pCursor.getString(numberColumn)
                            contactText.append("\nPhone: $number")
                        }
                    }

                    val emailCursor = contentResolver.query(
                        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                        null,
                        "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                        arrayOf(id.toString()),
                        null
                    )
                    emailCursor?.use { eCursor ->
                        val emailColumn = eCursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
                        while (eCursor.moveToNext()) {
                            val email = eCursor.getString(emailColumn)
                            contactText.append("\nEmail: $email")
                        }
                    }

                    try {
                        val lookupUri = ContactsContract.Contacts.getLookupUri(id, lookupKey)
                            ?: continue

                        val document = Document(
                            id = UUID.randomUUID().toString(),
                            uri = lookupUri,
                            name = name,
                            mimeType = ContactsContract.Contacts.CONTENT_ITEM_TYPE,
                            size = 0L,
                            lastModified = System.currentTimeMillis(),
                            indexedAt = null,
                            status = DocumentStatus.PENDING
                        )
                        documentRepository.addDocument(document)

                        val embedding = embeddingService.generateEmbedding(contactText.toString())
                            .copy(documentId = document.id)
                        embeddingRepository.addEmbeddings(listOf(embedding))
                        vectorSearchRepository.addEmbeddingVectors(listOf(embedding))

                        documentRepository.updateDocument(
                            document.copy(
                                status = DocumentStatus.INDEXED,
                                indexedAt = System.currentTimeMillis()
                            )
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to index contact id=$id name=$name", e)
                    }
                }
            }
            preferenceRepository.setLastIndexedTimestamp("contacts", currentRunTimestamp)
            Result.success()
        } catch (ce: CancellationException) {
            Log.i(TAG, "Contact indexing cancelled", ce)
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error indexing contacts", e)
            Result.failure(workDataOf("error" to (e.message ?: "Unknown contact indexing error")))
        }
    }

    companion object {
        const val WORK_NAME = "ContactIndexingWork"
        private const val TAG = "ContactIndexingWorker"
    }
}
