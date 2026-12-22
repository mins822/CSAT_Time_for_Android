package com.example.data.model.routine

import androidx.room.Entity
import androidx.room.Index

/**
 * 주간 루틴의 날짜별 완료 상태 엔티티.
 *
 * - `(routineId, dateKey)` 복합 기본키로 해당 주의 특정 날짜 완료 여부만 저장합니다.
 * - 다음 주가 되면 새로운 `dateKey`가 조회되므로 별도 리셋 작업 없이 자동으로 미완료 상태가 됩니다.
 */
@Entity(
    tableName = "weekly_routine_completions",
    primaryKeys = ["routineId", "dateKey"],
    indices = [
        Index(value = ["routineId"]),
        Index(value = ["dateKey"])
    ]
)
data class WeeklyRoutineCompletionEntity(
    val routineId: Long,
    val dateKey: String,
    val completedAt: Long = 0L
)
