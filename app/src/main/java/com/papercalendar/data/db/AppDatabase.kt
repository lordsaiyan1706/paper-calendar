package com.papercalendar.data.db

import android.content.Context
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

@Database(entities = [CalendarEntity::class, EventEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calendars(): CalendarDao
    abstract fun events(): EventDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "paper_calendar.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
