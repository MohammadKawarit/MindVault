package com.mindvault.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.mindvault.app.utils.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

class BillingClientWrapper(private val context: Context) : PurchasesUpdatedListener {

    private val TAG = "BillingClientWrapper"

    private lateinit var billingClient: BillingClient

    private val _proSubscriptionProductDetails = MutableStateFlow<ProductDetails?>(null)
    val proSubscriptionProductDetails: StateFlow<ProductDetails?> = _proSubscriptionProductDetails.asStateFlow()

    private val _isProUser = MutableStateFlow(false)
    val isProUser: StateFlow<Boolean> = _isProUser.asStateFlow()

    fun startBillingConnection(onConnected: () -> Unit = {}) {
        billingClient = BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases()
            .build()

        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    AppLogger.d(TAG, "Billing client successfully set up.")
                    queryProductDetails()
                    queryPurchases()
                    onConnected()
                } else {
                    AppLogger.e(TAG, "Billing client setup failed: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                AppLogger.w(TAG, "Billing service disconnected. Trying to reconnect...")
                // Optional: Implement reconnection logic here
            }
        })
    }

    private fun queryProductDetails() {
        // Replace with your actual product IDs
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("mindvault_pro_sub")
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                _proSubscriptionProductDetails.value = productDetailsList?.firstOrNull { it.productId == "mindvault_pro_sub" }
                AppLogger.d(TAG, "Product details queried: ${_proSubscriptionProductDetails.value?.productId}")
            } else {
                AppLogger.e(TAG, "Query product details failed: ${billingResult.debugMessage}")
            }
        }
    }

    private fun queryPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult, purchasesList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                processPurchases(purchasesList)
            } else {
                AppLogger.e(TAG, "Query purchases failed: ${billingResult.debugMessage}")
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            processPurchases(purchases)
        } else if (billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            AppLogger.i(TAG, "User canceled the purchase flow.")
        } else {
            AppLogger.e(TAG, "Purchase failed: ${billingResult.debugMessage}")
        }
    }

    private fun processPurchases(purchasesList: List<Purchase>) {
        _isProUser.value = purchasesList.any { purchase ->
            purchase.products.contains("mindvault_pro_sub") && purchase.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        AppLogger.d(TAG, "Pro user status: ${_isProUser.value}")

        // Acknowledge purchases if needed (for non-consumable items and subscriptions)
        // For production, ensure proper acknowledgement logic
        purchasesList.forEach { purchase ->
            if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED && !purchase.isAcknowledged) {
                // billingClient.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build())
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity) {
        val productDetails = _proSubscriptionProductDetails.value
        if (productDetails != null) {
            val productDetailsParamsList = listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(productDetails)
                    .build()
            )
            val billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(productDetailsParamsList)
                .build()

            billingClient.launchBillingFlow(activity, billingFlowParams)
        } else {
            AppLogger.w(TAG, "Product details for Pro subscription not available.")
        }
    }

    fun endBillingConnection() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    /** For testing/demo: override Pro status without billing. */
    fun simulateProTier(isPro: Boolean) {
        _isProUser.value = isPro
        AppLogger.d(TAG, "Simulated Pro tier: $isPro")
    }
}
