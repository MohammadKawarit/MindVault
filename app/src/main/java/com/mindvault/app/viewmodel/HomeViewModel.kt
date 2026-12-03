package com.mindvault.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mindvault.domain.model.Insight
import com.mindvault.domain.repository.InsightRepository
import com.mindvault.worker.indexing.CalendarIndexingWorker
import com.mindvault.worker.indexing.CallLogIndexingWorker
import com.mindvault.worker.indexing.ContactIndexingWorker
import com.mindvault.worker.indexing.DocumentReindexWorker
import com.mindvault.worker.indexing.ImageIndexingWorker
import com.mindvault.worker.indexing.SmsIndexingWorker
import com.mindvault.worker.indexing.VideoIndexingWorker

class HomeViewModel(
    private val context: Context,
    insightRepository: InsightRepository
) : ViewModel() {

    private val workManager = WorkManager.getInstance(context)

    val insights: LiveData<List<Insight>> = insightRepository.getInsights().asLiveData()

    val documentIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(DocumentReindexWorker.WORK_NAME)

    val imageIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(ImageIndexingWorker.WORK_NAME)

    val contactIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(ContactIndexingWorker.WORK_NAME)

    val videoIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(VideoIndexingWorker.WORK_NAME)

    val smsIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(SmsIndexingWorker.WORK_NAME)

    val calendarIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(CalendarIndexingWorker.WORK_NAME)

    val callLogIndexingStatus: LiveData<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkLiveData(CallLogIndexingWorker.WORK_NAME)
}
