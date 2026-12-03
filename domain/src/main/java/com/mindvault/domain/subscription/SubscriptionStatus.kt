package com.mindvault.domain.subscription

/**
 * Domain-level contract for subscription/feature gating.
 * Implemented by the app layer (e.g. SubscriptionManager) so domain stays free of Android/billing details.
 */
interface SubscriptionStatus {
    fun isProUser(): Boolean
    fun getDocumentLimit(): Int
    fun getImageLimit(): Int
}
