package com.papercalendar

import com.papercalendar.calendar.MonthGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class MonthGridTest {

    @Test fun `september 2024 matches the reference card`() {
        // The reference image: September starting on a Sunday, 30 on its own in the last row.
        val g = MonthGrid(YearMonth.of(2024, 9))
        assertEquals(6, g.leadingDays)
        assertEquals(6, g.rows)
        assertEquals(LocalDate.of(2024, 9, 1), g.cellAt(0, 6).date)
        assertEquals(LocalDate.of(2024, 9, 30), g.cellAt(5, 0).date)
        assertFalse(g.cellAt(0, 0).inMonth)
        assertFalse(g.cellAt(5, 1).inMonth)
    }

    @Test fun `weeks run monday to sunday`() {
        val g = MonthGrid(YearMonth.of(2026, 12))
        assertEquals(DayOfWeek.MONDAY, g.weekdayOrder.first())
        assertEquals(DayOfWeek.SUNDAY, g.weekdayOrder.last())
        for (r in 0 until g.rows) {
            assertEquals(DayOfWeek.MONDAY, g.cellAt(r, 0).date.dayOfWeek)
            assertEquals(DayOfWeek.SUNDAY, g.cellAt(r, 6).date.dayOfWeek)
        }
    }

    @Test fun `four-row february exists`() {
        // February 2027 starts on a Monday and has 28 days.
        val g = MonthGrid(YearMonth.of(2027, 2))
        assertEquals(0, g.leadingDays)
        assertEquals(4, g.rows)
        assertTrue(g.cells.all { it.inMonth })
    }

    @Test fun `leap years have 29 february days`() {
        for ((year, days) in listOf(2024 to 29, 2025 to 28, 2000 to 29, 2100 to 28)) {
            val g = MonthGrid(YearMonth.of(year, 2))
            assertEquals("Feb $year", days, g.cells.count { it.inMonth })
        }
    }

    @Test fun `every month of a century is laid out correctly`() {
        var m = YearMonth.of(2000, 1)
        while (m <= YearMonth.of(2099, 12)) {
            val g = MonthGrid(m)
            val inMonth = g.cells.filter { it.inMonth }.map { it.date }
            assertEquals(m.lengthOfMonth(), inMonth.size)
            assertEquals(m.atDay(1), inMonth.first())
            assertEquals(m.atEndOfMonth(), inMonth.last())
            assertTrue(g.rows in 4..6)
            // Consecutive days, no gaps.
            g.cells.zipWithNext().forEach { (a, b) -> assertEquals(a.date.plusDays(1), b.date) }
            // No row made entirely of neighbouring-month dates.
            for (r in 0 until g.rows) assertTrue((0 until 7).any { g.cellAt(r, it).inMonth })
            m = m.plusMonths(1)
        }
    }
}
