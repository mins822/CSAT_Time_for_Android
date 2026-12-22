package com.example.data.model.routine

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 주간 루틴 항목 유형 (베타 원본 확정 전 초안: BLOCK 확인됨).
 * Room 저장 시 명시적 TypeConverter를 통해 enum 이름 문자열로 직렬화합니다.
 */
enum class RoutineType {
    BLOCK;

    companion object {
        fun fromNameOrDefault(raw: String?): RoutineType {
            if (raw.isNullOrBlank()) return BLOCK
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: BLOCK
        }
    }
}

@Entity(
    tableName = "weekly_routine_items",
    indices = [
        Index(value = ["dayOfWeek"])
    ]
)
data class WeeklyRoutineItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val content: String,
    val type: RoutineType = RoutineType.BLOCK,
    val dayOfWeek: Int,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val colorHex: String = "",
    val isAutoSynced: Boolean = false,
    val sourceDateKey: String? = null,
    val sourceBlockId: String? = null,
    val linkedAnnualPlanId: String? = null
) {
    val startTotalMinutes: Int get() = startHour * 60 + startMinute
    val endTotalMinutes: Int get() = endHour * 60 + endMinute
}
