package com.example.ui.features.reservation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 예약(사운드 알람 스케줄) 기능 전용 ViewModel.
 *
 * - [AppContainer]의 공용 [com.example.data.repository.SoundRepository],
 *   [com.example.data.repository.AppSettingsRepository],
 *   [com.example.data.repository.ScheduleDraftRepository]를 공유합니다.
 * - [SavedStateHandle]로 독립 [com.mins822.csattime.reservation.ReservationActivity] 재구성 시
 *   선택된 그룹 필터를 복원합니다.
 */
class ReservationViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository
    val scheduleDraftRepository = container.scheduleDraftRepository

    val allSchedules: StateFlow<List<SoundSchedule>> = soundRepository.allSchedules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val allGroups: StateFlow<List<SoundGroup>> = soundRepository.allGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val allCustomSounds: StateFlow<List<CustomSound>> = soundRepository.allCustomSounds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val selectedGroupFilterId: StateFlow<Long?> = savedStateHandle.getStateFlow(
        KEY_SELECTED_GROUP_FILTER,
        null
    )

    val defaultVibrate: StateFlow<Boolean> = settingsRepository.defaultVibrate
    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume

    fun setSelectedGroupFilter(groupId: Long?) {
        savedStateHandle[KEY_SELECTED_GROUP_FILTER] = groupId
    }

    fun toggleScheduleEnabled(schedule: SoundSchedule, enabled: Boolean) {
        viewModelScope.launch {
            soundRepository.setScheduleEnabled(schedule, enabled)
        }
    }

    fun deleteSchedule(schedule: SoundSchedule) {
        viewModelScope.launch {
            soundRepository.deleteSchedule(schedule)
        }
    }

    companion object {
        private const val KEY_SELECTED_GROUP_FILTER = "reservation_selected_group_filter_id"
    }
}
