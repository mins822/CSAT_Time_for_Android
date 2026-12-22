package com.example.ui.screens

import androidx.compose.ui.graphics.Color
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.StudyBlock
import com.example.data.model.planner.newTaskId
import com.example.data.model.planner.persistResolvedChipColors
import com.example.data.model.planner.resolvePlannerSubjectColorHex
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.ui.theme.UnifiedServiceColors
import java.util.UUID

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

enum class WeeklyApplyConflictMode {
    MERGE,
    REPLACE
}

data class WeeklyApplyResult(
    val updatedPlan: DayPlan,
    val appliedCount: Int,
    val needsConflictChoice: Boolean = false,
    val conflictingLabels: List<String> = emptyList()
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
 * 일일 자동 반영 전용 컬럼(`autoSyncedContent`)을 칩 목록으로 분리합니다.
 * 단일 과목 1개만 있어도 칩으로 표시할 수 있도록 1건 이상이면 그대로 반환합니다.
 */
internal fun parseAutoSyncedYearSubjects(autoSyncedContent: String): List<String> {
    val trimmed = autoSyncedContent.trim()
    if (trimmed.isEmpty()) return emptyList()
    return trimmed
        .split(YEAR_SUBJECT_DELIMITER, "\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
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

internal fun extractAutoSyncedYearContent(plan: DayPlan): String =
    extractOrderedSubjectsForYear(plan).joinToString(YEAR_SUBJECT_DELIMITER)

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
 * 일일 플랜 자동 동기화용 주간 루틴 변환기.
 * - 오직 시간표 블록(`plan.blocks`)만 변환합니다(할 일 폴백 금지).
 * - 주간 루틴에서 날짜에 적용되어 내려온 블록(`originRoutineId != null`)은
 *   다시 주간 루틴으로 역동기화되지 않도록 제외해 순환 중복을 방지합니다.
 */
internal fun buildAutoSyncedWeeklyRoutinesFromBlocks(plan: DayPlan): List<WeeklyRoutineItem> {
    val dayOfWeek = plan.date.dayOfWeekIso
    val dateKey = plan.date.toIsoString()
    val result = mutableListOf<WeeklyRoutineItem>()

    plan.blocks
        .filter { it.originRoutineId == null }
        .sortedBy { it.startCell }
        .forEach { block ->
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
                            colorHex = colorHex,
                            isAutoSynced = true,
                            sourceDateKey = dateKey,
                            sourceBlockId = block.id
                        )
                    )
                }
                remainingMinutes -= chunk
                startMinuteOfDay = 0
            }
        }

    return result.sortedWith(compareBy({ it.startTotalMinutes }, { it.endTotalMinutes }))
}

/**
 * 일일 플랜에서 주간 루틴 카드 목록을 시간 순서대로 생성합니다(기존 호환용).
 */
internal fun buildWeeklyRoutinesFromDayPlan(
    plan: DayPlan,
    @Suppress("UNUSED_PARAMETER") subjectNames: List<String> = emptyList()
): List<WeeklyRoutineItem> {
    val fromBlocks = buildAutoSyncedWeeklyRoutinesFromBlocks(plan)
    if (fromBlocks.isNotEmpty()) return fromBlocks

    val dayOfWeek = plan.date.dayOfWeekIso
    val result = mutableListOf<WeeklyRoutineItem>()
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

/**
 * 주간 루틴 항목의 시각(00:00~23:59)을 일일 타임테이블(05:00~다음 날 05:00, 10분 단위 0..143) 셀 범위로 변환합니다.
 */
internal fun weeklyRoutineToGridRange(item: WeeklyRoutineItem): IntRange {
    val startMin = item.startTotalMinutes.coerceIn(0, 1439)
    val endMin = item.endTotalMinutes.coerceIn(startMin + 1, 1440)
    val durationCells = ((endMin - startMin + DayPlan.MINUTES_PER_CELL - 1) / DayPlan.MINUTES_PER_CELL)
        .coerceAtLeast(1)
    val shiftedStartMin = (startMin - DayPlan.GRID_START_HOUR * 60 + 1440) % 1440
    val startCell = (shiftedStartMin / DayPlan.MINUTES_PER_CELL).coerceIn(0, DayPlan.GRID_SIZE - 1)
    val endCellInclusive = (startCell + durationCells - 1).coerceAtMost(DayPlan.GRID_SIZE - 1)
    return startCell..endCellInclusive
}

/**
 * 주간 루틴 목록을 특정 날짜의 일일 플랜([DayPlan])에 적용합니다.
 * - 기존 시간표 블록과 셀이 겹치고 [conflictMode]가 null이면 충돌 선택 필요 상태를 반환합니다.
 * - [WeeklyApplyConflictMode.MERGE]: 기존 블록을 유지하고 비어 있는 셀에만 루틴 블록을 배치합니다.
 * - [WeeklyApplyConflictMode.REPLACE]: 겹치는 기존 셀을 비운 뒤 루틴 블록을 원래 시간대에 그대로 배치합니다.
 * - 적용된 할 일·블록 모두 `originRoutineId = routine.id`를 기록해 일일→주간 역동기화 루프를 방지합니다.
 */
internal fun applyWeeklyRoutinesToDayPlan(
    targetPlan: DayPlan,
    routines: List<WeeklyRoutineItem>,
    conflictMode: WeeklyApplyConflictMode?
): WeeklyApplyResult {
    val validRoutines = routines.filter { it.content.isNotBlank() }
    if (validRoutines.isEmpty()) {
        return WeeklyApplyResult(updatedPlan = targetPlan, appliedCount = 0)
    }

    val incomingRoutineIds = validRoutines.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
    val routineCellsByItem = validRoutines.associateWith { weeklyRoutineToGridRange(it) }
    val allIncomingCells = routineCellsByItem.values.flatten().toSet()

    // 동일 routineId로 이미 적용된 블록은 재적용 대상으로 간주하여 충돌에서 제외
    val existingOtherBlocks = targetPlan.blocks.filter { b ->
        b.originRoutineId == null || b.originRoutineId !in incomingRoutineIds
    }
    val collidingBlocks = existingOtherBlocks.filter { block ->
        (block.startCell until block.endCellExclusive).any { it in allIncomingCells }
    }
    if (collidingBlocks.isNotEmpty() && conflictMode == null) {
        return WeeklyApplyResult(
            updatedPlan = targetPlan,
            appliedCount = 0,
            needsConflictChoice = true,
            conflictingLabels = collidingBlocks.map {
                val range = DayPlan.formatBlockTimeRange(it)
                if (it.label.isNotBlank()) "${it.label} ($range)" else range
            }.distinct()
        )
    }

    // 1) 할 일(DayTask) 목록 반영 (중복 방지)
    val mutableTasks = targetPlan.tasks.toMutableList()
    val taskIdByRoutine = mutableMapOf<WeeklyRoutineItem, String>()
    validRoutines.forEach { routine ->
        val splitParts = routine.content.split("·").map { it.trim() }.filter { it.isNotEmpty() }
        val category = if (splitParts.size >= 2) splitParts.first() else ""
        val taskLabel = if (splitParts.size >= 2) splitParts.drop(1).joinToString(" · ") else routine.content.trim()
        val durationMin = (routine.endTotalMinutes - routine.startTotalMinutes).coerceAtLeast(10)

        val existingIdx = mutableTasks.indexOfFirst { existing ->
            (routine.id > 0L && existing.originRoutineId == routine.id) ||
                (existing.category.equals(category, ignoreCase = true) &&
                    existing.task.equals(taskLabel, ignoreCase = true))
        }
        if (existingIdx >= 0) {
            val current = mutableTasks[existingIdx]
            val ensuredId = current.id.ifBlank { newTaskId() }
            mutableTasks[existingIdx] = current.copy(
                id = ensuredId,
                targetMinutes = if (current.targetMinutes > 0) current.targetMinutes else durationMin,
                originRoutineId = routine.id.takeIf { it > 0L } ?: current.originRoutineId
            )
            taskIdByRoutine[routine] = ensuredId
        } else {
            val newId = newTaskId()
            val created = DayTask(
                id = newId,
                category = category,
                task = taskLabel,
                done = false,
                targetMinutes = durationMin,
                originRoutineId = routine.id.takeIf { it > 0L }
            )
            val blankIdx = mutableTasks.indexOfFirst { it.isBlank }
            if (blankIdx >= 0) {
                mutableTasks[blankIdx] = created
            } else {
                mutableTasks.add(created)
            }
            taskIdByRoutine[routine] = newId
        }
    }

    // 2) 시간표 셀 단위 병합/대체 구성
    val cellOwners = arrayOfNulls<StudyBlock>(DayPlan.GRID_SIZE)
    existingOtherBlocks.forEach { block ->
        for (cell in block.startCell until block.endCellExclusive) {
            if (conflictMode == WeeklyApplyConflictMode.REPLACE && cell in allIncomingCells) {
                continue
            }
            cellOwners[cell] = block
        }
    }

    var appliedCount = 0
    validRoutines.forEach { routine ->
        val range = routineCellsByItem[routine] ?: return@forEach
        val taskId = taskIdByRoutine[routine] ?: newTaskId()
        val splitParts = routine.content.split("·").map { it.trim() }.filter { it.isNotEmpty() }
        val category = if (splitParts.size >= 2) splitParts.first() else ""
        val taskLabel = if (splitParts.size >= 2) splitParts.drop(1).joinToString(" · ") else routine.content.trim()
        val colorHex = routine.colorHex.ifBlank {
            subjectColorHexForName(category.ifBlank { taskLabel }).ifBlank { "#3578C7" }
        }
        val template = StudyBlock(
            id = "blk_${UUID.randomUUID().toString().take(8)}",
            taskId = taskId,
            chipIndex = 0,
            label = taskLabel,
            categoryName = category,
            colorHex = colorHex,
            startCell = range.first,
            lengthCells = range.last - range.first + 1,
            done = false,
            originRoutineId = routine.id.takeIf { it > 0L }
        )
        var placedAnyCell = false
        for (cell in range) {
            if (conflictMode == WeeklyApplyConflictMode.MERGE && cellOwners[cell] != null) {
                continue
            }
            cellOwners[cell] = template
            placedAnyCell = true
        }
        if (placedAnyCell) appliedCount++
    }

    // 3) 인접한 동일 소유 블록을 연속 StudyBlock 리스트로 재조립
    val rebuiltBlocks = mutableListOf<StudyBlock>()
    var idx = 0
    while (idx < DayPlan.GRID_SIZE) {
        val owner = cellOwners[idx]
        if (owner == null) {
            idx++
            continue
        }
        var end = idx + 1
        while (end < DayPlan.GRID_SIZE && cellOwners[end] === owner) {
            end++
        }
        val blockId = if (idx == owner.startCell && (end - idx) == owner.lengthCells) {
            owner.id
        } else {
            "blk_${UUID.randomUUID().toString().take(8)}"
        }
        rebuiltBlocks.add(
            owner.copy(
                id = blockId,
                startCell = idx,
                lengthCells = end - idx
            )
        )
        idx = end
    }

    val updatedPlan = targetPlan
        .copy(tasks = mutableTasks, blocks = rebuiltBlocks.sortedBy { it.startCell })
        .persistResolvedChipColors()

    return WeeklyApplyResult(
        updatedPlan = updatedPlan,
        appliedCount = appliedCount,
        needsConflictChoice = false
    )
}
