package com.mindvault.domain.model

data class ModelMetadata(
    val id: String, // e.g., "gemma_qa", "clip_text", "clip_image"
    val version: String, // e.g., "1.0.0", "1.1.beta"
    val checksum: String, // SHA256 of the model file
    val downloadUrl: String, // URL to download the updated model
    val filePath: String, // Local path where the model is stored
    val isActive: Boolean = false // Whether this model version is currently active
)
