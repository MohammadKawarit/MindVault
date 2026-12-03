package com.mindvault.data.repository

import com.mindvault.data.local.dao.ConversationDao
import com.mindvault.data.mapper.toDomain
import com.mindvault.data.mapper.toEntity
import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ConversationRepositoryImpl(private val conversationDao: ConversationDao) : ConversationRepository {
    override suspend fun addTurn(turn: ConversationTurn) {
        conversationDao.insert(turn.toEntity())
    }

    override fun getConversationHistory(): Flow<List<ConversationTurn>> {
        return conversationDao.getAll().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun clearHistory() {
        conversationDao.deleteAll()
    }
}
