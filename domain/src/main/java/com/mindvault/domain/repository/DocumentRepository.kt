package com.mindvault.domain.repository

import android.net.Uri
import com.mindvault.domain.model.Document
import kotlinx.coroutines.flow.Flow

interface DocumentRepository {
    suspend fun addDocument(document: Document)
    suspend fun addDocumentFromUri(uri: Uri): Document
    suspend fun updateDocument(document: Document)
    suspend fun getDocument(id: String): Document?
    fun getAllDocuments(): Flow<List<Document>>
    suspend fun getDocumentCount(): Int
    suspend fun getImageCount(mimeType: String): Int // New method for image count
    suspend fun deleteDocument(id: String)
    suspend fun clearAllDocuments()
}
