package com.papercalendar.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.papercalendar.model.CalendarSource
import com.papercalendar.model.EventMarker
import com.papercalendar.model.HeadingFont
import com.papercalendar.model.NumeralFont
import com.papercalendar.model.PaperStyle
import com.papercalendar.model.ScriptFont
import com.papercalendar.model.SealColor
import com.papercalendar.model.TodayMarking
import com.papercalendar.model.WidgetStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "paper_calendar")

enum class SyncProblem { NONE, AUTH_REQUIRED, NETWORK, SERVER, PERMISSION_REQUIRED }

data class AccountState(
    /** Where events come from. Phone calendars need no sign-in and include Google Calendar if it syncs to the phone. */
    val source: CalendarSource = CalendarSource.DEVICE,
    /** Google: signed in. Phone: calendar permission granted (refreshed by the app). */
    val connected: Boolean = false,
    val email: String? = null,
    val lastSyncMillis: Long = 0L,
    val problem: SyncProblem = SyncProblem.NONE,
    /** Inclusive month range currently held in the cache. */
    val syncedFrom: YearMonth? = null,
    val syncedTo: YearMonth? = null,
)

class SettingsRepository(private val context: Context) {
    private val store get() = context.dataStore

    private object K {
        val paper = stringPreferencesKey("paper")
        val heading = stringPreferencesKey("heading_font")
        val script = stringPreferencesKey("script_font")
        val numerals = stringPreferencesKey("numeral_font")
        val seal = stringPreferencesKey("seal")
        val today = stringPreferencesKey("today_marking")
        val marker = stringPreferencesKey("event_marker")
        val showScript = booleanPreferencesKey("show_script")
        val showYear = booleanPreferencesKey("show_year")
        val showIndicators = booleanPreferencesKey("show_indicators")
        val showAgenda = booleanPreferencesKey("show_agenda")
        val texture = floatPreferencesKey("texture")

        val showJournalMarks = booleanPreferencesKey("show_journal_marks")
        val showMemories = booleanPreferencesKey("show_memories")
        val source = stringPreferencesKey("calendar_source")
        val devicePermission = booleanPreferencesKey("device_permission")
        val reminderOn = booleanPreferencesKey("reminder_on")
        val reminderMinutes = intPreferencesKey("reminder_minutes")
        val connected = booleanPreferencesKey("connected")
        val email = stringPreferencesKey("email")
        val lastSync = longPreferencesKey("last_sync")
        val problem = stringPreferencesKey("problem")
        val syncedFrom = stringPreferencesKey("synced_from")
        val syncedTo = stringPreferencesKey("synced_to")

        fun widgetMonth(id: Int) = stringPreferencesKey("widget_${id}_month")
        fun widgetNavDay(id: Int) = longPreferencesKey("widget_${id}_nav_day")
        fun widgetFlavor(id: Int) = intPreferencesKey("widget_${id}_flavor")
    }

    private inline fun <reified T : Enum<T>> Preferences.enum(key: Preferences.Key<String>, default: T): T =
        this[key]?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default

    val style: Flow<WidgetStyle> = store.data.map { p ->
        val d = WidgetStyle()
        WidgetStyle(
            paper = p.enum(K.paper, d.paper),
            headingFont = p.enum(K.heading, d.headingFont),
            scriptFont = p.enum(K.script, d.scriptFont),
            numeralFont = p.enum(K.numerals, d.numeralFont),
            seal = p.enum(K.seal, d.seal),
            todayMarking = p.enum(K.today, d.todayMarking),
            eventMarker = p.enum(K.marker, d.eventMarker),
            showScript = p[K.showScript] ?: d.showScript,
            showYear = p[K.showYear] ?: d.showYear,
            showEventIndicators = p[K.showIndicators] ?: d.showEventIndicators,
            showAgenda = p[K.showAgenda] ?: d.showAgenda,
            showJournalMarks = p[K.showJournalMarks] ?: d.showJournalMarks,
            showMemories = p[K.showMemories] ?: d.showMemories,
            textureIntensity = p[K.texture] ?: d.textureIntensity,
        )
    }

    suspend fun currentStyle(): WidgetStyle = style.first()

    suspend fun updateStyle(transform: (WidgetStyle) -> WidgetStyle) {
        store.edit { p ->
            val s = transform(currentStyleFrom(p))
            p[K.paper] = s.paper.name
            p[K.heading] = s.headingFont.name
            p[K.script] = s.scriptFont.name
            p[K.numerals] = s.numeralFont.name
            p[K.seal] = s.seal.name
            p[K.today] = s.todayMarking.name
            p[K.marker] = s.eventMarker.name
            p[K.showScript] = s.showScript
            p[K.showYear] = s.showYear
            p[K.showIndicators] = s.showEventIndicators
            p[K.showAgenda] = s.showAgenda
            p[K.showJournalMarks] = s.showJournalMarks
            p[K.showMemories] = s.showMemories
            p[K.texture] = s.textureIntensity.coerceIn(0f, 1f)
        }
    }

    private fun currentStyleFrom(p: Preferences): WidgetStyle {
        val d = WidgetStyle()
        return WidgetStyle(
            paper = p.enum(K.paper, d.paper), headingFont = p.enum(K.heading, d.headingFont),
            scriptFont = p.enum(K.script, d.scriptFont), numeralFont = p.enum(K.numerals, d.numeralFont),
            seal = p.enum(K.seal, d.seal), todayMarking = p.enum(K.today, d.todayMarking),
            eventMarker = p.enum(K.marker, d.eventMarker), showScript = p[K.showScript] ?: d.showScript,
            showYear = p[K.showYear] ?: d.showYear, showEventIndicators = p[K.showIndicators] ?: d.showEventIndicators,
            showAgenda = p[K.showAgenda] ?: d.showAgenda, textureIntensity = p[K.texture] ?: d.textureIntensity,
            showJournalMarks = p[K.showJournalMarks] ?: d.showJournalMarks, showMemories = p[K.showMemories] ?: d.showMemories,
        )
    }

    // ---- Account & sync status ---------------------------------------------------------------

    val account: Flow<AccountState> = store.data.map { p ->
        val source = p.enum(K.source, CalendarSource.DEVICE)
        AccountState(
            source = source,
            connected = if (source == CalendarSource.DEVICE) p[K.devicePermission] ?: false else p[K.connected] ?: false,
            email = p[K.email],
            lastSyncMillis = p[K.lastSync] ?: 0L,
            problem = p.enum(K.problem, SyncProblem.NONE),
            syncedFrom = p[K.syncedFrom]?.let(YearMonth::parse),
            syncedTo = p[K.syncedTo]?.let(YearMonth::parse),
        )
    }

    suspend fun currentAccount(): AccountState = account.first()

    suspend fun setConnected(email: String?) = store.edit { p ->
        p[K.connected] = true
        if (email != null) p[K.email] = email
        p[K.problem] = SyncProblem.NONE.name
    }

    suspend fun setSource(source: CalendarSource) = store.edit { p ->
        p[K.source] = source.name
        p.remove(K.lastSync); p.remove(K.syncedFrom); p.remove(K.syncedTo)
        p[K.problem] = SyncProblem.NONE.name
    }

    suspend fun setDevicePermission(granted: Boolean) = store.edit { p ->
        p[K.devicePermission] = granted
        if (granted && p[K.problem] == SyncProblem.PERMISSION_REQUIRED.name) p[K.problem] = SyncProblem.NONE.name
    }

    // ---- Evening reminder ------------------------------------------------------------------------

    data class Reminder(val enabled: Boolean = false, val minuteOfDay: Int = 21 * 60)

    val reminder: Flow<Reminder> = store.data.map { p ->
        Reminder(p[K.reminderOn] ?: false, p[K.reminderMinutes] ?: 21 * 60)
    }

    suspend fun currentReminder(): Reminder = reminder.first()

    suspend fun setReminder(enabled: Boolean, minuteOfDay: Int) = store.edit { p ->
        p[K.reminderOn] = enabled; p[K.reminderMinutes] = minuteOfDay
    }

    suspend fun setDisconnected() = store.edit { p ->
        p[K.connected] = false
        p.remove(K.email); p.remove(K.lastSync); p.remove(K.syncedFrom); p.remove(K.syncedTo)
        p[K.problem] = SyncProblem.NONE.name
    }

    suspend fun setSyncResult(problem: SyncProblem, from: YearMonth? = null, to: YearMonth? = null) = store.edit { p ->
        p[K.problem] = problem.name
        if (problem == SyncProblem.NONE) {
            p[K.lastSync] = System.currentTimeMillis()
            if (from != null && to != null) {
                p[K.syncedFrom] = from.toString(); p[K.syncedTo] = to.toString()
            }
        }
    }

    // ---- Per-widget navigation -----------------------------------------------------------------

    /** The month a widget shows. Navigation is forgotten when the day changes, so the widget returns to "now". */
    suspend fun widgetMonth(id: Int, today: LocalDate): YearMonth {
        val p = store.data.first()
        val navDay = p[K.widgetNavDay(id)]
        val month = p[K.widgetMonth(id)]?.let(YearMonth::parse)
        return if (month != null && navDay == today.toEpochDay()) month else YearMonth.from(today)
    }

    suspend fun setWidgetMonth(id: Int, month: YearMonth, today: LocalDate) = store.edit { p ->
        p[K.widgetMonth(id)] = month.toString()
        p[K.widgetNavDay(id)] = today.toEpochDay()
    }

    suspend fun clearWidget(id: Int) = store.edit { p ->
        p.remove(K.widgetMonth(id)); p.remove(K.widgetNavDay(id)); p.remove(K.widgetFlavor(id))
    }
}
