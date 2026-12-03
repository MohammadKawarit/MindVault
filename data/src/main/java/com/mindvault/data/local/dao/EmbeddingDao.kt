package com.mindvault.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mindvault.data.model.EmbeddingEntity

@Dao
interface EmbeddingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(embeddings: List<EmbeddingEntity>)

    @Query("SELECT * FROM embeddings WHERE documentId = :documentId")
    suspend fun getEmbeddingsForDocument(documentId: String): List<EmbeddingEntity>

    @Query("SELECT * FROM embeddings")
    suspend fun getAllEmbeddings(): List<EmbeddingEntity>

    @Query("SELECT * FROM embeddings WHERE id = :id")
    suspend fun getById(id: String): EmbeddingEntity?

    @Query("DELETE FROM embeddings WHERE documentId = :documentId")
    suspend fun deleteEmbeddingsForDocument(documentId: String)

    @Query("DELETE FROM embeddings")
    suspend fun deleteAll()
}
