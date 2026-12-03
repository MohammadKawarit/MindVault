package com.mindvault.app.service

import com.mindvault.app.BuildConfig
import com.mindvault.domain.service.QaService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class CloudQaService : QaService {

    override suspend fun answerQuestion(question: String, context: String): String = withContext(Dispatchers.IO) {
        if (BuildConfig.OPENAI_API_KEY.isBlank()) {
            return@withContext "Cloud QA unavailable: OPENAI_API_KEY not configured."
        }

        val endpoint = BuildConfig.OPENAI_BASE_URL.trimEnd('/') + "/chat/completions"
        val body = JSONObject().apply {
            put("model", BuildConfig.OPENAI_MODEL)
            put("temperature", 0.2)
            put("messages", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", question)
                }
            ))
        }

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY}")
        }

        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.use {
                BufferedReader(InputStreamReader(it)).readText()
            }.orEmpty()

            if (status !in 200..299) {
                return@withContext "Cloud QA request failed ($status)."
            }

            val responseJson = JSONObject(responseText)
            val content = responseJson
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()

            if (content.isBlank()) "Cloud QA returned an empty response." else content
        } catch (e: Exception) {
            "Cloud QA error: ${e.message ?: "unknown"}"
        } finally {
            connection.disconnect()
        }
    }
}
