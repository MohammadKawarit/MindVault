package com.mindvault.domain.service

interface QaService {
    suspend fun answerQuestion(question: String, context: String): String
}
