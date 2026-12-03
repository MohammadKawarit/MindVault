package com.mindvault.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.asLiveData
import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.Role
import com.mindvault.domain.model.SourceInfo
import com.mindvault.domain.repository.ConversationRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.usecase.search.AskQuestionUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MindVaultChatViewModel(
    private val askQuestionUseCase: AskQuestionUseCase,
    private val conversationRepository: ConversationRepository,
    private val preferenceRepository: PreferenceRepository
) : ViewModel() {

    private companion object {
        private const val KEY_CHAT_MEMORY_SUMMARY = "chat_memory_summary"
        private const val KEY_INTENT_SEARCH_BIAS = "intent_search_bias"
    }

    val conversationHistory: LiveData<List<ConversationTurn>> = conversationRepository.getConversationHistory().asLiveData()

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _currentDialogueGoal = MutableLiveData<String?>(null)
    val currentDialogueGoal: LiveData<String?> = _currentDialogueGoal

    private val _resumeSessionSummary = MutableLiveData<String?>(null)
    val resumeSessionSummary: LiveData<String?> = _resumeSessionSummary

    // Lightweight memory used to improve follow-ups like "those photos" or "the last one".
    private var lastAgentSources: List<SourceInfo> = emptyList()
    private var activeResponseJob: Job? = null

    init {
        viewModelScope.launch {
            val savedSummary = preferenceRepository.getString(KEY_CHAT_MEMORY_SUMMARY, "")
            _resumeSessionSummary.value = savedSummary.ifBlank { null }
        }
    }

    fun sendMessage(message: String) {
        if (message.isBlank()) return
        if (_isLoading.value == true) return

        activeResponseJob = viewModelScope.launch {
            _resumeSessionSummary.value = null
            conversationRepository.addTurn(ConversationTurn(Role.USER, message))

            _isLoading.value = true

            val currentHistory = conversationHistory.value ?: emptyList()
            val effectiveQuestion = augmentQuestionForFollowUps(message, currentHistory)

            try {
                val (answer, suggestedAction, inferredGoal, sourceInfoList) = askQuestionUseCase.execute(effectiveQuestion, currentHistory)

                _currentDialogueGoal.value = inferredGoal ?: _currentDialogueGoal.value
                val agentGoalForTurn = inferredGoal ?: _currentDialogueGoal.value

                val safeSources = sourceInfoList ?: emptyList()
                if (safeSources.isNotEmpty()) lastAgentSources = safeSources
                conversationRepository.addTurn(ConversationTurn(Role.AGENT, answer, suggestedAction, agentGoalForTurn, sourceInfoList))
                persistConversationMemorySummary(agentGoalForTurn, safeSources, suggestedAction)
            } catch (_: CancellationException) {
                // User explicitly stopped generation; don't post an error bubble.
            } catch (e: Exception) {
                conversationRepository.addTurn(ConversationTurn(Role.AGENT, "Error: ${e.message ?: "Unknown error"}"))
            } finally {
                _isLoading.value = false
                activeResponseJob = null
            }
        }
    }

    fun stopGenerating() {
        activeResponseJob?.cancel()
        activeResponseJob = null
        _isLoading.value = false
    }

    fun recordIntentFeedback(preferSearch: Boolean) {
        viewModelScope.launch {
            val current = preferenceRepository.getString(KEY_INTENT_SEARCH_BIAS, "0")
                .toFloatOrNull()
                ?.coerceIn(-1f, 1f)
                ?: 0f
            val delta = if (preferSearch) 0.18f else -0.18f
            val updated = (current + delta).coerceIn(-1f, 1f)
            preferenceRepository.setString(KEY_INTENT_SEARCH_BIAS, updated.toString())
        }
    }

    private fun augmentQuestionForFollowUps(message: String, history: List<ConversationTurn>): String {
        val msg = message.trim()
        if (msg.isBlank()) return msg

        val followUpTriggers = listOf("those", "that", "them", "it", "last one", "last photo", "same", "again", "more", "another", "similar")
        val looksLikeFollowUp = followUpTriggers.any { msg.contains(it, ignoreCase = true) } && msg.length <= 80

        if (!looksLikeFollowUp) return msg

        val sources = lastAgentSources.ifEmpty {
            history.lastOrNull { it.role == Role.AGENT && !it.sourceInfo.isNullOrEmpty() }?.sourceInfo.orEmpty()
        }
        if (sources.isEmpty()) return msg

        val topHints = sources
            .sortedByDescending { it.score ?: 0f }
            .take(5)
            .joinToString("; ") { s -> "${s.title} (${s.mimeType})" }

        return "$msg\n\n[Follow-up context: last relevant items were: $topHints]"
    }

    fun dismissResumeSessionPrompt() {
        _resumeSessionSummary.value = null
    }

    private suspend fun persistConversationMemorySummary(
        dialogueGoal: String?,
        sources: List<SourceInfo>,
        suggestedAction: String?
    ) {
        val topSources = sources
            .sortedByDescending { it.score ?: 0f }
            .take(3)
            .joinToString(", ") { it.title }
            .ifBlank { "recent indexed data" }

        val tools = suggestedAction
            ?.lineSequence()
            ?.firstOrNull { it.startsWith("__TOOLS__:") }
            ?.substringAfter(":")
            ?.split(",")
            ?.map { it.trim().replace("_", " ") }
            ?.filter { it.isNotBlank() }
            ?.take(3)
            .orEmpty()

        val summary = buildString {
            append(dialogueGoal ?: "Recent chat")
            append(": ")
            append(topSources)
            if (tools.isNotEmpty()) {
                append(" | tools: ")
                append(tools.joinToString(", "))
            }
        }
        preferenceRepository.setString(KEY_CHAT_MEMORY_SUMMARY, summary)
    }

    fun clearHistory() {
        viewModelScope.launch {
            conversationRepository.clearHistory()
            _currentDialogueGoal.value = null // Clear goal on history clear
            lastAgentSources = emptyList()
            _resumeSessionSummary.value = null
            preferenceRepository.setString(KEY_CHAT_MEMORY_SUMMARY, "")
        }
    }
}
