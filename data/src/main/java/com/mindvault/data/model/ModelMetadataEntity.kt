package com.mindvault.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "model_metadata")
data class ModelMetadataEntity(
    @PrimaryKey val id: String,
    val version: String,
    val checksum: String,
    val downloadUrl: String,
    val filePath: String,
    val isActive: Boolean = false
)
