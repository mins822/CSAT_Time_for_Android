package com.example.ui.features.group

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 타종/예약 그룹 관리 기능 전용 ViewModel.
 *
 * - [AppContainer.soundRepository]를 직접 구독하여 메인 앱과 독립
 *   [com.mins822.csattime.group.GroupManagementActivity] 간 그룹/예약 데이터를 실시간 동기화합니다.
 */
class GroupManagementViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository

    val groups: StateFlow<List<SoundGroup>> = soundRepository.allGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val schedules: StateFlow<List<SoundSchedule>> = soundRepository.allSchedules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    fun toggleGroup(group: SoundGroup) {
        viewModelScope.launch {
            soundRepository.setGroupEnabled(group, !group.isEnabled)
        }
    }

    fun deleteGroup(group: SoundGroup) {
        viewModelScope.launch {
            soundRepository.deleteGroup(group)
        }
    }

    fun deleteGroupOnly(group: SoundGroup) {
        viewModelScope.launch {
            soundRepository.deleteGroupOnly(group)
        }
    }

    fun deleteGroupAndSchedules(group: SoundGroup) {
        viewModelScope.launch {
            soundRepository.deleteGroupAndSchedules(group)
        }
    }
}
