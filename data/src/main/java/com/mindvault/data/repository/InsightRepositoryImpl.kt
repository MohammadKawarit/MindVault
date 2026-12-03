package com.mindvault.data.repository

import com.mindvault.data.local.dao.InsightDao
import com.mindvault.data.mapper.toDomain
import com.mindvault.data.mapper.toEntity
import com.mindvault.domain.model.Insight
import com.mindvault.domain.repository.InsightRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class InsightRepositoryImpl(private val insightDao: InsightDao) : InsightRepository {
    override suspend fun addInsight(insight: Insight) {
        insightDao.insert(insight.toEntity())
    }

    override fun getInsights(): Flow<List<Insight>> {
        return insightDao.getAll().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun clearAllInsights() {
        insightDao.deleteAll()
    }
}
