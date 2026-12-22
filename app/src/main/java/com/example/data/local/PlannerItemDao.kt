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
     * 기존 행의 id와 일일 자동 동기화 내용([PlannerItem.autoSyncedContent]), 일일 별표([PlannerItem.isDailyStarHighlighted])를 유지한 채 갱신합니다.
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
            val preservedAuto = item.autoSyncedContent.ifBlank { target.autoSyncedContent }
            val preservedDailyStar = item.isDailyStarHighlighted || target.isDailyStarHighlighted
            val updated = item.copy(
                id = target.id,
                autoSyncedContent = preservedAuto,
                isDailyStarHighlighted = preservedDailyStar
            )
            updateItem(updated)
            target.id
        } else {
            insertItem(item.copy(id = 0L))
        }
    }

    /**
     * 일일 계획에서 추출된 과목 목록과 중요 별표 여부를 [PlannerItem.autoSyncedContent] 및
     * [PlannerItem.isDailyStarHighlighted]에만 자동 반영합니다.
     * - 사용자가 직접 작성한 수동 일정([PlannerItem.content]) 및 수동 별표([PlannerItem.isHighlighted])는 절대 덮어쓰거나 삭제하지 않습니다.
     * - 수동 일정·수동 별표·자동 반영 과목·일일 별표가 모두 비면 행을 정리합니다.
     */
    @Transaction
    suspend fun syncAutoContentForDate(
        year: Int,
        month: Int,
        day: Int,
        autoSyncedContent: String,
        isDailyStarHighlighted: Boolean = false
    ) {
        val cleanAuto = autoSyncedContent.trim()
        val existing = getItemForDate(year, month, day)
        if (existing != null) {
            if (cleanAuto.isEmpty() && !isDailyStarHighlighted && existing.content.isBlank() && !existing.isHighlighted) {
                deleteById(existing.id)
            } else if (existing.autoSyncedContent != cleanAuto || existing.isDailyStarHighlighted != isDailyStarHighlighted) {
                updateItem(
                    existing.copy(
                        autoSyncedContent = cleanAuto,
                        isDailyStarHighlighted = isDailyStarHighlighted
                    )
                )
            }
        } else if (cleanAuto.isNotEmpty() || isDailyStarHighlighted) {
            insertItem(
                PlannerItem(
                    year = year,
                    month = month,
                    day = day,
                    content = "",
                    isHighlighted = false,
                    colorHex = "",
                    autoSyncedContent = cleanAuto,
                    isDailyStarHighlighted = isDailyStarHighlighted
                )
            )
        }
    }

    /**
     * 사용자가 연간 일정 편집창에서 수동 일정을 삭제할 때 호출합니다.
     * - 자동 반영 과목 또는 일일 중요 별표가 남아 있으면 수동 일정만 비우고 행을 유지합니다.
     * - 모두 비면 행을 삭제합니다.
     */
    @Transaction
    suspend fun clearManualContentForDate(year: Int, month: Int, day: Int) {
        val existing = getItemForDate(year, month, day) ?: return
        if (existing.autoSyncedContent.isBlank() && !existing.isDailyStarHighlighted) {
            deleteById(existing.id)
        } else {
            updateItem(existing.copy(content = "", isHighlighted = false, colorHex = ""))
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
