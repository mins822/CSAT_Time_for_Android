package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.planner.DailyPlanEntity

@Dao
interface DailyPlanDao {
    @Query("SELECT * FROM daily_plans WHERE year = :year AND month = :month AND day = :day LIMIT 1")
    suspend fun getForDate(year: Int, month: Int, day: Int): DailyPlanEntity?

    @Query("SELECT * FROM daily_plans ORDER BY year ASC, month ASC, day ASC")
    suspend fun getAllOnce(): List<DailyPlanEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DailyPlanEntity): Long

    @Update
    suspend fun update(entity: DailyPlanEntity)

    /** 같은 날짜 행이 있으면 id를 유지한 채 갱신합니다(REPLACE 삭제·재생성 방지). */
    @Transaction
    suspend fun upsertForDate(entity: DailyPlanEntity): Long {
        val existing = getForDate(entity.year, entity.month, entity.day)
        return if (existing != null) {
            update(entity.copy(id = existing.id))
            existing.id
        } else {
            insert(entity.copy(id = 0L))
        }
    }

    @Query("DELETE FROM daily_plans WHERE year = :year AND month = :month AND day = :day")
    suspend fun deleteByDate(year: Int, month: Int, day: Int)

    @Query("DELETE FROM daily_plans")
    suspend fun deleteAll()
}
