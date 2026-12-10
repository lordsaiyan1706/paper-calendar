package com.papercalendar.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.papercalendar.graph
import com.papercalendar.render.SizeClass
import com.papercalendar.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * One provider implementation, registered three times so the widget picker offers a small,
 * medium and large starting size. Every instance is fully responsive: the layout is chosen
 * from the size the launcher actually gives it, so resizing a "small" one grows into the
 * medium or large design.
 */
abstract class PaperCalendarWidget : AppWidgetProvider() {
    abstract val defaultSize: SizeClass

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        launchAsync { WidgetUpdater.update(context, ids) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        launchAsync { WidgetUpdater.update(context, intArrayOf(id)) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        launchAsync { ids.forEach { context.graph.settings.clearWidget(it) } }
    }

    override fun onEnabled(context: Context) {
        MidnightAlarm.schedule(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_NAVIGATE -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val delta = intent.getIntExtra(EXTRA_DELTA, 0)
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
                launchAsync {
                    val settings = context.graph.settings
                    val today = LocalDate.now()
                    val month = if (delta == 0) java.time.YearMonth.from(today)
                    else settings.widgetMonth(id, today).plusMonths(delta.toLong())
                    settings.setWidgetMonth(id, month, today)
                    WidgetUpdater.update(context, intArrayOf(id))
                    // Fetch events for months outside the cached window.
                    val account = settings.currentAccount()
                    if (account.connected && (account.syncedFrom == null || month < account.syncedFrom || month > account.syncedTo)) {
                        SyncWorker.syncNow(context, month, needsNetwork = account.source == com.papercalendar.model.CalendarSource.GOOGLE)
                    }
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_NAVIGATE = "com.papercalendar.action.NAVIGATE"
        const val EXTRA_DELTA = "delta"
    }
}

class SmallPaperWidget : PaperCalendarWidget() { override val defaultSize = SizeClass.SMALL }
class MediumPaperWidget : PaperCalendarWidget() { override val defaultSize = SizeClass.MEDIUM }
class LargePaperWidget : PaperCalendarWidget() { override val defaultSize = SizeClass.LARGE }

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Runs [block] off the main thread while keeping the broadcast alive until it finishes. */
fun BroadcastReceiver.launchAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try { block() } finally { pending.finish() }
    }
}
