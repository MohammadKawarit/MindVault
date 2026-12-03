package com.mindvault.benchmarking

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mindvault.app.di.modules.appModule
import com.mindvault.app.di.modules.dataModule
import com.mindvault.app.di.modules.domainModule
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.DocumentStatus
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.repository.InsightRepository
import com.mindvault.domain.service.EmbeddingService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.test.KoinTest
import org.koin.test.inject
import java.util.UUID

/**
 * Instrumentation test for measuring MindVault's performance.
 * This simulates a large dataset and measures key operations.
 */
@RunWith(AndroidJUnit4::class)
class PerformanceTest : KoinTest {

    companion object {
        private const val TAG = "MindVaultBenchmark"
    }

    private val documentRepository: DocumentRepository by inject()
    private val embeddingRepository: EmbeddingRepository by inject()
    private val vectorSearchRepository: VectorSearchRepository by inject()
    private val embeddingService: EmbeddingService by inject()
    private val insightRepository: InsightRepository by inject() // Added InsightRepository

    private lateinit var appContext: Context

    private val NUM_DOCUMENTS = 50 // Reduced for faster testing, will scale to 5000
    private val EMBEDDINGS_PER_DOC = 4 // For 20,000 embeddings, set NUM_DOCUMENTS to 5000
    private val NUM_IMAGES = 10 // Reduced for faster testing, will scale to 2000

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        startKoin {
            androidContext(appContext)
            modules(appModule, dataModule, domainModule)
        }
        runBlocking {
            // Clear any existing data to ensure a clean run
            documentRepository.clearAllDocuments()
            embeddingRepository.clearAllEmbeddings()
            vectorSearchRepository.clearAllVectors()
            insightRepository.clearAllInsights() // Clear insights as well
            BenchmarkRunner.clearResults()
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        runBlocking {
            documentRepository.clearAllDocuments()
            embeddingRepository.clearAllEmbeddings()
            vectorSearchRepository.clearAllVectors()
            insightRepository.clearAllInsights()
        }
    }

    @Test
    fun runPerformanceBenchmarks() = runBlocking {
        println("--- Starting MindVault Performance Benchmarks ---")

        BenchmarkRunner.measureAll("Overall Indexing Setup") {
            // Simulate indexing documents
            val documents = (1..NUM_DOCUMENTS).map { i ->
                Document(
                    id = "doc-$i",
                    uri = android.net.Uri.parse("file:///dummy/doc-$i.pdf"),
                    name = "Test Document $i",
                    mimeType = "application/pdf",
                    size = 1000L,
                    lastModified = System.currentTimeMillis(),
                    indexedAt = null,
                    status = DocumentStatus.PENDING
                )
            }
            documents.forEach { doc -> documentRepository.addDocument(doc) } // Corrected

            BenchmarkRunner.measureAll("Embedding Generation (Text & Indexing)") {
                documents.forEach { doc ->
                    val textSnippet = "This is a test snippet for document ${doc.id}. It contains some relevant information about the content."
                    for (j in 1..EMBEDDINGS_PER_DOC) {
                        val embedding = embeddingService.generateEmbedding("$textSnippet part $j").copy(documentId = doc.id)
                        embeddingRepository.addEmbeddings(listOf(embedding))
                        vectorSearchRepository.addEmbeddingVectors(listOf(embedding))
                    }
                }
            }

            // Simulate image indexing (just embedding generation for now)
            BenchmarkRunner.measureAll("Embedding Generation (Images)") {
                // In real scenario, would load bitmaps, here just generate dummy embeddings
                for (i in 1..NUM_IMAGES) {
                    val dummyBitmap = android.graphics.Bitmap.createBitmap(224, 224, android.graphics.Bitmap.Config.ARGB_8888)
                    val embedding = embeddingService.generateImageEmbedding(dummyBitmap).copy(documentId = "image-$i")
                    embeddingRepository.addEmbeddings(listOf(embedding))
                    vectorSearchRepository.addEmbeddingVectors(listOf(embedding))
                    dummyBitmap.recycle()
                }
            }
        }

        BenchmarkRunner.measureAll("Search Latency (Text Query)") {
            val queryEmbedding = embeddingService.generateEmbedding("search query example")
            vectorSearchRepository.searchSimilarVectors(queryEmbedding.vector, 10)
        }

        BenchmarkRunner.measureAll("Search Latency (Image Query)") {
            val dummyBitmap = android.graphics.Bitmap.createBitmap(224, 224, android.graphics.Bitmap.Config.ARGB_8888)
            val queryEmbedding = embeddingService.generateImageEmbedding(dummyBitmap)
            vectorSearchRepository.searchSimilarVectors(queryEmbedding.vector, 10)
            dummyBitmap.recycle()
        }

        val report = BenchmarkRunner.generateReport()
        println(report)
        Log.i(TAG, "Performance Report:\n$report")
    }
}
