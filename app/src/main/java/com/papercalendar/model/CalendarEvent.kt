package com.papercalendar.model

import java.time.Instant
import java.time.LocalDate

/** An event as the widget and the companion app see it, independent of the storage layer. */
data class CalendarEvent(
    val id: String,
    val calendarId: String,
    val title: String,
    val start: Instant,
    val end: Instant,
    val allDay: Boolean,
    /** For all-day events: the inclusive first and last day (Google's end date is exclusive). */
    val startDate: LocalDate?,
    val endDateInclusive: LocalDate?,
    val location: String?,
    val htmlLink: String?,
    val colorHex: String?,
)

data class CalendarInfo(
    val id: String,
    val name: String,
    val colorHex: String?,
    val selected: Boolean,
    val primary: Boolean,
)
