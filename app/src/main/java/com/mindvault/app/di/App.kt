package com.mindvault.app.di

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.mindvault.app.billing.BillingClientWrapper
import com.mindvault.app.billing.SubscriptionManager
import com.mindvault.app.di.modules.appModule
import com.mindvault.app.di.modules.dataModule
import com.mindvault.app.di.modules.domainModule
import com.mindvault.app.model_management.AiPackAutoInstallWorker
import com.mindvault.app.utils.SecurityUtils
import com.mindvault.ai.vector.MyObjectBox
import com.mindvault.worker.indexing.InsightAnalysisWorker
import com.mindvault.worker.indexing.PeriodicFullIndexingWorker
import com.mindvault.worker.observers.ContentChangeObserver
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.util.Log
import io.objectbox.BoxStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin // Added for clean shutdown if needed
import java.util.concurrent.TimeUnit

class App : Application(), KoinComponent {

    lateinit var boxStore: BoxStore
        private set

    // Coroutine scope for application-wide background tasks
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val subscriptionManager: SubscriptionManager by inject()

    override fun onCreate() {
        super.onCreate()

        // Initialize ObjectBox (from ai module)
        val objectBoxEncryptionKey = SecurityUtils.getObjectBoxEncryptionKey(this)
        boxStore = MyObjectBox.builder()
            .androidContext(this)
            .build()

        startKoin {
            androidLogger()
            androidContext(this@App)
            modules(appModule, dataModule, domainModule)
        }

        // Start billing connection
        subscriptionManager.startBillingConnection()
        AiPackAutoInstallWorker.scheduleIfConfigured(this)
        scheduleInsightAnalysis()
        schedulePeriodicFullIndex()
        try {
            ContentChangeObserver.registerAll(this)
        } catch (se: SecurityException) {
            // On some OEM builds (e.g. Samsung), registering content observers for
            // providers like Contacts can throw if READ_CONTACTS hasn't been granted yet.
            // For MVP we swallow this so the app can still start; observers will
            // be effectively disabled until a future run after permissions are granted.
            Log.w("App", "Content observers not registered due to missing permissions: ${se.message}")
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        subscriptionManager.endBillingConnection()
        stopKoin() // Stop Koin on app termination
    }

    private fun scheduleInsightAnalysis() {
        val workRequest = PeriodicWorkRequest.Builder(InsightAnalysisWorker::class.java, 6, TimeUnit.HOURS)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            InsightAnalysisWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    private fun schedulePeriodicFullIndex() {
        val workRequest = PeriodicWorkRequest.Builder(PeriodicFullIndexingWorker::class.java, 24, TimeUnit.HOURS)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            PeriodicFullIndexingWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }
}
