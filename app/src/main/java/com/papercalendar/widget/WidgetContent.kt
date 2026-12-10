package com.papercalendar.widget

import android.text.format.DateFormat
import android.content.Context
import com.papercalendar.data.EventRepository
import com.papercalendar.data.JournalRepository
import com.papercalendar.model.Memory
import com.papercalendar.model.Mood
import com.papercalendar.model.CalendarEvent
import com.papercalendar.render.AgendaLine
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The event-derived content of one widget frame: per-day counts for the grid and agenda lines. */
class WidgetContent(
    val eventCounts: Map<LocalDate, Int>,
    val agenda: List<AgendaLine>,
    val agendaEvents: List<CalendarEvent>,
    val journal: Map<LocalDate, Mood?> = emptyMap(),
    val memory: Memory? = null,
) {
    companion object {
        suspend fun load(
            context: Context, repo: EventRepository, month: YearMonth, today: LocalDate,
            journal: JournalRepository? = null,
        ): WidgetContent {
            val zone = ZoneId.systemDefault()
            // Grid spans up to a week either side of the month.
            val gridFrom = month.atDay(1).minusDays(7)
            val gridTo = month.atEndOfMonth().plusDays(7)
            val events = repo.eventsBetween(gridFrom, gridTo.plusDays(1), zone)
            val counts = HashMap<LocalDate, Int>()
            for (e in events) for (d in EventRepository.daysOf(e, gridFrom, gridTo, zone)) counts[d] = (counts[d] ?: 0) + 1

            // Agenda: from today when looking at the current month, otherwise from the 1st.
            val agendaFrom = if (YearMonth.from(today) == month) today else month.atDay(1)
            val upcoming = repo.eventsBetween(agendaFrom, agendaFrom.plusDays(45), zone)
                .map { it to (EventRepository.daysOf(it, agendaFrom, agendaFrom.plusDays(45), zone).firstOrNull() ?: agendaFrom) }
                .sortedWith(compareBy({ it.second }, { !it.first.allDay }, { it.first.start }))
                .take(6)
            val timeFormat = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
            val lines = upcoming.map { (e, day) ->
                val time = when {
                    e.allDay -> "All day"
                    e.start.atZone(zone).toLocalDate() < day -> "Cont."
                    else -> e.start.atZone(zone).format(timeFormat)
                }
                AgendaLine(day, e.title, time)
            }
            return WidgetContent(
                counts, lines, upcoming.map { it.first },
                journal = journal?.marks(gridFrom, gridTo).orEmpty(),
                memory = journal?.memory(today),
            )
        }
    }
}
