package com.example.ui.features.planner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.planner.BlockConflictResolution
import com.example.data.model.planner.BlockPlacementMode
import com.example.data.model.planner.CrossDateImportResult
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayResolution
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyChip
import com.example.data.model.planner.eraseCells
import com.example.data.model.planner.newTaskId
import com.example.data.model.planner.paintCellsWithChip
import com.example.data.model.planner.persistResolvedChipColors
import com.example.data.model.planner.reconcileBlocksWithTasks
import com.example.data.repository.DailyPlanRepository
import com.example.data.repository.PlannerRepository
import com.example.data.repository.WeeklyRoutineRepository
import com.example.ui.screens.buildAutoSyncedWeeklyRoutinesFromBlocks
import com.example.ui.screens.extractAutoSyncedYearContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 일일 플래너 편집 상태 홀더 (v23+: 하루 1장 `planIndex = 0` + 칩 기반 블록 타임테이블).
 */
class DayPlannerViewModel(
    private val repository: DailyPlanRepository,
    private val plannerRepository: PlannerRepository? = null,
    private val weeklyRoutineRepository: WeeklyRoutineRepository? = null
) : ViewModel() {

    private sealed interface SaveCommand {
        data class Upsert(val plan: DayPlan) : SaveCommand
    }

    var plans: List<DayPlan> by mutableStateOf(listOf(DayPlan.blank(PlannerDate.today(), planIndex = 0)))
        private set

    val plan: DayPlan
        get() = plans.firstOrNull() ?: DayPlan.blank(currentDate ?: PlannerDate.today(), planIndex = 0)

    /** 해당 날짜 로드가 끝나기 전에는 입력을 무시합니다. */
    var isLoaded: Boolean by mutableStateOf(false)
        private set

    private var currentDate: PlannerDate? = null
    private val dirtyIndices = linkedSetOf<Int>()
    private var debounceJob: Job? = null
    private var loadJob: Job? = null

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveQueue = Channel<SaveCommand>(Channel.UNLIMITED)

    init {
        ioScope.launch {
            for (cmd in saveQueue) {
                when (cmd) {
                    is SaveCommand.Upsert -> {
                        val savedPlan = cmd.plan
                        runCatching { repository.save(savedPlan) }
                        // 일일 → 연간 자동 반영 (수동 content·수동 별표 보존, autoSyncedContent·isDailyStarHighlighted 전용)
                        plannerRepository?.let { pRepo ->
                            val autoContent = extractAutoSyncedYearContent(savedPlan)
                            runCatching {
                                pRepo.syncAutoContentForDate(
                                    year = savedPlan.date.year,
                                    month = savedPlan.date.month,
                                    day = savedPlan.date.day,
                                    autoSyncedContent = autoContent,
                                    isDailyStarHighlighted = savedPlan.hasImportantTask
                                )
                            }
                        }
                        // 일일 → 주간 자동 반영 (시간표 블록만, originRoutineId == null, 수동 루틴 보존)
                        weeklyRoutineRepository?.let { wRepo ->
                            val autoRoutines = buildAutoSyncedWeeklyRoutinesFromBlocks(savedPlan)
                            runCatching {
                                wRepo.replaceAutoSyncedForDayOfWeek(
                                    dayOfWeek = savedPlan.date.dayOfWeekIso,
                                    sourceDateKey = savedPlan.date.toIsoString(),
                                    newItems = autoRoutines
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun setDate(date: PlannerDate, forceReload: Boolean = false) {
        if (currentDate == date && !forceReload) return
        flush()
        currentDate = date
        isLoaded = false
        plans = listOf(DayPlan.blank(date, planIndex = 0))
        dirtyIndices.clear()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val loaded = runCatching { repository.load(date) }
                .getOrElse { DayPlan.blank(date, planIndex = 0) }
            if (currentDate == date) {
                plans = listOf(loaded)
                dirtyIndices.clear()
                isLoaded = true
            }
        }
    }

    fun reload() {
        val date = currentDate ?: return
        setDate(date, forceReload = true)
    }

    fun setDdayText(planIndex: Int, value: String) = mutate(planIndex) { copy(ddayText = value) }

    fun setPlaylist(planIndex: Int, value: String) = mutate(planIndex) { copy(playlist = value) }

    fun setMemo(planIndex: Int, value: String) = mutate(planIndex) { copy(memo = value) }

    fun updateTask(planIndex: Int, taskIndex: Int, transform: (DayTask) -> DayTask) = mutate(planIndex) {
        if (taskIndex !in tasks.indices) this
        else {
            val rawUpdated = transform(tasks[taskIndex])
            val ensured = if (rawUpdated.id.isBlank()) rawUpdated.copy(id = newTaskId()) else rawUpdated
            val nextTasks = tasks.toMutableList().also { it[taskIndex] = ensured }
            copy(tasks = nextTasks).reconcileBlocksWithTasks().persistResolvedChipColors()
        }
    }

    /** 일정 입력란 맨 아래에 빈 할 일 행을 추가합니다. */
    fun addTaskRow(planIndex: Int) = mutate(planIndex) {
        copy(tasks = tasks + DayTask(id = newTaskId()))
    }

    fun updateResolution(planIndex: Int, resolutionIndex: Int, transform: (DayResolution) -> DayResolution) =
        mutate(planIndex) {
            if (resolutionIndex !in resolutions.indices) this
            else copy(resolutions = resolutions.toMutableList().also { it[resolutionIndex] = transform(it[resolutionIndex]) })
        }

    fun paintCellsWithChip(
        planIndex: Int,
        chip: StudyChip,
        indices: Collection<Int>,
        erase: Boolean = false
    ) = mutate(planIndex) {
        paintCellsWithChip(chip = chip, indices = indices, erase = erase)
    }

    fun eraseCells(planIndex: Int, indices: Collection<Int>) = mutate(planIndex) {
        eraseCells(indices)
    }

    fun clearTimeBlocks(planIndex: Int) = mutate(planIndex) {
        copy(blocks = emptyList())
    }

    suspend fun importBlocksToToday(
        sourceDate: PlannerDate,
        todayDate: PlannerDate,
        selectedBlockIds: Set<String>,
        isMove: Boolean,
        placementMode: BlockPlacementMode,
        conflictResolution: BlockConflictResolution?
    ): CrossDateImportResult {
        flush()
        val result = repository.executeImportBlocks(
            sourceDate = sourceDate,
            targetDate = todayDate,
            selectedBlockIds = selectedBlockIds,
            isMove = isMove,
            placementMode = placementMode,
            conflictResolution = conflictResolution
        )
        if (!result.needsConflictChoice && result.importedCount > 0) {
            reload()
        }
        return result
    }

    /** 대기 중인 모든 시트의 변경을 즉시 저장 큐에 넣습니다. */
    fun flush() {
        debounceJob?.cancel()
        debounceJob = null
        if (dirtyIndices.isEmpty()) return
        val toFlush = dirtyIndices.toList()
        dirtyIndices.clear()
        val byIndex = plans.associateBy { it.planIndex }
        toFlush.forEach { idx ->
            byIndex[idx]?.let { saveQueue.trySend(SaveCommand.Upsert(it)) }
        }
    }

    private inline fun mutate(planIndex: Int, transform: DayPlan.() -> DayPlan) {
        if (!isLoaded) return
        val pos = plans.indexOfFirst { it.planIndex == planIndex }
        if (pos < 0) return
        val current = plans[pos]
        val next = current.transform()
        if (next == current) return
        plans = plans.toMutableList().also { it[pos] = next }
        dirtyIndices.add(planIndex)
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            flush()
        }
    }

    override fun onCleared() {
        flush()
        saveQueue.close()
        super.onCleared()
    }

    class Factory(
        private val repository: DailyPlanRepository,
        private val plannerRepository: PlannerRepository? = null,
        private val weeklyRoutineRepository: WeeklyRoutineRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DayPlannerViewModel::class.java)) {
                return DayPlannerViewModel(repository, plannerRepository, weeklyRoutineRepository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 500L
    }
}
