package com.mindvault.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.mindvault.data.local.dao.ConversationDao
import com.mindvault.data.local.dao.DocumentDao
import com.mindvault.data.local.dao.EmbeddingDao
import com.mindvault.data.local.dao.InsightDao
import com.mindvault.data.local.dao.ModelDao
import com.mindvault.data.model.ConversationTurnEntity
import com.mindvault.data.model.DocumentEntity
import com.mindvault.data.model.EmbeddingEntity
import com.mindvault.data.model.InsightEntity
import com.mindvault.data.model.ModelMetadataEntity
import net.sqlcipher.database.SupportFactory

@Database(
    entities = [
        DocumentEntity::class,
        EmbeddingEntity::class,
        ConversationTurnEntity::class,
        InsightEntity::class,
        ModelMetadataEntity::class // New entity
    ],
    version = 4, // Increment database version
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun embeddingDao(): EmbeddingDao
    abstract fun conversationDao(): ConversationDao
    abstract fun insightDao(): InsightDao
    abstract fun modelDao(): ModelDao // New DAO

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context, passphrase: ByteArray): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mindvault_database"
                )
                .openHelperFactory(SupportFactory(passphrase))
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
