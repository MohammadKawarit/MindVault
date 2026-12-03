package com.mindvault.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.mindvault.domain.model.Role
import com.mindvault.domain.model.SourceInfo

@Entity(tableName = "conversation_history")
data class ConversationTurnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: Role,
    val content: String,
    val suggestedAction: String?,
    val dialogueGoal: String?,
    val sourceInfo: List<SourceInfo>?,
    val timestamp: Long
)
