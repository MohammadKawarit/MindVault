package com.mindvault.domain.usecase.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.CallLog
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.SearchResult
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import kotlinx.coroutines.flow.first
import kotlin.math.min

class SemanticSearchUseCase(
    private val documentRepository: DocumentRepository,
    private val embeddingRepository: EmbeddingRepository,
    private val embeddingService: EmbeddingService,
    private val vectorSearchRepository: VectorSearchRepository,
    private val context: Context // Injected Context
) {
    private data class CandidateEmbedding(
        val document: Document,
        val embedding: EmbeddingVector,
        val vectorScore: Float,
        val lexicalScore: Float,
        val matchedTerms: Set<String>
    ) {
        val combinedScore: Float
            get() = vectorScore + lexicalScore
    }

    private data class RankedDocumentCandidate(
        val document: Document,
        val bestEmbedding: EmbeddingVector,
        val finalScore: Float
    )

    suspend fun execute(query: String): List<SearchResult> {
        return try {
            val queryEmbedding = embeddingService.generateEmbedding(query)
            performSearch(queryEmbedding.vector, query)
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun execute(imageUri: Uri): List<SearchResult> {
        val bitmap: Bitmap? = try {
            context.contentResolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) {
            null
        }

        if (bitmap == null) {
            return emptyList()
        }

        return try {
            val queryEmbedding = embeddingService.generateImageEmbedding(bitmap)
            performSearch(queryEmbedding.vector, null)
        } catch (e: Exception) {
            emptyList()
        }
    }


    private suspend fun performSearch(queryVector: FloatArray, queryHint: String?): List<SearchResult> {
        val normalizedQuery = queryHint?.lowercase()?.trim().orEmpty()
        val isImageIntent = isImageIntent(normalizedQuery)
        val queryTerms = extractQueryTerms(normalizedQuery)
        val imageKeywords = queryTerms.take(6)
        val documentsById = documentRepository.getAllDocuments().first().associateBy { it.id }
        val allEmbeddings = embeddingRepository.getAllEmbeddings()
        val embeddingsById = allEmbeddings.associateBy { it.id }

        val vectorScoresByEmbeddingId = vectorSearchRepository
            .searchSimilarVectors(queryVector, if (isImageIntent) 140 else 100)
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, scores) -> scores.maxOrNull() ?: 0f }

        val lexicalCandidates = if (queryTerms.isNotEmpty()) {
            allEmbeddings.asSequence()
                .mapNotNull { embedding ->
                    val document = documentsById[embedding.documentId] ?: return@mapNotNull null
                    val matchedTerms = matchedTerms(queryTerms, document, embedding)
                    if (matchedTerms.isEmpty()) return@mapNotNull null
                    CandidateEmbedding(
                        document = document,
                        embedding = embedding,
                        vectorScore = 0f,
                        lexicalScore = computeLexicalScore(
                            matchedTerms = matchedTerms,
                            totalQueryTerms = queryTerms.size,
                            document = document,
                            embedding = embedding,
                            normalizedQuery = normalizedQuery
                        ),
                        matchedTerms = matchedTerms
                    )
                }
                .sortedByDescending { it.lexicalScore }
                .take(if (isImageIntent) 180 else 140)
                .toList()
        } else {
            emptyList()
        }

        val vectorCandidates = vectorScoresByEmbeddingId.mapNotNull { (embeddingId, score) ->
            val embedding = embeddingsById[embeddingId] ?: return@mapNotNull null
            val document = documentsById[embedding.documentId] ?: return@mapNotNull null
            CandidateEmbedding(
                document = document,
                embedding = embedding,
                vectorScore = score,
                lexicalScore = 0f,
                matchedTerms = if (queryTerms.isEmpty()) emptySet() else matchedTerms(queryTerms, document, embedding)
            )
        }

        val mergedCandidates = (vectorCandidates + lexicalCandidates)
            .groupBy { it.embedding.id }
            .mapNotNull { (_, entries) ->
                val first = entries.firstOrNull() ?: return@mapNotNull null
                first.copy(
                    vectorScore = entries.maxOf { it.vectorScore },
                    lexicalScore = entries.maxOf { it.lexicalScore },
                    matchedTerms = entries.flatMap { it.matchedTerms }.toSet()
                )
            }
            .filter { candidate ->
                candidate.vectorScore > 0f || candidate.lexicalScore >= if (isImageIntent) 0.18f else 0.12f
            }

        val ranked = mergedCandidates
            .groupBy { it.document.id }
            .mapNotNull { (_, group) -> buildDocumentCandidate(group, queryHint, queryTerms, isImageIntent) }
            .sortedByDescending { it.finalScore }
            .map { mapToSearchResult(it) }

        val filtered = if (isImageIntent) {
            val imageResults = ranked.filterIsInstance<SearchResult.ImageResult>()
            if (imageKeywords.isNotEmpty()) {
                val strictImages = imageResults.filter { image ->
                    val hay = image.documentName.lowercase()
                    val hasKeywordHit = imageKeywords.any { hay.contains(it) }
                    hasKeywordHit || image.relevanceScore > 0.84f
                }
                if (strictImages.isNotEmpty()) strictImages else imageResults
            } else {
                imageResults
            }
        } else {
            ranked
        }

        val deduped = filtered.distinctBy { resultDedupKey(it) }
        return deduped.take(10)
    }

    private fun buildDocumentCandidate(
        group: List<CandidateEmbedding>,
        queryHint: String?,
        queryTerms: List<String>,
        isImageIntent: Boolean
    ): RankedDocumentCandidate? {
        val bestEntry = group.maxByOrNull { candidate ->
            candidate.combinedScore + computeSourceBoost(
                queryHint = queryHint,
                mimeType = candidate.document.mimeType,
                documentName = candidate.document.name,
                textSegment = candidate.embedding.textSegment
            )
        } ?: return null

        val allMatchedTerms = group.flatMap { it.matchedTerms }.toSet()
        val sourceBoost = computeSourceBoost(
            queryHint = queryHint,
            mimeType = bestEntry.document.mimeType,
            documentName = bestEntry.document.name,
            textSegment = bestEntry.embedding.textSegment
        )
        val coverageBoost = if (queryTerms.isEmpty()) 0f else {
            (allMatchedTerms.size.toFloat() / queryTerms.size.toFloat()).coerceIn(0f, 1f) *
                if (isImageIntent) 0.34f else 0.20f
        }
        val multiHitBoost = min(0.18f, (group.size - 1) * 0.05f)
        val finalScore = bestEntry.vectorScore + bestEntry.lexicalScore + sourceBoost + coverageBoost + multiHitBoost

        return RankedDocumentCandidate(
            document = bestEntry.document,
            bestEmbedding = bestEntry.embedding,
            finalScore = finalScore
        )
    }

    private fun mapToSearchResult(candidate: RankedDocumentCandidate): SearchResult {
        val document = candidate.document
        val embedding = candidate.bestEmbedding
        val adjustedScore = candidate.finalScore
        return when {
            document.mimeType == CallLog.Calls.CONTENT_TYPE -> {
                val callType = document.name.substringAfter("Call ").substringBefore(" with ")
                SearchResult.CallLogResult(
                    documentId = document.id,
                    callDetails = embedding.textSegment,
                    relevanceScore = adjustedScore,
                    callUri = document.uri,
                    callType = callType
                )
            }
            document.mimeType == "vnd.android.cursor.item/event" -> {
                SearchResult.CalendarResult(
                    documentId = document.id,
                    eventTitle = document.name,
                    relevanceScore = adjustedScore,
                    eventUri = document.uri,
                    eventDescription = embedding.textSegment,
                    eventLocation = null
                )
            }
            document.mimeType == "vnd.android-dir/mms-sms" -> {
                SearchResult.SmsResult(
                    documentId = document.id,
                    fromAddress = document.name.replace("SMS from ", ""),
                    snippet = embedding.textSegment.replace("SMS from: ${document.name.replace("SMS from ", "")}\n", ""),
                    relevanceScore = adjustedScore,
                    smsUri = document.uri
                )
            }
            document.mimeType == "vnd.android.cursor.item/contact" -> {
                SearchResult.ContactResult(
                    documentId = document.id,
                    contactName = document.name,
                    relevanceScore = adjustedScore,
                    contactUri = document.uri
                )
            }
            document.mimeType.startsWith("image/", ignoreCase = true) || embedding.textSegment.startsWith("[IMAGE]") -> {
                SearchResult.ImageResult(
                    documentId = document.id,
                    documentName = document.name,
                    relevanceScore = adjustedScore,
                    documentUri = document.uri,
                    documentMimeType = document.mimeType
                )
            }
            else -> {
                SearchResult.TextResult(
                    documentId = document.id,
                    documentName = document.name,
                    relevanceScore = adjustedScore,
                    snippet = embedding.textSegment,
                    documentUri = document.uri,
                    documentMimeType = document.mimeType
                )
            }
        }
    }

    private fun computeSourceBoost(
        queryHint: String?,
        mimeType: String,
        documentName: String,
        textSegment: String
    ): Float {
        if (queryHint.isNullOrBlank()) return 0f
        val q = queryHint.lowercase()
        var boost = 0f

        val wantsImages = q.contains("photo") || q.contains("image") || q.contains("picture")

        if (wantsImages && mimeType.startsWith("image/", ignoreCase = true)) {
            boost += 0.20f
        }
        if ((q.contains("video") || q.contains("clip")) && mimeType.startsWith("video/", ignoreCase = true)) {
            boost += 0.22f
        }
        if ((q.contains("message") || q.contains("sms") || q.contains("text")) && mimeType == "vnd.android-dir/mms-sms") {
            boost += 0.18f
        }
        if ((q.contains("calendar") || q.contains("event") || q.contains("meeting")) && mimeType == "vnd.android.cursor.item/event") {
            boost += 0.20f
        }
        if ((q.contains("call") || q.contains("phone")) && mimeType == CallLog.Calls.CONTENT_TYPE) {
            boost += 0.15f
        }
        if (q.contains("contact") && mimeType == "vnd.android.cursor.item/contact") {
            boost += 0.15f
        }
        if ((q.contains("document") || q.contains("file") || q.contains("pdf")) &&
            !mimeType.startsWith("image/", ignoreCase = true) &&
            !mimeType.startsWith("video/", ignoreCase = true)
        ) {
            boost += 0.12f
        }
        if ((q.contains("screenshot") || q.contains("screen shot")) && documentName.lowercase().contains("screenshot")) {
            boost += 0.24f
        }

        val haystack = "$documentName $textSegment".lowercase()
        val tokens = q.split(Regex("\\W+")).filter { it.length > 3 }
        val tokenHits = tokens.count { token -> haystack.contains(token) }
        val exactPhraseHit = q.length >= 4 && haystack.contains(q)
        val dateWordHit = DATE_HINT_TOKENS.any { token -> q.contains(token) && haystack.contains(token) }

        // Stronger keyword influence for image queries so "river", "London", etc.
        // actually pull different photos instead of the same generic ones.
        boost += if (wantsImages && mimeType.startsWith("image/", ignoreCase = true)) {
            (tokenHits.coerceAtMost(5) * 0.15f)
        } else {
            (tokenHits.coerceAtMost(3) * 0.03f)
        }
        if (exactPhraseHit) {
            boost += if (wantsImages) 0.22f else 0.12f
        }
        if (dateWordHit) {
            boost += 0.08f
        }
        return boost
    }

    private companion object {
        val DATE_HINT_TOKENS = setOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december",
            "spring", "summer", "autumn", "fall", "winter",
            "yesterday", "today", "tomorrow"
        )
    }

    private fun computeLexicalScore(
        matchedTerms: Set<String>,
        totalQueryTerms: Int,
        document: Document,
        embedding: EmbeddingVector,
        normalizedQuery: String
    ): Float {
        if (matchedTerms.isEmpty() || totalQueryTerms == 0) return 0f
        val nameHaystack = document.name.lowercase()
        val fullHaystack = "$nameHaystack ${embedding.textSegment.lowercase()}"
        val coverage = matchedTerms.size.toFloat() / totalQueryTerms.toFloat()
        val titleHits = matchedTerms.count { term -> nameHaystack.contains(term) }
        val exactPhraseBonus = if (normalizedQuery.isNotBlank() && fullHaystack.contains(normalizedQuery)) 0.22f else 0f
        val imageDescriptorBonus = if (
            document.mimeType.startsWith("image/", ignoreCase = true) &&
            embedding.textSegment.contains("labels", ignoreCase = true)
        ) 0.08f else 0f
        return (coverage * 0.72f) +
            (titleHits.coerceAtMost(3) * 0.09f) +
            exactPhraseBonus +
            imageDescriptorBonus
    }

    private fun matchedTerms(
        queryTerms: List<String>,
        document: Document,
        embedding: EmbeddingVector
    ): Set<String> {
        if (queryTerms.isEmpty()) return emptySet()
        val haystack = "${document.name} ${embedding.textSegment}".lowercase()
        return queryTerms.filter { term ->
            haystack.contains(term) || haystack.contains(term.removeSuffix("s"))
        }.toSet()
    }

    private fun extractQueryTerms(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        val stopwords = setOf(
            "give", "show", "find", "me", "my", "the", "a", "an", "of", "for", "to",
            "photo", "photos", "image", "images", "picture", "pictures", "i", "want", "please",
            "all", "any", "that", "this", "with", "from", "near", "around", "on", "in"
        )
        return query
            .split(Regex("\\W+"))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 && it !in stopwords }
            .distinct()
            .take(8)
    }

    private fun isImageIntent(query: String): Boolean {
        return query.contains("photo") ||
            query.contains("image") ||
            query.contains("picture") ||
            query.contains("selfie") ||
            query.contains("screenshot")
    }

    private fun resultDedupKey(result: SearchResult): String {
        return when (result) {
            is SearchResult.TextResult -> "text:${result.documentId}"
            is SearchResult.ImageResult -> "image:${result.documentId}"
            is SearchResult.ContactResult -> "contact:${result.documentId}"
            is SearchResult.SmsResult -> "sms:${result.documentId}"
            is SearchResult.CalendarResult -> "calendar:${result.documentId}"
            is SearchResult.CallLogResult -> "call:${result.documentId}"
        }
    }
}
