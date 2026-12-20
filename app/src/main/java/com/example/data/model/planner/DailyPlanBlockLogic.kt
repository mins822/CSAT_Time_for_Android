package com.example.data.model.planner

import com.example.ui.theme.TaskChipColorResolver
import com.example.ui.theme.TaskColorNode
import com.example.ui.theme.UnifiedServiceColors
import java.util.UUID

internal val STUDY_CHIP_PALETTE_HEX: List<String>
    get() = UnifiedServiceColors.DEFAULT_SUBJECT_PALETTE_HEX

internal fun newTaskId(): String = "task_" + UUID.randomUUID().toString().replace("-", "").take(8)
internal fun newBlockId(): String = "blk_" + UUID.randomUUID().toString().replace("-", "").take(8)

fun resolvePlannerSubjectColorHex(name: String): String =
    TaskChipColorResolver.representativeHexForSubject(name)

fun resolveStudyChipColorHex(categoryName: String, label: String, fallbackIndex: Int): String {
    val fromCategory = resolvePlannerSubjectColorHex(categoryName)
    if (fromCategory.isNotEmpty()) return fromCategory
    val fromLabel = resolvePlannerSubjectColorHex(label)
    if (fromLabel.isNotEmpty()) return fromLabel
    val palette = STUDY_CHIP_PALETTE_HEX
    val idx = ((fallbackIndex % palette.size) + palette.size) % palette.size
    return palette[idx]
}

private fun splitCommaLocal(raw: String): List<String> =
    raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }

private fun normTokenLocal(raw: String): String =
    raw.trim().lowercase().replace(Regex("[\\s·•.,_/\\-()]+"), "")

private data class StudyChipDraft(
    val chipKey: String,
    val taskId: String,
    val chipIndex: Int,
    val label: String,
    val categoryName: String,
    val entry: DayTaskEntry?,
    val savedColorHex: String?,
    val savedColorTokenId: String?,
    val isUserFixed: Boolean
)

/**
 * U1 확정: 한 줄에 CATEGORY/TASK가 있으면 TASK 쉼표 항목마다 칩 1개 생성 (CATEGORY는 과목·색상용).
 * 연계 강좌+교재는 이미 TASK 내에서 1개 토큰 + 1개 `DayTaskEntry(isCombinedCourseBook=true)`로 취급.
 * TASK가 비어 있고 CATEGORY만 있으면 CATEGORY 쉼표 항목마다 칩을 생성합니다.
 *
 * 색상은 [TaskChipColorResolver]의 OKLCH 1,157 후보 풀 + DSATUR 인접 그래프 색칠 알고리즘으로 배정합니다.
 */
fun DayPlan.deriveStudyChips(
    darkTheme: Boolean = false,
    estimatedRowCapacity: Int = 3
): List<StudyChip> {
    val drafts = mutableListOf<StudyChipDraft>()
    val blockByChipKey = blocks.associateBy { it.chipKey }

    tasks.forEachIndexed { rowIdx, task ->
        val taskId = task.id.ifBlank { "row_$rowIdx" }
        val taskTokens = splitCommaLocal(task.task)
        val catTokens = splitCommaLocal(task.category)
        if (taskTokens.isEmpty() && catTokens.isEmpty()) return@forEachIndexed

        if (taskTokens.isNotEmpty()) {
            val remainingEntries = task.entries.toMutableList()
            taskTokens.forEachIndexed { chipIdx, token ->
                val norm = normTokenLocal(token)
                val entryIdx = remainingEntries.indexOfFirst {
                    it.displayTitle.equals(token, ignoreCase = true) ||
                        normTokenLocal(it.displayTitle) == norm
                }
                val matchedEntry = if (entryIdx >= 0) remainingEntries.removeAt(entryIdx) else null
                val categoryName = when {
                    catTokens.isEmpty() -> ""
                    catTokens.size == taskTokens.size -> catTokens[chipIdx]
                    else -> catTokens.getOrNull(chipIdx) ?: catTokens.first()
                }
                val chipKey = "${taskId}::${chipIdx}"
                val idxKey = chipIdx.toString()
                val existingBlock = blockByChipKey[chipKey]
                val savedHex = task.chipColorHexes[idxKey] ?: existingBlock?.colorHex
                val savedTokenId = task.chipColorTokenIds[idxKey] ?: existingBlock?.colorTokenId
                val isFixed = (idxKey in task.chipColorUserFixed) || (existingBlock?.isUserFixedColor == true)
                drafts.add(
                    StudyChipDraft(
                        chipKey = chipKey,
                        taskId = taskId,
                        chipIndex = chipIdx,
                        label = token,
                        categoryName = categoryName,
                        entry = matchedEntry,
                        savedColorHex = savedHex,
                        savedColorTokenId = savedTokenId,
                        isUserFixed = isFixed
                    )
                )
            }
        } else {
            catTokens.forEachIndexed { chipIdx, catToken ->
                val chipKey = "${taskId}::${chipIdx}"
                val idxKey = chipIdx.toString()
                val existingBlock = blockByChipKey[chipKey]
                val savedHex = task.chipColorHexes[idxKey] ?: existingBlock?.colorHex
                val savedTokenId = task.chipColorTokenIds[idxKey] ?: existingBlock?.colorTokenId
                val isFixed = (idxKey in task.chipColorUserFixed) || (existingBlock?.isUserFixedColor == true)
                drafts.add(
                    StudyChipDraft(
                        chipKey = chipKey,
                        taskId = taskId,
                        chipIndex = chipIdx,
                        label = catToken,
                        categoryName = catToken,
                        entry = null,
                        savedColorHex = savedHex,
                        savedColorTokenId = savedTokenId,
                        isUserFixed = isFixed
                    )
                )
            }
        }
    }

    if (drafts.isEmpty()) return emptyList()

    val neighborMap = TaskChipColorResolver.buildFlowNeighborMap(
        keys = drafts.map { it.chipKey },
        estimatedRowCapacity = estimatedRowCapacity
    )
    val nodes = drafts.map { draft ->
        TaskColorNode(
            taskId = draft.chipKey,
            subject = draft.categoryName.ifBlank { draft.label },
            neighborIds = neighborMap[draft.chipKey].orEmpty(),
            savedColorHex = draft.savedColorHex,
            savedColorId = draft.savedColorTokenId,
            isUserFixed = draft.isUserFixed
        )
    }
    val resolved = TaskChipColorResolver.assignColors(nodes = nodes, darkTheme = darkTheme)

    return drafts.mapIndexed { idx, draft ->
        val assigned = resolved[draft.chipKey]
        val fallbackHex = resolveStudyChipColorHex(draft.categoryName, draft.label, idx)
        StudyChip(
            chipKey = draft.chipKey,
            taskId = draft.taskId,
            chipIndex = draft.chipIndex,
            label = draft.label,
            categoryName = draft.categoryName,
            colorHex = assigned?.colorHex ?: fallbackHex,
            entry = draft.entry,
            colorTokenId = assigned?.colorTokenId,
            isUserFixedColor = assigned?.isUserFixed ?: draft.isUserFixed
        )
    }
}

/**
 * 자동 배정된 칩 색상(토큰 ID 및 HEX)을 각 [DayTask]에 보존하여 재시작/편집 시 색상 흔들림을 최소화합니다.
 */
fun DayPlan.persistResolvedChipColors(darkTheme: Boolean = false): DayPlan {
    val chipsByTaskId = deriveStudyChips(darkTheme = darkTheme).groupBy { it.taskId }
    if (chipsByTaskId.isEmpty()) return this
    var changed = false
    val updatedTasks = tasks.mapIndexed { idx, task ->
        val effId = task.id.ifBlank { "row_$idx" }
        val rowChips = chipsByTaskId[effId] ?: return@mapIndexed task
        val nextHexes = LinkedHashMap<String, String>(rowChips.size)
        val nextTokens = LinkedHashMap<String, String>(rowChips.size)
        val nextFixed = LinkedHashSet<String>()
        rowChips.forEach { chip ->
            val key = chip.chipIndex.toString()
            nextHexes[key] = chip.colorHex
            chip.colorTokenId?.takeIf { it.isNotBlank() }?.let { nextTokens[key] = it }
            if (chip.isUserFixedColor) nextFixed.add(key)
        }
        if (nextHexes == task.chipColorHexes &&
            nextTokens == task.chipColorTokenIds &&
            nextFixed == task.chipColorUserFixed
        ) {
            task
        } else {
            changed = true
            task.copy(
                chipColorHexes = nextHexes,
                chipColorTokenIds = nextTokens,
                chipColorUserFixed = nextFixed
            )
        }
    }
    return if (changed) copy(tasks = updatedTasks) else this
}

/**
 * 시간표 격자(`0..143`)에 칩을 칠하거나 지우고 연속 구간을 `StudyBlock`으로 재구성합니다.
 * - 확장/단축 시 기존 블록 id 유지
 * - 두 같은 칩 블록이 맞닿아 합쳐지면 앞 블록 id 유지
 * - 지우기로 블록이 둘로 나뉘면 뒤 조각에 새 id 부여
 */
fun DayPlan.paintCellsWithChip(
    chip: StudyChip,
    indices: Collection<Int>,
    erase: Boolean = false
): DayPlan {
    val validIndices = indices.filter { it in 0 until DayPlan.GRID_SIZE }
    if (validIndices.isEmpty()) return this

    val cellChip = Array<StudyChip?>(DayPlan.GRID_SIZE) { null }
    val cellPrevId = Array<String?>(DayPlan.GRID_SIZE) { null }
    val oldDoneById = blocks.associate { it.id to it.done }

    blocks.forEach { block ->
        val blockChip = block.toStudyChip()
        for (c in block.startCell until block.endCellExclusive) {
            if (c in 0 until DayPlan.GRID_SIZE) {
                cellChip[c] = blockChip
                cellPrevId[c] = block.id
            }
        }
    }

    var anyChanged = false
    validIndices.forEach { idx ->
        if (erase) {
            if (cellChip[idx] != null) {
                cellChip[idx] = null
                cellPrevId[idx] = null
                anyChanged = true
            }
        } else {
            val prev = cellChip[idx]
            if (prev?.chipKey != chip.chipKey) {
                cellChip[idx] = chip
                cellPrevId[idx] = null
                anyChanged = true
            } else if (prev != chip) {
                cellChip[idx] = chip
                anyChanged = true
            }
        }
    }
    if (!anyChanged) return this

    val rebuilt = reconstructBlocksFromCells(cellChip, cellPrevId, oldDoneById)
    return copy(blocks = rebuilt)
}

/**
 * 지정한 칸들을 지웁니다.
 */
fun DayPlan.eraseCells(indices: Collection<Int>): DayPlan {
    val validIndices = indices.filter { it in 0 until DayPlan.GRID_SIZE }
    if (validIndices.isEmpty() || blocks.isEmpty()) return this

    val cellChip = Array<StudyChip?>(DayPlan.GRID_SIZE) { null }
    val cellPrevId = Array<String?>(DayPlan.GRID_SIZE) { null }
    val oldDoneById = blocks.associate { it.id to it.done }

    blocks.forEach { block ->
        val blockChip = block.toStudyChip()
        for (c in block.startCell until block.endCellExclusive) {
            if (c in 0 until DayPlan.GRID_SIZE) {
                cellChip[c] = blockChip
                cellPrevId[c] = block.id
            }
        }
    }

    var changed = false
    validIndices.forEach { idx ->
        if (cellChip[idx] != null) {
            cellChip[idx] = null
            cellPrevId[idx] = null
            changed = true
        }
    }
    if (!changed) return this
    return copy(blocks = reconstructBlocksFromCells(cellChip, cellPrevId, oldDoneById))
}

private fun reconstructBlocksFromCells(
    cellChip: Array<StudyChip?>,
    cellPrevId: Array<String?>,
    oldDoneById: Map<String, Boolean>
): List<StudyBlock> {
    val result = mutableListOf<StudyBlock>()
    val usedOldIds = HashSet<String>()
    var i = 0
    while (i < DayPlan.GRID_SIZE) {
        val c = cellChip[i]
        if (c == null) {
            i++
            continue
        }
        var end = i + 1
        while (end < DayPlan.GRID_SIZE && cellChip[end]?.chipKey == c.chipKey) {
            end++
        }
        var reusedId: String? = null
        for (pos in i until end) {
            val candidate = cellPrevId[pos]
            if (candidate != null && candidate !in usedOldIds) {
                reusedId = candidate
                usedOldIds.add(candidate)
                break
            }
        }
        val finalId = reusedId ?: newBlockId()
        val finalDone = reusedId?.let { oldDoneById[it] } ?: false
        result.add(
            StudyBlock(
                id = finalId,
                taskId = c.taskId,
                chipIndex = c.chipIndex,
                label = c.label,
                categoryName = c.categoryName,
                colorHex = c.colorHex,
                startCell = i,
                lengthCells = end - i,
                done = finalDone,
                entry = c.entry,
                colorTokenId = c.colorTokenId,
                isUserFixedColor = c.isUserFixedColor
            )
        )
        i = end
    }
    return result
}

/**
 * 할 일(TASK/CATEGORY) 텍스트나 연계 자료가 수정되었을 때 기존 블록의 메타데이터(라벨·과목·색상·연계 자료)를 최신화합니다.
 */
fun DayPlan.reconcileBlocksWithTasks(darkTheme: Boolean = false): DayPlan {
    if (blocks.isEmpty()) return this
    val chipsByKey = deriveStudyChips(darkTheme = darkTheme).associateBy { it.chipKey }
    val updated = blocks.map { block ->
        val latest = chipsByKey[block.chipKey]
        if (latest != null) {
            block.copy(
                label = latest.label,
                categoryName = latest.categoryName,
                colorHex = latest.colorHex,
                entry = latest.entry,
                colorTokenId = latest.colorTokenId,
                isUserFixedColor = latest.isUserFixedColor
            )
        } else {
            block
        }
    }
    return if (updated == blocks) this else copy(blocks = updated)
}

/**
 * 블록 완수 상태를 변경하고, 같은 행(taskId)의 모든 블록이 완수되었으면 행 체크박스(`DayTask.done`)를 자동 동기화합니다.
 */
fun DayPlan.withBlockDone(blockId: String, done: Boolean): DayPlan {
    val target = blocks.firstOrNull { it.id == blockId } ?: return this
    val updatedBlocks = blocks.map { if (it.id == blockId) it.copy(done = done) else it }
    val blocksForTask = updatedBlocks.filter { it.taskId == target.taskId }
    val updatedTasks = tasks.mapIndexed { idx, task ->
        val effId = task.id.ifBlank { "row_$idx" }
        if (effId == target.taskId && blocksForTask.isNotEmpty()) {
            task.copy(done = blocksForTask.all { it.done })
        } else {
            task
        }
    }
    return copy(blocks = updatedBlocks, tasks = updatedTasks)
}

// =========================================================================
// U8: 목표 시간 편집 및 일정 충돌 · 내일 이월 계획
// =========================================================================

enum class GoalOverlapAction {
    PUSH_ALL,
    PUSH_AND_ROLLOVER,
    TRUNCATE_TO_NEXT,
    CANCEL
}

data class GoalEditPlanResult(
    val appliedImmediately: Boolean,
    val updatedTodayPlan: DayPlan,
    val hasConflict: Boolean = false,
    val availableActions: List<GoalOverlapAction> = emptyList(),
    val movedBlockCount: Int = 0,
    val rolloverBlocks: List<StudyBlock> = emptyList(),
    val truncatedMaxMinutes: Int = 0,
    val lastBlockEndTimeText: String = "",
    val canPushAllInDay: Boolean = false,
    val canPushAndRollover: Boolean = false
)

/**
 * 현재 KST 시·분 기준으로 격자 셀 인덱스(0..143)를 계산합니다.
 * 05:00이 0번, 04:50이 143번입니다.
 */
fun kstMinutesToGridCell(hour24: Int, minute: Int): Int {
    val minutesSinceFive = ((hour24 - DayPlan.GRID_START_HOUR + 24) % 24) * 60 + minute
    return (minutesSinceFive / DayPlan.MINUTES_PER_CELL).coerceIn(0, DayPlan.GRID_SIZE - 1)
}

fun DayPlan.evaluateGoalEdit(
    blockId: String,
    newTargetMinutes: Int,
    tomorrowPlan: DayPlan? = null,
    currentGridCell: Int = 0
): GoalEditPlanResult {
    val sorted = blocks.sortedBy { it.startCell }
    val target = sorted.firstOrNull { it.id == blockId }
        ?: return GoalEditPlanResult(appliedImmediately = false, updatedTodayPlan = this)

    val newCells = ((newTargetMinutes.coerceAtLeast(DayPlan.MINUTES_PER_CELL) + DayPlan.MINUTES_PER_CELL - 1) / DayPlan.MINUTES_PER_CELL)
        .coerceAtLeast(1)

    // 1) 단축 또는 동일 길이: 즉시 적용 (확보된 칸 비움, 이후 일정 당기지 않음)
    if (newCells <= target.lengthCells) {
        val nextBlocks = sorted.map {
            if (it.id == blockId) it.copy(lengthCells = newCells) else it
        }
        return GoalEditPlanResult(
            appliedImmediately = true,
            updatedTodayPlan = copy(blocks = nextBlocks)
        )
    }

    val desiredEnd = target.startCell + newCells
    val subsequent = sorted.filter { it.startCell >= target.endCellExclusive && it.id != blockId }
    val immediateNextStart = subsequent.firstOrNull()?.startCell ?: DayPlan.GRID_SIZE
    val maxBeforeNextCells = (immediateNextStart - target.startCell).coerceAtLeast(target.lengthCells)

    // 2) 다음 블록 및 하루 끝(144)과 겹치지 않으면 즉시 연장
    if (desiredEnd <= immediateNextStart && desiredEnd <= DayPlan.GRID_SIZE) {
        val nextBlocks = sorted.map {
            if (it.id == blockId) it.copy(lengthCells = newCells) else it
        }
        return GoalEditPlanResult(
            appliedImmediately = true,
            updatedTodayPlan = copy(blocks = nextBlocks)
        )
    }

    // 3) 겹침 또는 하루 초과 발생 -> 완수 블록과 이미 지난 시각 블록은 이동 대상에서 제외
    val delta = newCells - target.lengthCells
    val movableSubsequent = subsequent.filter { !it.done && it.startCell >= currentGridCell }
    val fixedBlocks = sorted.filter { it.id != blockId && it !in movableSubsequent }

    // 미루기 대상만 밀었을 때 고정 블록(완수/지난 블록)과 충돌하는지 검사
    val shiftedAll = if (desiredEnd <= DayPlan.GRID_SIZE) {
        // 뒤에서 앞으로 최소 필요량만큼 연쇄 밀기(완수 블록은 고정)
        var cursorEnd = desiredEnd
        val movedList = mutableListOf<StudyBlock>()
        var hitFixedCollision = false
        for (b in movableSubsequent) {
            val newStart = maxOf(b.startCell + delta, cursorEnd)
            val newEnd = newStart + b.lengthCells
            val collidesWithFixed = fixedBlocks.any { f ->
                newStart < f.endCellExclusive && f.startCell < newEnd
            }
            if (collidesWithFixed) {
                hitFixedCollision = true
                break
            }
            movedList.add(b.copy(startCell = newStart))
            cursorEnd = newEnd
        }
        if (hitFixedCollision) null else movedList
    } else {
        null
    }

    val allFitInDay = shiftedAll != null && shiftedAll.all { (it.startCell + it.lengthCells) <= DayPlan.GRID_SIZE }
    if (allFitInDay && shiftedAll != null) {
        val updatedTarget = target.copy(lengthCells = newCells)
        val merged = (fixedBlocks + updatedTarget + shiftedAll).sortedBy { it.startCell }
        val lastEnd = merged.maxOfOrNull { it.startCell + it.lengthCells } ?: (updatedTarget.startCell + updatedTarget.lengthCells)
        return GoalEditPlanResult(
            appliedImmediately = false,
            updatedTodayPlan = copy(blocks = merged),
            hasConflict = true,
            availableActions = buildList {
                add(GoalOverlapAction.PUSH_ALL)
                if (maxBeforeNextCells > target.lengthCells) add(GoalOverlapAction.TRUNCATE_TO_NEXT)
                add(GoalOverlapAction.CANCEL)
            },
            movedBlockCount = shiftedAll.size,
            truncatedMaxMinutes = maxBeforeNextCells * DayPlan.MINUTES_PER_CELL,
            lastBlockEndTimeText = DayPlan.formatCellTime(lastEnd.coerceAtMost(DayPlan.GRID_SIZE)),
            canPushAllInDay = true,
            canPushAndRollover = false
        )
    }

    // 하루 범위(05:00)를 넘기는 경우 -> 가능한 만큼만 미루고 넘친 블록은 내일로 이월 가능한지 판단
    var rolloverFeasible = false
    val overflowCandidates = mutableListOf<StudyBlock>()
    val keepInTodayMoved = mutableListOf<StudyBlock>()

    if (desiredEnd <= DayPlan.GRID_SIZE && shiftedAll != null) {
        shiftedAll.forEach { b ->
            if ((b.startCell + b.lengthCells) <= DayPlan.GRID_SIZE) {
                keepInTodayMoved.add(b)
            } else {
                overflowCandidates.add(b)
            }
        }
        if (overflowCandidates.isNotEmpty() && tomorrowPlan != null) {
            rolloverFeasible = canPlaceAllBlocksInEmptySlots(tomorrowPlan, overflowCandidates)
        }
    }

    val actions = buildList {
        if (rolloverFeasible) add(GoalOverlapAction.PUSH_AND_ROLLOVER)
        if (maxBeforeNextCells > target.lengthCells) add(GoalOverlapAction.TRUNCATE_TO_NEXT)
        add(GoalOverlapAction.CANCEL)
    }
    val previewMerged = (fixedBlocks + target.copy(lengthCells = newCells) + keepInTodayMoved).sortedBy { it.startCell }
    val previewLastEnd = previewMerged.maxOfOrNull { it.endCellExclusive } ?: desiredEnd.coerceAtMost(DayPlan.GRID_SIZE)

    return GoalEditPlanResult(
        appliedImmediately = false,
        updatedTodayPlan = copy(blocks = previewMerged),
        hasConflict = true,
        availableActions = actions,
        movedBlockCount = keepInTodayMoved.size,
        rolloverBlocks = overflowCandidates,
        truncatedMaxMinutes = maxBeforeNextCells * DayPlan.MINUTES_PER_CELL,
        lastBlockEndTimeText = DayPlan.formatCellTime(previewLastEnd),
        canPushAllInDay = false,
        canPushAndRollover = rolloverFeasible
    )
}

fun DayPlan.applyGoalTruncateToNext(blockId: String): DayPlan {
    val sorted = blocks.sortedBy { it.startCell }
    val target = sorted.firstOrNull { it.id == blockId } ?: return this
    val nextStart = sorted.firstOrNull { it.startCell >= target.endCellExclusive && it.id != blockId }?.startCell
        ?: DayPlan.GRID_SIZE
    val maxCells = (nextStart - target.startCell).coerceAtLeast(target.lengthCells)
    return copy(blocks = sorted.map { if (it.id == blockId) it.copy(lengthCells = maxCells) else it })
}

// =========================================================================
// U6: 다른 날짜 일정 가져오기(이관 / 복사) 및 내일로 이월
// =========================================================================

enum class BlockPlacementMode {
    KEEP_ORIGINAL_TIME,
    AUTO_EMPTY_SLOTS
}

enum class BlockConflictResolution {
    OVERWRITE,
    MOVE_TO_EMPTY,
    EXCLUDE
}

data class CrossDateImportResult(
    val updatedSourcePlan: DayPlan,
    val updatedTargetPlan: DayPlan,
    val importedCount: Int,
    val skippedCount: Int,
    val conflictingBlockIds: Set<String> = emptySet(),
    val needsConflictChoice: Boolean = false
)

fun findEarliestEmptySlot(occupied: BooleanArray, lengthCells: Int): Int? {
    val need = lengthCells.coerceAtLeast(1)
    if (need > DayPlan.GRID_SIZE) return null
    var run = 0
    for (c in 0 until DayPlan.GRID_SIZE) {
        if (!occupied[c]) {
            run++
            if (run == need) {
                return c - need + 1
            }
        } else {
            run = 0
        }
    }
    return null
}

fun canPlaceAllBlocksInEmptySlots(targetPlan: DayPlan, incoming: List<StudyBlock>): Boolean {
    val occupied = BooleanArray(DayPlan.GRID_SIZE)
    targetPlan.blocks.forEach { b ->
        for (c in b.startCell until b.endCellExclusive) {
            if (c in occupied.indices) occupied[c] = true
        }
    }
    for (b in incoming) {
        val start = findEarliestEmptySlot(occupied, b.lengthCells) ?: return false
        for (c in start until (start + b.lengthCells)) {
            occupied[c] = true
        }
    }
    return true
}

/**
 * U6: 다른 날짜 블록들을 오늘/내일 시간표로 이관 또는 복사합니다.
 * - 복사(`isMove = false`): 항상 미완수(`done = false`) 상태로 복사하고 원본은 유지합니다.
 * - 이관(`isMove = true`): 배치 성공한 블록과 해당 원본 할 일 항목까지 삭제해 완전히 이동합니다.
 */
fun executeCrossDateBlockTransfer(
    sourcePlan: DayPlan,
    targetPlan: DayPlan,
    selectedBlockIds: Set<String>,
    isMove: Boolean,
    placementMode: BlockPlacementMode,
    conflictResolution: BlockConflictResolution? = null
): CrossDateImportResult {
    val selected = sourcePlan.blocks
        .filter { it.id in selectedBlockIds }
        .sortedBy { it.startCell }
    if (selected.isEmpty()) {
        return CrossDateImportResult(
            updatedSourcePlan = sourcePlan,
            updatedTargetPlan = targetPlan,
            importedCount = 0,
            skippedCount = 0
        )
    }

    val occupied = BooleanArray(DayPlan.GRID_SIZE)
    targetPlan.blocks.forEach { b ->
        for (c in b.startCell until b.endCellExclusive) {
            if (c in occupied.indices) occupied[c] = true
        }
    }

    val conflictingIds = selected.filter { b ->
        placementMode == BlockPlacementMode.KEEP_ORIGINAL_TIME &&
            (b.startCell until b.endCellExclusive).any { c -> c in occupied.indices && occupied[c] }
    }.map { it.id }.toSet()

    if (conflictingIds.isNotEmpty() && conflictResolution == null) {
        return CrossDateImportResult(
            updatedSourcePlan = sourcePlan,
            updatedTargetPlan = targetPlan,
            importedCount = 0,
            skippedCount = 0,
            conflictingBlockIds = conflictingIds,
            needsConflictChoice = true
        )
    }

    val mutableTargetTasks = targetPlan.tasks.toMutableList()
    val assignedTaskIdBySourceKey = HashMap<String, String>()

    fun ensureTargetTaskFor(block: StudyBlock): String {
        val srcKey = block.chipKey.ifBlank { block.id }
        assignedTaskIdBySourceKey[srcKey]?.let { return it }

        val freshTaskId = newTaskId()
        val newTask = DayTask(
            id = freshTaskId,
            category = block.categoryName,
            task = block.label,
            done = false,
            entries = listOfNotNull(block.entry),
            chipColorHexes = mapOf("0" to block.colorHex),
            chipColorTokenIds = block.colorTokenId?.let { mapOf("0" to it) }.orEmpty(),
            chipColorUserFixed = if (block.isUserFixedColor) setOf("0") else emptySet()
        )
        val blankIdx = mutableTargetTasks.indexOfFirst { it.isBlank }
        if (blankIdx >= 0) {
            mutableTargetTasks[blankIdx] = newTask
        } else {
            mutableTargetTasks.add(newTask)
        }
        assignedTaskIdBySourceKey[srcKey] = freshTaskId
        return freshTaskId
    }

    var workingTarget = targetPlan
    val placedSourceIds = linkedSetOf<String>()
    val skippedIds = linkedSetOf<String>()
    val newBlocksToAdd = mutableListOf<StudyBlock>()

    for (block in selected) {
        val isConflicting = block.id in conflictingIds
        val targetStart: Int? = when {
            placementMode == BlockPlacementMode.AUTO_EMPTY_SLOTS -> {
                findEarliestEmptySlot(occupied, block.lengthCells)
            }
            !isConflicting -> block.startCell
            conflictResolution == BlockConflictResolution.OVERWRITE -> {
                val range = (block.startCell until block.endCellExclusive).toList()
                workingTarget = workingTarget.eraseCells(range)
                range.forEach { if (it in occupied.indices) occupied[it] = true }
                block.startCell
            }
            conflictResolution == BlockConflictResolution.MOVE_TO_EMPTY -> {
                findEarliestEmptySlot(occupied, block.lengthCells)
            }
            else -> null
        }

        if (targetStart == null) {
            skippedIds.add(block.id)
            continue
        }

        for (c in targetStart until (targetStart + block.lengthCells).coerceAtMost(DayPlan.GRID_SIZE)) {
            occupied[c] = true
        }
        val mappedTaskId = ensureTargetTaskFor(block)
        val copiedBlock = block.copy(
            id = newBlockId(),
            taskId = mappedTaskId,
            chipIndex = 0,
            startCell = targetStart,
            done = false
        )
        newBlocksToAdd.add(copiedBlock)
        placedSourceIds.add(block.id)
    }

    val mergedTargetBlocks = (workingTarget.blocks + newBlocksToAdd).sortedBy { it.startCell }
    val updatedTarget = workingTarget.copy(
        tasks = mutableTargetTasks,
        blocks = mergedTargetBlocks
    )

    val updatedSource = if (isMove && placedSourceIds.isNotEmpty()) {
        removeMovedBlocksAndTasksFromSource(sourcePlan, placedSourceIds)
    } else {
        sourcePlan
    }

    return CrossDateImportResult(
        updatedSourcePlan = updatedSource,
        updatedTargetPlan = updatedTarget,
        importedCount = placedSourceIds.size,
        skippedCount = skippedIds.size,
        conflictingBlockIds = conflictingIds,
        needsConflictChoice = false
    )
}

private fun removeMovedBlocksAndTasksFromSource(
    sourcePlan: DayPlan,
    movedBlockIds: Set<String>
): DayPlan {
    val movedBlocks = sourcePlan.blocks.filter { it.id in movedBlockIds }
    val movedChipKeys = movedBlocks.map { it.chipKey }.toSet()
    val remainingBlocks = sourcePlan.blocks.filterNot { it.id in movedBlockIds }.toMutableList()

    val updatedTasks = sourcePlan.tasks.mapIndexed { rowIdx, task ->
        val effTaskId = task.id.ifBlank { "row_$rowIdx" }
        val taskTokens = splitCommaLocal(task.task)
        val catTokens = splitCommaLocal(task.category)
        val hasMovedInRow = movedChipKeys.any { it.startsWith("${effTaskId}::") }
        if (!hasMovedInRow) return@mapIndexed task

        if (taskTokens.isNotEmpty()) {
            val remainingTokens = mutableListOf<String>()
            val remainingCategories = mutableListOf<String>()
            val keptOldToNewIdx = HashMap<Int, Int>()
            val remainingEntries = mutableListOf<DayTaskEntry>()
            val entryPool = task.entries.toMutableList()

            taskTokens.forEachIndexed { chipIdx, token ->
                val norm = normTokenLocal(token)
                val eIdx = entryPool.indexOfFirst {
                    it.displayTitle.equals(token, ignoreCase = true) || normTokenLocal(it.displayTitle) == norm
                }
                val matchedEntry = if (eIdx >= 0) entryPool.removeAt(eIdx) else null
                val chipKey = "${effTaskId}::${chipIdx}"
                val stillHasOtherBlock = remainingBlocks.any { it.chipKey == chipKey }
                if (chipKey !in movedChipKeys || stillHasOtherBlock) {
                    val newIdx = remainingTokens.size
                    remainingTokens.add(token)
                    keptOldToNewIdx[chipIdx] = newIdx
                    matchedEntry?.let { remainingEntries.add(it) }
                    if (catTokens.size == taskTokens.size) {
                        remainingCategories.add(catTokens[chipIdx])
                    }
                }
            }

            if (remainingTokens.isEmpty()) {
                DayTask()
            } else {
                for (i in remainingBlocks.indices) {
                    val b = remainingBlocks[i]
                    if (b.taskId == effTaskId) {
                        val mappedIdx = keptOldToNewIdx[b.chipIndex] ?: b.chipIndex
                        remainingBlocks[i] = b.copy(chipIndex = mappedIdx)
                    }
                }
                val newCat = if (catTokens.size == taskTokens.size) {
                    remainingCategories.joinToString(", ")
                } else {
                    task.category
                }
                val rowStillHasBlocks = remainingBlocks.any { it.taskId == effTaskId }
                val rowAllDone = rowStillHasBlocks && remainingBlocks.filter { it.taskId == effTaskId }.all { it.done }
                val remappedHexes = LinkedHashMap<String, String>()
                val remappedTokens = LinkedHashMap<String, String>()
                val remappedFixed = LinkedHashSet<String>()
                keptOldToNewIdx.forEach { (oldIdx, newIdx) ->
                    val oldKey = oldIdx.toString()
                    val newKey = newIdx.toString()
                    task.chipColorHexes[oldKey]?.let { remappedHexes[newKey] = it }
                    task.chipColorTokenIds[oldKey]?.let { remappedTokens[newKey] = it }
                    if (oldKey in task.chipColorUserFixed) remappedFixed.add(newKey)
                }
                task.copy(
                    category = newCat,
                    task = remainingTokens.joinToString(", "),
                    done = if (rowStillHasBlocks) rowAllDone else false,
                    entries = remainingEntries,
                    chipColorHexes = remappedHexes,
                    chipColorTokenIds = remappedTokens,
                    chipColorUserFixed = remappedFixed
                )
            }
        } else {
            DayTask()
        }
    }

    return sourcePlan.copy(
        tasks = updatedTasks,
        blocks = remainingBlocks
    )
}
