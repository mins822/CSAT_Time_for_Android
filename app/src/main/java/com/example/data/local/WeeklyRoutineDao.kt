package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.model.routine.WeeklyRoutineCompletionEntity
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

    @Query("SELECT * FROM weekly_routine_items WHERE dayOfWeek = :dayOfWeek ORDER BY startHour ASC, startMinute ASC, endHour ASC, endMinute ASC")
    suspend fun getRoutinesForDayOnce(dayOfWeek: Int): List<WeeklyRoutineItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WeeklyRoutineItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<WeeklyRoutineItem>)

    @Delete
    suspend fun delete(item: WeeklyRoutineItem)

    @Query("DELETE FROM weekly_routine_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM weekly_routine_items WHERE dayOfWeek = :dayOfWeek AND isAutoSynced = 1")
    suspend fun deleteAutoSyncedForDayOfWeek(dayOfWeek: Int)

    @Query("DELETE FROM weekly_routine_items WHERE dayOfWeek = :dayOfWeek AND isAutoSynced = 1 AND sourceDateKey = :sourceDateKey")
    suspend fun deleteAutoSyncedForDate(dayOfWeek: Int, sourceDateKey: String)

    @Query("SELECT id FROM weekly_routine_items WHERE dayOfWeek = :dayOfWeek AND isAutoSynced = 1")
    suspend fun getAutoSyncedIdsForDayOfWeek(dayOfWeek: Int): List<Long>

    @Query("DELETE FROM weekly_routine_items")
    suspend fun deleteAll()

    // --- 날짜별 완료 상태 (weekly_routine_completions) ---

    @Query("SELECT * FROM weekly_routine_completions WHERE dateKey IN (:dateKeys)")
    fun observeCompletionsForDates(dateKeys: List<String>): Flow<List<WeeklyRoutineCompletionEntity>>

    @Query("SELECT * FROM weekly_routine_completions ORDER BY dateKey ASC, routineId ASC")
    suspend fun getAllCompletionsOnce(): List<WeeklyRoutineCompletionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletion(entity: WeeklyRoutineCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllCompletions(items: List<WeeklyRoutineCompletionEntity>)

    @Query("DELETE FROM weekly_routine_completions WHERE routineId = :routineId AND dateKey = :dateKey")
    suspend fun deleteCompletion(routineId: Long, dateKey: String)

    @Query("DELETE FROM weekly_routine_completions WHERE routineId = :routineId")
    suspend fun deleteCompletionsForRoutine(routineId: Long)

    @Query("DELETE FROM weekly_routine_completions WHERE routineId IN (:routineIds)")
    suspend fun deleteCompletionsForRoutines(routineIds: List<Long>)

    @Query("DELETE FROM weekly_routine_completions")
    suspend fun deleteAllCompletions()

    /**
     * 일일 시간표 블록 변경 시 해당 요일의 자동 동기화 루틴만 안전하게 교체합니다.
     * - 사용자가 직접 등록한 수동 루틴(`isAutoSynced = 0`)은 절대 수정하거나 삭제하지 않습니다.
     * - 기존 자동 동기화 루틴과 동일 시점/내용 매칭이 가능하면 id를 유지해 완료 체크를 보존하고,
     *   삭제된 자동 루틴의 완료 기록은 정리합니다.
     */
    @Transaction
    suspend fun replaceAutoSyncedForDayOfWeek(
        dayOfWeek: Int,
        sourceDateKey: String,
        newItems: List<WeeklyRoutineItem>
    ) {
        val existingAuto = getRoutinesForDayOnce(dayOfWeek).filter { it.isAutoSynced }
        // 다른 날짜에서 편집된 일일 시간표가 비어 있는 경우(해당 날짜에 블록이 없음):
        // 이 요일의 기존 자동 동기화가 '바로 이 날짜'에서 왔을 때만 비워줍니다.
        if (newItems.isEmpty()) {
            val idsToRemove = existingAuto
                .filter { it.sourceDateKey == null || it.sourceDateKey == sourceDateKey }
                .map { it.id }
            if (idsToRemove.isNotEmpty()) {
                deleteCompletionsForRoutines(idsToRemove)
                idsToRemove.forEach { deleteById(it) }
            }
            return
        }

        val existingByBlockKey = existingAuto.associateBy {
            "${it.sourceBlockId ?: ""}::${it.startHour}:${it.startMinute}-${it.endHour}:${it.endMinute}"
        }
        val reusedIds = mutableSetOf<Long>()
        val normalized = newItems.map { item ->
            val key = "${item.sourceBlockId ?: ""}::${item.startHour}:${item.startMinute}-${item.endHour}:${item.endMinute}"
            val matched = existingByBlockKey[key]?.takeIf { it.id !in reusedIds }
            if (matched != null) {
                reusedIds.add(matched.id)
                item.copy(
                    id = matched.id,
                    dayOfWeek = dayOfWeek,
                    isAutoSynced = true,
                    sourceDateKey = sourceDateKey
                )
            } else {
                item.copy(
                    id = 0L,
                    dayOfWeek = dayOfWeek,
                    isAutoSynced = true,
                    sourceDateKey = sourceDateKey
                )
            }
        }
        val obsoleteIds = existingAuto.map { it.id }.filter { it !in reusedIds }
        if (obsoleteIds.isNotEmpty()) {
            deleteCompletionsForRoutines(obsoleteIds)
            obsoleteIds.forEach { deleteById(it) }
        }
        if (normalized.isNotEmpty()) {
            upsertAll(normalized)
        }
    }
}
