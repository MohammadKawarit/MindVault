package com.mindvault.ai.vector

import io.objectbox.annotation.Entity
import io.objectbox.annotation.HnswIndex
import io.objectbox.annotation.Id

@Entity
data class EmbeddingObject(
    @Id var id: Long = 0, // ObjectBox uses Long for @Id
    val documentId: String, // Reference to our Document ID
    val embeddingId: String, // Reference to the original EmbeddingVector.id
    @HnswIndex(dimensions = 384) // MiniLM output dimension is 384; uses default distance type
    val vector: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as EmbeddingObject

        if (id != other.id) return false
        if (documentId != other.documentId) return false
        if (embeddingId != other.embeddingId) return false
        if (!vector.contentEquals(other.vector)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + documentId.hashCode()
        result = 31 * result + embeddingId.hashCode()
        result = 31 * result + vector.contentHashCode()
        return result
    }
}
