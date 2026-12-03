package com.mindvault.domain.usecase.document

import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.VectorSearchRepository

class ClearAllDataUseCase(
    private val documentRepository: DocumentRepository,
    private val embeddingRepository: EmbeddingRepository,
    private val vectorSearchRepository: VectorSearchRepository
) {
    suspend fun execute() {
        documentRepository.clearAllDocuments()
        embeddingRepository.clearAllEmbeddings()
        vectorSearchRepository.clearAllVectors()
    }
}
