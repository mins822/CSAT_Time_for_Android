package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.routine.WeeklyRoutineItem
import kotlinx.coroutines.flow.Flow

@Dao
interface WeeklyRoutineDao {
    @Query("SELECT * FROM weekly_routine_items ORDER BY dayOfWeek ASC, startHour ASC, startMinute ASC, endHour ASC, endMinute ASC")
    fun getAllRoutines(): Flow<List<WeeklyRoutineItem>>

    @Query("SELECT * FROM weekly_routine_items WHERE dayOfWeek = :dayOfWeek ORDER BY startHour ASC, startMinute ASC, endHour ASC, endMinute ASC")
    fun getRoutinesForDay(dayOfWeek: Int): Flow<List<WeeklyRoutineItem>>

    @Query("SELECT * FROM weekly_routine_items ORDER BY dayOfWeek ASC, startHour ASC, startMinute ASC")
    suspend fun getAllRoutinesOnce(): List<WeeklyRoutineItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WeeklyRoutineItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<WeeklyRoutineItem>)

    @Delete
    suspend fun delete(item: WeeklyRoutineItem)

    @Query("DELETE FROM weekly_routine_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM weekly_routine_items")
    suspend fun deleteAll()
}
