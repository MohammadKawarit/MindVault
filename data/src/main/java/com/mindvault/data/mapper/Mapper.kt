package com.mindvault.data.mapper

import com.mindvault.data.model.ConversationTurnEntity
import com.mindvault.data.model.DocumentEntity
import com.mindvault.data.model.EmbeddingEntity
import com.mindvault.data.model.InsightEntity
import com.mindvault.data.model.ModelMetadataEntity
import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.Insight
import com.mindvault.domain.model.ModelMetadata
import com.mindvault.domain.model.SourceInfo

fun DocumentEntity.toDomain(): Document {
    return Document(
        id = id,
        uri = android.net.Uri.parse(uri),
        name = name,
        mimeType = mimeType,
        size = size,
        lastModified = lastModified,
        indexedAt = indexedAt,
        status = status
    )
}

fun Document.toEntity(): DocumentEntity {
    return DocumentEntity(
        id = id,
        uri = uri.toString(),
        name = name,
        mimeType = mimeType,
        size = size,
        lastModified = lastModified,
        indexedAt = indexedAt,
        status = status
    )
}

fun EmbeddingEntity.toDomain(): EmbeddingVector {
    return EmbeddingVector(
        id = id,
        documentId = documentId,
        textSegment = textSegment,
        vector = vector,
        generatedAt = generatedAt
    )
}

fun EmbeddingVector.toEntity(): EmbeddingEntity {
    return EmbeddingEntity(
        id = id,
        documentId = documentId,
        textSegment = textSegment,
        vector = vector,
        generatedAt = generatedAt
    )
}

fun ConversationTurnEntity.toDomain(): ConversationTurn {
    return ConversationTurn(
        role = role,
        content = content,
        suggestedAction = suggestedAction,
        dialogueGoal = dialogueGoal,
        sourceInfo = sourceInfo,
        timestamp = timestamp
    )
}


fun ConversationTurn.toEntity(): ConversationTurnEntity {
    return ConversationTurnEntity(
        role = role,
        content = content,
        suggestedAction = suggestedAction,
        dialogueGoal = dialogueGoal,
        sourceInfo = sourceInfo,
        timestamp = timestamp
    )
}

fun InsightEntity.toDomain(): Insight {
    return Insight(
        id = id,
        title = title,
        summary = summary,
        relatedContent = relatedContent,
        timestamp = timestamp
    )
}

fun Insight.toEntity(): InsightEntity {
    return InsightEntity(
        id = id,
        title = title,
        summary = summary,
        relatedContent = relatedContent,
        timestamp = timestamp
    )
}

fun ModelMetadataEntity.toDomain(): ModelMetadata {
    return ModelMetadata(
        id = id,
        version = version,
        checksum = checksum,
        downloadUrl = downloadUrl,
        filePath = filePath,
        isActive = isActive
    )
}

fun ModelMetadata.toEntity(): ModelMetadataEntity {
    return ModelMetadataEntity(
        id = id,
        version = version,
        checksum = checksum,
        downloadUrl = downloadUrl,
        filePath = filePath,
        isActive = isActive
    )
}
