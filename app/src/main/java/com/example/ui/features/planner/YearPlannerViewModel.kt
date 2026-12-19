package com.example.ui.features.planner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.repository.PlannerRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class YearPlannerViewModel(
    private val repository: PlannerRepository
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
                if (item.id != 0L) {
                    repository.deleteItemById(item.id)
                } else {
                    repository.deleteItem(item)
                }
                onSuccess()
            } catch (t: Throwable) {
                _errorMessage.value = t.message?.takeIf { it.isNotBlank() } ?: "DELETE_FAILED"
            } finally {
                _isSaving.value = false
            }
        }
    }

    class Factory(private val repository: PlannerRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(YearPlannerViewModel::class.java)) {
                return YearPlannerViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
