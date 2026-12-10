package com.papercalendar.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.papercalendar.data.db.CalendarEntity
import com.papercalendar.data.db.EventEntity
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Reads the calendars Android already keeps on the phone (Google Calendar, Samsung, Outlook, …)
 * through CalendarContract. Needs only the READ_CALENDAR permission – no sign-in, no OAuth
 * verification, and it works offline.
 */
class DeviceCalendarSource(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(existing: Map<String, CalendarEntity>): List<CalendarEntity> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.OWNER_ACCOUNT,
        )
        val out = ArrayList<CalendarEntity>()
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = ID_PREFIX + c.getLong(0)
                val visible = c.getInt(3) == 1
                val primary = !c.isNull(4) && c.getString(4) == c.getString(5)
                out += CalendarEntity(
                    id = id,
                    name = c.getString(1) ?: "Calendar",
                    colorHex = String.format("#%06X", 0xFFFFFF and c.getInt(2)),
                    selected = existing[id]?.selected ?: visible,
                    primary = primary,
                )
            }
        }
        return out
    }

    /** Expanded instances (recurring events included) for the given calendars in [fromMillis, toMillis). */
    fun events(calendarIds: Set<String>, fromMillis: Long, toMillis: Long, zone: ZoneId): List<EventEntity> {
        if (calendarIds.isEmpty()) return emptyList()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DISPLAY_COLOR,
        )
        val out = ArrayList<EventEntity>()
        CalendarContract.Instances.query(context.contentResolver, projection, fromMillis, toMillis)?.use { c ->
            while (c.moveToNext()) {
                val calId = ID_PREFIX + c.getLong(1)
                if (calId !in calendarIds) continue
                val eventId = c.getLong(0)
                val begin = c.getLong(3)
                val end = if (c.isNull(4)) begin else c.getLong(4)
                val allDay = c.getInt(5) == 1
                var startMillis = begin
                var endMillis = end
                var startDay: Long? = null
                var endDay: Long? = null
                if (allDay) {
                    // All-day instances are stored at UTC midnight.
                    val sd = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                    val ed = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate() // exclusive
                    startMillis = sd.atStartOfDay(zone).toInstant().toEpochMilli()
                    endMillis = ed.atStartOfDay(zone).toInstant().toEpochMilli()
                    startDay = sd.toEpochDay()
                    endDay = ed.minusDays(1).coerceAtLeast(sd).toEpochDay()
                }
                out += EventEntity(
                    key = "$calId/$eventId@$begin",
                    eventId = eventId.toString(),
                    calendarId = calId,
                    title = c.getString(2)?.takeIf { it.isNotBlank() } ?: "(No title)",
                    startMillis = startMillis,
                    endMillis = maxOf(endMillis, startMillis + 1),
                    allDay = allDay,
                    startEpochDay = startDay,
                    endEpochDayInclusive = endDay,
                    location = c.getString(6),
                    htmlLink = "content://com.android.calendar/events/$eventId",
                    colorHex = if (c.isNull(7)) null else String.format("#%06X", 0xFFFFFF and c.getInt(7)),
                )
            }
        }
        return out
    }

    companion object {
        const val ID_PREFIX = "device:"
    }
}
