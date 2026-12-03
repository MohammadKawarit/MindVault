package com.mindvault.app.service

import android.content.Context
import com.mindvault.ai.qa.GemmaQaService
import com.mindvault.ai.qa.PackagedLlmQaService
import com.mindvault.app.BuildConfig
import com.mindvault.domain.service.QaService

class HybridQaService(context: Context) : QaService {

    private val packagedQaService = PackagedLlmQaService(context)
    private val legacyQaService = GemmaQaService(context)
    private val cloudQaService = CloudQaService()

    override suspend fun answerQuestion(question: String, context: String): String {
        val packagedAnswer = packagedQaService.answerQuestion(question, context)
        if (!looksLikeMissingLocalModel(packagedAnswer)) {
            return packagedAnswer
        }

        val legacyAnswer = legacyQaService.answerQuestion(question, context)
        if (!looksLikeMissingLocalModel(legacyAnswer)) {
            return legacyAnswer
        }

        if (BuildConfig.OPENAI_API_KEY.isNotBlank()) {
            val cloudAnswer = cloudQaService.answerQuestion(question, context)
            if (!cloudAnswer.startsWith("Cloud QA", ignoreCase = true)) {
                return cloudAnswer
            }
        }
        return if (!packagedAnswer.startsWith("Packaged offline chat unavailable", ignoreCase = true)) {
            packagedAnswer
        } else {
            legacyAnswer
        }
    }

    private fun looksLikeMissingLocalModel(answer: String): Boolean {
        val normalized = answer.trim().lowercase()
        return normalized.contains("packaged offline chat unavailable") ||
            normalized.contains("missing the qa model") ||
            normalized.contains("needs a real assistant model") ||
            normalized.contains("real assistant model is not installed") ||
            normalized.contains("real assistant model to behave like a mini chatgpt") ||
            normalized.contains("repo is missing the real qa model") ||
            normalized.contains("stronger offline assistant is not ready yet") ||
            normalized.contains("enhanced offline assistant is not ready") ||
            normalized.contains("enhanced offline assistant is still getting ready") ||
            normalized.contains("legacy format")
    }
}
