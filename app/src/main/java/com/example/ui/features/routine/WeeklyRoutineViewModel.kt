package com.example.ui.features.routine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.repository.WeeklyRoutineRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WeeklyRoutineViewModel(
    private val repository: WeeklyRoutineRepository
) : ViewModel() {

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val routines: StateFlow<List<WeeklyRoutineItem>> = repository
        .getAllRoutines()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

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

    class Factory(private val repository: WeeklyRoutineRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(WeeklyRoutineViewModel::class.java)) {
                return WeeklyRoutineViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
