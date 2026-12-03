package com.mindvault.ai.qa

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallbacks
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.mindvault.ai.runtime.ManagedModelResolver
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.service.QaService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

class PackagedLlmQaService(context: Context) : QaService {

    private val appContext = context.applicationContext
    private val modelResolver = ManagedModelResolver(appContext)
    private val engineLock = Any()

    @Volatile
    private var taskInference: LlmInference? = null

    @Volatile
    private var liteRtEngine: Engine? = null

    @Volatile
    private var loadedModelPath: String? = null

    override suspend fun answerQuestion(question: String, context: String): String = withContext(Dispatchers.IO) {
        val modelFile = modelResolver.importedFileFor(OnDeviceModelSlot.CHAT_MODEL)
            ?: return@withContext unavailable("No packaged offline chat model is installed yet.")

        val prompt = trimPrompt(question)
        return@withContext when {
            modelFile.name.endsWith(".litertlm", ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                answerWithLiteRtLmAsync(modelFile, prompt)
            }
            modelFile.name.endsWith(".litertlm", ignoreCase = true) -> {
                unavailable("LiteRT-LM chat currently needs Android 12 or newer on this build.")
            }
            modelFile.name.endsWith(".task", ignoreCase = true) -> {
                answerWithTaskRuntime(modelFile, prompt)
            }
            else -> {
                unavailable(
                    "The installed offline chat file (${modelFile.name}) uses the legacy format. Falling back to the older local runtime."
                )
            }
        }
    }

    private fun answerWithTaskRuntime(modelFile: File, prompt: String): String {
        val inference = getOrCreateTaskInference(modelFile)
            ?: return unavailable("I could not start the packaged offline chat engine on this device.")

        return try {
            val response = inference.generateResponse(prompt).trim()
            if (response.isBlank()) {
                unavailable("The packaged offline chat model returned an empty response.")
            } else {
                response
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Packaged LLM inference failed", t)
            unavailable("The packaged offline chat model could not answer right now.")
        }
    }

    private fun getOrCreateTaskInference(modelFile: File): LlmInference? {
        synchronized(engineLock) {
            val current = taskInference
            if (current != null && loadedModelPath == modelFile.absolutePath) {
                return current
            }

            closeInferenceLocked()

            return try {
                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelFile.absolutePath)
                    .build()
                LlmInference.createFromOptions(appContext, options).also {
                    taskInference = it
                    loadedModelPath = modelFile.absolutePath
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize packaged LLM task runtime", t)
                null
            }
        }
    }

    private fun getOrCreateLiteRtEngine(modelFile: File): Engine? {
        synchronized(engineLock) {
            val current = liteRtEngine
            if (current != null && loadedModelPath == modelFile.absolutePath) {
                return current
            }

            closeInferenceLocked()

            return try {
                val engineConfig = EngineConfig(
                    modelFile.absolutePath,
                    Backend.CPU,
                    Backend.CPU,
                    Backend.CPU,
                    1024,
                    false,
                    appContext.cacheDir.absolutePath
                )
                val engine = Engine(engineConfig)
                engine.initialize()
                liteRtEngine = engine
                loadedModelPath = modelFile.absolutePath
                engine
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize LiteRT-LM runtime", t)
                null
            }
        }
    }

    private fun closeInferenceLocked() {
        runCatching { taskInference?.close() }
        runCatching { liteRtEngine?.close() }
        taskInference = null
        liteRtEngine = null
        loadedModelPath = null
    }

    private fun extractText(message: Message): String {
        return message.contents
            .mapNotNull { content -> (content as? Content.Text)?.text }
            .joinToString("")
    }

    private suspend fun answerWithLiteRtLmAsync(modelFile: File, prompt: String): String {
        val engine = getOrCreateLiteRtEngine(modelFile)
            ?: return unavailable("I could not start the LiteRT-LM offline chat engine on this device.")

        val samplerConfig = SamplerConfig(
            40,
            0.95,
            0.2,
            0
        )
        val systemMessage = Message.Companion.of(
            "You are MindVault, a helpful on-device assistant. Be concise, accurate, and natural."
        )
        val conversation = try {
            engine.createConversation(
                ConversationConfig(
                    systemMessage,
                    emptyList<Any>(),
                    samplerConfig
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create LiteRT-LM conversation", t)
            return unavailable("I could not prepare the LiteRT-LM conversation.")
        }

        return try {
            suspendCancellableCoroutine { continuation ->
                val chunks = mutableListOf<String>()
                conversation.sendMessageAsync(
                    Message.Companion.of(prompt),
                    object : MessageCallbacks {
                        override fun onMessage(message: Message) {
                            val text = extractText(message)
                            if (text.isNotBlank()) {
                                chunks += text
                            }
                        }

                        override fun onDone() {
                            if (continuation.isActive) {
                                continuation.resume(chunks.joinToString("").trim())
                            }
                        }

                        override fun onError(throwable: Throwable) {
                            Log.e(TAG, "LiteRT-LM async generation failed", throwable)
                            if (continuation.isActive) {
                                continuation.resume("")
                            }
                        }
                    }
                )
                continuation.invokeOnCancellation {
                    runCatching { conversation.cancelProcess() }
                    runCatching { conversation.close() }
                }
            }.ifBlank {
                unavailable("The LiteRT-LM offline chat model returned an empty response.")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "LiteRT-LM inference failed", t)
            unavailable("The LiteRT-LM offline chat model could not answer right now.")
        } finally {
            runCatching { conversation.close() }
        }
    }

    private fun trimPrompt(prompt: String): String {
        if (prompt.length <= MAX_PROMPT_CHARS) return prompt
        val head = prompt.take(MAX_PROMPT_HEAD_CHARS)
        val tail = prompt.takeLast(MAX_PROMPT_TAIL_CHARS)
        return buildString {
            append(head)
            appendLine()
            appendLine()
            appendLine("[Context trimmed to fit on-device model limits]")
            appendLine()
            append(tail)
        }
    }

    private fun unavailable(reason: String): String =
        "Packaged offline chat unavailable: $reason"

    companion object {
        private const val TAG = "PackagedLlmQaService"
        private const val MAX_PROMPT_CHARS = 12_000
        private const val MAX_PROMPT_HEAD_CHARS = 6_000
        private const val MAX_PROMPT_TAIL_CHARS = 5_000
    }
}
