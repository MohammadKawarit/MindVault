package com.mindvault.domain.model

import android.net.Uri

sealed class SearchResult {
    data class TextResult(
        val documentId: String,
        val documentName: String,
        val relevanceScore: Float,
        val snippet: String,
        val documentUri: Uri,
        val documentMimeType: String
    ) : SearchResult()

    data class ImageResult(
        val documentId: String,
        val documentName: String,
        val relevanceScore: Float,
        val documentUri: Uri,
        val documentMimeType: String
    ) : SearchResult()

    data class ContactResult(
        val documentId: String,
        val contactName: String,
        val relevanceScore: Float,
        val contactUri: Uri
    ) : SearchResult()

    data class SmsResult(
        val documentId: String,
        val fromAddress: String,
        val snippet: String,
        val relevanceScore: Float,
        val smsUri: Uri
    ) : SearchResult()

    data class CalendarResult(
        val documentId: String,
        val eventTitle: String,
        val relevanceScore: Float,
        val eventUri: Uri,
        val eventDescription: String?,
        val eventLocation: String?
    ) : SearchResult()

    data class CallLogResult(
        val documentId: String,
        val callDetails: String,
        val relevanceScore: Float,
        val callUri: Uri,
        val callType: String
    ) : SearchResult()
}
