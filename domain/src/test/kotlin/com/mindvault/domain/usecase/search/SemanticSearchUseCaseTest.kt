package com.mindvault.domain.usecase.search

import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.SearchResult
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.EmbeddingRepository
import com.mindvault.domain.repository.VectorSearchRepository
import com.mindvault.domain.service.EmbeddingService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SemanticSearchUseCaseTest {

    private lateinit var documentRepository: DocumentRepository
    private lateinit var embeddingRepository: EmbeddingRepository
    private lateinit var embeddingService: EmbeddingService
    private lateinit var vectorSearchRepository: VectorSearchRepository
    private lateinit var useCase: SemanticSearchUseCase

    @Before
    fun setUp() {
        documentRepository = mock()
        embeddingRepository = mock()
        embeddingService = mock()
        vectorSearchRepository = mock()
        useCase = SemanticSearchUseCase(
            documentRepository,
            embeddingRepository,
            embeddingService,
            vectorSearchRepository,
            mock()
        )
    }

    @Test
    fun `execute query when embedding throws returns empty list`() = runTest {
        whenever(embeddingService.generateEmbedding(any())).thenThrow(RuntimeException("Model error"))

        val results = useCase.execute("test query")

        assertEquals(0, results.size)
    }

    @Test
    fun `execute query returns sorted results from vector search`() = runTest {
        val queryVector = floatArrayOf(0.1f, 0.2f)
        whenever(embeddingService.generateEmbedding(any())).thenReturn(
            EmbeddingVector("q1", "doc0", "query", queryVector, 0L)
        )
        whenever(vectorSearchRepository.searchSimilarVectors(any(), any())).thenReturn(
            listOf("emb1" to 0.95f, "emb2" to 0.8f)
        )
        whenever(embeddingRepository.getAllEmbeddings()).thenReturn(listOf(
            EmbeddingVector("emb1", "d1", "snippet one", floatArrayOf(0.1f), 0L),
            EmbeddingVector("emb2", "d2", "snippet two", floatArrayOf(0.2f), 0L)
        ))
        val uri1 = mock<android.net.Uri>()
        val uri2 = mock<android.net.Uri>()
        whenever(uri1.toString()).thenReturn("content://doc/1")
        whenever(uri2.toString()).thenReturn("content://doc/2")
        val doc1 = com.mindvault.domain.model.Document(
            id = "d1",
            uri = uri1,
            name = "Doc1",
            mimeType = "text/plain",
            size = 100L,
            lastModified = 0L,
            indexedAt = null,
            status = com.mindvault.domain.model.DocumentStatus.INDEXED
        )
        val doc2 = doc1.copy(id = "d2", name = "Doc2", uri = uri2)
        whenever(documentRepository.getAllDocuments()).thenReturn(kotlinx.coroutines.flow.flowOf(listOf(doc1, doc2)))

        val results = useCase.execute("test")

        assertEquals(2, results.size)
        assert(results[0] is SearchResult.TextResult)
        assertEquals("Doc1", (results[0] as SearchResult.TextResult).documentName)
        assertEquals(0.95f, (results[0] as SearchResult.TextResult).relevanceScore)
    }
}
