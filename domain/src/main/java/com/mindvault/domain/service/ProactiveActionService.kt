package com.mindvault.domain.service

interface ProactiveActionService {
    fun suggestAction(llmAnswer: String): String?
}
