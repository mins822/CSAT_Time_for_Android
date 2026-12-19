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
 * - [plan]은 Compose 스냅샷 상태로 보관해 `BasicTextField` 입력이 같은 프레임에 반영되도록 합니다
 *   (StateFlow를 거치면 IME 조합 중 커서가 튀는 문제가 생길 수 있음).
 * - 저장은 단일 소비자 큐로 직렬화해 오래된 저장이 최신 저장을 덮어쓰지 않게 하고,
 *   ViewModel이 정리된 뒤에도 마지막 저장이 끝까지 수행되도록 별도 IO 스코프를 사용합니다.
 */
class DayPlannerViewModel(
    private val repository: DailyPlanRepository
) : ViewModel() {

    var plan: DayPlan by mutableStateOf(DayPlan.blank(PlannerDate.today()))
        private set

    /** 해당 날짜 로드가 끝나기 전에는 입력을 무시합니다. */
    var isLoaded: Boolean by mutableStateOf(false)
        private set

    private var currentDate: PlannerDate? = null
    private var dirty = false
    private var debounceJob: Job? = null
    private var loadJob: Job? = null

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveQueue = Channel<DayPlan>(Channel.UNLIMITED)

    init {
        ioScope.launch {
            for (snapshot in saveQueue) {
                runCatching { repository.save(snapshot) }
            }
        }
    }

    fun setDate(date: PlannerDate) {
        if (currentDate == date) return
        flush()
        currentDate = date
        isLoaded = false
        plan = DayPlan.blank(date)
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val loaded = runCatching { repository.load(date) }.getOrElse { DayPlan.blank(date) }
            if (currentDate == date) {
                plan = loaded
                dirty = false
                isLoaded = true
            }
        }
    }

    fun setDdayText(value: String) = mutate { copy(ddayText = value) }

    fun setPlaylist(value: String) = mutate { copy(playlist = value) }

    fun setMemo(value: String) = mutate { copy(memo = value) }

    fun updateTask(index: Int, transform: (DayTask) -> DayTask) = mutate {
        if (index !in tasks.indices) this
        else copy(tasks = tasks.toMutableList().also { it[index] = transform(it[index]) })
    }

    fun updateResolution(index: Int, transform: (DayResolution) -> DayResolution) = mutate {
        if (index !in resolutions.indices) this
        else copy(resolutions = resolutions.toMutableList().also { it[index] = transform(it[index]) })
    }

    fun paintCells(indices: Collection<Int>, value: Char) = mutate { withCells(indices, value) }

    fun clearTimeGrid() = mutate { copy(timeGrid = DayPlan.EMPTY_GRID) }

    /** 대기 중인 변경을 즉시 저장 큐에 넣습니다. */
    fun flush() {
        debounceJob?.cancel()
        debounceJob = null
        if (dirty) {
            dirty = false
            saveQueue.trySend(plan)
        }
    }

    private inline fun mutate(transform: DayPlan.() -> DayPlan) {
        if (!isLoaded) return
        val next = plan.transform()
        if (next == plan) return
        plan = next
        dirty = true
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
