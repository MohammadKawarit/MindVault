package com.mindvault.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "embeddings",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class EmbeddingEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val textSegment: String,
    val vector: FloatArray,
    val generatedAt: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as EmbeddingEntity

        if (id != other.id) return false
        if (documentId != other.documentId) return false
        if (textSegment != other.textSegment) return false
        if (!vector.contentEquals(other.vector)) return false
        if (generatedAt != other.generatedAt) return false

        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + documentId.hashCode()
        result = 31 * result + textSegment.hashCode()
        result = 31 * result + vector.contentHashCode()
        result = 31 * result + generatedAt.hashCode()
        return result
    }
}
