package com.example.data.repository

import com.example.data.local.WeeklyRoutineDao
import com.example.data.model.routine.WeeklyRoutineItem
import kotlinx.coroutines.flow.Flow

class WeeklyRoutineRepository(private val weeklyRoutineDao: WeeklyRoutineDao) {
    fun getAllRoutines(): Flow<List<WeeklyRoutineItem>> =
        weeklyRoutineDao.getAllRoutines()

    fun getRoutinesForDay(dayOfWeek: Int): Flow<List<WeeklyRoutineItem>> =
        weeklyRoutineDao.getRoutinesForDay(dayOfWeek)

    suspend fun getAllRoutinesOnce(): List<WeeklyRoutineItem> =
        weeklyRoutineDao.getAllRoutinesOnce()

    suspend fun saveRoutine(item: WeeklyRoutineItem): Long =
        weeklyRoutineDao.upsert(item)

    suspend fun deleteRoutine(item: WeeklyRoutineItem) =
        weeklyRoutineDao.delete(item)

    suspend fun deleteRoutineById(id: Long) =
        weeklyRoutineDao.deleteById(id)
}
