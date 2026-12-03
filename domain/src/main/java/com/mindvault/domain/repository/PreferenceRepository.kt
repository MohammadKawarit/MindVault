package com.mindvault.domain.repository

interface PreferenceRepository {
    suspend fun setIndexingEnabled(contentType: String, enabled: Boolean)
    suspend fun isIndexingEnabled(contentType: String): Boolean
    suspend fun setLastIndexedTimestamp(contentType: String, timestamp: Long)
    suspend fun getLastIndexedTimestamp(contentType: String): Long

    // Feature Flags
    suspend fun setFeatureFlag(flagName: String, isEnabled: Boolean)
    suspend fun getFeatureFlag(flagName: String, defaultValue: Boolean): Boolean

    // Saved searches
    suspend fun getSavedSearches(): List<String>
    suspend fun addSavedSearch(query: String)
    suspend fun removeSavedSearch(query: String)

    // PIN Lock
    suspend fun setPinEnabled(enabled: Boolean)
    suspend fun isPinEnabled(): Boolean
    suspend fun setHashedPin(hashedPin: String)
    suspend fun getHashedPin(): String?

    // Generic lightweight app state storage
    suspend fun setString(key: String, value: String)
    suspend fun getString(key: String, defaultValue: String = ""): String
}
