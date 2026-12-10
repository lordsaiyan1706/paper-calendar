package com.papercalendar.sync

import android.content.Context
import android.provider.CalendarContract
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
import com.papercalendar.model.CalendarSource
import com.papercalendar.widget.WidgetUpdater
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** Refreshes the event cache (phone calendars or Google), then redraws every widget. */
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
        // Content-URI triggers fire once; keep listening for the next calendar change.
        if (tags.contains(TAG_OBSERVER) && graph.settings.currentAccount().source == CalendarSource.DEVICE) {
            watchPhoneCalendars(applicationContext)
        }
        return when (outcome) {
            is EventRepository.SyncOutcome.Failed -> if (outcome.retryable && runAttemptCount < 3) Result.retry() else Result.failure()
            else -> Result.success()
        }
    }

    companion object {
        private const val KEY_MONTH = "month"
        private const val PERIODIC = "calendar-sync-periodic"
        private const val ONE_SHOT = "calendar-sync-now"
        private const val OBSERVER = "calendar-sync-observer"
        private const val TAG_OBSERVER = "observer"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS, 30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /** Manual refresh, first connection, or navigating to a month that is not cached yet. */
        fun syncNow(context: Context, month: YearMonth? = null, needsNetwork: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .apply {
                    if (needsNetwork) setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    if (month != null) setInputData(workDataOf(KEY_MONTH to month.toString()))
                }
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.REPLACE, request)
        }

        /** Re-syncs a few seconds after anything changes in the phone's calendar provider. */
        fun watchPhoneCalendars(context: Context) {
            val constraints = Constraints.Builder()
                .addContentUriTrigger(CalendarContract.CONTENT_URI, true)
                .setTriggerContentUpdateDelay(5, TimeUnit.SECONDS)
                .setTriggerContentMaxDelay(60, TimeUnit.SECONDS)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints).addTag(TAG_OBSERVER).build()
            WorkManager.getInstance(context).enqueueUniqueWork(OBSERVER, ExistingWorkPolicy.KEEP, request)
        }

        fun cancelAll(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(PERIODIC); wm.cancelUniqueWork(ONE_SHOT); wm.cancelUniqueWork(OBSERVER)
        }
    }
}
