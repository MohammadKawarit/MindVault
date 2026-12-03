package com.mindvault.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.mindvault.data.model.ModelMetadataEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ModelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(metadata: ModelMetadataEntity)

    @Update
    suspend fun update(metadata: ModelMetadataEntity)

    @Query("SELECT * FROM model_metadata WHERE id = :id")
    suspend fun getById(id: String): ModelMetadataEntity?

    @Query("SELECT * FROM model_metadata")
    fun getAll(): Flow<List<ModelMetadataEntity>>

    @Query("DELETE FROM model_metadata WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM model_metadata")
    suspend fun deleteAll()
}
