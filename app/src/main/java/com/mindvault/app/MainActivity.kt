package com.mindvault.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.NavHostFragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.ui.setupWithNavController
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.launch
import com.mindvault.app.databinding.ActivityMainBinding
import com.mindvault.domain.repository.PreferenceRepository
import org.koin.android.ext.android.inject
import java.util.concurrent.Executor
import androidx.navigation.NavOptions

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var executor: Executor
    private lateinit var biometricPrompt: BiometricPrompt
    private lateinit var promptInfo: BiometricPrompt.PromptInfo

    private var isAuthenticated = false // Flag to track authentication status
    private val preferenceRepository: PreferenceRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val onboardingComplete = prefs.getBoolean("onboarding_complete", false)

        if (!onboardingComplete) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navView: BottomNavigationView = binding.navView
        val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as? NavHostFragment
            ?: throw IllegalStateException("NavHostFragment not found. Check activity_main.xml has FragmentContainerView with id nav_host_fragment.")
        val navController = navHostFragment.navController
        // Theme is NoActionBar; only connect bottom nav to NavController
        navView.setupWithNavController(navController)

        // Optional deep start from onboarding examples
        val startDestination = intent.getStringExtra("start_destination")
        val initialSearchQuery = intent.getStringExtra("initial_search_query")
        if (startDestination == "search") {
            val args = android.os.Bundle().apply { putString("initialQuery", initialSearchQuery ?: "") }
            val navOptions = NavOptions.Builder()
                .setLaunchSingleTop(true)
                .setPopUpTo(R.id.mobile_navigation, false)
                .build()
            navController.navigate(R.id.navigation_search, args, navOptions)
        } else if (startDestination == "chat") {
            val initialPrompt = intent.getStringExtra("initial_chat_prompt").orEmpty()
            val args = android.os.Bundle().apply { putString("initialPrompt", initialPrompt) }
            val navOptions = NavOptions.Builder()
                .setLaunchSingleTop(true)
                .setPopUpTo(R.id.mobile_navigation, false)
                .build()
            navController.navigate(R.id.navigation_chat, args, navOptions)
        }

        setupBiometricAuthentication()
    }

    override fun onResume() {
        super.onResume()
        if (!isAuthenticated) {
            authenticateApp()
        }
    }

    private fun setupBiometricAuthentication() {
        executor = ContextCompat.getMainExecutor(this)
        biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    isAuthenticated = false
                    // If user cancels or biometrics fail, try PIN fallback
                    checkPinFallback()
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    isAuthenticated = true
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    // Prompt will retry or show error itself
                }
            })

        promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock MindVault")
            .setSubtitle("Log in using your biometric credential")
            .setNegativeButtonText("Use PIN") // Offer PIN fallback
            .build()
    }

    private fun authenticateApp() {
        val biometricManager = BiometricManager.from(this)
        when (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                biometricPrompt.authenticate(promptInfo)
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                // No biometric hardware or unavailable, proceed to PIN fallback
                checkPinFallback()
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                // Biometrics not set up, proceed to PIN fallback
                checkPinFallback()
            }
            else -> {
                isAuthenticated = false
                finishAndRemoveTask() // Close app if unknown error
            }
        }
    }

    private fun checkPinFallback() {
        lifecycleScope.launch {
            if (preferenceRepository.isPinEnabled() && preferenceRepository.getHashedPin() != null) {
                // Launch PIN authentication activity
                startActivity(Intent(this@MainActivity, PinAuthActivity::class.java))
                finish()
            } else {
                // No biometrics, no PIN set up, allow access (or prompt user to set up security)
                isAuthenticated = true
            }
        }
    }
}
