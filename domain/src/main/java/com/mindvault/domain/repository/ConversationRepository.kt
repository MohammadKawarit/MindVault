package com.mindvault.domain.repository

import com.mindvault.domain.model.ConversationTurn
import kotlinx.coroutines.flow.Flow

interface ConversationRepository {
    suspend fun addTurn(turn: ConversationTurn)
    fun getConversationHistory(): Flow<List<ConversationTurn>>
    suspend fun clearHistory()
}
