package com.example.ui.features.planner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayResolution
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.repository.DailyPlanRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 일일 플래너 편집 상태 홀더.
 *
 * - 하루에 여러 장의 일일 플랜([plans])을 지원하며, 각 시트는 [DayPlan.planIndex]로 구분됩니다.
 * - [plans]는 Compose 스냅샷 상태로 보관해 `BasicTextField` 입력이 같은 프레임에 반영되도록 합니다.
 * - 저장/삭제는 단일 소비자 큐로 직렬화해 오래된 저장이 최신 저장/삭제를 덮어쓰지 않게 합니다.
 */
class DayPlannerViewModel(
    private val repository: DailyPlanRepository
) : ViewModel() {

    private sealed interface SaveCommand {
        data class Upsert(val plan: DayPlan) : SaveCommand
        data class Delete(val date: PlannerDate, val planIndex: Int) : SaveCommand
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
                    is SaveCommand.Upsert -> runCatching { repository.save(cmd.plan) }
                    is SaveCommand.Delete -> runCatching { repository.delete(cmd.date, cmd.planIndex) }
                }
            }
        }
    }

    fun setDate(date: PlannerDate) {
        if (currentDate == date) return
        flush()
        currentDate = date
        isLoaded = false
        plans = listOf(DayPlan.blank(date, planIndex = 0))
        dirtyIndices.clear()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val loaded = runCatching { repository.loadAll(date) }
                .getOrElse { listOf(DayPlan.blank(date, planIndex = 0)) }
            if (currentDate == date) {
                plans = if (loaded.isEmpty()) listOf(DayPlan.blank(date, planIndex = 0)) else loaded
                dirtyIndices.clear()
                isLoaded = true
            }
        }
    }

    /** 현재 날짜에 새 빈 일일 플랜 카드를 맨 아래에 추가합니다. */
    fun addPlan() {
        val date = currentDate ?: return
        if (!isLoaded) return
        val nextIndex = (plans.maxOfOrNull { it.planIndex } ?: -1) + 1
        plans = plans + DayPlan.blank(date, planIndex = nextIndex)
    }

    /** 지정한 일일 플랜 카드를 제거합니다. 마지막 1장은 삭제하지 않고 빈 상태로 유지합니다. */
    fun removePlan(planIndex: Int) {
        val date = currentDate ?: return
        if (!isLoaded) return
        val target = plans.firstOrNull { it.planIndex == planIndex } ?: return
        dirtyIndices.remove(planIndex)
        if (plans.size <= 1) {
            plans = listOf(DayPlan.blank(date, planIndex = target.planIndex))
            saveQueue.trySend(SaveCommand.Delete(date, target.planIndex))
        } else {
            plans = plans.filterNot { it.planIndex == planIndex }
            saveQueue.trySend(SaveCommand.Delete(date, target.planIndex))
        }
    }

    fun setDdayText(planIndex: Int, value: String) = mutate(planIndex) { copy(ddayText = value) }

    fun setPlaylist(planIndex: Int, value: String) = mutate(planIndex) { copy(playlist = value) }

    fun setMemo(planIndex: Int, value: String) = mutate(planIndex) { copy(memo = value) }

    fun updateTask(planIndex: Int, taskIndex: Int, transform: (DayTask) -> DayTask) = mutate(planIndex) {
        if (taskIndex !in tasks.indices) this
        else copy(tasks = tasks.toMutableList().also { it[taskIndex] = transform(it[taskIndex]) })
    }

    /** 일정 입력란 맨 아래에 빈 할 일 행을 추가합니다. */
    fun addTaskRow(planIndex: Int) = mutate(planIndex) {
        copy(tasks = tasks + DayTask())
    }

    fun updateResolution(planIndex: Int, resolutionIndex: Int, transform: (DayResolution) -> DayResolution) =
        mutate(planIndex) {
            if (resolutionIndex !in resolutions.indices) this
            else copy(resolutions = resolutions.toMutableList().also { it[resolutionIndex] = transform(it[resolutionIndex]) })
        }

    fun paintCells(planIndex: Int, indices: Collection<Int>, value: Char) = mutate(planIndex) {
        withCells(indices, value)
    }

    fun clearTimeGrid(planIndex: Int) = mutate(planIndex) { copy(timeGrid = DayPlan.EMPTY_GRID) }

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

    class Factory(private val repository: DailyPlanRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DayPlannerViewModel::class.java)) {
                return DayPlannerViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 500L
    }
}
