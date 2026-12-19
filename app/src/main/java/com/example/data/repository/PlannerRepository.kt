package com.example.data.repository

import com.example.data.local.PlannerItemDao
import com.example.data.model.planner.PlannerItem
import kotlinx.coroutines.flow.Flow

class PlannerRepository(private val plannerItemDao: PlannerItemDao) {
    fun getItemsForYear(year: Int): Flow<List<PlannerItem>> =
        plannerItemDao.getItemsForYear(year)

    suspend fun getAllItemsOnce(): List<PlannerItem> =
        plannerItemDao.getAllItemsOnce()

    suspend fun getItemForDate(year: Int, month: Int, day: Int): PlannerItem? =
        plannerItemDao.getItemForDate(year, month, day)

    suspend fun saveItem(item: PlannerItem): Long =
        plannerItemDao.upsertForDate(item)

    suspend fun deleteItem(item: PlannerItem) =
        plannerItemDao.delete(item)

    suspend fun deleteItemById(id: Long) =
        plannerItemDao.deleteById(id)
}
