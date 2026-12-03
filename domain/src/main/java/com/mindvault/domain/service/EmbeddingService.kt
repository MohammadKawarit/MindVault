package com.mindvault.domain.service

import android.graphics.Bitmap
import com.mindvault.domain.model.EmbeddingVector

interface EmbeddingService {
    suspend fun generateEmbedding(text: String): EmbeddingVector
    suspend fun generateImageEmbedding(bitmap: Bitmap): EmbeddingVector
    suspend fun calculateSimilarity(vector1: FloatArray, vector2: FloatArray): Float
}
