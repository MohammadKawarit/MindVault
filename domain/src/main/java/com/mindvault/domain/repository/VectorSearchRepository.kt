package com.mindvault.domain.repository

import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.SearchResult

interface VectorSearchRepository {
    suspend fun addEmbeddingVectors(embeddingVectors: List<EmbeddingVector>)
    suspend fun searchSimilarVectors(queryVector: FloatArray, limit: Int = 10): List<Pair<String, Float>> // Returns list of (embeddingId, score)
    suspend fun clearAllVectors()
}
