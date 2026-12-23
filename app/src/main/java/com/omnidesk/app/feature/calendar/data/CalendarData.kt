package com.omnidesk.app.feature.calendar.data

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "calendar_events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String,
    val dateEpochDay: Long,
    val timeHour: Int,     // 0–23, or -1 for all-day
    val timeMinute: Int,
    val reminder: Boolean, // show notification on the day
    val color: Int,        // 0 = default
)

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendar_events WHERE dateEpochDay = :epochDay ORDER BY timeHour, timeMinute")
    fun observeDay(epochDay: Long): Flow<List<EventEntity>>

    @Query("SELECT DISTINCT dateEpochDay FROM calendar_events WHERE dateEpochDay BETWEEN :from AND :to")
    fun daysWithEvents(from: Long, to: Long): Flow<List<Long>>

    @Query("SELECT * FROM calendar_events WHERE dateEpochDay = :epochDay AND reminder = 1")
    suspend fun remindersForDay(epochDay: Long): List<EventEntity>

    @Insert
    suspend fun insert(event: EventEntity): Long

    @Update
    suspend fun update(event: EventEntity)

    @Query("DELETE FROM calendar_events WHERE id = :id")
    suspend fun delete(id: Long)
}
