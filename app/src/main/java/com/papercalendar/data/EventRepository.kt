package com.papercalendar.data

import com.papercalendar.data.db.AppDatabase
import com.papercalendar.data.db.CalendarEntity
import com.papercalendar.data.db.EventEntity
import com.papercalendar.data.google.ApiEvent
import com.papercalendar.data.google.CalendarApi
import com.papercalendar.data.google.GoogleAuth
import com.papercalendar.data.google.UnauthorizedException
import com.papercalendar.data.settings.SettingsRepository
import com.papercalendar.data.settings.SyncProblem
import com.papercalendar.model.CalendarEvent
import com.papercalendar.model.CalendarInfo
import com.papercalendar.model.CalendarSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId

class EventRepository(
    private val db: AppDatabase,
    private val device: DeviceCalendarSource,
    private val api: CalendarApi,
    private val auth: GoogleAuth,
    private val settings: SettingsRepository,
) {
    val calendars: Flow<List<CalendarInfo>> = db.calendars().observeAll().map { list -> list.map { it.toModel() } }

    suspend fun setCalendarSelected(id: String, selected: Boolean) = db.calendars().setSelected(id, selected)

    /** Cached events overlapping [from, to) in the device zone, selected calendars only. */
    suspend fun eventsBetween(from: LocalDate, toExclusive: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CalendarEvent> =
        db.events().between(
            from.atStartOfDay(zone).toInstant().toEpochMilli(),
            toExclusive.atStartOfDay(zone).toInstant().toEpochMilli(),
        ).map { it.toModel() }

    suspend fun eventsOn(date: LocalDate): List<CalendarEvent> = eventsBetween(date, date.plusDays(1))

    sealed interface SyncOutcome {
        data object Success : SyncOutcome
        data object NeedsConsent : SyncOutcome
        data class Failed(val retryable: Boolean) : SyncOutcome
        data object NotConnected : SyncOutcome
        data object PermissionRequired : SyncOutcome
    }

    /**
     * Refreshes the calendar list and the events of [from]..[to] (inclusive months) for every
     * selected calendar, replacing that window of the cache. One retry on a rejected token.
     */
    suspend fun sync(from: YearMonth, to: YearMonth, zone: ZoneId = ZoneId.systemDefault()): SyncOutcome =
        when (settings.currentAccount().source) {
            CalendarSource.DEVICE -> syncDevice(from, to, zone)
            CalendarSource.GOOGLE -> syncGoogle(from, to, zone)
        }

    private suspend fun syncDevice(from: YearMonth, to: YearMonth, zone: ZoneId): SyncOutcome {
        if (!device.hasPermission()) {
            settings.setDevicePermission(false)
            settings.setSyncResult(SyncProblem.PERMISSION_REQUIRED)
            return SyncOutcome.PermissionRequired
        }
        settings.setDevicePermission(true)
        withContext(Dispatchers.IO) {
            val existing = db.calendars().all().associateBy { it.id }
            val calendars = device.calendars(existing)
            val ids = calendars.map { it.id }
            db.calendars().upsert(calendars)
            db.calendars().deleteOthers(ids)
            db.events().deleteCalendarsExcept(ids)
            val start = from.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = to.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val selected = calendars.filter { it.selected }.map { it.id }.toSet()
            val events = device.events(selected, start, end, zone).groupBy { it.calendarId }
            for (cal in calendars) db.events().replaceRange(cal.id, start, end, events[cal.id].orEmpty())
        }
        settings.setSyncResult(SyncProblem.NONE, from, to)
        return SyncOutcome.Success
    }

    private suspend fun syncGoogle(from: YearMonth, to: YearMonth, zone: ZoneId): SyncOutcome {
        if (!settings.currentAccount().connected) return SyncOutcome.NotConnected
        var attempt = 0
        while (true) {
            val token = when (val outcome = auth.authorize()) {
                is GoogleAuth.Outcome.Authorized -> {
                    if (outcome.email != null) settings.setConnected(outcome.email)
                    outcome.accessToken
                }
                is GoogleAuth.Outcome.NeedsConsent -> {
                    settings.setSyncResult(SyncProblem.AUTH_REQUIRED); return SyncOutcome.NeedsConsent
                }
                is GoogleAuth.Outcome.Failed -> {
                    settings.setSyncResult(SyncProblem.NETWORK); return SyncOutcome.Failed(retryable = true)
                }
            }
            try {
                syncWithToken(token, from, to, zone)
                settings.setSyncResult(SyncProblem.NONE, from, to)
                return SyncOutcome.Success
            } catch (e: UnauthorizedException) {
                auth.invalidate(token)
                if (++attempt >= 2) {
                    settings.setSyncResult(SyncProblem.AUTH_REQUIRED); return SyncOutcome.NeedsConsent
                }
            } catch (e: IOException) {
                settings.setSyncResult(if (e is com.papercalendar.data.google.ApiException) SyncProblem.SERVER else SyncProblem.NETWORK)
                return SyncOutcome.Failed(retryable = true)
            } catch (e: kotlinx.serialization.SerializationException) {
                settings.setSyncResult(SyncProblem.SERVER); return SyncOutcome.Failed(retryable = false)
            }
        }
    }

    private suspend fun syncWithToken(token: String, from: YearMonth, to: YearMonth, zone: ZoneId) {
        val remote = api.calendars(token).filter { !it.hidden }
        val existing = db.calendars().all().associateBy { it.id }
        val entities = remote.map { c ->
            CalendarEntity(
                id = c.id,
                name = c.summaryOverride ?: c.summary ?: c.id,
                colorHex = c.backgroundColor,
                // Keep the user's choice; new calendars follow their visibility in Google Calendar.
                selected = existing[c.id]?.selected ?: (c.primary || c.selected),
                primary = c.primary,
            )
        }
        db.calendars().upsert(entities)
        val ids = entities.map { it.id }
        db.calendars().deleteOthers(ids)
        db.events().deleteCalendarsExcept(ids)

        val start = from.atDay(1).atStartOfDay(zone).toInstant()
        val end = to.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant()
        for (cal in entities.filter { it.selected }) {
            val events = api.events(token, cal.id, start, end).mapNotNull { it.toEntity(cal, zone) }
            db.events().replaceRange(cal.id, start.toEpochMilli(), end.toEpochMilli(), events)
        }
    }

    suspend fun clear() {
        db.events().clear(); db.calendars().clear()
    }

    private fun ApiEvent.toEntity(cal: CalendarEntity, zone: ZoneId): EventEntity? {
        val s = start ?: return null
        val e = end ?: s
        val allDay = s.date != null
        val startMillis: Long; val endMillis: Long
        var startDay: Long? = null; var endDay: Long? = null
        if (allDay) {
            val sd = LocalDate.parse(s.date)
            val ed = e.date?.let(LocalDate::parse) ?: sd.plusDays(1) // exclusive
            startMillis = sd.atStartOfDay(zone).toInstant().toEpochMilli()
            endMillis = ed.atStartOfDay(zone).toInstant().toEpochMilli()
            startDay = sd.toEpochDay(); endDay = ed.minusDays(1).coerceAtLeast(sd).toEpochDay()
        } else {
            startMillis = s.dateTime?.let { OffsetDateTime.parse(it).toInstant() }?.toEpochMilli() ?: return null
            endMillis = e.dateTime?.let { OffsetDateTime.parse(it).toInstant() }?.toEpochMilli() ?: startMillis
        }
        return EventEntity(
            key = "${cal.id}/$id", eventId = id, calendarId = cal.id,
            title = summary?.takeIf { it.isNotBlank() } ?: "(No title)",
            startMillis = startMillis, endMillis = maxOf(endMillis, startMillis + 1),
            allDay = allDay, startEpochDay = startDay, endEpochDayInclusive = endDay,
            location = location, htmlLink = htmlLink, colorHex = cal.colorHex,
        )
    }

    companion object {
        /** Days touched by an event, clipped to [from]..[to] inclusive. */
        fun daysOf(event: CalendarEvent, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Sequence<LocalDate> {
            val first: LocalDate
            val last: LocalDate
            if (event.allDay && event.startDate != null) {
                first = event.startDate; last = event.endDateInclusive ?: event.startDate
            } else {
                first = event.start.atZone(zone).toLocalDate()
                // An event ending exactly at midnight does not occupy the next day.
                last = Instant.ofEpochMilli(maxOf(event.start.toEpochMilli(), event.end.toEpochMilli() - 1)).atZone(zone).toLocalDate()
            }
            val a = maxOf(first, from); val b = minOf(last, to)
            if (a > b) return emptySequence()
            return generateSequence(a) { it.plusDays(1) }.takeWhile { it <= b }
        }
    }
}
