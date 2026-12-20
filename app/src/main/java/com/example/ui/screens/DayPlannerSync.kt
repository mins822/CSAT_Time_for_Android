package com.example.ui.screens

import androidx.compose.ui.graphics.Color
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.resolvePlannerSubjectColorHex
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.ui.theme.UnifiedServiceColors

internal const val YEAR_SUBJECT_DELIMITER = " | "

internal val DAY_PLANNER_SUBJECT_COLORS: List<Pair<Color, String>> = listOf(
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_KOREAN_HEX) to UnifiedServiceColors.SUBJECT_KOREAN_HEX,                 // 국어 (노란)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_MATH_HEX) to UnifiedServiceColors.SUBJECT_MATH_HEX,                     // 수학 (초록)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_ENGLISH_HEX) to UnifiedServiceColors.SUBJECT_ENGLISH_HEX,               // 영어 (주황)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_KOREAN_HISTORY_HEX) to UnifiedServiceColors.SUBJECT_KOREAN_HISTORY_HEX, // 한국사 (보라)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_SCIENCE_HEX) to UnifiedServiceColors.SUBJECT_SCIENCE_HEX,               // 과학탐구 (파란)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_SOCIAL_HEX) to UnifiedServiceColors.SUBJECT_SOCIAL_HEX,                 // 사회탐구 (갈색)
    UnifiedServiceColors.parseColor(UnifiedServiceColors.SUBJECT_FOREIGN_HEX) to UnifiedServiceColors.SUBJECT_FOREIGN_HEX                // 제2외국어 (붉은)
)

internal fun parseHexColorOrNull(raw: String): Color? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        Color(android.graphics.Color.parseColor(trimmed))
    }.getOrNull()
}

internal fun subjectColorHexForName(name: String): String = resolvePlannerSubjectColorHex(name)

internal fun subjectColorForName(name: String, fallback: Color): Color {
    val hex = subjectColorHexForName(name)
    return if (hex.isNotEmpty()) parseHexColorOrNull(hex) ?: fallback else fallback
}

/**
 * 연간 일정 content가 구분자(` | ` 또는 줄바꿈)를 포함한 다중 과목 목록이면 순서대로 분리합니다.
 * 단일 메모 문장일 때는 빈 목록을 반환해 기존 표시 방식을 유지합니다.
 */
internal fun parseYearPlannerSubjects(content: String): List<String> {
    if (!content.contains(YEAR_SUBJECT_DELIMITER) && !content.contains('\n')) {
        return emptyList()
    }
    return content
        .split(YEAR_SUBJECT_DELIMITER, "\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

/**
 * 일일 플랜에서 연간 일정 칩으로 보낼 과목 목록을 입력 순서대로 추출합니다.
 * - 할 일(CATEGORY/TASK)에 입력이 있으면 순서대로 중복 제거해 수집합니다.
 * - 할 일이 비어 있으면 시간표 블록의 과목/라벨 순서로 수집합니다.
 */
internal fun extractOrderedSubjectsForYear(plan: DayPlan, @Suppress("UNUSED_PARAMETER") subjectNames: List<String> = emptyList()): List<String> {
    val fromTasks = linkedSetOf<String>()
    plan.tasks.forEach { item ->
        val raw = item.category.trim().ifBlank { item.task.trim() }
        if (raw.isNotEmpty()) {
            splitCommaTokens(raw).forEach { token ->
                fromTasks.add(token)
            }
        }
    }
    if (fromTasks.isNotEmpty()) return fromTasks.toList()

    val fromBlocks = linkedSetOf<String>()
    plan.blocks.sortedBy { it.startCell }.forEach { block ->
        val token = block.categoryName.trim().ifBlank { block.label.trim() }
        if (token.isNotEmpty()) fromBlocks.add(token)
    }
    return fromBlocks.toList()
}

internal fun mergeYearPlannerContent(existing: String?, newSubjects: List<String>): String {
    val merged = linkedSetOf<String>()
    if (!existing.isNullOrBlank()) {
        val parsed = parseYearPlannerSubjects(existing)
        if (parsed.isNotEmpty()) {
            merged.addAll(parsed)
        } else {
            merged.add(existing.trim())
        }
    }
    newSubjects.forEach { s ->
        val trimmed = s.trim()
        if (trimmed.isNotEmpty()) merged.add(trimmed)
    }
    return merged.joinToString(YEAR_SUBJECT_DELIMITER)
}

/**
 * 일일 플랜에서 주간 루틴 카드 목록을 시간 순서대로 생성합니다.
 * - 시간표 블록이 있으면 각 블록을 실제 시각 범위로 변환합니다.
 * - 시간표 블록이 비어 있으면 할 일 행을 09:00부터 1시간 단위로 순서대로 배치합니다.
 */
internal fun buildWeeklyRoutinesFromDayPlan(
    plan: DayPlan,
    @Suppress("UNUSED_PARAMETER") subjectNames: List<String> = emptyList()
): List<WeeklyRoutineItem> {
    val dayOfWeek = plan.date.dayOfWeekIso
    val result = mutableListOf<WeeklyRoutineItem>()

    // 1) 시간표 블록 변환
    plan.blocks.sortedBy { it.startCell }.forEach { block ->
        val label = when {
            block.categoryName.isNotBlank() && block.label.isNotBlank() && block.categoryName != block.label ->
                "${block.categoryName} · ${block.label}"
            block.label.isNotBlank() -> block.label
            else -> block.categoryName
        }
        if (label.isEmpty()) return@forEach

        var remainingMinutes = block.lengthCells.coerceAtLeast(1) * DayPlan.MINUTES_PER_CELL
        var startMinuteOfDay = (DayPlan.GRID_START_HOUR * 60 + block.startCell * DayPlan.MINUTES_PER_CELL) % 1440
        val colorHex = block.colorHex.ifBlank { subjectColorHexForName(block.categoryName.ifBlank { block.label }) }

        while (remainingMinutes > 0) {
            val maxUntilMidnight = 1440 - startMinuteOfDay
            val chunk = minOf(remainingMinutes, maxUntilMidnight)
            val endMinuteOfDay = (startMinuteOfDay + chunk).coerceAtMost(1439)
            if (endMinuteOfDay > startMinuteOfDay) {
                result.add(
                    WeeklyRoutineItem(
                        content = label,
                        type = RoutineType.BLOCK,
                        dayOfWeek = dayOfWeek,
                        startHour = startMinuteOfDay / 60,
                        startMinute = startMinuteOfDay % 60,
                        endHour = endMinuteOfDay / 60,
                        endMinute = endMinuteOfDay % 60,
                        colorHex = colorHex
                    )
                )
            }
            remainingMinutes -= chunk
            startMinuteOfDay = 0
        }
    }

    if (result.isNotEmpty()) {
        return result.sortedWith(compareBy({ it.startTotalMinutes }, { it.endTotalMinutes }))
    }

    // 2) 시간표 블록이 비어 있으면 할 일 목록을 09:00부터 순서대로 1시간 칸으로 분할
    var slotStartHour = 9
    plan.tasks.forEach { item ->
        val cat = item.category.trim()
        val task = item.task.trim()
        if (cat.isEmpty() && task.isEmpty()) return@forEach
        if (slotStartHour > 23) return@forEach
        val label = when {
            cat.isNotEmpty() && task.isNotEmpty() -> "$cat · $task"
            cat.isNotEmpty() -> cat
            else -> task
        }
        val endHour = if (slotStartHour < 23) slotStartHour + 1 else 23
        val endMinute = if (slotStartHour < 23) 0 else 59
        val primaryColorSource = splitCommaTokens(cat).firstOrNull()
            ?: splitCommaTokens(task).firstOrNull()
            ?: cat.ifEmpty { task }
        result.add(
            WeeklyRoutineItem(
                content = label,
                type = RoutineType.BLOCK,
                dayOfWeek = dayOfWeek,
                startHour = slotStartHour,
                startMinute = 0,
                endHour = endHour,
                endMinute = endMinute,
                colorHex = subjectColorHexForName(primaryColorSource)
            )
        )
        slotStartHour++
    }
    return result
}
