package com.papercalendar.data

import com.papercalendar.data.db.JournalDao
import com.papercalendar.data.db.JournalEntity
import com.papercalendar.model.JournalEntry
import com.papercalendar.model.Memory
import com.papercalendar.model.Mood
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class JournalStats(val streak: Int, val total: Int, val writtenToday: Boolean)

class JournalRepository(private val dao: JournalDao) {

    suspend fun get(date: LocalDate): JournalEntry =
        dao.get(date.toEpochDay())?.toModel() ?: JournalEntry.empty(date)

    fun observe(date: LocalDate): Flow<JournalEntry> =
        dao.observe(date.toEpochDay()).map { it?.toModel() ?: JournalEntry.empty(date) }

    suspend fun save(entry: JournalEntry) {
        if (entry.isEmpty) {
            dao.delete(entry.date.toEpochDay()); return
        }
        val lines = (entry.gratitude + List(JournalEntry.LINES) { "" }).take(JournalEntry.LINES).map { it.trimEnd() }
        dao.upsert(
            JournalEntity(
                epochDay = entry.date.toEpochDay(),
                gratitude1 = lines[0], gratitude2 = lines[1], gratitude3 = lines[2],
                mood = entry.mood?.name, updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** Days with a page in [from]..[to]; the value is the mood stamped that day, if any. */
    suspend fun marks(from: LocalDate, to: LocalDate): Map<LocalDate, Mood?> =
        dao.between(from.toEpochDay(), to.toEpochDay())
            .map { it.toModel() }
            .filter { !it.isEmpty }
            .associate { it.date to it.mood }

    suspend fun all(): List<JournalEntry> = dao.all().map { it.toModel() }.filter { !it.isEmpty }

    fun stats(today: () -> LocalDate = LocalDate::now): Flow<JournalStats> =
        dao.observeGratitudeDays().map { days -> computeStats(days.map(LocalDate::ofEpochDay).toSet(), today()) }

    /** A page from a year, a month or a week ago (in that order of preference). */
    suspend fun memory(today: LocalDate): Memory? {
        val candidates = listOf(
            today.minusYears(1) to "A year ago",
            today.minusMonths(1) to "A month ago",
            today.minusWeeks(1) to "A week ago",
        )
        for ((date, label) in candidates) {
            val text = dao.get(date.toEpochDay())?.toModel()?.gratitude?.firstOrNull { it.isNotBlank() }
            if (text != null) return Memory(date, label, text)
        }
        return null
    }

    companion object {
        /**
         * The streak counts consecutive days with gratitude written, ending today – or ending
         * yesterday, so the streak doesn't look broken in the morning before today's page exists.
         */
        fun computeStats(days: Set<LocalDate>, today: LocalDate): JournalStats {
            val writtenToday = today in days
            var d = if (writtenToday) today else today.minusDays(1)
            var streak = 0
            while (d in days) { streak++; d = d.minusDays(1) }
            return JournalStats(streak, days.size, writtenToday)
        }
    }
}

private fun JournalEntity.toModel() = JournalEntry(
    date = LocalDate.ofEpochDay(epochDay),
    gratitude = listOf(gratitude1, gratitude2, gratitude3),
    mood = mood?.let { m -> Mood.entries.firstOrNull { it.name == m } },
)
