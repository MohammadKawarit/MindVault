package com.mindvault.domain.service.text

import android.net.Uri

interface TextExtractor {
    suspend fun extractText(uri: Uri, mimeType: String): String
}
