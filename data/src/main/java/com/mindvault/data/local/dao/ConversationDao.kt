package com.mindvault.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.mindvault.data.model.ConversationTurnEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Insert
    suspend fun insert(turn: ConversationTurnEntity)

    @Query("SELECT * FROM conversation_history ORDER BY timestamp ASC")
    fun getAll(): Flow<List<ConversationTurnEntity>>

    @Query("DELETE FROM conversation_history")
    suspend fun deleteAll()
}
