package com.papercalendar.widget

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import com.papercalendar.model.CalendarEvent
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Deep links into Google Calendar (or whichever calendar app handles the standard intents). */
object CalendarIntents {
    const val GOOGLE_CALENDAR = "com.google.android.calendar"

    private fun preferGoogle(context: Context, intent: Intent): Intent {
        val google = Intent(intent).setPackage(GOOGLE_CALENDAR)
        return if (google.resolveActivity(context.packageManager) != null) google else intent
    }

    /** Opens the calendar app on [date] (09:00 so day/week views scroll to a sensible place). */
    fun openDate(context: Context, date: LocalDate): Intent {
        val millis = date.atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val uri: Uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").let {
            ContentUris.appendId(it, millis)
        }.build()
        return preferGoogle(context, Intent(Intent.ACTION_VIEW, uri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    /** Opens one event. Google's htmlLink is handled by the Google Calendar app (browser as fallback). */
    fun openEvent(context: Context, event: CalendarEvent): Intent {
        val link = event.htmlLink ?: return openDate(context, event.start.atZone(ZoneId.systemDefault()).toLocalDate())
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        if (link.startsWith("content://")) {
            // A phone-calendar event: tell the calendar app which occurrence was tapped.
            intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.allDay)
        }
        return preferGoogle(context, intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun newEvent(context: Context, date: LocalDate): Intent {
        val begin = date.atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return preferGoogle(
            context,
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
