package com.mindvault.domain.model

import android.net.Uri

data class SourceInfo(
    val title: String,
    val uri: Uri,
    val mimeType: String,
    val snippet: String?,
    val score: Float?
)
