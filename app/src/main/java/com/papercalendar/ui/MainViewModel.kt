package com.papercalendar.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.papercalendar.data.JournalStats
import com.papercalendar.data.google.GoogleAuth
import com.papercalendar.data.settings.AccountState
import com.papercalendar.data.settings.SettingsRepository
import com.papercalendar.graph
import com.papercalendar.journal.JournalPdf
import com.papercalendar.journal.ReminderScheduler
import com.papercalendar.model.CalendarInfo
import com.papercalendar.model.CalendarSource
import com.papercalendar.model.WidgetStyle
import com.papercalendar.render.RenderSpec
import com.papercalendar.render.SizeClass
import com.papercalendar.sync.SyncWorker
import com.papercalendar.widget.WidgetContent
import com.papercalendar.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph

    val style: StateFlow<WidgetStyle> = graph.settings.style.stateIn(viewModelScope, SharingStarted.Eagerly, WidgetStyle())
    val account: StateFlow<AccountState> = graph.settings.account.stateIn(viewModelScope, SharingStarted.Eagerly, AccountState())
    val calendars: StateFlow<List<CalendarInfo>> = graph.events.calendars.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val journalStats: StateFlow<JournalStats> = graph.journal.stats().stateIn(viewModelScope, SharingStarted.Eagerly, JournalStats(0, 0, false))
    val reminder: StateFlow<SettingsRepository.Reminder> =
        graph.settings.reminder.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.Reminder())

    val previewSize = MutableStateFlow(SizeClass.MEDIUM)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    /** Consent screens the Activity has to launch. */
    private val consent = Channel<PendingIntent>(Channel.BUFFERED)
    val consentRequests = consent.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val preview: StateFlow<Bitmap?> = combine(style, previewSize, account, calendars, journalStats) { s, size, _, _, _ -> s to size }
        .debounce(60)
        .mapLatest { (s, size) -> renderPreview(s, size) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private suspend fun renderPreview(style: WidgetStyle, size: SizeClass): Bitmap = withContext(Dispatchers.Default) {
        val ctx = getApplication<Application>()
        val dm = ctx.resources.displayMetrics
        val (w, h) = when (size) {
            SizeClass.SMALL -> 180f to 185f
            SizeClass.MEDIUM -> 300f to 330f
            SizeClass.LARGE -> 300f to 500f
        }
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val content = WidgetContent.load(ctx, graph.events, month, today, graph.journal)
        graph.renderer.render(
            RenderSpec(
                widthPx = (w * dm.density).toInt(), heightPx = (h * dm.density).toInt(), density = dm.density,
                sizeClass = size, month = month, today = today, style = style,
                eventCounts = content.eventCounts, agenda = content.agenda,
                journal = content.journal, memory = content.memory,
                note = if (calendarReady()) null else "Connect your calendar",
            )
        ).bitmap
    }

    private fun calendarReady(): Boolean = account.value.let {
        if (it.source == CalendarSource.DEVICE) graph.device.hasPermission() else it.connected
    }

    fun updateStyle(transform: (WidgetStyle) -> WidgetStyle) = viewModelScope.launch {
        graph.settings.updateStyle(transform)
        WidgetUpdater.updateAll(getApplication())
    }

    // ---- Calendar source ---------------------------------------------------------------------

    fun setSource(source: CalendarSource) = viewModelScope.launch {
        if (source == account.value.source) return@launch
        graph.settings.setSource(source)
        graph.events.clear()
        if (source == CalendarSource.DEVICE && graph.device.hasPermission()) onCalendarPermission(true)
        WidgetUpdater.updateAll(getApplication())
    }

    fun onCalendarPermission(granted: Boolean) = viewModelScope.launch {
        graph.settings.setDevicePermission(granted)
        if (granted) {
            SyncWorker.schedulePeriodic(getApplication())
            SyncWorker.watchPhoneCalendars(getApplication())
            SyncWorker.syncNow(getApplication())
        } else {
            message.value = "Calendar access is off – you can still journal."
        }
        WidgetUpdater.updateAll(getApplication())
    }

    /** The user may grant or revoke access in system settings while we're in the background. */
    fun refreshPermission() {
        val a = account.value
        if (a.source != CalendarSource.DEVICE) return
        val granted = graph.device.hasPermission()
        if (granted != a.connected) onCalendarPermission(granted)
    }

    // ---- Google ------------------------------------------------------------------------------

    fun connect() = viewModelScope.launch {
        busy.value = true
        handle(graph.auth.authorize())
        busy.value = false
    }

    fun onConsentResult(data: Intent?) = viewModelScope.launch {
        handle(graph.auth.completeConsent(data))
    }

    private suspend fun handle(outcome: GoogleAuth.Outcome) {
        when (outcome) {
            is GoogleAuth.Outcome.Authorized -> {
                graph.settings.setConnected(outcome.email)
                SyncWorker.schedulePeriodic(getApplication())
                SyncWorker.syncNow(getApplication(), needsNetwork = true)
                message.value = "Connected – fetching your calendars…"
            }
            is GoogleAuth.Outcome.NeedsConsent -> consent.send(outcome.pendingIntent)
            is GoogleAuth.Outcome.Failed -> message.value = friendlyGoogleError(outcome.error)
        }
    }

    private fun friendlyGoogleError(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            "UNREGISTERED_ON_API_CONSOLE" in m ->
                "This build isn't registered with Google yet (see the README's Google Cloud steps). " +
                    "Tip: \"Phone calendars\" shows Google Calendar events without any setup."
            "NETWORK" in m.uppercase() -> "No connection – try again when you're online."
            "CANCEL" in m.uppercase() -> "Sign-in cancelled."
            else -> "Couldn't reach Google: ${m.ifBlank { "unknown error" }}"
        }
    }

    fun refresh() {
        SyncWorker.syncNow(getApplication(), needsNetwork = account.value.source == CalendarSource.GOOGLE)
        message.value = "Refreshing…"
    }

    fun disconnect() = viewModelScope.launch {
        busy.value = true
        graph.auth.revoke()
        SyncWorker.cancelAll(getApplication())
        graph.events.clear()
        graph.settings.setDisconnected()
        WidgetUpdater.updateAll(getApplication())
        busy.value = false
        message.value = "Disconnected"
    }

    fun setCalendarSelected(id: String, selected: Boolean) = viewModelScope.launch {
        graph.events.setCalendarSelected(id, selected)
        if (selected) SyncWorker.syncNow(getApplication(), needsNetwork = account.value.source == CalendarSource.GOOGLE)
        WidgetUpdater.updateAll(getApplication())
    }

    // ---- Journal -----------------------------------------------------------------------------

    fun setReminder(enabled: Boolean, minuteOfDay: Int = reminder.value.minuteOfDay) = viewModelScope.launch {
        graph.settings.setReminder(enabled, minuteOfDay)
        ReminderScheduler.schedule(getApplication())
    }

    fun exportPdf(uri: Uri) = viewModelScope.launch {
        busy.value = true
        val ctx = getApplication<Application>()
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val entries = graph.journal.all()
                if (entries.isEmpty()) return@runCatching 0
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    JournalPdf(ctx, style.value).write(entries, out)
                } ?: error("Couldn't open the file")
                entries.size
            }
        }
        busy.value = false
        message.value = result.fold(
            onSuccess = { n -> if (n == 0) "Nothing to export yet – write your first page." else "Saved $n pages as a PDF." },
            onFailure = { "Export failed: ${it.message}" },
        )
    }
}
