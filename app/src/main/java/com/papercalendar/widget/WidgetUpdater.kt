package com.papercalendar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.papercalendar.R
import com.papercalendar.data.settings.SyncProblem
import com.papercalendar.graph
import com.papercalendar.model.CalendarSource
import com.papercalendar.render.HitLayout
import com.papercalendar.render.RenderSpec
import com.papercalendar.render.SizeClass
import com.papercalendar.ui.DayEventsActivity
import com.papercalendar.ui.MainActivity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

object WidgetUpdater {
    private val renderLock = Mutex()

    private val providers = listOf(SmallPaperWidget::class.java, MediumPaperWidget::class.java, LargePaperWidget::class.java)

    suspend fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = providers.flatMap { mgr.getAppWidgetIds(ComponentName(context, it)).toList() }
        if (ids.isNotEmpty()) update(context, ids.toIntArray())
    }

    suspend fun update(context: Context, ids: IntArray) {
        val mgr = AppWidgetManager.getInstance(context)
        val graph = context.graph
        val style = graph.settings.currentStyle()
        val account = graph.settings.currentAccount()
        val today = LocalDate.now()
        val dm = context.resources.displayMetrics
        // RemoteViews refuses bitmaps above screen-area × 1.5 × 4 bytes; stay comfortably below it.
        val maxPixels = minOf(1_300_000, (dm.widthPixels.toLong() * dm.heightPixels * 9 / 10).toInt())

        for (id in ids) {
            val month = graph.settings.widgetMonth(id, today)
            val fallback = when (mgr.getAppWidgetInfo(id)?.provider?.className) {
                SmallPaperWidget::class.java.name -> SizeClass.SMALL
                LargePaperWidget::class.java.name -> SizeClass.LARGE
                else -> SizeClass.MEDIUM
            }
            val size = sizeDp(context, mgr.getAppWidgetOptions(id), fallback)
            val wPx = (size.width * dm.density).toInt()
            val hPx = (size.height * dm.density).toInt()
            val content = WidgetContent.load(context, graph.events, month, today, graph.journal)
            val note = when {
                account.source == CalendarSource.DEVICE && !graph.device.hasPermission() -> context.getString(R.string.note_allow_calendar)
                account.source == CalendarSource.GOOGLE && !account.connected -> context.getString(R.string.note_connect)
                account.problem == SyncProblem.AUTH_REQUIRED -> context.getString(R.string.note_reconnect)
                else -> null
            }
            val calendarReady = note == null || account.problem == SyncProblem.AUTH_REQUIRED
            val spec = RenderSpec(
                widthPx = wPx, heightPx = hPx, density = dm.density,
                sizeClass = SizeClass.forDp(size.width, size.height), month = month, today = today, style = style,
                eventCounts = content.eventCounts, agenda = if (calendarReady) content.agenda else emptyList(),
                journal = content.journal, memory = content.memory,
                note = note, emptyAgendaText = context.getString(R.string.agenda_empty), maxBitmapPixels = maxPixels,
            )
            val result = renderLock.withLock { graph.renderer.render(spec) }
            val views = buildViews(context, id, result.bitmap, result.layout, month, today, content, note != null)
            mgr.updateAppWidget(id, views)
        }
        MidnightAlarm.schedule(context)
    }

    private fun buildViews(
        context: Context, id: Int, bitmap: android.graphics.Bitmap, layout: HitLayout,
        month: YearMonth, today: LocalDate, content: WidgetContent, hasNote: Boolean,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_paper)
        val locale = Locale.getDefault()
        rv.setImageViewBitmap(R.id.paper, bitmap)
        val monthLabel = "${month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)} ${month.year}"
        rv.setContentDescription(R.id.paper, context.getString(R.string.widget_description_month, monthLabel))

        val isCurrent = month == YearMonth.from(today)
        val openCalendar = activity(context, id * 100 + 90, CalendarIntents.openDate(context, if (isCurrent) today else month.atDay(1)))
        rv.setOnClickPendingIntent(R.id.root, openCalendar)

        // Header: ‹ previous | title | next ›
        pad(rv, R.id.header_zone, layout.header, layout)
        rv.setOnClickPendingIntent(R.id.nav_prev, navigate(context, id, -1))
        rv.setOnClickPendingIntent(R.id.nav_next, navigate(context, id, +1))
        rv.setOnClickPendingIntent(R.id.nav_title, if (isCurrent) openCalendar else navigate(context, id, 0))
        rv.setContentDescription(R.id.nav_title, if (isCurrent) monthLabel else context.getString(R.string.back_to_today))

        // Dates.
        pad(rv, R.id.grid_zone, layout.grid, layout)
        val grid = com.papercalendar.calendar.MonthGrid(month)
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
        for (r in 0 until 6) {
            rv.setViewVisibility(WidgetIds.rows[r], if (r < layout.rows) View.VISIBLE else View.GONE)
            if (r >= layout.rows) continue
            for (c in 0 until 7) {
                val date = grid.cellAt(r, c).date
                val cellId = WidgetIds.cells[r][c]
                rv.setOnClickPendingIntent(cellId, activity(context, id, dayIntent(context, date)))
                val n = content.eventCounts[date] ?: 0
                rv.setContentDescription(
                    cellId,
                    date.format(dateFormat) +
                        (if (n > 0) context.resources.getQuantityString(R.plurals.events_count, n, n) else "") +
                        (if (content.journal.containsKey(date)) context.getString(R.string.has_journal) else ""),
                )
            }
        }

        // Agenda rows (large size) or the "connect" note.
        val agenda = layout.agenda
        val noteArea = layout.noteArea
        when {
            agenda != null && layout.agendaRows > 0 -> {
                rv.setViewVisibility(R.id.agenda_zone, View.VISIBLE)
                pad(rv, R.id.agenda_zone, agenda, layout)
                for (i in 0 until 6) {
                    val visible = i < layout.agendaRows
                    rv.setViewVisibility(WidgetIds.agenda[i], if (visible) View.VISIBLE else View.GONE)
                    if (!visible) continue
                    val event = content.agendaEvents.getOrNull(i) ?: continue
                    rv.setOnClickPendingIntent(WidgetIds.agenda[i], activity(context, id * 100 + i, CalendarIntents.openEvent(context, event)))
                    rv.setContentDescription(WidgetIds.agenda[i], event.title)
                }
            }
            noteArea != null && hasNote -> {
                rv.setViewVisibility(R.id.agenda_zone, View.VISIBLE)
                pad(rv, R.id.agenda_zone, noteArea, layout)
                for (i in 0 until 6) rv.setViewVisibility(WidgetIds.agenda[i], if (i == 0) View.VISIBLE else View.GONE)
                val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                rv.setOnClickPendingIntent(WidgetIds.agenda[0], activity(context, id * 100 + 80, open))
            }
            else -> rv.setViewVisibility(R.id.agenda_zone, View.GONE)
        }

        // "A month ago…" reopens that journal page.
        val memoryArea = layout.memoryArea
        val memory = content.memory
        if (memoryArea != null && memory != null) {
            rv.setViewVisibility(R.id.memory_zone, View.VISIBLE)
            pad(rv, R.id.memory_zone, memoryArea, layout)
            rv.setOnClickPendingIntent(R.id.memory_hit, activity(context, id, dayIntent(context, memory.date)))
            rv.setContentDescription(R.id.memory_hit, "${memory.label}: ${memory.text}")
        } else {
            rv.setViewVisibility(R.id.memory_zone, View.GONE)
        }
        return rv
    }

    private fun dayIntent(context: Context, date: LocalDate): Intent =
        Intent(context, DayEventsActivity::class.java)
            .setData(Uri.parse("papercalendar://day/$date"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun pad(rv: RemoteViews, viewId: Int, r: RectF, l: HitLayout) {
        rv.setViewPadding(
            viewId, r.left.toInt().coerceAtLeast(0), r.top.toInt().coerceAtLeast(0),
            (l.width - r.right).toInt().coerceAtLeast(0), (l.height - r.bottom).toInt().coerceAtLeast(0),
        )
    }

    private fun activity(context: Context, requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun navigate(context: Context, id: Int, delta: Int): PendingIntent {
        val intent = Intent(context, MediumPaperWidget::class.java)
            .setAction(PaperCalendarWidget.ACTION_NAVIGATE)
            .setData(Uri.parse("papercalendar://navigate/$id/$delta"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(PaperCalendarWidget.EXTRA_DELTA, delta)
        return PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** The size the launcher is actually drawing the widget at, in dp. */
    private fun sizeDp(context: Context, options: Bundle, fallback: SizeClass): SizeF {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!sizes.isNullOrEmpty()) {
                return if (portrait) sizes.maxBy { it.height / it.width } else sizes.maxBy { it.width / it.height }
            }
        }
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (minW <= 0 || minH <= 0) {
            return when (fallback) {
                SizeClass.SMALL -> SizeF(160f, 170f)
                SizeClass.MEDIUM -> SizeF(260f, 300f)
                SizeClass.LARGE -> SizeF(300f, 460f)
            }
        }
        return if (portrait) SizeF(minW.toFloat(), maxH.toFloat()) else SizeF(maxW.toFloat(), minH.toFloat())
    }
}
