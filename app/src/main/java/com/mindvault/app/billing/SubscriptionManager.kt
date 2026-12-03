package com.mindvault.app.billing

import android.app.Activity
import android.content.Context
import androidx.lifecycle.asLiveData
import com.mindvault.app.utils.AppLogger
import com.mindvault.domain.repository.PreferenceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.mindvault.domain.subscription.SubscriptionStatus
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class SubscriptionState {
    FREE, PRO
}

class SubscriptionManager(
    private val context: Context,
    private val preferenceRepository: PreferenceRepository,
    private val billingClientWrapper: BillingClientWrapper, // New dependency
    private val externalScope: CoroutineScope // To collect flows
) : SubscriptionStatus {

    private val _currentSubscriptionState = MutableStateFlow(SubscriptionState.PRO)
    val currentSubscriptionState: StateFlow<SubscriptionState> = _currentSubscriptionState.asStateFlow()

    // Limits for Free Tier
    private val FREE_TIER_DOC_LIMIT = 500
    private val FREE_TIER_IMAGE_LIMIT = 200

    init {
        // Observe changes from BillingClientWrapper
        externalScope.launch {
            billingClientWrapper.isProUser.collectLatest {
                // Temporary override: force Pro for all users regardless of billing.
                _currentSubscriptionState.value = SubscriptionState.PRO
                AppLogger.d(TAG, "Subscription state forced to: ${_currentSubscriptionState.value}")
            }
        }
    }

    fun startBillingConnection() {
        billingClientWrapper.startBillingConnection()
    }

    fun endBillingConnection() {
        billingClientWrapper.endBillingConnection()
    }

    override fun isProUser(): Boolean = true

    override fun getDocumentLimit(): Int = Int.MAX_VALUE
    override fun getImageLimit(): Int = Int.MAX_VALUE

    fun launchProPurchaseFlow(activity: Activity) {
        billingClientWrapper.launchPurchaseFlow(activity)
    }

    /** For testing/demo: override Pro status without billing. */
    fun simulateProTier(isPro: Boolean) {
        billingClientWrapper.simulateProTier(isPro)
    }

    companion object {
        private const val TAG = "SubscriptionManager"
    }
}
