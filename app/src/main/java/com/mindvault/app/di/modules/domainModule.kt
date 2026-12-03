package com.mindvault.app.di.modules

import com.mindvault.ai.vector.ObjectBoxVectorSearchRepository
import com.mindvault.data.file.TextExtractorImpl
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import com.mindvault.domain.service.ProactiveActionService
import com.mindvault.domain.service.QaService
import com.mindvault.domain.service.text.SentenceSplitter
import com.mindvault.domain.service.text.TextExtractor
import com.mindvault.domain.usecase.document.ClearAllDataUseCase
import com.mindvault.domain.usecase.document.IndexDocumentUseCase
import com.mindvault.domain.usecase.search.AskQuestionUseCase
import com.mindvault.domain.usecase.search.SemanticSearchUseCase
import io.objectbox.BoxStore
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val domainModule = module {
    // Use Cases
    single { IndexDocumentUseCase(get(), get(), get(), get(), get(), get()) }
    single { SemanticSearchUseCase(get(), get(), get(), get(), androidContext()) }
    single { AskQuestionUseCase(get(), get(), get(), get(), get(), get(), get()) }
    single { ClearAllDataUseCase(get(), get(), get()) }

    // Services
    single<EmbeddingService> { com.mindvault.ai.embedding.ClipEmbeddingService(androidContext()) }
    single<QaService> { com.mindvault.app.service.HybridQaService(androidContext()) }
    single<TextExtractor> { TextExtractorImpl(androidContext()) }
    single { SentenceSplitter() }
    single<ProactiveActionService> { com.mindvault.app.service.ProactiveActionServiceImpl() }

    // Repositories (for vector search)
    single<VectorSearchRepository> { ObjectBoxVectorSearchRepository(get<BoxStore>()) }
}
