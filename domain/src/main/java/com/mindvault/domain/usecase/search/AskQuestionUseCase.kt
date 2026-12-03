package com.mindvault.domain.usecase.search

import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.Quadruple
import com.mindvault.domain.model.Role
import com.mindvault.domain.model.SourceInfo
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.service.EmbeddingService
import com.mindvault.domain.service.ProactiveActionService
import com.mindvault.domain.service.QaService
import com.mindvault.domain.subscription.SubscriptionStatus
import kotlinx.coroutines.flow.first

class AskQuestionUseCase(
    private val semanticSearchUseCase: SemanticSearchUseCase,
    private val qaService: QaService,
    private val proactiveActionService: ProactiveActionService,
    private val subscriptionStatus: SubscriptionStatus,
    private val documentRepository: DocumentRepository,
    private val embeddingService: EmbeddingService,
    private val preferenceRepository: PreferenceRepository
) {
    private companion object {
        private const val TOOLS_PREFIX = "__TOOLS__:"
        private const val KEY_INTENT_SEARCH_BIAS = "intent_search_bias"
        private const val MODE_GENERAL_ASSISTANT = "GENERAL_ASSISTANT"
        private const val MODE_PHONE_GROUNDED = "PHONE_GROUNDED"
    }

    private val exemplarEmbeddingCache = mutableMapOf<String, FloatArray>()

    private enum class ConversationIntent {
        SOCIAL, SEARCH
    }

    private val socialIntentExemplars = listOf(
        "hello how are you",
        "can we talk",
        "tell me about yourself",
        "thanks that helps",
        "hey what are you doing"
    )

    private val searchIntentExemplars = listOf(
        "find photos from london",
        "show me messages from sara",
        "search my call logs yesterday",
        "how many photos do i have",
        "find documents about invoice"
    )

    private data class IntentDetectionResult(
        val intent: ConversationIntent,
        val socialScore: Float,
        val searchScore: Float,
        val isAmbiguous: Boolean
    )

    suspend fun execute(question: String, history: List<ConversationTurn>): Quadruple<String, String?, String?, List<SourceInfo>?> {
        val inferredGoal = inferGoalFromQuestion(question) ?: history.lastOrNull { it.dialogueGoal != null }?.dialogueGoal
        if (shouldUseGeneralAssistantMode(question, history)) {
            val assistantAnswer = answerAsGeneralAssistant(question, history)
            return Quadruple(
                assistantAnswer,
                null,
                inferredGoal,
                null
            )
        }

        val intentDetection = detectConversationIntent(question)

        if (intentDetection.isAmbiguous) {
            return Quadruple(
                buildAmbiguousIntentReply(),
                buildAmbiguousIntentActions(question),
                inferredGoal,
                null
            )
        }

        if (intentDetection.intent == ConversationIntent.SOCIAL) {
            buildSocialReply(question, history.size)?.let { smallTalk ->
                return Quadruple(
                    smallTalk,
                    null,
                    inferredGoal,
                    null
                )
            }
        }

        buildCountAnswerIfApplicable(question)?.let { countAnswer ->
            return Quadruple(
                countAnswer,
                null,
                inferredGoal,
                null
            )
        }

        val searchResults = semanticSearchUseCase.execute(question)

        val contextBuilder = StringBuilder()
        val sourceInfoList = mutableListOf<SourceInfo>()

        searchResults.forEach { result ->
            when (result) {
                is com.mindvault.domain.model.SearchResult.TextResult -> {
                    contextBuilder.append("DOCUMENT: ${result.documentName} - ${result.snippet}\n")
                    sourceInfoList.add(SourceInfo(result.documentName, result.documentUri, result.documentMimeType, result.snippet, result.relevanceScore))
                }
                is com.mindvault.domain.model.SearchResult.SmsResult -> {
                    contextBuilder.append("SMS: From ${result.fromAddress} - ${result.snippet}\n")
                    sourceInfoList.add(SourceInfo("SMS from ${result.fromAddress}", result.smsUri, "vnd.android-dir/mms-sms", result.snippet, result.relevanceScore))
                }
                is com.mindvault.domain.model.SearchResult.ContactResult -> {
                    contextBuilder.append("CONTACT: ${result.contactName}\n")
                    sourceInfoList.add(SourceInfo(result.contactName, result.contactUri, "vnd.android.cursor.item/contact", null, result.relevanceScore))
                }
                is com.mindvault.domain.model.SearchResult.CalendarResult -> {
                    contextBuilder.append("EVENT: ${result.eventTitle}: ${result.eventDescription}\n")
                    sourceInfoList.add(SourceInfo(result.eventTitle, result.eventUri, "vnd.android.cursor.item/event", result.eventDescription, result.relevanceScore))
                }
                is com.mindvault.domain.model.SearchResult.CallLogResult -> {
                    contextBuilder.append("CALL: ${result.callDetails}\n")
                    sourceInfoList.add(SourceInfo("Call: ${result.callDetails}", result.callUri, "vnd.android.cursor.item/calls", result.callDetails, result.relevanceScore))
                }
                is com.mindvault.domain.model.SearchResult.ImageResult -> {
                    contextBuilder.append("IMAGE: ${result.documentName}\n")
                    sourceInfoList.add(SourceInfo(result.documentName, result.documentUri, result.documentMimeType, null, result.relevanceScore))
                }
            }
        }
        val context = contextBuilder.toString().trim()

        val sourceCountByType = sourceInfoList.groupBy { it.mimeType }.mapValues { it.value.size }

        // Chat-first behavior: when there is no indexed context, answer conversationally
        // instead of returning rigid retrieval templates for greetings/small talk.
        if (context.isBlank()) {
            buildNoContextConversationalReply(question, history.size)?.let { reply ->
                return Quadruple(reply, null, inferredGoal, null)
            }
        }

        val historyPrompt = buildHistoryPrompt(history)
        val finalPrompt = buildGroundedPhonePrompt(
            question = question,
            historyPrompt = historyPrompt,
            inferredGoal = inferredGoal,
            context = context
        )

        val rawAnswer = try {
            if (subscriptionStatus.isProUser()) {
                qaService.answerQuestion(finalPrompt.toString(), "")
            } else {
                if (context.isNotBlank()) {
                    buildFriendlyFreeTierSummary(sourceInfoList)
                } else {
                    "I could not find a solid match yet. Try a specific keyword, person, place, or date and I will search again."
                }
            }
        } catch (e: Exception) {
            "Sorry, I couldn't generate an answer right now. Please try again."
        }

        val recoveredAnswer = recoverGroundedAnswer(
            question = question,
            rawAnswer = rawAnswer,
            sourceInfoList = sourceInfoList
        )
        val answerWithSmartHints = addDisambiguationHints(question, recoveredAnswer, sourceInfoList, sourceCountByType)
        val answerWithFriendlyVoice = normalizeToFriendlyVoice(answerWithSmartHints)
        val answer = postFormatAnswer(answerWithFriendlyVoice, sourceInfoList, sourceCountByType)
        val selectedTools = selectTools(question, sourceInfoList)
        val suggestedAction = buildSuggestedActions(question, answer, sourceInfoList, selectedTools)

        return Quadruple(answer, suggestedAction, inferredGoal, sourceInfoList.ifEmpty { null })
    }

    private suspend fun answerAsGeneralAssistant(question: String, history: List<ConversationTurn>): String {
        val historyPrompt = buildHistoryPrompt(history)
        val prompt = buildString {
            appendLine("You are MindVault, a compact AI assistant living on the user's phone.")
            appendLine("Act like a mini ChatGPT: helpful, smart, direct, and natural.")
            appendLine("If the user is asking for brainstorming, writing, explaining, planning, or advice, answer normally.")
            appendLine("Do not pretend you searched the phone unless the user explicitly asked about phone data.")
            appendLine()
            appendLine("--- MODE ---")
            appendLine(MODE_GENERAL_ASSISTANT)
            appendLine()
            appendLine("--- CONVERSATION HISTORY ---")
            appendLine(historyPrompt.ifBlank { "[no prior conversation]" })
            appendLine()
            appendLine("--- USER REQUEST ---")
            appendLine(question)
            appendLine()
            appendLine("Give a useful answer. Prefer a clear short structure when that helps. Ask at most one clarifying question only if it is really needed.")
            appendLine()
            append("Answer:")
        }

        val response = try {
            qaService.answerQuestion(prompt, "")
        } catch (_: Exception) {
            ""
        }.trim()

        return if (response.isBlank() || looksLikeUnavailableAssistantResponse(response)) {
            buildLocalAssistantFallback(question)
        } else {
            response
        }
    }

    private fun buildGroundedPhonePrompt(
        question: String,
        historyPrompt: String,
        inferredGoal: String?,
        context: String
    ): String {
        return buildString {
            appendLine("You are MindVault, a privacy-focused assistant for searching the user's phone.")
            appendLine("Be helpful, sharp, and natural. Sound like a good assistant, not a search engine dump.")
            appendLine("Use the phone context below when it exists. Never invent missing facts.")
            appendLine()
            appendLine("--- MODE ---")
            appendLine(MODE_PHONE_GROUNDED)
            appendLine()
            inferredGoal?.let {
                appendLine("--- CURRENT DIALOGUE GOAL ---")
                appendLine(it)
                appendLine()
            }
            appendLine("--- CONTEXT (from user's phone) ---")
            if (context.isBlank()) {
                appendLine("[no matching items found in indexed data]")
            } else {
                appendLine(context)
            }
            appendLine()
            appendLine("--- CONVERSATION HISTORY ---")
            appendLine(historyPrompt.ifBlank { "[no prior conversation]" })
            appendLine()
            appendLine("--- USER'S CURRENT QUESTION ---")
            appendLine(question)
            appendLine()
            appendLine("Answer naturally and briefly.")
            appendLine("Start with the direct answer in one sentence.")
            appendLine("Then mention the strongest matches or evidence in plain language.")
            appendLine("If the context is weak, say that clearly and suggest one better search.")
            appendLine("If there are several likely matches, summarize the top ones instead of dumping everything.")
            appendLine("Do not mention internal modes, embeddings, indexes, or retrieval mechanics.")
            appendLine()
            append("Answer:")
        }
    }

    private fun buildHistoryPrompt(history: List<ConversationTurn>): String {
        return history
            .takeLast(8)
            .joinToString("\n") { turn -> "${turn.role.name}: ${turn.content}" }
    }

    private fun buildAmbiguousIntentReply(): String {
        return "I can do either one here: chat normally, or search your phone data. Which one do you want?"
    }

    private fun buildAmbiguousIntentActions(question: String): String {
        val q = question.trim().ifBlank { "my recent data" }
        return listOf(
            "SUGGEST:Search my phone|search $q",
            "SUGGEST:Just chat with me|let's chat"
        ).joinToString("\n")
    }

    private fun buildSocialReply(question: String, historySize: Int): String? {
        val q = question.trim().lowercase()
        if (q.isBlank()) return null
        if (q.contains("thanks") || q.contains("thank you")) {
            return "Anytime. Want me to narrow your search by date, person, or place?"
        }
        return if (historySize <= 2) {
            "Hey! I am here. Tell me what you want to find on your phone and I will help."
        } else {
            "Hey again 🙂 What should we look for next?"
        }
    }

    private suspend fun buildCountAnswerIfApplicable(question: String): String? {
        val q = question.lowercase().trim()
        val isCountQuestion = q.contains("how many") || q.contains("count")
        if (!isCountQuestion) return null

        val docs = documentRepository.getAllDocuments().first()
        val photoCount = docs.count { it.mimeType.startsWith("image/", ignoreCase = true) }
        val videoCount = docs.count { it.mimeType.startsWith("video/", ignoreCase = true) }
        val messageCount = docs.count { it.mimeType == "vnd.android-dir/mms-sms" }
        val contactCount = docs.count { it.mimeType == "vnd.android.cursor.item/contact" }
        val eventCount = docs.count { it.mimeType == "vnd.android.cursor.item/event" }
        val callCount = docs.count { it.mimeType == "vnd.android.cursor.item/calls" }

        return when {
            q.contains("photo") || q.contains("image") || q.contains("picture") ->
                "You currently have about $photoCount indexed photos on your phone."
            q.contains("video") ->
                "You currently have about $videoCount indexed videos on your phone."
            q.contains("message") || q.contains("sms") || q.contains("text") ->
                "You currently have about $messageCount indexed messages."
            q.contains("contact") ->
                "You currently have about $contactCount indexed contacts."
            q.contains("event") || q.contains("calendar") || q.contains("meeting") ->
                "You currently have about $eventCount indexed calendar events."
            q.contains("call") ->
                "You currently have about $callCount indexed call logs."
            else ->
                "Here is what I currently have indexed: $photoCount photos, $videoCount videos, $messageCount messages, $contactCount contacts, $eventCount events, and $callCount call logs."
        }
    }

    private fun normalizeToFriendlyVoice(answer: String): String {
        var out = answer.trim()
        if (out.isBlank()) return out

        out = out.replace("Here is what I found in your indexed data:", "I checked your phone and here is what I found:", ignoreCase = true)
        out = out.replace("Here’s what I found in your indexed data:", "I checked your phone and here is what I found:", ignoreCase = true)
        out = out.replace("Based on your indexed data", "I checked your phone", ignoreCase = true)
        out = out.replace("I couldn't", "I could not", ignoreCase = true)

        return out
    }

    private fun buildFriendlyFreeTierSummary(sources: List<SourceInfo>): String {
        val top = sources
            .sortedByDescending { it.score ?: 0f }
            .take(6)
        if (top.isEmpty()) {
            return "I could not find a solid match yet. Try a specific keyword, person, place, or date and I will search again."
        }

        val lines = top.map { src ->
            when {
                src.mimeType.startsWith("image/") -> "Photo: ${src.title}"
                src.mimeType.startsWith("video/") -> "Video: ${src.title}"
                src.mimeType.contains("mms-sms", ignoreCase = true) -> "Message: ${src.title}"
                src.mimeType.contains("contact", ignoreCase = true) -> "Contact: ${src.title}"
                src.mimeType.contains("event", ignoreCase = true) -> "Event: ${src.title}"
                src.mimeType.contains("calls", ignoreCase = true) -> "Call: ${src.title}"
                else -> src.title
            }
        }

        return buildString {
            appendLine("I checked your phone and these look like the strongest matches:")
            appendLine()
            lines.forEach { appendLine("• $it") }
            appendLine()
            append("If this is close but not exact, tell me one extra clue like a date, person, place, color, or file type.")
        }.trim()
    }

    private fun buildNoContextConversationalReply(question: String, historySize: Int): String? {
        val q = question.trim().lowercase()
        if (q.isBlank()) return "I'm here. Tell me what you want to find."

        val greetingTokens = setOf("hi", "hello", "hey", "yo", "sup", "good morning", "good evening")
        if (greetingTokens.any { q == it || q.startsWith("$it ") }) {
            return if (historySize <= 2) {
                "Hey! I am ready. Ask me about your photos, messages, contacts, calls, or calendar."
            } else {
                "Hey again. What should we look up next?"
            }
        }

        if (q.contains("who are you") || q.contains("what can you do") || q.contains("help")) {
            return "I can search your on-device data and help you act on it. Try: \"photos in london\", \"messages from mom\", or \"calls yesterday\"."
        }

        // For real requests with no matches, keep it concise and actionable.
        return "I could not find matching items yet. Try one clear keyword, person, or date first, like \"photos river\", \"messages from sara\", or \"meeting tomorrow\"."
    }

    private fun shouldUseGeneralAssistantMode(question: String, history: List<ConversationTurn>): Boolean {
        val q = question.trim().lowercase()
        if (q.isBlank()) return false
        if (looksLikePhoneDataRequest(q)) return false

        val assistantVerbs = listOf(
            "write", "rewrite", "draft", "explain", "summarize", "translate", "brainstorm",
            "plan", "compare", "teach", "help me", "how do i", "what is", "why", "fix",
            "improve", "ideas", "caption", "reply to", "message for", "email", "study"
        )
        if (assistantVerbs.any { q.contains(it) }) return true

        val previousAssistantTurn = history.lastOrNull { it.role == Role.AGENT }
        return previousAssistantTurn != null &&
            previousAssistantTurn.sourceInfo.isNullOrEmpty() &&
            q.length <= 120 &&
            !looksLikePhoneDataRequest(q)
    }

    private fun looksLikePhoneDataRequest(question: String): Boolean {
        val q = question.lowercase()
        val phoneTerms = listOf(
            "photo", "image", "picture", "gallery", "screenshot", "video",
            "messages", "sms", "texts", "contact", "call", "calendar", "meeting",
            "event", "document", "invoice", "pdf", "on my phone",
            "in my phone", "search my", "find my", "show my"
        )
        return phoneTerms.any { q.contains(it) }
    }

    private fun looksLikeUnavailableAssistantResponse(response: String): Boolean {
        val normalized = response.trim().lowercase()
        return normalized.startsWith("cloud qa unavailable") ||
            normalized.startsWith("cloud qa error") ||
            normalized.startsWith("cloud qa request failed") ||
            normalized.contains("could not find matching indexed data") ||
            normalized.contains("add more content to index")
    }

    private fun buildLocalAssistantFallback(question: String): String {
        val q = question.trim()
        return when {
            q.contains("write", ignoreCase = true) || q.contains("draft", ignoreCase = true) ->
                "I can help a bit, but the stronger offline assistant is still warming up on this build. Once the enhanced AI pack is installed, I can draft and rewrite much more naturally."
            q.contains("explain", ignoreCase = true) || q.contains("what is", ignoreCase = true) || q.contains("why", ignoreCase = true) ->
                "I can get much smarter here once the enhanced offline assistant is fully installed. Right now I am better at searching your phone than handling broad open-ended questions."
            else ->
                "I can do this much better once the enhanced offline assistant is ready. Right now my search abilities are stronger than my general reasoning."
        }
    }

    private fun recoverGroundedAnswer(
        question: String,
        rawAnswer: String,
        sourceInfoList: List<SourceInfo>
    ): String {
        val normalized = rawAnswer.trim()
        if (normalized.isBlank()) {
            return buildFriendlyFreeTierSummary(sourceInfoList)
        }
        if (normalized.startsWith("Packaged offline chat unavailable:", ignoreCase = true)) {
            return buildFriendlyFreeTierSummary(sourceInfoList)
        }
        if (looksLikeUnavailableAssistantResponse(normalized)) {
            return if (sourceInfoList.isNotEmpty()) {
                buildFriendlyFreeTierSummary(sourceInfoList)
            } else {
                buildNoContextConversationalReply(question, historySize = 0)
                    ?: "I could not find a solid match yet."
            }
        }
        return normalized
    }

    private fun inferGoalFromQuestion(question: String): String? {
        return when {
            question.contains("trip", ignoreCase = true) || question.contains("travel", ignoreCase = true) -> "Trip Planning"
            question.contains("meeting", ignoreCase = true) || question.contains("event", ignoreCase = true) -> "Event Management"
            question.contains("contact", ignoreCase = true) || question.contains("call", ignoreCase = true) || question.contains("message", ignoreCase = true) -> "Communication"
            else -> null
        }
    }

    private suspend fun detectConversationIntent(question: String): IntentDetectionResult {
        val normalized = question.trim().lowercase()
        if (normalized.isBlank()) {
            return IntentDetectionResult(
                intent = ConversationIntent.SOCIAL,
                socialScore = 1f,
                searchScore = 0f,
                isAmbiguous = false
            )
        }

        return try {
            val queryVec = embeddingService.generateEmbedding(normalized).vector
            val socialScore = averageSimilarityToExemplars(queryVec, socialIntentExemplars)
            var searchScore = averageSimilarityToExemplars(queryVec, searchIntentExemplars)
            val userSearchBias = preferenceRepository.getString(KEY_INTENT_SEARCH_BIAS, "0")
                .toFloatOrNull()
                ?.coerceIn(-1f, 1f)
                ?: 0f
            searchScore += userSearchBias * 0.08f
            val margin = kotlin.math.abs(socialScore - searchScore)
            val isAmbiguous = margin < 0.04f && maxOf(socialScore, searchScore) > 0.35f
            IntentDetectionResult(
                intent = if (socialScore > searchScore) ConversationIntent.SOCIAL else ConversationIntent.SEARCH,
                socialScore = socialScore,
                searchScore = searchScore,
                isAmbiguous = isAmbiguous
            )
        } catch (_: Exception) {
            // Safe fallback: keep search working if semantic intent scoring fails.
            IntentDetectionResult(
                intent = ConversationIntent.SEARCH,
                socialScore = 0f,
                searchScore = 0f,
                isAmbiguous = false
            )
        }
    }

    private suspend fun averageSimilarityToExemplars(queryVec: FloatArray, exemplars: List<String>): Float {
        if (exemplars.isEmpty()) return 0f
        var total = 0f
        exemplars.forEach { text ->
            val exemplarVec = getOrCreateExemplarVector(text)
            total += embeddingService.calculateSimilarity(queryVec, exemplarVec)
        }
        return total / exemplars.size
    }

    private suspend fun getOrCreateExemplarVector(text: String): FloatArray {
        exemplarEmbeddingCache[text]?.let { return it }
        val vector = embeddingService.generateEmbedding(text).vector
        exemplarEmbeddingCache[text] = vector
        return vector
    }

    private fun buildSuggestedActions(
        question: String,
        answer: String,
        sources: List<SourceInfo>,
        selectedTools: List<String>
    ): String? {
        val actions = mutableListOf<String>()

        if (selectedTools.isNotEmpty()) {
            actions.add("$TOOLS_PREFIX${selectedTools.joinToString(",")}")
        }

        actions.addAll(buildFollowUpSuggestionActions(question, sources))

        // 1) Keep existing proactive action (CALL:/MESSAGE:/etc.).
        proactiveActionService.suggestAction(answer)?.let { actions.add(it) }

        // 2) Add "open" actions from top sources (best UX: taps do something immediately).
        sources
            .sortedByDescending { it.score ?: 0f }
            .take(6)
            .forEach { src ->
                val uriString = src.uri.toString()
                if (uriString.isBlank()) return@forEach
                val label = when {
                    src.mimeType.startsWith("image/") -> "Open photo"
                    src.mimeType.startsWith("video/") -> "Open video"
                    src.mimeType.contains("contact", ignoreCase = true) -> "Open contact"
                    src.mimeType.contains("event", ignoreCase = true) -> "Open event"
                    src.mimeType.contains("calls", ignoreCase = true) -> "Open call log"
                    src.mimeType.contains("mms-sms", ignoreCase = true) -> "Open message"
                    else -> "Open"
                }
                // Format: OPEN:<label>|<uri>|<mime?>
                actions.add("OPEN:$label|$uriString|${src.mimeType}")
            }

        return actions.distinct().joinToString("\n").ifBlank { null }
    }

    private fun buildFollowUpSuggestionActions(question: String, sources: List<SourceInfo>): List<String> {
        if (sources.isEmpty()) return emptyList()
        val lowerQuestion = question.lowercase()
        val isImageIntent = lowerQuestion.contains("photo") || lowerQuestion.contains("image") || lowerQuestion.contains("picture")
        val imageKeywords = extractMeaningfulKeywords(lowerQuestion)
        val imageSources = sources.filter { it.mimeType.startsWith("image/") }
        val hasImageKeywordHit = imageSources.any { src ->
            val name = src.title.lowercase()
            imageKeywords.any { kw -> name.contains(kw) }
        }

        val topByScore = sources.sortedByDescending { it.score ?: 0f }.take(3)
        val topScore = topByScore.firstOrNull()?.score ?: 0f
        val shouldSuggest = topScore < 0.78f || sources.map { it.mimeType }.distinct().size > 1
        if (!shouldSuggest) return emptyList()

        val actions = mutableListOf<String>()

        topByScore.forEach { src ->
            val title = src.title.trim()
            if (title.isNotBlank()) {
                val label = "Did you mean: $title"
                val query = "\"$title\""
                // Format: SUGGEST:<label>|<query>
                actions.add("SUGGEST:$label|$query")
            }
        }

        val hasImage = sources.any { it.mimeType.startsWith("image/") }
        val hasVideo = sources.any { it.mimeType.startsWith("video/") }
        val hasMessage = sources.any { it.mimeType.contains("mms-sms", ignoreCase = true) }
        val hasContact = sources.any { it.mimeType.contains("contact", ignoreCase = true) }
        val hasEvent = sources.any { it.mimeType.contains("event", ignoreCase = true) }
        val hasCall = sources.any { it.mimeType.contains("calls", ignoreCase = true) }

        if (isImageIntent && imageSources.isNotEmpty() && imageKeywords.isNotEmpty() && !hasImageKeywordHit) {
            actions.add("SUGGEST:Show similar photos anyway|show me similar photos")
            actions.add("SUGGEST:Try broader photo search|photos ${imageKeywords.first()}")
        }
        if (hasImage) actions.add("SUGGEST:Filter to photos|photos $question")
        if (hasVideo) actions.add("SUGGEST:Filter to videos|videos $question")
        if (hasMessage) actions.add("SUGGEST:Filter to messages|messages $question")
        if (hasContact) actions.add("SUGGEST:Filter to contacts|contacts $question")
        if (hasEvent) actions.add("SUGGEST:Filter to calendar events|calendar events $question")
        if (hasCall) actions.add("SUGGEST:Filter to calls|calls $question")

        return actions.take(6)
    }

    private fun selectTools(question: String, sources: List<SourceInfo>): List<String> {
        val tools = linkedSetOf<String>()
        val lowerQuestion = question.lowercase()

        if (lowerQuestion.contains("photo") || lowerQuestion.contains("image") || lowerQuestion.contains("picture")) {
            tools.add("photo_search")
        }
        if (lowerQuestion.contains("video")) {
            tools.add("video_search")
        }
        if (lowerQuestion.contains("message") || lowerQuestion.contains("sms") || lowerQuestion.contains("text")) {
            tools.add("message_search")
        }
        if (lowerQuestion.contains("contact") || lowerQuestion.contains("who") || lowerQuestion.contains("number")) {
            tools.add("contact_lookup")
        }
        if (lowerQuestion.contains("calendar") || lowerQuestion.contains("meeting") || lowerQuestion.contains("event")) {
            tools.add("event_lookup")
        }
        if (lowerQuestion.contains("call")) {
            tools.add("call_history")
        }

        sources.forEach { src ->
            when {
                src.mimeType.startsWith("image/") -> tools.add("photo_search")
                src.mimeType.startsWith("video/") -> tools.add("video_search")
                src.mimeType.contains("mms-sms", ignoreCase = true) -> tools.add("message_search")
                src.mimeType.contains("contact", ignoreCase = true) -> tools.add("contact_lookup")
                src.mimeType.contains("event", ignoreCase = true) -> tools.add("event_lookup")
                src.mimeType.contains("calls", ignoreCase = true) -> tools.add("call_history")
            }
        }

        return tools.toList()
    }

    private fun postFormatAnswer(
        answer: String,
        sources: List<SourceInfo>,
        sourceCountByType: Map<String, Int>
    ): String {
        val trimmed = answer.trim()
        if (trimmed.isBlank()) return trimmed

        val hasSources = sources.isNotEmpty()
        if (!hasSources) return trimmed

        val countsSummary = sourceCountByType.entries
            .sortedByDescending { it.value }
            .take(3)
            .joinToString { (mime, count) ->
                val label = when {
                    mime.startsWith("image/") -> "photos"
                    mime.startsWith("video/") -> "videos"
                    mime.contains("mms-sms", ignoreCase = true) -> "messages"
                    mime.contains("calls", ignoreCase = true) -> "calls"
                    mime.contains("event", ignoreCase = true) -> "events"
                    mime.contains("contact", ignoreCase = true) -> "contacts"
                    else -> "items"
                }
                "$count $label"
            }

        // Avoid duplicating headers if QA model already included something similar.
        val alreadyHasHeader =
            trimmed.lineSequence().take(2).any {
                it.contains("based on", ignoreCase = true) ||
                    it.contains("from your data", ignoreCase = true) ||
                    it.contains("i checked your phone", ignoreCase = true)
            }

        val topStrength = sources.maxOfOrNull { it.score ?: 0f } ?: 0f
        val confidenceNote = when {
            topStrength >= 0.92f -> "Strong match"
            topStrength >= 0.78f -> "Likely match"
            else -> "Best available match"
        }

        return if (alreadyHasHeader) {
            trimmed
        } else {
            buildString {
                appendLine("I checked your phone ($countsSummary, $confidenceNote):")
                appendLine()
                append(trimmed)
            }.trim()
        }
    }

    private fun addDisambiguationHints(
        question: String,
        answer: String,
        sources: List<SourceInfo>,
        sourceCountByType: Map<String, Int>
    ): String {
        if (sources.isEmpty()) return answer

        val normalizedQ = question.lowercase()
        val hasExplicitSourceHint = normalizedQ.contains("photo") ||
            normalizedQ.contains("image") ||
            normalizedQ.contains("video") ||
            normalizedQ.contains("message") ||
            normalizedQ.contains("sms") ||
            normalizedQ.contains("contact") ||
            normalizedQ.contains("calendar") ||
            normalizedQ.contains("event") ||
            normalizedQ.contains("call")
        val isImageIntent = normalizedQ.contains("photo") || normalizedQ.contains("image") || normalizedQ.contains("picture")
        val imageKeywords = extractMeaningfulKeywords(normalizedQ)
        val imageSources = sources.filter { it.mimeType.startsWith("image/") }
        val hasImageKeywordHit = imageSources.any { src ->
            val name = src.title.lowercase()
            imageKeywords.any { kw -> name.contains(kw) }
        }

        val topScore = sources.maxOfOrNull { it.score ?: 0f } ?: 0f
        val topTitles = sources
            .sortedByDescending { it.score ?: 0f }
            .map { it.title.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)

        val isLowConfidence = topScore in 0.01f..0.72f && topTitles.isNotEmpty()
        val isLikelyAmbiguous = !hasExplicitSourceHint && sourceCountByType.keys.size > 1

        val isSimilarOnlyImageMatch = isImageIntent &&
            imageSources.isNotEmpty() &&
            imageKeywords.isNotEmpty() &&
            !hasImageKeywordHit

        if (!isLowConfidence && !isLikelyAmbiguous && !isSimilarOnlyImageMatch) return answer

        val hints = buildString {
            if (isSimilarOnlyImageMatch) {
                appendLine("I found similar photos, but I am not confident they are the exact thing you asked for.")
                appendLine("Do you want me to show similar results anyway, or should I keep narrowing?")
                appendLine()
            }
            if (isLowConfidence) {
                appendLine("I found very similar matches (not an exact match).")
            }

            if (topTitles.isNotEmpty()) {
                appendLine("Did you mean:")
                topTitles.forEach { title -> appendLine("- $title") }
            }

            if (isLikelyAmbiguous) {
                val sourceTypes = sourceCountByType.keys
                    .map { mime ->
                        when {
                            mime.startsWith("image/") -> "photos"
                            mime.startsWith("video/") -> "videos"
                            mime.contains("mms-sms", ignoreCase = true) -> "messages"
                            mime.contains("contact", ignoreCase = true) -> "contacts"
                            mime.contains("event", ignoreCase = true) -> "calendar events"
                            mime.contains("calls", ignoreCase = true) -> "call logs"
                            else -> "items"
                        }
                    }
                    .distinct()
                    .take(3)
                if (sourceTypes.isNotEmpty()) {
                    appendLine("Or did you mean ${sourceTypes.joinToString(" / ")}?")
                }
            }
        }.trim()

        if (hints.isBlank()) return answer
        return "$hints\n\n$answer".trim()
    }

    private fun extractMeaningfulKeywords(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        val stopwords = setOf(
            "give", "show", "find", "me", "my", "the", "a", "an", "of", "for", "to",
            "photo", "photos", "image", "images", "picture", "pictures", "i", "want", "please",
            "with", "that", "this", "from"
        )
        return query
            .split(Regex("\\W+"))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 && it !in stopwords }
            .distinct()
            .take(5)
    }
}
