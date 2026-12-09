package com.papercalendar.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.papercalendar.data.google.GoogleAuth
import com.papercalendar.data.settings.AccountState
import com.papercalendar.graph
import com.papercalendar.model.CalendarInfo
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
import java.time.LocalDate
import java.time.YearMonth

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph

    val style: StateFlow<WidgetStyle> = graph.settings.style.stateIn(viewModelScope, SharingStarted.Eagerly, WidgetStyle())
    val account: StateFlow<AccountState> = graph.settings.account.stateIn(viewModelScope, SharingStarted.Eagerly, AccountState())
    val calendars: StateFlow<List<CalendarInfo>> = graph.events.calendars.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val previewSize = MutableStateFlow(SizeClass.MEDIUM)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    /** Consent screens the Activity has to launch. */
    private val consent = Channel<PendingIntent>(Channel.BUFFERED)
    val consentRequests = consent.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val preview: StateFlow<Bitmap?> = combine(style, previewSize, account, calendars) { s, size, _, _ -> s to size }
        .debounce(60)
        .mapLatest { (s, size) -> renderPreview(s, size) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private suspend fun renderPreview(style: WidgetStyle, size: SizeClass): Bitmap = kotlinx.coroutines.withContext(Dispatchers.Default) {
        val ctx = getApplication<Application>()
        val dm = ctx.resources.displayMetrics
        val (w, h) = when (size) {
            SizeClass.SMALL -> 180f to 185f
            SizeClass.MEDIUM -> 300f to 330f
            SizeClass.LARGE -> 300f to 480f
        }
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val content = WidgetContent.load(ctx, graph.events, month, today)
        val connected = account.value.connected
        graph.renderer.render(
            RenderSpec(
                widthPx = (w * dm.density).toInt(), heightPx = (h * dm.density).toInt(), density = dm.density,
                sizeClass = size, month = month, today = today, style = style,
                eventCounts = content.eventCounts, agenda = content.agenda,
                note = if (connected) null else "Connect your calendar",
            )
        ).bitmap
    }

    fun updateStyle(transform: (WidgetStyle) -> WidgetStyle) = viewModelScope.launch {
        graph.settings.updateStyle(transform)
        WidgetUpdater.updateAll(getApplication())
    }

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
                SyncWorker.syncNow(getApplication())
                message.value = "Connected – fetching your calendars…"
            }
            is GoogleAuth.Outcome.NeedsConsent -> consent.send(outcome.pendingIntent)
            is GoogleAuth.Outcome.Failed -> message.value =
                "Couldn't reach Google: ${outcome.error.message ?: "unknown error"}"
        }
    }

    fun refresh() {
        SyncWorker.syncNow(getApplication())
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
        if (selected) SyncWorker.syncNow(getApplication())
        WidgetUpdater.updateAll(getApplication())
    }
}
