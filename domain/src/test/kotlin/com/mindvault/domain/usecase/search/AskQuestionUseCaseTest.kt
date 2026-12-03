package com.mindvault.domain.usecase.search

import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.EmbeddingVector
import com.mindvault.domain.model.Document
import com.mindvault.domain.model.Role
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.service.EmbeddingService
import com.mindvault.domain.service.ProactiveActionService
import com.mindvault.domain.service.QaService
import com.mindvault.domain.subscription.SubscriptionStatus
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class AskQuestionUseCaseTest {

    private lateinit var semanticSearchUseCase: SemanticSearchUseCase
    private lateinit var qaService: QaService
    private lateinit var proactiveActionService: ProactiveActionService
    private lateinit var subscriptionStatus: SubscriptionStatus
    private lateinit var documentRepository: DocumentRepository
    private lateinit var embeddingService: EmbeddingService
    private lateinit var preferenceRepository: PreferenceRepository
    private lateinit var useCase: AskQuestionUseCase

    @Before
    fun setUp() {
        semanticSearchUseCase = mock()
        qaService = mock()
        proactiveActionService = mock()
        subscriptionStatus = mock()
        documentRepository = mock()
        embeddingService = mock()
        preferenceRepository = mock()
        useCase = AskQuestionUseCase(
            semanticSearchUseCase,
            qaService,
            proactiveActionService,
            subscriptionStatus,
            documentRepository,
            embeddingService,
            preferenceRepository
        )
    }

    private suspend fun stubIntentEmbedding(searchBias: String = "1") {
        val embedding = EmbeddingVector(
            id = "q",
            documentId = "q",
            textSegment = "q",
            vector = floatArrayOf(0.1f, 0.2f, 0.3f),
            generatedAt = 0L
        )
        doReturn(flowOf(emptyList<Document>())).whenever(documentRepository).getAllDocuments()
        whenever(preferenceRepository.getString(any<String>(), any<String>())).thenReturn(searchBias)
        whenever(embeddingService.generateEmbedding(any<String>())).thenReturn(embedding)
        whenever(embeddingService.calculateSimilarity(any<FloatArray>(), any<FloatArray>())).thenReturn(0.5f)
    }

    private fun phoneResults(): List<com.mindvault.domain.model.SearchResult> {
        val uri = mock<android.net.Uri>()
        whenever(uri.toString()).thenReturn("content://doc/1")
        return listOf(com.mindvault.domain.model.SearchResult.TextResult(
            "1", "Doc", 0.9f, "Meeting at 3pm", uri, "text/plain"
        ))
    }

    @Test
    fun `execute with Pro user calls QA service and returns answer`() = runTest {
        stubIntentEmbedding(searchBias = "1")
        val sources = phoneResults()
        whenever(subscriptionStatus.isProUser()).thenReturn(true)
        whenever(semanticSearchUseCase.execute(any<String>())).thenReturn(sources)
        whenever(qaService.answerQuestion(any(), any())).thenReturn("Generated answer")
        whenever(proactiveActionService.suggestAction(any())).thenReturn(null)

        val result = useCase.execute("What is my next meeting?", emptyList())

        assertEquals(1, result.fourth?.size)
        assertNotNull(result.second)
        assertTrue(result.first.contains("Generated answer"))
        verify(qaService).answerQuestion(any(), any())
    }

    @Test
    fun `execute with Free user and no context explains missing matches`() = runTest {
        stubIntentEmbedding(searchBias = "1")
        whenever(subscriptionStatus.isProUser()).thenReturn(false)
        whenever(semanticSearchUseCase.execute(any<String>())).thenReturn(emptyList())
        whenever(proactiveActionService.suggestAction(any())).thenReturn(null)

        val result = useCase.execute("What is my next meeting?", emptyList())

        assertTrue(result.first.contains("could not find matching items", ignoreCase = true))
        verify(qaService, never()).answerQuestion(any(), any())
    }

    @Test
    fun `execute with Free user and context returns source summary`() = runTest {
        stubIntentEmbedding(searchBias = "1")
        val sources = phoneResults()
        whenever(subscriptionStatus.isProUser()).thenReturn(false)
        whenever(semanticSearchUseCase.execute(any<String>())).thenReturn(sources)
        whenever(proactiveActionService.suggestAction(any())).thenReturn(null)

        val result = useCase.execute("Next meeting?", emptyList())

        assertTrue(result.first.contains("Doc"))
        verify(qaService, never()).answerQuestion(any(), any())
        assertEquals(1, result.fourth?.size ?: 0)
    }

    @Test
    fun `execute when QA throws returns friendly error message`() = runTest {
        stubIntentEmbedding(searchBias = "1")
        val sources = phoneResults()
        whenever(subscriptionStatus.isProUser()).thenReturn(true)
        whenever(semanticSearchUseCase.execute(any<String>())).thenReturn(sources)
        whenever(qaService.answerQuestion(any(), any())).thenThrow(RuntimeException("Model load failed"))
        whenever(proactiveActionService.suggestAction(any())).thenReturn(null)

        val result = useCase.execute("Next meeting?", emptyList())

        assertTrue(result.first.contains("couldn't generate") || result.first.contains("try again"))
        verify(qaService).answerQuestion(any(), any())
    }

    @Test
    fun `inferGoalFromQuestion returns Trip Planning for travel question`() = runTest {
        stubIntentEmbedding(searchBias = "1")
        whenever(subscriptionStatus.isProUser()).thenReturn(true)
        whenever(semanticSearchUseCase.execute(any<String>())).thenReturn(emptyList())
        whenever(qaService.answerQuestion(any(), any())).thenReturn("Answer")
        whenever(proactiveActionService.suggestAction(any())).thenReturn(null)

        val result = useCase.execute("Plan my trip to Paris", emptyList())

        assertEquals("Trip Planning", result.third)
    }
}
