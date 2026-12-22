package com.example.data.repository

import com.example.data.local.WeeklyRoutineDao
import com.example.data.model.routine.WeeklyRoutineCompletionEntity
import com.example.data.model.routine.WeeklyRoutineItem
import kotlinx.coroutines.flow.Flow

class WeeklyRoutineRepository(private val weeklyRoutineDao: WeeklyRoutineDao) {
    fun getAllRoutines(): Flow<List<WeeklyRoutineItem>> =
        weeklyRoutineDao.getAllRoutines()

    fun getRoutinesForDay(dayOfWeek: Int): Flow<List<WeeklyRoutineItem>> =
        weeklyRoutineDao.getRoutinesForDay(dayOfWeek)

    suspend fun getAllRoutinesOnce(): List<WeeklyRoutineItem> =
        weeklyRoutineDao.getAllRoutinesOnce()

    suspend fun getRoutinesForDayOnce(dayOfWeek: Int): List<WeeklyRoutineItem> =
        weeklyRoutineDao.getRoutinesForDayOnce(dayOfWeek)

    suspend fun saveRoutine(item: WeeklyRoutineItem): Long =
        weeklyRoutineDao.upsert(item)

    suspend fun deleteRoutine(item: WeeklyRoutineItem) {
        if (item.id != 0L) {
            weeklyRoutineDao.deleteCompletionsForRoutine(item.id)
        }
        weeklyRoutineDao.delete(item)
    }

    suspend fun deleteRoutineById(id: Long) {
        weeklyRoutineDao.deleteCompletionsForRoutine(id)
        weeklyRoutineDao.deleteById(id)
    }

    fun observeCompletionsForDates(dateKeys: List<String>): Flow<List<WeeklyRoutineCompletionEntity>> =
        weeklyRoutineDao.observeCompletionsForDates(dateKeys)

    suspend fun setCompletion(routineId: Long, dateKey: String, completed: Boolean) {
        if (completed) {
            weeklyRoutineDao.upsertCompletion(
                WeeklyRoutineCompletionEntity(
                    routineId = routineId,
                    dateKey = dateKey,
                    completedAt = System.currentTimeMillis()
                )
            )
        } else {
            weeklyRoutineDao.deleteCompletion(routineId = routineId, dateKey = dateKey)
        }
    }

    suspend fun replaceAutoSyncedForDayOfWeek(
        dayOfWeek: Int,
        sourceDateKey: String,
        newItems: List<WeeklyRoutineItem>
    ) {
        weeklyRoutineDao.replaceAutoSyncedForDayOfWeek(
            dayOfWeek = dayOfWeek,
            sourceDateKey = sourceDateKey,
            newItems = newItems
        )
    }
}
