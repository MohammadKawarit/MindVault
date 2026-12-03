package com.mindvault.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.mindvault.domain.model.DocumentStatus

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val indexedAt: Long?,
    val status: DocumentStatus
)
