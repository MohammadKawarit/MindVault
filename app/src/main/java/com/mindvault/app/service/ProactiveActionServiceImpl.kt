package com.mindvault.app.service

import com.mindvault.domain.service.ProactiveActionService
import java.util.regex.Pattern

class ProactiveActionServiceImpl : ProactiveActionService {

    // Regex for phone numbers (simplified for common formats)
    private val phoneNumberRegex = Pattern.compile("\\b\\d{3}[-.\\s]?\\d{3}[-.\\s]?\\d{4}\\b")

    override fun suggestAction(llmAnswer: String): String? {
        val lowerCaseAnswer = llmAnswer.lowercase()

        // Detect "call" intent
        if (lowerCaseAnswer.contains("call")) {
            val matcher = phoneNumberRegex.matcher(llmAnswer)
            if (matcher.find()) {
                val phoneNumber = matcher.group().replace(Regex("[-.\\s]"), "")
                return "CALL:$phoneNumber"
            }
        }

        // Detect "message" / "text" intent
        if (lowerCaseAnswer.contains("message") || lowerCaseAnswer.contains("text")) {
            val matcher = phoneNumberRegex.matcher(llmAnswer)
            if (matcher.find()) {
                val phoneNumber = matcher.group().replace(Regex("[-.\\s]"), "")
                return "MESSAGE:$phoneNumber"
            }
        }

        // Add more sophisticated rule-based intent recognition here
        // Example: if it mentions an event and a date, suggest adding to calendar.
        // This could get complex quickly and might eventually need a small on-device classification model.

        return null
    }
}
