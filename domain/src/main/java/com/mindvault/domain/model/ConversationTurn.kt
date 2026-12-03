package com.mindvault.domain.model

data class ConversationTurn(
    val role: Role,
    val content: String,
    val suggestedAction: String? = null,
    val dialogueGoal: String? = null,
    val sourceInfo: List<SourceInfo>? = null, // New field for sources
    val timestamp: Long = System.currentTimeMillis()
)

enum class Role {
    USER, AGENT
}
