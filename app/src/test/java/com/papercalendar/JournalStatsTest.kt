package com.papercalendar

import com.papercalendar.data.JournalRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JournalStatsTest {
    private val today = LocalDate.of(2026, 12, 10)
    private fun days(vararg offsets: Long) = offsets.map { today.minusDays(it) }.toSet()

    @Test fun `streak includes today`() {
        val s = JournalRepository.computeStats(days(0, 1, 2, 4), today)
        assertEquals(3, s.streak); assertEquals(4, s.total); assertTrue(s.writtenToday)
    }

    @Test fun `streak is not broken before today's page is written`() {
        val s = JournalRepository.computeStats(days(1, 2, 3), today)
        assertEquals(3, s.streak); assertFalse(s.writtenToday)
    }

    @Test fun `a missed day ends the streak`() {
        assertEquals(0, JournalRepository.computeStats(days(2, 3), today).streak)
        assertEquals(0, JournalRepository.computeStats(emptySet(), today).streak)
    }
}
