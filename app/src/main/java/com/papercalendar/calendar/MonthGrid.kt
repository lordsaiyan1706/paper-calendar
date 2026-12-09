package com.papercalendar.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class DayCell(val date: LocalDate, val inMonth: Boolean)

/**
 * The printed month: a Monday-to-Sunday grid with only as many rows as the month needs
 * (four to six). Cells before the 1st and after the last day carry the neighbouring months'
 * dates so they can be printed faintly, as on real stationery.
 */
class MonthGrid(val month: YearMonth, val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY) {

    /** Number of blank-ish cells before the 1st. */
    val leadingDays: Int =
        (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7

    val rows: Int = (leadingDays + month.lengthOfMonth() + 6) / 7

    val cells: List<DayCell> = run {
        val first = month.atDay(1).minusDays(leadingDays.toLong())
        List(rows * 7) { i ->
            val date = first.plusDays(i.toLong())
            DayCell(date, YearMonth.from(date) == month)
        }
    }

    /** Weekday initials in display order, e.g. M T W T F S S. */
    val weekdayOrder: List<DayOfWeek> = List(7) { firstDayOfWeek.plus(it.toLong()) }

    fun cellAt(row: Int, col: Int): DayCell = cells[row * 7 + col]
}
