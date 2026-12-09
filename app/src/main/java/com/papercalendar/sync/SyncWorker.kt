package com.papercalendar.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.papercalendar.PaperCalendarApp
import com.papercalendar.data.EventRepository
import com.papercalendar.widget.WidgetUpdater
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** Pulls events from Google Calendar into the local cache, then redraws every widget. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val graph = (applicationContext as PaperCalendarApp).graph
        val now = YearMonth.now()
        // Cache last month through three months ahead, widened to include any month a widget is showing.
        var from = now.minusMonths(1)
        var to = now.plusMonths(3)
        inputData.getString(KEY_MONTH)?.let(YearMonth::parse)?.let { m ->
            if (m < from) from = m
            if (m > to) to = m
        }
        val outcome = graph.events.sync(from, to)
        WidgetUpdater.updateAll(applicationContext)
        return when (outcome) {
            is EventRepository.SyncOutcome.Failed -> if (outcome.retryable && runAttemptCount < 3) Result.retry() else Result.failure()
            else -> Result.success()
        }
    }

    companion object {
        private const val KEY_MONTH = "month"
        private const val PERIODIC = "calendar-sync-periodic"
        private const val ONE_SHOT = "calendar-sync-now"

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Manual refresh, first connection, or navigating to a month that is not cached yet. */
        fun syncNow(context: Context, month: YearMonth? = null) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(network)
                .apply { if (month != null) setInputData(workDataOf(KEY_MONTH to month.toString())) }
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(ONE_SHOT)
        }
    }
}
