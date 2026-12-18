package com.example.ui.features.exam

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.CustomSound
import com.example.ui.screens.ExamOperationItemId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 시험 운영(타종 관리 / 시험장 모드 / 타종 음원 관리 / 시험 진행 시간표) 4개 독립 Activity가
 * 공용 [AppContainer] 데이터 계층을 공유하도록 연결하는 ViewModel.
 */
class ExamOperationViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository
    val timerRuntimeController = container.timerRuntimeController

    val allCustomSounds: StateFlow<List<CustomSound>> = soundRepository.allCustomSounds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume
    val developerModeEnabled: StateFlow<Boolean> = settingsRepository.developerModeEnabled

    private val _activeExamItem = MutableStateFlow(ExamOperationItemId.BELL_MANAGEMENT)
    val activeExamItem: StateFlow<ExamOperationItemId> = _activeExamItem.asStateFlow()

    fun setActiveExamItem(item: ExamOperationItemId) {
        _activeExamItem.value = item
    }
}
