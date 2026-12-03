package com.mindvault.data.repository

import com.mindvault.data.local.dao.ModelDao
import com.mindvault.data.mapper.toDomain
import com.mindvault.data.mapper.toEntity
import com.mindvault.domain.model.ModelMetadata
import com.mindvault.domain.repository.ModelRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ModelRepositoryImpl(private val modelDao: ModelDao) : ModelRepository {
    override suspend fun saveModelMetadata(metadata: ModelMetadata) {
        modelDao.insert(metadata.toEntity())
    }

    override suspend fun getModelMetadata(id: String): ModelMetadata? {
        return modelDao.getById(id)?.toDomain()
    }

    override fun getAllModelsMetadata(): Flow<List<ModelMetadata>> {
        return modelDao.getAll().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun setActiveModel(id: String, isActive: Boolean) {
        modelDao.getById(id)?.let { entity ->
            modelDao.update(entity.copy(isActive = isActive))
        }
    }

    override suspend fun deleteModel(id: String) {
        modelDao.deleteById(id)
    }
}
