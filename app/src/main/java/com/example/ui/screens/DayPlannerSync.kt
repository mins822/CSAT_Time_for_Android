package com.example.ui.screens

import androidx.compose.ui.graphics.Color
import com.example.data.model.planner.DayPlan
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem

internal const val YEAR_SUBJECT_DELIMITER = " | "

internal val DAY_PLANNER_SUBJECT_COLORS: List<Pair<Color, String>> = listOf(
    Color(0xFFE57F7F) to "#E57F7F", // 국어
    Color(0xFF6E9FD6) to "#6E9FD6", // 수학
    Color(0xFF7DBB8F) to "#7DBB8F", // 영어
    Color(0xFFE3B05A) to "#E3B05A", // 탐구1 (과탐)
    Color(0xFFA68BD3) to "#A68BD3", // 탐구2 (사탐)
    Color(0xFF5EAFA8) to "#5EAFA8"  // 제2외국어/한문
)

internal fun parseHexColorOrNull(raw: String): Color? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        Color(android.graphics.Color.parseColor(trimmed))
    }.getOrNull()
}

internal fun subjectColorHexForName(name: String): String {
    val n = name.trim()
    return when {
        n.contains("국어") || n.contains("화법") || n.contains("독서") || n.contains("언어와 매체") || n.contains("문학") ||
            n.contains("Korean", ignoreCase = true) -> "#E57F7F"
        n.contains("수학") || n.contains("미적분") || n.contains("기하") || n.contains("확률") || n.contains("대수") ||
            n.contains("Math", ignoreCase = true) -> "#6E9FD6"
        n.contains("영어") || n.contains("English", ignoreCase = true) -> "#7DBB8F"
        n.contains("탐구1") || n.contains("물리") || n.contains("화학") || n.contains("생명") || n.contains("지구") ||
            n.contains("Elective 1", ignoreCase = true) -> "#E3B05A"
        n.contains("탐구2") || n.contains("한국사") || n.contains("윤리") || n.contains("지리") || n.contains("동아시아") ||
            n.contains("세계사") || n.contains("사회") || n.contains("정치") || n.contains("경제") ||
            n.contains("Elective 2", ignoreCase = true) -> "#A68BD3"
        n.contains("제2외국어") || n.contains("한문") || n.contains("중국어") || n.contains("일본어") ||
            n.contains("프랑스어") || n.contains("독일어") || n.contains("스페인어") || n.contains("러시아어") ||
            n.contains("아랍어") || n.contains("베트남어") || n.contains("Foreign", ignoreCase = true) ||
            n.contains("Hanja", ignoreCase = true) -> "#5EAFA8"
        else -> ""
    }
}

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
 * - 할 일이 비어 있으면 시간표에 칠해진 과목 브러시 순서로 수집합니다.
 */
internal fun extractOrderedSubjectsForYear(plan: DayPlan, subjectNames: List<String>): List<String> {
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

    val fromGrid = linkedSetOf<String>()
    plan.timeGrid.forEach { ch ->
        if (ch != DayPlan.EMPTY_CELL) {
            val idx = (ch - '0')
            subjectNames.getOrNull(idx)?.let { fromGrid.add(it) }
        }
    }
    return fromGrid.toList()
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
 * - 시간표가 칠해져 있으면 연속된 과목 블록을 실제 시각 범위로 변환합니다.
 * - 시간표가 비어 있으면 할 일 행을 09:00부터 1시간 단위로 순서대로 배치합니다.
 */
internal fun buildWeeklyRoutinesFromDayPlan(
    plan: DayPlan,
    subjectNames: List<String>
): List<WeeklyRoutineItem> {
    val dayOfWeek = plan.date.dayOfWeekIso
    val grid = DayPlan.normalizeGrid(plan.timeGrid)
    val result = mutableListOf<WeeklyRoutineItem>()

    // 1) 시간표 연속 블록 추출
    var i = 0
    while (i < DayPlan.GRID_SIZE) {
        val ch = grid[i]
        if (ch == DayPlan.EMPTY_CELL) {
            i++
            continue
        }
        var end = i + 1
        while (end < DayPlan.GRID_SIZE && grid[end] == ch) {
            end++
        }
        val subjectIdx = (ch - '0').coerceIn(0, DAY_PLANNER_SUBJECT_COLORS.lastIndex)
        val label = subjectNames.getOrNull(subjectIdx) ?: ""
        val colorHex = DAY_PLANNER_SUBJECT_COLORS[subjectIdx].second
        if (label.isNotEmpty()) {
            var remainingMinutes = (end - i) * DayPlan.MINUTES_PER_CELL
            var startMinuteOfDay = (DayPlan.GRID_START_HOUR * 60 + i * DayPlan.MINUTES_PER_CELL) % 1440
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
        i = end
    }

    if (result.isNotEmpty()) {
        return result.sortedWith(compareBy({ it.startTotalMinutes }, { it.endTotalMinutes }))
    }

    // 2) 시간표가 비어 있으면 할 일 목록을 09:00부터 순서대로 1시간 칸으로 분할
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
