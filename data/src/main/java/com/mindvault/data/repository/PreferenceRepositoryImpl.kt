package com.mindvault.data.repository

import android.content.Context
import com.mindvault.domain.repository.PreferenceRepository

class PreferenceRepositoryImpl(private val context: Context) : PreferenceRepository {

    private val PREFS_NAME = "mindvault_prefs"
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override suspend fun setIndexingEnabled(contentType: String, enabled: Boolean) {
        prefs.edit().putBoolean(contentType, enabled).apply()
    }

    override suspend fun isIndexingEnabled(contentType: String): Boolean {
        return when (contentType) {
            "sms", "call_log", "app_usage", "browser_history" -> prefs.getBoolean(contentType, false)
            else -> prefs.getBoolean(contentType, true) // Default to true for others
        }
    }

    override suspend fun setLastIndexedTimestamp(contentType: String, timestamp: Long) {
        prefs.edit().putLong("${contentType}_last_indexed", timestamp).apply()
    }

    override suspend fun getLastIndexedTimestamp(contentType: String): Long {
        return prefs.getLong("${contentType}_last_indexed", 0L) // Default to 0L (never indexed)
    }

    override suspend fun setFeatureFlag(flagName: String, isEnabled: Boolean) {
        prefs.edit().putBoolean("feature_$flagName", isEnabled).apply()
    }

    override suspend fun getFeatureFlag(flagName: String, defaultValue: Boolean): Boolean {
        return prefs.getBoolean("feature_$flagName", defaultValue)
    }

    override suspend fun getSavedSearches(): List<String> {
        return prefs.getStringSet("saved_searches", emptySet())?.toList()?.sorted().orEmpty()
    }

    override suspend fun addSavedSearch(query: String) {
        val normalized = query.trim()
        if (normalized.isBlank()) return
        val existing = prefs.getStringSet("saved_searches", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(normalized)
        // Keep list bounded for MVP.
        val bounded = existing.take(20).toSet()
        prefs.edit().putStringSet("saved_searches", bounded).apply()
    }

    override suspend fun removeSavedSearch(query: String) {
        val existing = prefs.getStringSet("saved_searches", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.remove(query)
        prefs.edit().putStringSet("saved_searches", existing).apply()
    }

    override suspend fun setPinEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("pin_enabled", enabled).apply()
    }

    override suspend fun isPinEnabled(): Boolean {
        return prefs.getBoolean("pin_enabled", false)
    }

    override suspend fun setHashedPin(hashedPin: String) {
        prefs.edit().putString("hashed_pin", hashedPin).apply()
    }

    override suspend fun getHashedPin(): String? {
        return prefs.getString("hashed_pin", null)
    }

    override suspend fun setString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override suspend fun getString(key: String, defaultValue: String): String {
        return prefs.getString(key, defaultValue) ?: defaultValue
    }
}
