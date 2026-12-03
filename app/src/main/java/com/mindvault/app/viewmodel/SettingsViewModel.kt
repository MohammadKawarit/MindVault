package com.mindvault.app.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.BackoffPolicy
import com.mindvault.app.BuildConfig
import com.mindvault.app.model_management.AiPackAutoInstallWorker
import com.mindvault.app.model_management.OnDeviceModelStatus
import com.mindvault.app.billing.SubscriptionManager
import com.mindvault.app.model_management.ModelDownloadManager
import com.mindvault.domain.model.OnDeviceModelSlot
import com.mindvault.domain.repository.DocumentRepository
import com.mindvault.domain.repository.ModelRepository
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.usecase.document.ClearAllDataUseCase
import com.mindvault.worker.indexing.BrowserHistoryIndexingWorker
import com.mindvault.worker.indexing.CalendarIndexingWorker
import com.mindvault.worker.indexing.CallLogIndexingWorker
import com.mindvault.worker.indexing.ContactIndexingWorker
import com.mindvault.worker.indexing.DocumentReindexWorker
import com.mindvault.worker.indexing.ImageIndexingWorker
import com.mindvault.worker.indexing.SmsIndexingWorker
import com.mindvault.worker.indexing.VideoIndexingWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class SettingsViewModel(
    private val preferenceRepository: PreferenceRepository,
    private val clearAllDataUseCase: ClearAllDataUseCase,
    private val context: Context,
    private val subscriptionManager: SubscriptionManager,
    private val documentRepository: DocumentRepository,
    private val modelRepository: ModelRepository, // New dependency
    private val modelDownloadManager: ModelDownloadManager // New dependency
) : ViewModel() {
    private val indexedContentTypes = listOf(
        "documents",
        "images",
        "contacts",
        "videos",
        "sms",
        "calendar",
        "call_log",
        "browser_history",
        "app_usage"
    )
    private val contentTypeLabel = mapOf(
        "documents" to "Documents",
        "images" to "Images",
        "contacts" to "Contacts",
        "videos" to "Videos",
        "sms" to "SMS",
        "calendar" to "Calendar",
        "call_log" to "Call logs",
        "browser_history" to "Browser history",
        "app_usage" to "App usage"
    )


    private val _documentsIndexingEnabled = MutableStateFlow(true)
    val documentsIndexingEnabled: StateFlow<Boolean> = _documentsIndexingEnabled.asStateFlow()

    private val _imagesIndexingEnabled = MutableStateFlow(true)
    val imagesIndexingEnabled: StateFlow<Boolean> = _imagesIndexingEnabled.asStateFlow()

    private val _contactsIndexingEnabled = MutableStateFlow(true)
    val contactsIndexingEnabled: StateFlow<Boolean> = _contactsIndexingEnabled.asStateFlow()

    private val _videosIndexingEnabled = MutableStateFlow(true)
    val videosIndexingEnabled: StateFlow<Boolean> = _videosIndexingEnabled.asStateFlow()

    private val _smsIndexingEnabled = MutableStateFlow(false)
    val smsIndexingEnabled: StateFlow<Boolean> = _smsIndexingEnabled.asStateFlow()

    private val _callLogsIndexingEnabled = MutableStateFlow(false)
    val callLogsIndexingEnabled: StateFlow<Boolean> = _callLogsIndexingEnabled.asStateFlow()

    private val _calendarIndexingEnabled = MutableStateFlow(false)
    val calendarIndexingEnabled: StateFlow<Boolean> = _calendarIndexingEnabled.asStateFlow()

    private val _pinLockEnabled = MutableStateFlow(false)
    val pinLockEnabled: StateFlow<Boolean> = _pinLockEnabled.asStateFlow()

    private val _pinSet = MutableStateFlow(false)
    val pinSet: StateFlow<Boolean> = _pinSet.asStateFlow()

    private val _indexHealthSummary = MutableStateFlow("Index health unavailable.")
    val indexHealthSummary: StateFlow<String> = _indexHealthSummary.asStateFlow()

    private val _lastIndexedSummary = MutableStateFlow("No indexing history available yet.")
    val lastIndexedSummary: StateFlow<String> = _lastIndexedSummary.asStateFlow()

    private val _indexedCountsSummary = MutableStateFlow("Indexed counts unavailable.")
    val indexedCountsSummary: StateFlow<String> = _indexedCountsSummary.asStateFlow()

    private val _aiModelSummary = MutableStateFlow("MindVault works now, but enhanced offline AI is not installed yet.")
    val aiModelSummary: StateFlow<String> = _aiModelSummary.asStateFlow()

    private val _aiModelRecommendation = MutableStateFlow("For a premium offline experience, install one AI pack with a packaged chat model.")
    val aiModelRecommendation: StateFlow<String> = _aiModelRecommendation.asStateFlow()

    val subscriptionState = subscriptionManager.currentSubscriptionState // Expose subscription state

    private val workManager = WorkManager.getInstance(context)

    // Strict: for periodic/background indexing (saves battery)
    private val indexingConstraints = Constraints.Builder()
        .setRequiresCharging(true)
        .setRequiresDeviceIdle(true)
        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
        .build()

    // Relaxed: for manual "Re-index all" so work runs immediately when user taps
    private val indexingConstraintsImmediate = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
        .build()

    init {
        loadSettings()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            _documentsIndexingEnabled.value = preferenceRepository.isIndexingEnabled("documents")
            _imagesIndexingEnabled.value = preferenceRepository.isIndexingEnabled("images")
            _contactsIndexingEnabled.value = preferenceRepository.isIndexingEnabled("contacts")
            _videosIndexingEnabled.value = preferenceRepository.isIndexingEnabled("videos")
            _smsIndexingEnabled.value = preferenceRepository.isIndexingEnabled("sms")
            _callLogsIndexingEnabled.value = preferenceRepository.isIndexingEnabled("call_log")
            _calendarIndexingEnabled.value = preferenceRepository.isIndexingEnabled("calendar")
            _pinLockEnabled.value = preferenceRepository.isPinEnabled()
            _pinSet.value = preferenceRepository.getHashedPin() != null
            refreshIndexHealth()
            refreshIndexedCounts()
            refreshModelHealth()
        }
    }

    fun setDocumentsIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("documents", enabled)
            _documentsIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(DocumentReindexWorker.WORK_NAME, DocumentReindexWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setImagesIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("images", enabled)
            _imagesIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(ImageIndexingWorker.WORK_NAME, ImageIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setContactsIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("contacts", enabled)
            _contactsIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(ContactIndexingWorker.WORK_NAME, ContactIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setVideosIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("videos", enabled)
            _videosIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(VideoIndexingWorker.WORK_NAME, VideoIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setSmsIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("sms", enabled)
            _smsIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(SmsIndexingWorker.WORK_NAME, SmsIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setCallLogsIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("call_log", enabled)
            _callLogsIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(CallLogIndexingWorker.WORK_NAME, CallLogIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setCalendarIndexingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setIndexingEnabled("calendar", enabled)
            _calendarIndexingEnabled.value = enabled
            if (enabled) enqueueImmediateWithBackoff(CalendarIndexingWorker.WORK_NAME, CalendarIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun setPinLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferenceRepository.setPinEnabled(enabled)
            _pinLockEnabled.value = enabled
        }
    }

    fun isPinSet(): Boolean = _pinSet.value

    fun clearAllData() {
        viewModelScope.launch {
            clearAllDataUseCase.execute()
        }
    }

    fun reindexAllData() {
        viewModelScope.launch {
            // Use relaxed constraints so "Re-index all" runs immediately when user taps (no charging/idle required)
            if (preferenceRepository.isIndexingEnabled("documents")) {
                enqueueImmediateWithBackoff(DocumentReindexWorker.WORK_NAME, DocumentReindexWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("images")) {
                enqueueImmediateWithBackoff(ImageIndexingWorker.WORK_NAME, ImageIndexingWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("contacts")) {
                enqueueImmediateWithBackoff(ContactIndexingWorker.WORK_NAME, ContactIndexingWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("videos")) {
                enqueueImmediateWithBackoff(VideoIndexingWorker.WORK_NAME, VideoIndexingWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("sms")) {
                enqueueImmediateWithBackoff(SmsIndexingWorker.WORK_NAME, SmsIndexingWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("call_log")) {
                enqueueImmediateWithBackoff(CallLogIndexingWorker.WORK_NAME, CallLogIndexingWorker::class.java)
            }
            if (preferenceRepository.isIndexingEnabled("calendar")) {
                enqueueImmediateWithBackoff(CalendarIndexingWorker.WORK_NAME, CalendarIndexingWorker::class.java)
            }
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun reindexPhotosNow() {
        viewModelScope.launch {
            enqueueImmediateWithBackoff(ImageIndexingWorker.WORK_NAME, ImageIndexingWorker::class.java)
            refreshIndexHealth()
            refreshIndexedCounts()
        }
    }

    fun refreshIndexHealth() {
        viewModelScope.launch {
            val enabledTypes = indexedContentTypes.filter { preferenceRepository.isIndexingEnabled(it) }
            val neverIndexed = mutableListOf<String>()
            val stale = mutableListOf<String>()
            val lastIndexedLines = mutableListOf<String>()
            val now = System.currentTimeMillis()
            val staleThreshold = 3L * 24L * 60L * 60L * 1000L

            indexedContentTypes.forEach { type ->
                val label = contentTypeLabel[type] ?: type
                val lastTs = preferenceRepository.getLastIndexedTimestamp(type)
                if (lastTs <= 0L) {
                    lastIndexedLines.add("$label: never")
                    if (enabledTypes.contains(type)) neverIndexed.add(label)
                } else {
                    lastIndexedLines.add("$label: ${formatTimestamp(lastTs)}")
                    if (enabledTypes.contains(type) && (now - lastTs) > staleThreshold) {
                        stale.add(label)
                    }
                }
            }

            _lastIndexedSummary.value = lastIndexedLines.joinToString("\n")
            val warnings = mutableListOf<String>()
            if (neverIndexed.isNotEmpty()) warnings.add("Never indexed: ${neverIndexed.joinToString(", ")}")
            if (stale.isNotEmpty()) warnings.add("Stale (>3d): ${stale.joinToString(", ")}")
            _indexHealthSummary.value = buildString {
                append("Enabled sources: ${enabledTypes.size}/${indexedContentTypes.size}")
                if (warnings.isNotEmpty()) {
                    append("\n")
                    append(warnings.joinToString("\n"))
                } else {
                    append("\nAll enabled sources look healthy.")
                }
            }
        }
    }

    fun refreshIndexedCounts() {
        viewModelScope.launch {
            val docs = documentRepository.getAllDocuments().first()
            val imageCount = docs.count { it.mimeType.startsWith("image/", ignoreCase = true) }
            val videoCount = docs.count { it.mimeType.startsWith("video/", ignoreCase = true) }
            val otherCount = docs.size - imageCount - videoCount
            val indexedCount = docs.count { it.indexedAt != null }
            val failedCount = docs.count { it.status.name == "FAILED" }
            _indexedCountsSummary.value =
                "Indexed: $indexedCount/${docs.size} items  |  Images: $imageCount  |  Videos: $videoCount  |  Other: $otherCount  |  Failed: $failedCount"
        }
    }

    fun refreshModelHealth() {
        viewModelScope.launch {
            val statuses = modelDownloadManager.getAllSlotStatuses()
            val readyCount = statuses.count { it.ready }
            val packagedChatReady = statuses.hasPackagedChatModel()
            val legacyChatReady = statuses.hasLegacyChatModel()
            val chatReady = packagedChatReady || legacyChatReady
            val textSearchReady = statuses.isReady(OnDeviceModelSlot.TEXT_EMBEDDER, OnDeviceModelSlot.TEXT_VOCAB)
            val imageSearchReady = statuses.isReady(OnDeviceModelSlot.IMAGE_EMBEDDER)
            val aiPackStatus = preferenceRepository.getString(AiPackAutoInstallWorker.KEY_AI_PACK_STATUS, AiPackAutoInstallWorker.STATUS_BASIC)
            val aiPackMessage = preferenceRepository.getString(AiPackAutoInstallWorker.KEY_AI_PACK_LAST_MESSAGE, "")

            _aiModelSummary.value = buildString {
                append("Offline AI readiness: $readyCount/${statuses.size} model files ready.")
                append("\n")
                append(
                    when {
                        packagedChatReady -> "Chat: premium offline runtime ready"
                        legacyChatReady -> "Chat: fallback offline runtime ready"
                        else -> "Chat: still limited"
                    }
                )
                append("  |  ")
                append(if (textSearchReady) "Text search: semantic" else "Text search: basic")
                append("  |  ")
                append(if (imageSearchReady) "Photo search: visual" else "Photo search: metadata fallback")
                if (BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank()) {
                    append("\n")
                    append(
                        when (aiPackStatus) {
                            AiPackAutoInstallWorker.STATUS_DOWNLOADING -> "Enhanced AI pack: downloading in background"
                            AiPackAutoInstallWorker.STATUS_REINDEXING -> "Enhanced AI pack: installed, refreshing search in background"
                            AiPackAutoInstallWorker.STATUS_READY -> "Enhanced AI pack: installed"
                            AiPackAutoInstallWorker.STATUS_FAILED -> "Enhanced AI pack: retry available"
                            else -> "Enhanced AI pack: waiting for download"
                        }
                    )
                    if (aiPackMessage.isNotBlank()) {
                        append("\n")
                        append(aiPackMessage)
                    }
                }
                append("\n")
                append(statuses.joinToString("\n") { status ->
                    "${status.slot.displayName}: ${status.sourceLabel} (${formatBytes(status.sizeBytes)})"
                })
            }

            _aiModelRecommendation.value = when {
                BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank() &&
                    aiPackStatus == AiPackAutoInstallWorker.STATUS_DOWNLOADING ->
                    "MindVault is downloading the enhanced offline AI pack automatically. You can keep using the app while it finishes."
                BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank() &&
                    aiPackStatus == AiPackAutoInstallWorker.STATUS_REINDEXING ->
                    "The enhanced offline AI pack is installed. MindVault is refreshing your data now so results get better."
                BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank() &&
                    aiPackStatus == AiPackAutoInstallWorker.STATUS_FAILED ->
                    "The enhanced offline AI download did not finish. Tap retry when you have a stable connection."
                BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank() && !chatReady ->
                    "MindVault will auto-install the enhanced offline AI pack when your device is online."
                !chatReady ->
                    "Best next step: install one AI pack with a packaged chat model. That unlocks stronger offline chat and better search."
                !imageSearchReady ->
                    "Install a fuller AI pack, then re-index photos for true visual photo search."
                !textSearchReady ->
                    "Install a fuller AI pack to strengthen semantic search quality."
                else ->
                    "Offline AI looks healthy. If you install a newer model pack later, run re-index so search quality catches up."
            }
        }
    }

    suspend fun importAiPack(sourceUri: Uri): String {
        val message = modelDownloadManager.importAiPack(sourceUri)
        refreshModelHealth()
        return message
    }

    private fun formatTimestamp(timestamp: Long): String {
        return try {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
                .format(Date(timestamp))
        } catch (_: Exception) {
            "unknown"
        }
    }

    private fun <T : androidx.work.ListenableWorker> enqueueImmediateWithBackoff(
        uniqueName: String,
        workerClass: Class<T>
    ) {
        val workRequest = OneTimeWorkRequest.Builder(workerClass)
            .setConstraints(indexingConstraintsImmediate)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, workRequest)
    }

    fun launchProPurchaseFlow(activity: Activity) {
        subscriptionManager.launchProPurchaseFlow(activity)
    }

    fun simulateProTier(isPro: Boolean) {
        subscriptionManager.simulateProTier(isPro)
    }

    suspend fun checkForModelUpdates(): String {
        refreshModelHealth()
        return "Model status refreshed. Imported files live in ${modelDownloadManager.getModelsDirectoryPath()}."
    }

    fun requestEnhancedAiDownload(): String {
        return if (BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank()) {
            AiPackAutoInstallWorker.scheduleIfConfigured(context, force = true)
            "Enhanced offline AI download queued. MindVault will install it in the background and refresh search when it is ready."
        } else {
            "No automatic AI pack URL is configured for this build."
        }
    }

    private fun List<OnDeviceModelStatus>.isReady(vararg slots: OnDeviceModelSlot): Boolean {
        return slots.all { slot -> any { it.slot == slot && it.ready } }
    }

    private fun List<OnDeviceModelStatus>.hasPackagedChatModel(): Boolean {
        return any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                (
                    it.resolvedFileName?.endsWith(".task", ignoreCase = true) == true ||
                        it.resolvedFileName?.endsWith(".litertlm", ignoreCase = true) == true
                    )
        }
    }

    private fun List<OnDeviceModelStatus>.hasLegacyChatModel(): Boolean {
        return any {
            it.slot == OnDeviceModelSlot.CHAT_MODEL &&
                it.ready &&
                it.resolvedFileName?.endsWith(".onnx", ignoreCase = true) == true
        } && any { it.slot == OnDeviceModelSlot.CHAT_TOKENIZER && it.ready }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.getDefault(), "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.getDefault(), "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.getDefault(), "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
