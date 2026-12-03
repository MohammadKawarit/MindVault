package com.mindvault.domain.repository

import com.mindvault.domain.model.Insight
import kotlinx.coroutines.flow.Flow

interface InsightRepository {
    suspend fun addInsight(insight: Insight)
    fun getInsights(): Flow<List<Insight>>
    suspend fun clearAllInsights()
}
