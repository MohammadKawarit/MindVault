package com.mindvault.app.di.modules

import android.app.Application
import com.mindvault.app.billing.BillingClientWrapper
import com.mindvault.app.billing.SubscriptionManager
import com.mindvault.app.di.App
import com.mindvault.app.model_management.ModelDownloadManager
import com.mindvault.app.viewmodel.MindVaultChatViewModel
import com.mindvault.app.viewmodel.HomeViewModel
import com.mindvault.app.viewmodel.QaViewModel
import com.mindvault.app.viewmodel.SearchViewModel
import com.mindvault.app.viewmodel.SettingsViewModel
import com.mindvault.domain.subscription.SubscriptionStatus
import io.objectbox.BoxStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    // Single BoxStore instance from Application (avoids "Another BoxStore is still open")
    single<BoxStore> { (get<Application>() as App).boxStore }
    viewModel { SearchViewModel(get(), get()) }
    viewModel { QaViewModel(get()) }
    viewModel { MindVaultChatViewModel(get(), get(), get()) }
    viewModel { SettingsViewModel(get(), get(), androidContext(), get(), get(), get(), get()) }
    viewModel { HomeViewModel(androidContext(), get()) }
    // Billing
    single { BillingClientWrapper(androidContext()) }
    single { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    single { SubscriptionManager(androidContext(), get(), get(), get()) }
    single<SubscriptionStatus> { get<SubscriptionManager>() }
    single { ModelDownloadManager(androidContext(), get()) }
}
