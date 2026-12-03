package com.mindvault.app.ui.settings

import android.app.AppOpsManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mindvault.app.BuildConfig
import com.mindvault.app.PinSetupActivity
import com.mindvault.app.R
import com.mindvault.app.billing.SubscriptionState
import com.mindvault.app.databinding.FragmentSettingsBinding
import com.mindvault.app.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val settingsViewModel: SettingsViewModel by viewModel()

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshPermissionHealth()
    }

    private val importModelLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        viewLifecycleOwner.lifecycleScope.launch {
            val message = settingsViewModel.importAiPack(uri)
            if (!isAdded) return@launch
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupSwitches()
        setupButtons()
        configureAiPackActions()
        observeViewModel()
    }

    private fun setupSwitches() {
        binding.switchDocumentsFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setDocumentsIndexingEnabled(isChecked)
        }
        binding.switchImagesFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setImagesIndexingEnabled(isChecked)
        }
        binding.switchContactsFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setContactsIndexingEnabled(isChecked)
        }
        binding.switchVideosFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setVideosIndexingEnabled(isChecked)
        }
        binding.switchSmsFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setSmsIndexingEnabled(isChecked)
            if (isChecked) {
                val missing = listOf(Manifest.permission.READ_SMS).filter {
                    ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) requestPermissionsLauncher.launch(missing.toTypedArray())
            }
        }
        binding.switchCallLogsFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setCallLogsIndexingEnabled(isChecked)
            if (isChecked) {
                val missing = listOf(Manifest.permission.READ_CALL_LOG).filter {
                    ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) requestPermissionsLauncher.launch(missing.toTypedArray())
            }
        }
        binding.switchCalendarFragment.setOnCheckedChangeListener { _, isChecked ->
            settingsViewModel.setCalendarIndexingEnabled(isChecked)
            if (isChecked) {
                val missing = listOf(Manifest.permission.READ_CALENDAR).filter {
                    ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) requestPermissionsLauncher.launch(missing.toTypedArray())
            }
        }
        binding.switchPinLockFragment.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && !settingsViewModel.isPinSet()) {
                Toast.makeText(requireContext(), "Please set a PIN first", Toast.LENGTH_SHORT).show()
                binding.switchPinLockFragment.isChecked = false // Revert switch visually
            } else {
                settingsViewModel.setPinLockEnabled(isChecked)
            }
        }
    }

    private fun setupButtons() {
        binding.openAppSettingsButton.setOnClickListener {
            val missing = buildMissingRuntimePermissions()
            if (missing.isEmpty()) {
                Toast.makeText(requireContext(), "All required permissions are already granted.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            requestPermissionsLauncher.launch(missing.toTypedArray())

            // If user denies (or chose "Don't ask again"), nudge to app settings.
            view?.postDelayed({
                if (!isAdded || _binding == null) return@postDelayed
                val stillMissing = buildMissingRuntimePermissions()
                if (stillMissing.isNotEmpty()) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", requireContext().packageName, null)
                    }
                    startActivity(intent)
                }
            }, 800)
        }

        binding.reindexPhotosButtonFragment.setOnClickListener {
            Toast.makeText(requireContext(), "Re-indexing photos...", Toast.LENGTH_SHORT).show()
            settingsViewModel.reindexPhotosNow()
        }

        binding.reindexAllButtonFragment.setOnClickListener {
            Toast.makeText(requireContext(), "Re-indexing all enabled content...", Toast.LENGTH_SHORT).show()
            settingsViewModel.reindexAllData()
        }

        binding.clearAllIndexedDataButtonFragment.setOnClickListener {
            settingsViewModel.clearAllData()
            Toast.makeText(requireContext(), "All indexed data cleared!", Toast.LENGTH_SHORT).show()
        }

        binding.checkForModelUpdatesButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val message = settingsViewModel.checkForModelUpdates()
                if (!isAdded) return@launch
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        }

        binding.importAiPackButton.setOnClickListener {
            if (BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank()) {
                val message = settingsViewModel.requestEnhancedAiDownload()
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            } else {
                importModelLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }
        }

        binding.sendFeedbackButton.setOnClickListener {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_EMAIL, arrayOf("feedback@mindvault.app"))
                putExtra(Intent.EXTRA_SUBJECT, "MindVault MVP Feedback")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Device: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE}\n\nFeedback:\n"
                )
            }
            try {
                startActivity(Intent.createChooser(intent, "Send feedback"))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "No email app found.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.setPinButtonFragment.setOnClickListener {
            startActivity(Intent(requireContext(), PinSetupActivity::class.java))
        }

        binding.dataTransparencyButton.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Data transparency")
                .setMessage(
                    "MindVault processes your indexed data locally on your device.\n\n" +
                        "Sources currently enabled in this app may include: documents, photos, videos, contacts, SMS, call logs, and calendar entries.\n\n" +
                        "No cloud upload is required for core indexing and retrieval."
                )
                .setPositiveButton("Got it", null)
                .show()
        }

        binding.upgradeToProButton.setOnClickListener {
            // Trigger purchase flow
            settingsViewModel.launchProPurchaseFlow(requireActivity())
        }
    }

    private fun buildMissingRuntimePermissions(): List<String> {
        val currentBinding = _binding ?: return emptyList()
        val context = currentBinding.root.context

        val required = mutableListOf<String>()

        // Voice UI exists, so keep mic permission in the health panel.
        required.add(Manifest.permission.RECORD_AUDIO)

        // Only require permissions for sources that are enabled.
        if (currentBinding.switchContactsFragment.isChecked) required.add(Manifest.permission.READ_CONTACTS)
        if (currentBinding.switchSmsFragment.isChecked) required.add(Manifest.permission.READ_SMS)
        if (currentBinding.switchCallLogsFragment.isChecked) required.add(Manifest.permission.READ_CALL_LOG)
        if (currentBinding.switchCalendarFragment.isChecked) required.add(Manifest.permission.READ_CALENDAR)

        if (currentBinding.switchImagesFragment.isChecked || currentBinding.switchVideosFragment.isChecked) {
            if (Build.VERSION.SDK_INT >= 33) {
                if (currentBinding.switchImagesFragment.isChecked) required.add(Manifest.permission.READ_MEDIA_IMAGES)
                if (currentBinding.switchVideosFragment.isChecked) required.add(Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                required.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        return required.distinct().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.documentsIndexingEnabled.collectLatest { binding.switchDocumentsFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.imagesIndexingEnabled.collectLatest { binding.switchImagesFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.contactsIndexingEnabled.collectLatest { binding.switchContactsFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.videosIndexingEnabled.collectLatest { binding.switchVideosFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.smsIndexingEnabled.collectLatest { binding.switchSmsFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.callLogsIndexingEnabled.collectLatest { binding.switchCallLogsFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.calendarIndexingEnabled.collectLatest { binding.switchCalendarFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.pinLockEnabled.collectLatest { binding.switchPinLockFragment.isChecked = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.indexHealthSummary.collectLatest { binding.indexHealthText.text = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.lastIndexedSummary.collectLatest { binding.lastIndexedText.text = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.indexedCountsSummary.collectLatest { binding.indexedCountsText.text = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.aiModelSummary.collectLatest { binding.aiModelSummaryText.text = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.aiModelRecommendation.collectLatest { binding.aiModelRecommendationText.text = it }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            settingsViewModel.subscriptionState.collectLatest { state ->
                binding.subscriptionStatusText.text = getString(R.string.subscription_status, state.name)
                binding.upgradeToProButton.visibility = if (state == SubscriptionState.FREE) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onResume() {
        super.onResume()
        settingsViewModel.refreshIndexHealth()
        settingsViewModel.refreshIndexedCounts()
        settingsViewModel.refreshModelHealth()
        refreshPermissionHealth()
    }

    private fun refreshPermissionHealth() {
        val missing = buildMissingRuntimePermissions()
        binding.permissionHealthText.text = if (missing.isEmpty()) {
            "Permissions: healthy. All required permissions are granted."
        } else {
            "Permissions missing: ${missing.joinToString(", ") { it.substringAfterLast('.') }}"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun configureAiPackActions() {
        if (BuildConfig.AUTO_DOWNLOAD_AI_PACK && BuildConfig.AI_PACK_URL.isNotBlank()) {
            binding.importAiPackButton.text = "Retry Enhanced AI Download"
        } else {
            binding.importAiPackButton.text = "Install AI Pack"
        }
    }
}
