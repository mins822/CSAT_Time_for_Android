package com.example.ui.features.planner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.repository.AnnualStudyPlanRepository
import com.example.data.repository.PlannerRepository
import com.example.data.repository.WeeklyRoutineRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class YearPlannerViewModel(
    private val repository: PlannerRepository,
    private val annualStudyPlanRepository: AnnualStudyPlanRepository? = null,
    private val weeklyRoutineRepository: WeeklyRoutineRepository? = null
) : ViewModel() {

    private val _selectedYear = MutableStateFlow(PlannerDate.today().year)
    val selectedYear: StateFlow<Int> = _selectedYear.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val plannerItems: StateFlow<List<PlannerItem>> = _selectedYear
        .flatMapLatest { year -> repository.getItemsForYear(year) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val annualPlans: StateFlow<List<AnnualStudyPlanEntity>> = _selectedYear
        .flatMapLatest { year ->
            annualStudyPlanRepository?.observePlansForYear(year) ?: flowOf(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val annualMilestones: StateFlow<List<AnnualStudyMilestoneEntity>> = _selectedYear
        .flatMapLatest { year ->
            annualStudyPlanRepository?.observeMilestonesForYear(year) ?: flowOf(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val weeklyRoutines: StateFlow<List<WeeklyRoutineItem>> = (
        weeklyRoutineRepository?.getAllRoutines() ?: flowOf(emptyList())
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun changeYear(year: Int) {
        _selectedYear.value = year.coerceIn(1970, 2200)
    }

    fun nextYear() {
        changeYear(_selectedYear.value + 1)
    }

    fun previousYear() {
        changeYear(_selectedYear.value - 1)
    }

    fun clearError() {
        _errorMessage.value = null
    }

    /**
     * 설계서 §4.5:
     * - 빈 내용 저장 = 삭제 동작을 제거하고 명시적 삭제 버튼만 삭제를 수행합니다.
     * - 저장 실패 시 errorMessage를 유지하고 onSuccess를 호출하지 않아 다이얼로그 입력을 보존합니다.
     */
    fun savePlan(
        year: Int,
        month: Int,
        day: Int,
        content: String,
        isHighlighted: Boolean,
        colorHex: String = "",
        id: Long = 0L,
        onSuccess: () -> Unit = {}
    ) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            _errorMessage.value = "EMPTY_CONTENT"
            return
        }
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                repository.saveItem(
                    PlannerItem(
                        id = id,
                        year = year,
                        month = month,
                        day = day,
                        content = trimmed,
                        isHighlighted = isHighlighted,
                        colorHex = colorHex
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

    fun deletePlan(
        item: PlannerItem,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                repository.clearManualContentForDate(item.year, item.month, item.day)
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "DELETE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun saveAnnualPlanWithMilestones(
        plan: AnnualStudyPlanEntity,
        milestones: List<AnnualStudyMilestoneEntity>,
        onSuccess: () -> Unit = {}
    ) {
        val repo = annualStudyPlanRepository ?: return
        if (plan.title.trim().isEmpty()) {
            _errorMessage.value = "EMPTY_TITLE"
            return
        }
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                repo.savePlanWithMilestones(
                    plan = plan.copy(title = plan.title.trim()),
                    milestones = milestones
                )
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "SAVE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun toggleMilestoneCompleted(milestoneId: String, isCompleted: Boolean) {
        val repo = annualStudyPlanRepository ?: return
        viewModelScope.launch {
            runCatching { repo.toggleMilestoneCompleted(milestoneId, isCompleted) }
        }
    }

    fun deleteAnnualPlan(planId: String, onSuccess: () -> Unit = {}) {
        val repo = annualStudyPlanRepository ?: return
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            try {
                repo.deletePlan(planId)
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "DELETE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    /**
     * 기존 주간 루틴의 내용/시간은 덮어쓰지 않고, 월별 계획 연결 ID([WeeklyRoutineItem.linkedAnnualPlanId])만 토글합니다.
     */
    fun toggleRoutineLinkToAnnualPlan(routine: WeeklyRoutineItem, annualPlanId: String) {
        val wRepo = weeklyRoutineRepository ?: return
        val nextLink = if (routine.linkedAnnualPlanId == annualPlanId) null else annualPlanId
        viewModelScope.launch {
            runCatching {
                wRepo.saveRoutine(routine.copy(linkedAnnualPlanId = nextLink))
            }
        }
    }

    /**
     * 월별 학습 계획에 연결된 새 주간 루틴을 추가합니다(기존 루틴을 덮어쓰지 않음).
     */
    fun createLinkedWeeklyRoutine(
        annualPlanId: String,
        content: String,
        dayOfWeek: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        onSuccess: () -> Unit = {}
    ) {
        val wRepo = weeklyRoutineRepository ?: return
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val startTotal = startHour * 60 + startMinute
        val endTotal = endHour * 60 + endMinute
        if (endTotal <= startTotal) return
        viewModelScope.launch {
            runCatching {
                wRepo.saveRoutine(
                    WeeklyRoutineItem(
                        id = 0L,
                        content = trimmed,
                        type = RoutineType.BLOCK,
                        dayOfWeek = dayOfWeek.coerceIn(1, 7),
                        startHour = startHour.coerceIn(0, 23),
                        startMinute = startMinute.coerceIn(0, 59),
                        endHour = endHour.coerceIn(0, 23),
                        endMinute = endMinute.coerceIn(0, 59),
                        colorHex = "",
                        isAutoSynced = false,
                        sourceDateKey = null,
                        sourceBlockId = null,
                        linkedAnnualPlanId = annualPlanId
                    )
                )
            }.onSuccess { onSuccess() }
        }
    }

    class Factory(
        private val repository: PlannerRepository,
        private val annualStudyPlanRepository: AnnualStudyPlanRepository? = null,
        private val weeklyRoutineRepository: WeeklyRoutineRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(YearPlannerViewModel::class.java)) {
                return YearPlannerViewModel(
                    repository = repository,
                    annualStudyPlanRepository = annualStudyPlanRepository,
                    weeklyRoutineRepository = weeklyRoutineRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
