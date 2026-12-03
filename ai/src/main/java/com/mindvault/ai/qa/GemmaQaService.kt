package com.mindvault.ai.qa

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.mindvault.ai.runtime.ManagedModelResolver
import com.mindvault.ai.tokenization.sentencepiece.SentencePieceTokenizer
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.service.QaService
import java.nio.LongBuffer
import java.util.Locale

class GemmaQaService(private val context: Context) : QaService {

    private var qaSession: OrtSession? = null
    private val ortEnvironment = OrtEnvironment.getEnvironment()
    private val modelResolver = ManagedModelResolver(context)
    private val tokenizer: SentencePieceTokenizer?

    private val maxGeneratedTokens = 100
    private val maxInputLength = 1024
    private val eosTokenId = 1

    init {
        qaSession = try {
            val modelBytes = modelResolver.loadBytes(OnDeviceModelSlot.CHAT_MODEL)
            if (modelBytes == null || modelBytes.isEmpty()) {
                Log.w(TAG, "Gemma QA model is empty; not loaded.")
                null
            } else {
                ortEnvironment.createSession(modelBytes)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load Gemma QA model", e)
            null
        }
        tokenizer = try {
            modelResolver.openStream(OnDeviceModelSlot.CHAT_TOKENIZER)?.use { SentencePieceTokenizer(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load tokenizer.model", e)
            null
        }
    }

    override suspend fun answerQuestion(question: String, context: String): String {
        val session = qaSession
        val tok = tokenizer
        if (session == null || tok == null) {
            return answerWithFallback(question)
        }
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Starting QA inference...")

        val prompt = question
        var inputIds = tok.encodeAsIds(prompt)

        if (inputIds.size > maxInputLength) {
            inputIds = inputIds.takeLast(maxInputLength)
        }

        val generatedTokens = mutableListOf<Long>()
        var pastKeyValues: Any? = null // To hold the KV cache from the previous step

        for (i in 0 until maxGeneratedTokens) {
            val inputIdsTensor = OnnxTensor.createTensor(ortEnvironment, LongBuffer.wrap(inputIds.toLongArray()), longArrayOf(1, inputIds.size.toLong()))

            val inputs = mutableMapOf<String, OnnxTensor>()
            inputs["input_ids"] = inputIdsTensor

            (pastKeyValues as? Map<String, OnnxTensor>)?.let { inputs.putAll(it) }

            val runResult = session.run(inputs.toSafeMap())
            val resultList = runResult as java.util.List<*>
            @Suppress("UNCHECKED_CAST")
            val outputTensor = (resultList.get(0) as java.util.Optional<*>).get() as OnnxTensor
            val outputLogits = outputTensor.value as Array<Array<FloatArray>>
            val lastTokenLogits = outputLogits[0].last()
            val nextTokenId = lastTokenLogits.indexOfMax().toLong()

            pastKeyValues = (resultList.get(1) as java.util.Optional<*>).get()

            if (nextTokenId == eosTokenId.toLong()) {
                break
            }
            generatedTokens.add(nextTokenId)

            inputIds = listOf(nextTokenId)

            if (generatedTokens.size >= maxGeneratedTokens) break
        }

        val generatedText = tok.decode(generatedTokens)

        val endTime = System.currentTimeMillis()
        Log.d(TAG, "Finished QA inference in ${endTime - startTime} ms. Generated text: $generatedText")

        return generatedText
    }

    private fun answerWithFallback(prompt: String): String {
        val mode = extractSection(
            prompt,
            "--- MODE ---",
            "---"
        ).trim()
        val userQuestion = extractSection(
            prompt,
            "--- USER'S CURRENT QUESTION ---",
            "Based on the CONTEXT"
        ).ifBlank { prompt.trim() }
        val assistantQuestion = extractSection(
            prompt,
            "--- USER REQUEST ---",
            "Give a useful answer."
        )
        val retrievedContext = extractSection(
            prompt,
            "--- CONTEXT (from user's phone) ---",
            "--- CONVERSATION HISTORY ---"
        )
        val conversationHistory = extractSection(
            prompt,
            "--- CONVERSATION HISTORY ---",
            "--- USER'S CURRENT QUESTION ---"
        )

        if (mode.equals("GENERAL_ASSISTANT", ignoreCase = true)) {
            return buildGeneralAssistantFallback(assistantQuestion.ifBlank { userQuestion })
        }

        if (isCapabilityQuestion(userQuestion)) {
            return "I can search your indexed phone data (documents, SMS, contacts, calendar, calls, images), summarize what I find, and answer follow-up questions. I run locally and use only data you indexed."
        }

        if (retrievedContext.isBlank()) {
            return "I could not find matching indexed data for that yet. Try rephrasing your question or add more content to index, then ask again."
        }

        val items = parseContextItems(retrievedContext)
        val intent = detectIntent(userQuestion)
        val recentUserMemory = extractRecentUserMemory(conversationHistory)
        val recentEntities = extractRecentEntities(conversationHistory, items)
        val expandedQuestion = expandQuestionWithPronounHints(userQuestion, recentEntities)
        val recencyHint = detectRecencyHint("$expandedQuestion $recentUserMemory")
        val rankedItems = rankContextItems(expandedQuestion, recentUserMemory, items, intent, recencyHint)
        val selectedItems = diversifyTopItems(rankedItems, maxItems = 5, maxPerSource = 2)
        if (selectedItems.isEmpty()) {
            return "I found indexed items, but they are not clearly related to your question. Try adding a specific keyword like a contact name, event title, sender, or file name."
        }

        val opening = when (intent) {
            QueryIntent.SCHEDULE -> "Here is what I found related to your schedule:"
            QueryIntent.CONTACT -> "Here is what I found related to people and communication:"
            QueryIntent.MESSAGE -> "Here are the most relevant messages and communication details:"
            QueryIntent.SEARCH -> "Here are the closest matches in your indexed data:"
            QueryIntent.ACTION -> "Here is the relevant context I found to help with that action:"
            QueryIntent.GENERAL -> "Here is what I found in your indexed data:"
        }

        val bullets = selectedItems.joinToString("\n") { item ->
            "- ${formatItem(item)}"
        }
        val followUp = suggestFollowUp(intent)
        return "$opening\n$bullets\n\n$followUp"
    }

    private fun buildGeneralAssistantFallback(question: String): String {
        val q = question.trim()
        return when {
            q.contains("write", ignoreCase = true) || q.contains("draft", ignoreCase = true) ->
                "I can help a little, but the stronger offline assistant is not ready yet. Once the enhanced AI pack finishes installing, drafting and rewriting will feel much better."
            q.contains("explain", ignoreCase = true) || q.contains("what is", ignoreCase = true) || q.contains("why", ignoreCase = true) ->
                "I can answer that much better once the enhanced offline assistant is ready. Right now I am stronger at searching your phone than handling broad explanations."
            else ->
                "The enhanced offline assistant is still getting ready. For now, MindVault is better at finding things on your phone than handling broad open-ended questions."
        }
    }

    private fun extractSection(input: String, startMarker: String, endMarker: String): String {
        val startIndex = input.indexOf(startMarker)
        if (startIndex == -1) return ""
        val contentStart = startIndex + startMarker.length
        val endIndex = input.indexOf(endMarker, contentStart)
        val contentEnd = if (endIndex == -1) input.length else endIndex
        return input.substring(contentStart, contentEnd).trim()
    }

    private fun isCapabilityQuestion(question: String): Boolean {
        val q = question.lowercase()
        return q.contains("what can you do") ||
            q.contains("help") ||
            q.contains("capab") ||
            q.contains("how to use")
    }

    private fun parseContextItems(contextBlock: String): List<ContextItem> {
        return contextBlock
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
                val type = when {
                    line.startsWith("DOCUMENT:") -> SourceType.DOCUMENT
                    line.startsWith("SMS:") -> SourceType.SMS
                    line.startsWith("CONTACT:") -> SourceType.CONTACT
                    line.startsWith("EVENT:") -> SourceType.EVENT
                    line.startsWith("CALL:") -> SourceType.CALL
                    line.startsWith("IMAGE:") -> SourceType.IMAGE
                    else -> SourceType.OTHER
                }

                val payload = line.substringAfter(": ", line)
                val title = payload.substringBefore(" - ").trim()
                val detail = payload.substringAfter(" - ", "").trim()
                ContextItem(type = type, title = title, detail = detail, raw = line)
            }
            .distinctBy { it.raw }
            .toList()
    }

    private fun rankContextItems(
        question: String,
        recentUserMemory: String,
        items: List<ContextItem>,
        intent: QueryIntent,
        recencyHint: RecencyHint
    ): List<ContextItem> {
        val keywords = extractKeywords(question)
        val memoryKeywords = extractKeywords(recentUserMemory)
        if (keywords.isEmpty()) {
            return items.take(5)
        }

        return items
            .map { item ->
                item to scoreItem(item, keywords, memoryKeywords, intent, recencyHint)
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun scoreItem(
        item: ContextItem,
        keywords: Set<String>,
        memoryKeywords: Set<String>,
        intent: QueryIntent,
        recencyHint: RecencyHint
    ): Int {
        val haystack = "${item.title} ${item.detail} ${item.raw}".lowercase(Locale.getDefault())
        val keywordHits = keywords.count { haystack.contains(it) }
        val memoryHits = memoryKeywords.count { haystack.contains(it) }
        val intentBoost = when (intent) {
            QueryIntent.SCHEDULE -> if (item.type == SourceType.EVENT) 3 else 0
            QueryIntent.CONTACT -> if (item.type == SourceType.CONTACT || item.type == SourceType.CALL) 3 else 0
            QueryIntent.MESSAGE -> if (item.type == SourceType.SMS) 3 else 0
            QueryIntent.SEARCH -> if (item.type == SourceType.DOCUMENT || item.type == SourceType.IMAGE) 2 else 0
            QueryIntent.ACTION -> if (item.type == SourceType.EVENT || item.type == SourceType.CONTACT) 2 else 0
            QueryIntent.GENERAL -> 0
        }
        val memoryBoost = memoryHits * 2
        val recencyBoost = scoreRecency(item, haystack, recencyHint)
        return keywordHits + memoryBoost + intentBoost + recencyBoost
    }

    private fun extractKeywords(question: String): Set<String> {
        val stopWords = setOf(
            "what", "when", "where", "which", "that", "this", "with", "from", "your",
            "about", "have", "show", "tell", "give", "find", "look", "into", "then",
            "could", "would", "should", "please", "need", "want", "help", "make"
        )
        return question
            .lowercase(Locale.getDefault())
            .split(Regex("\\W+"))
            .filter { it.length >= 3 && !stopWords.contains(it) }
            .toSet()
    }

    private fun detectIntent(question: String): QueryIntent {
        val q = question.lowercase(Locale.getDefault())
        return when {
            q.contains("calendar") || q.contains("event") || q.contains("meeting") || q.contains("schedule") -> QueryIntent.SCHEDULE
            q.contains("contact") || q.contains("call") || q.contains("phone") || q.contains("who") -> QueryIntent.CONTACT
            q.contains("sms") || q.contains("message") || q.contains("text") -> QueryIntent.MESSAGE
            q.contains("open") || q.contains("send") || q.contains("remind") || q.contains("plan") -> QueryIntent.ACTION
            q.contains("search") || q.contains("find") || q.contains("document") || q.contains("file") || q.contains("image") -> QueryIntent.SEARCH
            else -> QueryIntent.GENERAL
        }
    }

    private fun detectRecencyHint(text: String): RecencyHint {
        val q = text.lowercase(Locale.getDefault())
        return when {
            q.contains("today") || q.contains("tonight") || q.contains("this morning") || q.contains("this afternoon") -> RecencyHint.TODAY
            q.contains("tomorrow") -> RecencyHint.TOMORROW
            q.contains("this week") || q.contains("weekend") || q.contains("next week") -> RecencyHint.WEEK
            q.contains("latest") || q.contains("recent") || q.contains("newest") || q.contains("last ") -> RecencyHint.RECENT
            else -> RecencyHint.NONE
        }
    }

    private fun scoreRecency(item: ContextItem, haystack: String, recencyHint: RecencyHint): Int {
        if (recencyHint == RecencyHint.NONE) return 0

        var boost = 0
        if (item.type == SourceType.EVENT || item.type == SourceType.SMS || item.type == SourceType.CALL) {
            boost += 1
        }

        val hasTodayTokens = haystack.contains("today") || haystack.contains("tonight")
        val hasTomorrowTokens = haystack.contains("tomorrow")
        val hasWeekTokens = haystack.contains("week") || haystack.contains("monday") || haystack.contains("tuesday") ||
            haystack.contains("wednesday") || haystack.contains("thursday") || haystack.contains("friday") ||
            haystack.contains("saturday") || haystack.contains("sunday")
        val hasTimestampLike = Regex("\\b\\d{4}-\\d{1,2}-\\d{1,2}\\b|\\b\\d{1,2}:\\d{2}\\b").containsMatchIn(haystack)

        boost += when (recencyHint) {
            RecencyHint.TODAY -> if (hasTodayTokens) 4 else if (hasTimestampLike) 2 else 0
            RecencyHint.TOMORROW -> if (hasTomorrowTokens) 4 else if (hasTimestampLike) 2 else 0
            RecencyHint.WEEK -> if (hasWeekTokens) 4 else if (hasTimestampLike) 2 else 0
            RecencyHint.RECENT -> if (hasTimestampLike) 3 else 1
            RecencyHint.NONE -> 0
        }
        return boost
    }

    private fun diversifyTopItems(
        rankedItems: List<ContextItem>,
        maxItems: Int,
        maxPerSource: Int
    ): List<ContextItem> {
        if (rankedItems.isEmpty()) return emptyList()
        val selected = mutableListOf<ContextItem>()
        val perSourceCount = mutableMapOf<SourceType, Int>()

        // First pass: enforce diversity cap per source type.
        for (item in rankedItems) {
            if (selected.size >= maxItems) break
            val count = perSourceCount[item.type] ?: 0
            if (count >= maxPerSource) continue
            selected.add(item)
            perSourceCount[item.type] = count + 1
        }

        // Second pass: fill remaining slots if diversity cap leaves gaps.
        if (selected.size < maxItems) {
            for (item in rankedItems) {
                if (selected.size >= maxItems) break
                if (selected.contains(item)) continue
                selected.add(item)
            }
        }
        return selected
    }

    private fun extractRecentEntities(conversationHistory: String, items: List<ContextItem>): List<String> {
        val fromHistory = conversationHistory
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("USER:", ignoreCase = true) || it.startsWith("ASSISTANT:", ignoreCase = true) }
            .toList()
            .takeLast(6)
            .flatMap { line ->
                val content = line.substringAfter(":", "").trim()
                content.split(Regex("[^A-Za-z0-9]+"))
                    .windowed(size = 2, step = 1, partialWindows = true)
                    .map { window -> window.joinToString(" ").trim() }
            }
            .filter { token -> token.length >= 3 && token.any { it.isUpperCase() } }

        val fromItems = items
            .mapNotNull { item ->
                val title = item.title.trim()
                if (title.length >= 3 && title.any { it.isLetter() }) title else null
            }
            .take(8)

        return (fromHistory + fromItems).distinct().take(10)
    }

    private fun expandQuestionWithPronounHints(question: String, recentEntities: List<String>): String {
        if (recentEntities.isEmpty()) return question
        val lower = question.lowercase(Locale.getDefault())
        val hasPronounReference =
            lower.contains(" him ") || lower.startsWith("him ") || lower.endsWith(" him") ||
                lower.contains(" her ") || lower.startsWith("her ") || lower.endsWith(" her") ||
                lower.contains(" them ") || lower.startsWith("them ") || lower.endsWith(" them") ||
                lower.contains(" it ") || lower.startsWith("it ") || lower.endsWith(" it") ||
                lower.contains(" that meeting") || lower.contains(" that event") || lower.contains(" that one")

        if (!hasPronounReference) return question
        val hint = recentEntities.take(2).joinToString(", ")
        return "$question (possible references: $hint)"
    }

    private fun extractRecentUserMemory(conversationHistory: String): String {
        if (conversationHistory.isBlank()) return ""
        val recentTurns = conversationHistory
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("USER:", ignoreCase = true) }
            .toList()
            .takeLast(2)
            .map { it.substringAfter(":", "").trim() }
            .filter { it.isNotBlank() }
        return recentTurns.joinToString(" ")
    }

    private fun formatItem(item: ContextItem): String {
        val tag = when (item.type) {
            SourceType.DOCUMENT -> "Document"
            SourceType.SMS -> "SMS"
            SourceType.CONTACT -> "Contact"
            SourceType.EVENT -> "Event"
            SourceType.CALL -> "Call"
            SourceType.IMAGE -> "Image"
            SourceType.OTHER -> "Item"
        }
        val compactTitle = item.title.ifBlank { "Untitled" }.take(80)
        val compactDetail = item.detail.take(140)
        return if (compactDetail.isNotBlank()) {
            "$tag: $compactTitle - $compactDetail"
        } else {
            "$tag: $compactTitle"
        }
    }

    private fun suggestFollowUp(intent: QueryIntent): String {
        return when (intent) {
            QueryIntent.SCHEDULE -> "If you want, ask me to narrow this to a date range or a specific person."
            QueryIntent.CONTACT -> "If helpful, ask me for a quick summary of that person across calls, messages, and events."
            QueryIntent.MESSAGE -> "You can ask me to focus on one sender or one timeframe."
            QueryIntent.SEARCH -> "You can ask for a tighter search using a filename, keyword, or content type."
            QueryIntent.ACTION -> "If you want, I can suggest the next best step based on these results."
            QueryIntent.GENERAL -> "If you want a sharper answer, ask with one keyword, date, or person."
        }
    }

    private fun FloatArray.indexOfMax(): Int {
        if (isEmpty()) return -1
        var maxVal = this[0]
        var maxIndex = 0
        for (i in 1 until this.size) {
            if (this[i] > maxVal) {
                maxVal = this[i]
                maxIndex = i
            }
        }
        return maxIndex
    }

    private fun Map<String, OnnxTensor>.toSafeMap(): Map<String, OnnxTensor> = this

    private data class ContextItem(
        val type: SourceType,
        val title: String,
        val detail: String,
        val raw: String
    )

    private enum class SourceType {
        DOCUMENT, SMS, CONTACT, EVENT, CALL, IMAGE, OTHER
    }

    private enum class QueryIntent {
        SCHEDULE, CONTACT, MESSAGE, SEARCH, ACTION, GENERAL
    }

    private enum class RecencyHint {
        NONE, TODAY, TOMORROW, WEEK, RECENT
    }

    companion object {
        private const val TAG = "GemmaQaService"
    }
}
