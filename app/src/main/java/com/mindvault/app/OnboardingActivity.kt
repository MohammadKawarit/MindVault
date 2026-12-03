package com.mindvault.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.mindvault.app.databinding.ActivityOnboardingBinding
import com.mindvault.app.model_management.AiPackAutoInstallWorker
import com.mindvault.worker.indexing.ImageIndexingWorker
import com.mindvault.worker.indexing.VideoIndexingWorker
import com.mindvault.worker.indexing.DocumentReindexWorker
import com.mindvault.worker.indexing.ContactIndexingWorker
import com.mindvault.worker.indexing.SmsIndexingWorker
import com.mindvault.worker.indexing.CalendarIndexingWorker
import com.mindvault.worker.indexing.CallLogIndexingWorker

class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding
    private var pendingPermissionGroup: PermissionGroup? = null
    private var indexingStarted = false

    private data class PermissionGroup(
        val key: String,
        val label: String,
        val permissions: List<String>,
        val recommended: Boolean
    )

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { !it } && shouldOpenSettingsFor(pendingPermissionGroup)) {
            openAppSettings()
        }
        pendingPermissionGroup = null
        syncIndexingPrefsToGrantedPermissions()
        updatePermissionsStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Skip onboarding if already completed (e.g. returning user)
        if (isOnboardingComplete()) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        indexingStarted = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("initial_index_started", false)

        binding.grantMediaPermissionButton.setOnClickListener { requestPermissionGroup(permissionGroupMedia()) }
        binding.grantContactsPermissionButton.setOnClickListener { requestPermissionGroup(permissionGroupContacts()) }
        binding.grantCommunicationPermissionButton.setOnClickListener { requestPermissionGroup(permissionGroupCommunication()) }
        binding.grantCalendarPermissionButton.setOnClickListener { requestPermissionGroup(permissionGroupCalendar()) }
        binding.grantMicPermissionButton.setOnClickListener { requestPermissionGroup(permissionGroupMic()) }

        binding.startIndexingButton.setOnClickListener {
            enqueueInitialIndexing()
            AiPackAutoInstallWorker.scheduleIfConfigured(this, force = false)
            indexingStarted = true
            getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("initial_index_started", true)
                .apply()
            binding.indexStatusText.text = "Indexing has started. MindVault will begin preparing search, while enhanced offline AI continues in the background."
            updatePermissionsStatus()
        }

        binding.continueButton.setOnClickListener { markOnboardingCompleteAndFinish() }
        binding.skipButton.setOnClickListener { markOnboardingCompleteAndFinish() }

        // Example chips: open app and prefill search query
        for (i in 0 until binding.exampleChipGroup.childCount) {
            val chip = binding.exampleChipGroup.getChildAt(i)
            chip.setOnClickListener {
                val query = (chip as? com.google.android.material.chip.Chip)?.text?.toString().orEmpty()
                if (query.contains("what matters", ignoreCase = true)) {
                    markOnboardingCompleteAndFinish(initialPrompt = query)
                } else {
                    markOnboardingCompleteAndFinish(initialSearchQuery = query)
                }
            }
        }

        syncIndexingPrefsToGrantedPermissions()
        updatePermissionsStatus()
    }

    private fun isOnboardingComplete(): Boolean {
        return getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getBoolean("onboarding_complete", false)
    }

    private fun requestPermissionGroup(group: PermissionGroup) {
        pendingPermissionGroup = group
        val permissionsToRequest = group.permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (permissionsToRequest.isEmpty()) {
            updatePermissionsStatus()
            return
        }
        requestPermissionsLauncher.launch(permissionsToRequest.toTypedArray())
    }

    private fun markOnboardingCompleteAndFinish(
        initialSearchQuery: String? = null,
        initialPrompt: String? = null
    ) {
        AiPackAutoInstallWorker.scheduleIfConfigured(this, force = false)
        getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_complete", true)
            .apply()
        val intent = Intent(this, MainActivity::class.java)
        if (!initialSearchQuery.isNullOrBlank()) {
            intent.putExtra("initial_search_query", initialSearchQuery)
            intent.putExtra("start_destination", "search")
        } else if (!initialPrompt.isNullOrBlank()) {
            intent.putExtra("initial_chat_prompt", initialPrompt)
            intent.putExtra("start_destination", "chat")
        }
        startActivity(intent)
        finish()
    }

    private fun updatePermissionsStatus() {
        val recommendedReady = listOf(permissionGroupMedia(), permissionGroupContacts()).count { isGroupGranted(it) }
        val optionalReady = listOf(permissionGroupCommunication(), permissionGroupCalendar(), permissionGroupMic()).count { isGroupGranted(it) }

        binding.mediaPermissionStatusText.text = buildGroupStatus(permissionGroupMedia(), "Recommended")
        binding.contactsPermissionStatusText.text = buildGroupStatus(permissionGroupContacts(), "Recommended")
        binding.communicationPermissionStatusText.text = buildGroupStatus(permissionGroupCommunication(), "Optional")
        binding.calendarPermissionStatusText.text = buildGroupStatus(permissionGroupCalendar(), "Optional")
        binding.micPermissionStatusText.text = buildGroupStatus(permissionGroupMic(), "Optional")

        binding.grantMediaPermissionButton.text = buildButtonLabel(permissionGroupMedia(), "Allow photos and videos")
        binding.grantContactsPermissionButton.text = buildButtonLabel(permissionGroupContacts(), "Allow contacts")
        binding.grantCommunicationPermissionButton.text = buildButtonLabel(permissionGroupCommunication(), "Allow messages and calls")
        binding.grantCalendarPermissionButton.text = buildButtonLabel(permissionGroupCalendar(), "Allow calendar")
        binding.grantMicPermissionButton.text = buildButtonLabel(permissionGroupMic(), "Allow microphone")
        binding.startIndexingButton.text = if (indexingStarted) "Indexing in progress" else "Start secure indexing"
        binding.startIndexingButton.isEnabled = !indexingStarted

        binding.permissionsStatusText.text = "Recommended connected: $recommendedReady/2  |  Optional connected: $optionalReady/3"

        val setupProgress = when {
            indexingStarted && recommendedReady == 2 -> 100
            recommendedReady == 2 -> 72
            recommendedReady == 1 -> 48
            else -> 24
        }
        binding.onboardingProgressIndicator.progress = setupProgress
        binding.setupProgressText.text = when {
            indexingStarted && recommendedReady == 2 -> "Ready to open MindVault"
            recommendedReady == 2 -> "Step 3 of 3: start your first index"
            recommendedReady == 1 -> "Step 2 of 3: finish recommended access"
            else -> "Step 1 of 3: connect your first sources"
        }

        binding.setupSummaryText.text = if (recommendedReady == 2) {
            "Your core sources are connected. Start indexing now and MindVault will feel useful from the first search."
        } else {
            "We explain each permission before asking for it, and you can skip optional sources until you actually want them."
        }
    }

    private fun syncIndexingPrefsToGrantedPermissions() {
        val prefs = getSharedPreferences("mindvault_prefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()

        // Always enable the "safe" sources by default.
        editor.putBoolean("documents", true)
        editor.putBoolean("images", true)
        editor.putBoolean("videos", true)
        editor.putBoolean("contacts", true)

        // Only enable sensitive sources when their READ permissions are granted.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            editor.putBoolean("sms", true)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            editor.putBoolean("call_log", true)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            editor.putBoolean("calendar", true)
        }

        editor.apply()
    }

    private fun buildRequiredPermissions(): List<String> {
        val perms = mutableListOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_SMS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return perms
    }

    private fun permissionGroupMedia(): PermissionGroup {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return PermissionGroup("media", "Photos and videos", permissions, recommended = true)
    }

    private fun permissionGroupContacts(): PermissionGroup =
        PermissionGroup("contacts", "Contacts", listOf(Manifest.permission.READ_CONTACTS), recommended = true)

    private fun permissionGroupCommunication(): PermissionGroup =
        PermissionGroup("communication", "Messages and calls", listOf(Manifest.permission.READ_SMS, Manifest.permission.READ_CALL_LOG), recommended = false)

    private fun permissionGroupCalendar(): PermissionGroup =
        PermissionGroup("calendar", "Calendar", listOf(Manifest.permission.READ_CALENDAR), recommended = false)

    private fun permissionGroupMic(): PermissionGroup =
        PermissionGroup("microphone", "Microphone", listOf(Manifest.permission.RECORD_AUDIO), recommended = false)

    private fun isGroupGranted(group: PermissionGroup): Boolean {
        return group.permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun buildGroupStatus(group: PermissionGroup, prefix: String): String {
        return if (isGroupGranted(group)) {
            "$prefix access granted"
        } else {
            "$prefix access not granted yet"
        }
    }

    private fun buildButtonLabel(group: PermissionGroup, defaultLabel: String): String {
        return if (isGroupGranted(group)) "Granted" else defaultLabel
    }

    private fun shouldOpenSettingsFor(group: PermissionGroup?): Boolean {
        if (group == null) return false
        val deniedPermissions = group.permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        return deniedPermissions.isNotEmpty() && deniedPermissions.all { !shouldShowRequestPermissionRationale(it) }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun enqueueInitialIndexing() {
        val wm = WorkManager.getInstance(this)
        // Kick off one-time workers; these are lightweight in MVP and have internal caps.
        wm.enqueueUniqueWork(DocumentReindexWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(DocumentReindexWorker::class.java).build())
        wm.enqueueUniqueWork(ImageIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(ImageIndexingWorker::class.java).build())
        wm.enqueueUniqueWork(VideoIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(VideoIndexingWorker::class.java).build())
        wm.enqueueUniqueWork(ContactIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(ContactIndexingWorker::class.java).build())
        wm.enqueueUniqueWork(SmsIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(SmsIndexingWorker::class.java).build())
        wm.enqueueUniqueWork(CalendarIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(CalendarIndexingWorker::class.java).build())
        wm.enqueueUniqueWork(CallLogIndexingWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequest.Builder(CallLogIndexingWorker::class.java).build())
    }
}
