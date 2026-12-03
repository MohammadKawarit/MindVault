package com.mindvault.domain.model

data class Insight(
    val id: String,
    val title: String,
    val summary: String,
    val relatedContent: List<RelatedContent>,
    val timestamp: Long
)

data class RelatedContent(
    val title: String,
    val uri: String,
    val mimeType: String
)
