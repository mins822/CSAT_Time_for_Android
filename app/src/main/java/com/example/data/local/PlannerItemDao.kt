package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.planner.PlannerItem
import kotlinx.coroutines.flow.Flow

@Dao
interface PlannerItemDao {
    @Query("SELECT * FROM planner_items WHERE year = :year ORDER BY month ASC, day ASC")
    fun getItemsForYear(year: Int): Flow<List<PlannerItem>>

    @Query("SELECT * FROM planner_items ORDER BY year ASC, month ASC, day ASC")
    suspend fun getAllItemsOnce(): List<PlannerItem>

    @Query("SELECT * FROM planner_items WHERE year = :year AND month = :month AND day = :day LIMIT 1")
    suspend fun getItemForDate(year: Int, month: Int, day: Int): PlannerItem?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: PlannerItem): Long

    @Update
    suspend fun updateItem(item: PlannerItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PlannerItem>)

    /**
     * 같은 날짜에 이미 행이 있으면 조용한 REPLACE 삭제·재생성 대신
     * 기존 행의 id를 유지한 채 갱신합니다.
     */
    @Transaction
    suspend fun upsertForDate(item: PlannerItem): Long {
        val existingById = if (item.id != 0L) {
            getItemById(item.id)
        } else {
            null
        }
        val existingByDate = getItemForDate(item.year, item.month, item.day)
        val target = existingByDate ?: existingById
        return if (target != null) {
            val updated = item.copy(id = target.id)
            updateItem(updated)
            target.id
        } else {
            insertItem(item.copy(id = 0L))
        }
    }

    @Query("SELECT * FROM planner_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): PlannerItem?

    @Delete
    suspend fun delete(item: PlannerItem)

    @Query("DELETE FROM planner_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM planner_items WHERE year = :year AND month = :month AND day = :day")
    suspend fun deleteByDate(year: Int, month: Int, day: Int)

    @Query("DELETE FROM planner_items")
    suspend fun deleteAll()
}
