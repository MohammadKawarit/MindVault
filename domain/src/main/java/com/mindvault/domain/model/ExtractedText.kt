package com.mindvault.domain.model

data class ExtractedText(
    val id: String,
    val documentId: String,
    val content: String,
    val extractedAt: Long
)
