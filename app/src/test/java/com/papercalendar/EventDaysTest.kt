package com.papercalendar

import com.papercalendar.data.EventRepository
import com.papercalendar.model.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class EventDaysTest {
    private val zone = ZoneId.of("Europe/London")

    private fun timed(start: LocalDateTime, end: LocalDateTime) = CalendarEvent(
        "e", "c", "t", start.atZone(zone).toInstant(), end.atZone(zone).toInstant(),
        false, null, null, null, null, null,
    )

    private fun allDay(first: LocalDate, lastInclusive: LocalDate) = CalendarEvent(
        "e", "c", "t", first.atStartOfDay(zone).toInstant(), lastInclusive.plusDays(1).atStartOfDay(zone).toInstant(),
        true, first, lastInclusive, null, null, null,
    )

    private val from = LocalDate.of(2026, 11, 24)
    private val to = LocalDate.of(2027, 1, 6)

    @Test fun `timed event ending at midnight occupies one day`() {
        val e = timed(LocalDateTime.of(2026, 12, 9, 20, 0), LocalDateTime.of(2026, 12, 10, 0, 0))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), EventRepository.daysOf(e, from, to, zone).toList())
    }

    @Test fun `overnight event marks both days`() {
        val e = timed(LocalDateTime.of(2026, 12, 9, 22, 0), LocalDateTime.of(2026, 12, 10, 2, 0))
        assertEquals(2, EventRepository.daysOf(e, from, to, zone).count())
    }

    @Test fun `multi-day all-day event is clipped to the visible range`() {
        val e = allDay(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 10))
        val days = EventRepository.daysOf(e, from, to, zone).toList()
        assertEquals(LocalDate.of(2026, 12, 28), days.first())
        assertEquals(to, days.last())
        assertEquals(10, days.size)
    }
}
