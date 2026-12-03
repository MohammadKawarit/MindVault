package com.mindvault.domain.usecase.document

import com.mindvault.domain.model.Document
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import com.mindvault.domain.service.text.SentenceSplitter
import com.mindvault.domain.service.text.TextExtractor

class IndexDocumentUseCase(
    private val documentRepository: DocumentRepository,
    private val embeddingRepository: EmbeddingRepository,
    private val vectorSearchRepository: VectorSearchRepository,
    private val textExtractor: TextExtractor,
    private val embeddingService: EmbeddingService,
    private val sentenceSplitter: SentenceSplitter // New dependency
) {
    suspend fun execute(document: Document) {
        try {
            documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXING))

            val text = textExtractor.extractText(document.uri, document.mimeType)
            val chunks = sentenceSplitter.chunk(text) // Use the new intelligent chunking

            val embeddings = chunks.map { chunk ->
                embeddingService.generateEmbedding(chunk).copy(documentId = document.id)
            }

            // Store embeddings in Room (for metadata/full text segment)
            embeddingRepository.addEmbeddings(embeddings)
            // Store embeddings in ObjectBox (for efficient vector search)
            vectorSearchRepository.addEmbeddingVectors(embeddings)

            documentRepository.updateDocument(document.copy(status = DocumentStatus.INDEXED, indexedAt = System.currentTimeMillis()))
        } catch (e: Exception) {
            documentRepository.updateDocument(document.copy(status = DocumentStatus.FAILED))
        }
    }
}
