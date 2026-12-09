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

enum class SyncProblem { NONE, AUTH_REQUIRED, NETWORK, SERVER }

data class AccountState(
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
        )
    }

    // ---- Account & sync status ---------------------------------------------------------------

    val account: Flow<AccountState> = store.data.map { p ->
        AccountState(
            connected = p[K.connected] ?: false,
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
