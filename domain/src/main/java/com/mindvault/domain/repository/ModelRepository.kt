package com.mindvault.domain.repository

import com.mindvault.domain.model.ModelMetadata
import kotlinx.coroutines.flow.Flow

interface ModelRepository {
    suspend fun saveModelMetadata(metadata: ModelMetadata)
    suspend fun getModelMetadata(id: String): ModelMetadata?
    fun getAllModelsMetadata(): Flow<List<ModelMetadata>>
    suspend fun setActiveModel(id: String, isActive: Boolean)
    suspend fun deleteModel(id: String)
}
