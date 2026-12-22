package com.example.ui.features.routine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.planner.AnnualPlanLevel
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.repository.AnnualStudyPlanRepository
import com.example.data.repository.DailyPlanRepository
import com.example.data.repository.WeeklyRoutineRepository
import com.example.ui.screens.WeeklyApplyConflictMode
import com.example.ui.screens.WeeklyApplyResult
import com.example.ui.screens.applyWeeklyRoutinesToDayPlan
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyRoutineViewModel(
    private val repository: WeeklyRoutineRepository,
    private val dailyPlanRepository: DailyPlanRepository? = null,
    private val annualStudyPlanRepository: AnnualStudyPlanRepository? = null
) : ViewModel() {

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _weekReferenceDate = MutableStateFlow(PlannerDate.today())

    val routines: StateFlow<List<WeeklyRoutineItem>> = repository
        .getAllRoutines()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val monthlyPlans: StateFlow<List<AnnualStudyPlanEntity>> = (
        annualStudyPlanRepository?.observeAllPlans()?.map { plans ->
            plans.filter { it.planLevel == AnnualPlanLevel.MONTHLY_PLAN }
        } ?: flowOf(emptyList())
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /**
     * 현재 주(월~일)의 날짜별 완료 키 집합 (`"${routineId}::${dateKey}"`).
     * 주가 바뀌어 기준 날짜가 갱신되면 새 주의 dateKey 목록을 구독하므로 자동으로 미완료 상태가 됩니다.
     */
    val completedRoutineKeys: StateFlow<Set<String>> = _weekReferenceDate
        .flatMapLatest { base ->
            val weekKeys = (1..7).map { dow ->
                PlannerDate.currentWeekDateForIsoDay(dow, base).toIsoString()
            }
            repository.observeCompletionsForDates(weekKeys).map { list ->
                list.mapTo(hashSetOf()) { completionKey(it.routineId, it.dateKey) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    fun updateWeekReferenceDate(date: PlannerDate) {
        if (_weekReferenceDate.value != date) {
            _weekReferenceDate.value = date
        }
    }

    fun toggleCompletion(routineId: Long, dateKey: String, completed: Boolean) {
        if (routineId <= 0L || dateKey.isBlank()) return
        viewModelScope.launch {
            runCatching {
                repository.setCompletion(routineId = routineId, dateKey = dateKey, completed = completed)
            }
        }
    }

    suspend fun applyRoutinesToDate(
        targetDate: PlannerDate,
        routines: List<WeeklyRoutineItem>,
        conflictMode: WeeklyApplyConflictMode? = null
    ): WeeklyApplyResult {
        val dayRepo = dailyPlanRepository
            ?: return WeeklyApplyResult(
                updatedPlan = com.example.data.model.planner.DayPlan.blank(targetDate),
                appliedCount = 0
            )
        val currentPlan = dayRepo.load(targetDate)
        val result = applyWeeklyRoutinesToDayPlan(
            targetPlan = currentPlan,
            routines = routines,
            conflictMode = conflictMode
        )
        if (!result.needsConflictChoice && result.appliedCount > 0) {
            dayRepo.save(result.updatedPlan)
        }
        return result
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun saveRoutine(
        id: Long = 0L,
        content: String,
        dayOfWeek: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        type: RoutineType = RoutineType.BLOCK,
        colorHex: String = "",
        linkedAnnualPlanId: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            _errorMessage.value = "EMPTY_CONTENT"
            return
        }
        val startTotal = startHour * 60 + startMinute
        val endTotal = endHour * 60 + endMinute
        if (endTotal <= startTotal) {
            _errorMessage.value = "INVALID_TIME_RANGE"
            return
        }
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                // 사용자가 직접 추가/수정한 루틴은 수동 루틴(isAutoSynced = false)으로 보존합니다.
                repository.saveRoutine(
                    WeeklyRoutineItem(
                        id = id,
                        content = trimmed,
                        type = type,
                        dayOfWeek = dayOfWeek.coerceIn(1, 7),
                        startHour = startHour.coerceIn(0, 23),
                        startMinute = startMinute.coerceIn(0, 59),
                        endHour = endHour.coerceIn(0, 23),
                        endMinute = endMinute.coerceIn(0, 59),
                        colorHex = colorHex,
                        isAutoSynced = false,
                        sourceDateKey = null,
                        sourceBlockId = null,
                        linkedAnnualPlanId = linkedAnnualPlanId?.trim()?.takeIf { it.isNotEmpty() }
                    )
                )
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "SAVE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun deleteRoutine(
        item: WeeklyRoutineItem,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                if (item.id != 0L) {
                    repository.deleteRoutineById(item.id)
                } else {
                    repository.deleteRoutine(item)
                }
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "DELETE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    class Factory(
        private val repository: WeeklyRoutineRepository,
        private val dailyPlanRepository: DailyPlanRepository? = null,
        private val annualStudyPlanRepository: AnnualStudyPlanRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(WeeklyRoutineViewModel::class.java)) {
                return WeeklyRoutineViewModel(repository, dailyPlanRepository, annualStudyPlanRepository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    companion object {
        fun completionKey(routineId: Long, dateKey: String): String = "${routineId}::${dateKey}"
    }
}
