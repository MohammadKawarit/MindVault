package com.mindvault.domain.model

import android.net.Uri

data class Document(
    val id: String,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val indexedAt: Long?,
    val status: DocumentStatus
)
