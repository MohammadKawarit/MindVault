package com.mindvault.domain.repository

import com.mindvault.domain.model.EmbeddingVector

interface EmbeddingRepository {
    suspend fun addEmbeddings(embeddings: List<EmbeddingVector>)
    suspend fun getEmbeddingsForDocument(documentId: String): List<EmbeddingVector>
    suspend fun getAllEmbeddings(): List<EmbeddingVector>
    suspend fun getEmbeddingById(id: String): EmbeddingVector?
    suspend fun deleteEmbeddingsForDocument(documentId: String)
    suspend fun clearAllEmbeddings()
}
