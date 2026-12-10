package com.papercalendar.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.papercalendar.model.CalendarEvent
import com.papercalendar.model.CalendarInfo
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "calendars")
data class CalendarEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: String?,
    val selected: Boolean,
    val primary: Boolean,
) {
    fun toModel() = CalendarInfo(id, name, colorHex, selected, primary)
}

@Entity(tableName = "events")
data class EventEntity(
    /** calendarId + "/" + eventId – Google event ids are only unique within a calendar. */
    @PrimaryKey val key: String,
    val eventId: String,
    val calendarId: String,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val startEpochDay: Long?,
    val endEpochDayInclusive: Long?,
    val location: String?,
    val htmlLink: String?,
    val colorHex: String?,
) {
    fun toModel() = CalendarEvent(
        id = eventId, calendarId = calendarId, title = title,
        start = Instant.ofEpochMilli(startMillis), end = Instant.ofEpochMilli(endMillis), allDay = allDay,
        startDate = startEpochDay?.let(LocalDate::ofEpochDay), endDateInclusive = endEpochDayInclusive?.let(LocalDate::ofEpochDay),
        location = location, htmlLink = htmlLink, colorHex = colorHex,
    )
}

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendars ORDER BY `primary` DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CalendarEntity>>

    @Query("SELECT * FROM calendars")
    suspend fun all(): List<CalendarEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<CalendarEntity>)

    @Query("DELETE FROM calendars WHERE id NOT IN (:keep)")
    suspend fun deleteOthers(keep: List<String>)

    @Query("UPDATE calendars SET selected = :selected WHERE id = :id")
    suspend fun setSelected(id: String, selected: Boolean)

    @Query("DELETE FROM calendars")
    suspend fun clear()
}

@Dao
interface EventDao {
    @Query(
        """SELECT e.* FROM events e JOIN calendars c ON c.id = e.calendarId
           WHERE c.selected = 1 AND e.startMillis < :toMillis AND e.endMillis > :fromMillis
           ORDER BY e.allDay DESC, e.startMillis, e.title"""
    )
    suspend fun between(fromMillis: Long, toMillis: Long): List<EventEntity>

    @Query("DELETE FROM events WHERE calendarId = :calendarId AND startMillis < :toMillis AND endMillis > :fromMillis")
    suspend fun deleteRange(calendarId: String, fromMillis: Long, toMillis: Long)

    @Query("DELETE FROM events WHERE calendarId NOT IN (:keep)")
    suspend fun deleteCalendarsExcept(keep: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(items: List<EventEntity>)

    @Transaction
    suspend fun replaceRange(calendarId: String, fromMillis: Long, toMillis: Long, items: List<EventEntity>) {
        deleteRange(calendarId, fromMillis, toMillis)
        insert(items)
    }

    @Query("DELETE FROM events")
    suspend fun clear()
}

/** One journal page per day. Stays on the device – it is never synced anywhere. */
@Entity(tableName = "journal")
data class JournalEntity(
    @PrimaryKey val epochDay: Long,
    val gratitude1: String,
    val gratitude2: String,
    val gratitude3: String,
    /** Mood enum name, or null. */
    val mood: String?,
    val updatedAt: Long,
)

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal WHERE epochDay = :day")
    suspend fun get(day: Long): JournalEntity?

    @Query("SELECT * FROM journal WHERE epochDay = :day")
    fun observe(day: Long): Flow<JournalEntity?>

    @Query("SELECT * FROM journal WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    suspend fun between(from: Long, to: Long): List<JournalEntity>

    @Query("SELECT * FROM journal ORDER BY epochDay")
    suspend fun all(): List<JournalEntity>

    @Query("SELECT epochDay FROM journal WHERE gratitude1 != '' OR gratitude2 != '' OR gratitude3 != '' ORDER BY epochDay DESC")
    fun observeGratitudeDays(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: JournalEntity)

    @Query("DELETE FROM journal WHERE epochDay = :day")
    suspend fun delete(day: Long)
}

@Database(
    entities = [CalendarEntity::class, EventEntity::class, JournalEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calendars(): CalendarDao
    abstract fun events(): EventDao
    abstract fun journal(): JournalDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "paper_calendar.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
