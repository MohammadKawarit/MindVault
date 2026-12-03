package com.mindvault.data.repository

import com.mindvault.data.local.dao.EmbeddingDao
import com.mindvault.data.mapper.toDomain
import com.mindvault.data.mapper.toEntity
import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.repository.EmbeddingRepository

class EmbeddingRepositoryImpl(private val embeddingDao: EmbeddingDao) : EmbeddingRepository {
    override suspend fun addEmbeddings(embeddings: List<EmbeddingVector>) {
        embeddingDao.insertAll(embeddings.map { it.toEntity() })
    }

    override suspend fun getEmbeddingsForDocument(documentId: String): List<EmbeddingVector> {
        return embeddingDao.getEmbeddingsForDocument(documentId).map { it.toDomain() }
    }

    override suspend fun getAllEmbeddings(): List<EmbeddingVector> {
        return embeddingDao.getAllEmbeddings().map { it.toDomain() }
    }

    override suspend fun getEmbeddingById(id: String): EmbeddingVector? {
        return embeddingDao.getById(id)?.toDomain()
    }

    override suspend fun deleteEmbeddingsForDocument(documentId: String) {
        embeddingDao.deleteEmbeddingsForDocument(documentId)
    }

    override suspend fun clearAllEmbeddings() {
        embeddingDao.deleteAll()
    }
}
