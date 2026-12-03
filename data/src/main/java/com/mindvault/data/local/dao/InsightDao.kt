package com.mindvault.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.mindvault.data.model.InsightEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InsightDao {
    @Insert
    suspend fun insert(insight: InsightEntity)

    @Query("SELECT * FROM insights ORDER BY timestamp DESC")
    fun getAll(): Flow<List<InsightEntity>>

    @Query("DELETE FROM insights")
    suspend fun deleteAll()
}
