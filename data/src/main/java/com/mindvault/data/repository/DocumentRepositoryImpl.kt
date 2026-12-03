package com.mindvault.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mindvault.data.local.dao.DocumentDao
import com.mindvault.data.mapper.toDomain
import com.mindvault.data.mapper.toEntity
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class DocumentRepositoryImpl(
    private val documentDao: DocumentDao,
    private val context: Context
) : DocumentRepository {
    override suspend fun addDocument(document: Document) {
        documentDao.insert(document.toEntity())
    }

    override suspend fun addDocumentFromUri(uri: Uri): Document {
        val contentResolver = context.contentResolver
        val cursor = contentResolver.query(uri, null, null, null, null)
        val name = cursor?.use {
            if (it.moveToFirst()) {
                val displayNameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (displayNameIndex != -1) {
                    it.getString(displayNameIndex)
                } else {
                    "Unknown"
                }
            } else {
                "Unknown"
            }
        } ?: "Unknown"
        val size = cursor?.use {
            if (it.moveToFirst()) {
                val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex != -1) {
                    it.getLong(sizeIndex)
                } else {
                    0L
                }
            } else {
                0L
            }
        } ?: 0L

        val document = Document(
            id = UUID.randomUUID().toString(),
            uri = uri,
            name = name,
            mimeType = contentResolver.getType(uri) ?: "application/octet-stream",
            size = size,
            lastModified = System.currentTimeMillis(),
            indexedAt = null,
            status = DocumentStatus.PENDING
        )
        addDocument(document)
        return document
    }

    override suspend fun updateDocument(document: Document) {
        documentDao.update(document.toEntity())
    }

    override suspend fun getDocument(id: String): Document? {
        return documentDao.getById(id)?.toDomain()
    }

    override fun getAllDocuments(): Flow<List<Document>> {
        return documentDao.getAll().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getDocumentCount(): Int {
        return documentDao.getDocumentCount()
    }

    override suspend fun getImageCount(mimeType: String): Int {
        return documentDao.getDocumentCountByMimeType(mimeType)
    }

    override suspend fun deleteDocument(id: String) {
        documentDao.deleteById(id)
    }

    override suspend fun clearAllDocuments() {
        documentDao.deleteAll()
    }
}
