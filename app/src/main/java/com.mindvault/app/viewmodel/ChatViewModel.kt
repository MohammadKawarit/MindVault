package com.mindvault.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.asLiveData
import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.Role
import com.mindvault.domain.repository.ConversationRepository
import com.mindvault.domain.usecase.search.AskQuestionUseCase
import kotlinx.coroutines.launch

class ChatViewModel(
    private val askQuestionUseCase: AskQuestionUseCase,
    private val conversationRepository: ConversationRepository
) : ViewModel() {

    val conversationHistory: LiveData<List<ConversationTurn>> = conversationRepository.getConversationHistory().asLiveData()

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _currentDialogueGoal = MutableLiveData<String?>(null) // Track current goal
    val currentDialogueGoal: LiveData<String?> = _currentDialogueGoal

    fun sendMessage(message: String) {
        if (message.isBlank()) return

        viewModelScope.launch {
            conversationRepository.addTurn(ConversationTurn(Role.USER, message))

            _isLoading.value = true

            val currentHistory = conversationHistory.value ?: emptyList()

            try {
                val (answer, suggestedAction, inferredGoal) = askQuestionUseCase.execute(message, currentHistory)

                // Update dialogue goal in ViewModel and for the next agent turn
                _currentDialogueGoal.value = inferredGoal ?: _currentDialogueGoal.value
                val agentGoalForTurn = inferredGoal ?: _currentDialogueGoal.value

                conversationRepository.addTurn(ConversationTurn(Role.AGENT, answer, suggestedAction, agentGoalForTurn))
            } catch (e: Exception) {
                conversationRepository.addTurn(ConversationTurn(Role.AGENT, "Error: ${e.message ?: "Unknown error"}"))
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            conversationRepository.clearHistory()
            _currentDialogueGoal.value = null // Clear goal on history clear
        }
    }
}
