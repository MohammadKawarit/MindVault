package com.mindvault.app.di.modules

import com.mindvault.data.local.database.AppDatabase
import com.mindvault.data.repository.ConversationRepositoryImpl
import com.mindvault.data.repository.DocumentRepositoryImpl
import com.mindvault.domain.repository.ConversationRepository
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import com.mindvault.app.utils.SecurityUtils
import com.mindvault.domain.repository.InsightRepository
import com.mindvault.data.repository.InsightRepositoryImpl
import com.mindvault.domain.repository.ModelRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.data.repository.PreferenceRepositoryImpl

val dataModule = module {
    // Room Database
    single { AppDatabase.getDatabase(androidContext(), SecurityUtils.getDbPassphrase(androidContext())) }
    single { get<AppDatabase>().documentDao() }
    single { get<AppDatabase>().embeddingDao() }
    single { get<AppDatabase>().conversationDao() } // New DAO
    single { get<AppDatabase>().insightDao() } // New DAO
    single<DocumentRepository> { DocumentRepositoryImpl(get(), androidContext()) }
    single<EmbeddingRepository> { com.mindvault.data.repository.EmbeddingRepositoryImpl(get()) }
    single<ConversationRepository> { ConversationRepositoryImpl(get()) } // New Repository
    single<InsightRepository> { InsightRepositoryImpl(get()) } // New Repository
    single { get<AppDatabase>().modelDao() } // New DAO
    single<ModelRepository> { com.mindvault.data.repository.ModelRepositoryImpl(get()) } // New Repository

    // Preferences
    single<PreferenceRepository> { PreferenceRepositoryImpl(androidContext()) }

    // ObjectBox BoxStore is provided by appModule (single instance from Application)
}
