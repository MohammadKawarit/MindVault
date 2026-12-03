package com.mindvault.worker.indexing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mindvault.domain.subscription.SubscriptionStatus
import com.mindvault.domain.model.Insight
import com.mindvault.domain.model.RelatedContent
import com.mindvault.domain.repository.InsightRepository
import com.mindvault.domain.usecase.search.SemanticSearchUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Date
import java.util.UUID

class InsightAnalysisWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val semanticSearchUseCase: SemanticSearchUseCase by inject()
    private val insightRepository: InsightRepository by inject()
    private val subscriptionStatus: SubscriptionStatus by inject()

    override suspend fun doWork(): Result {
        if (!subscriptionStatus.isProUser()) {
            Log.d(TAG, "Insight analysis skipped: Only available for Pro users.")
            return Result.success() // Succeed as it's not an error, just not enabled for free tier
        }

        val hasCalendarPermission = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCalendarPermission) {
            Log.d(TAG, "Insight analysis skipped: calendar permission not granted yet.")
            return Result.success()
        }

        Log.d(TAG, "Starting insight analysis...")

        val now = System.currentTimeMillis()
        val in24Hours = now + 24 * 60 * 60 * 1000

        val contentResolver = applicationContext.contentResolver
        val projection = arrayOf(
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION
        )
        val selection = "${CalendarContract.Events.DTSTART} > ? AND ${CalendarContract.Events.DTSTART} < ?"
        val selectionArgs = arrayOf(now.toString(), in24Hours.toString())

        try {
            val cursor = contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )
            cursor?.use {
                val titleColumn = it.getColumnIndexOrThrow(CalendarContract.Events.TITLE)

                while (it.moveToNext()) {
                    val title = it.getString(titleColumn)

                    if (title.isNullOrBlank()) continue

                    val searchResults = semanticSearchUseCase.execute(title)

                    if (searchResults.isNotEmpty()) {
                        val summary = "Found ${searchResults.size} related items for your upcoming event: '$title'."
                        val relatedContent = searchResults.map { sr ->
                            when (sr) {
                                is com.mindvault.domain.model.SearchResult.TextResult -> RelatedContent(sr.documentName, sr.documentUri.toString(), sr.documentMimeType)
                                is com.mindvault.domain.model.SearchResult.ImageResult -> RelatedContent(sr.documentName, sr.documentUri.toString(), sr.documentMimeType)
                                is com.mindvault.domain.model.SearchResult.ContactResult -> RelatedContent(sr.contactName, sr.contactUri.toString(), "vnd.android.cursor.item/contact")
                                is com.mindvault.domain.model.SearchResult.SmsResult -> RelatedContent("SMS from ${sr.fromAddress}", sr.smsUri.toString(), "vnd.android-dir/mms-sms")
                                is com.mindvault.domain.model.SearchResult.CalendarResult -> RelatedContent(sr.eventTitle, sr.eventUri.toString(), "vnd.android.cursor.item/event")
                                is com.mindvault.domain.model.SearchResult.CallLogResult -> RelatedContent("Call with ${sr.callDetails}", sr.callUri.toString(), "vnd.android.cursor.item/calls")
                            }
                        }

                        val insight = Insight(
                            id = UUID.randomUUID().toString(),
                            title = "Insight for '$title'",
                            summary = summary,
                            relatedContent = relatedContent,
                            timestamp = System.currentTimeMillis()
                        )

                        insightRepository.addInsight(insight)
                        Log.d(TAG, "Generated insight for event: $title")
                    }
                }
            }
            return Result.success()
        } catch (e: SecurityException) {
            Log.w(TAG, "Insight analysis skipped because calendar access is unavailable.", e)
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error during insight analysis", e)
            return Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "InsightAnalysisWork"
        private const val TAG = "InsightAnalysisWorker"
    }
}
