package com.mindvault.worker.observers

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.mindvault.worker.indexing.AppUsageIndexingWorker
import com.mindvault.worker.indexing.BrowserHistoryIndexingWorker
import com.mindvault.worker.indexing.CalendarIndexingWorker
import com.mindvault.worker.indexing.CallLogIndexingWorker
import com.mindvault.worker.indexing.ContactIndexingWorker
import com.mindvault.worker.indexing.ImageIndexingWorker
import com.mindvault.worker.indexing.IndexingWorker
import com.mindvault.worker.indexing.SmsIndexingWorker
import android.provider.MediaStore
import android.provider.ContactsContract
import android.provider.Telephony
import android.provider.CallLog
import android.provider.Browser

/**
 * A generic ContentObserver that enqueues a specific WorkManager worker
 * when a change is detected in the observed content URI.
 */
class ContentChangeObserver(
    private val context: Context,
    private val workerClass: Class<out CoroutineWorker>,
    private val workName: String,
    private val constraints: Constraints,
    handler: Handler = Handler(Looper.getMainLooper())
) : ContentObserver(handler) {

    override fun onChange(selfChange: Boolean, uri: Uri?) {
        super.onChange(selfChange, uri)
        if (!selfChange) { // Only react to external changes, not changes initiated by ourselves
            enqueueIndexingWorker()
        }
    }

    private fun enqueueIndexingWorker() {
        val workRequest = OneTimeWorkRequest.Builder(workerClass)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }

    companion object {
        private val indexingConstraints = Constraints.Builder()
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED) // Indexing is offline-first
            .build()

        fun registerAll(context: Context) {
            val contentResolver = context.contentResolver

            // MediaStore Images
            val imageObserver = ContentChangeObserver(context, ImageIndexingWorker::class.java, ImageIndexingWorker.WORK_NAME, indexingConstraints)
            contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, imageObserver)

            // Contacts
            val contactObserver = ContentChangeObserver(context, ContactIndexingWorker::class.java, ContactIndexingWorker.WORK_NAME, indexingConstraints)
            contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, contactObserver)

            // Removed observers for SMS, Calendar, Call Log, Browser History, App Usage
        }
    }
}
