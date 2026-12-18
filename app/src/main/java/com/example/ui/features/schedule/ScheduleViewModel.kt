package com.example.ui.features.schedule

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.screens.ScheduleManagementItemId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 일정 관리(시험·모의고사 / 수업·학원 / 개인 일정 / D-Day / 일정 알림) 5개 독립 Activity 전용 ViewModel.
 *
 * - 설계서 §5·§7-2에 따라 `AppContainer.get()`의 `soundRepository`와 `appSettingsRepository`만 구독하며,
 *   학습 초기화(`Need.LEARNING`)를 유발하지 않습니다.
 */
class ScheduleViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository

    val allSchedules: StateFlow<List<SoundSchedule>> = soundRepository.allSchedules
        .map { list -> list.sortedWith(compareBy<SoundSchedule> { it.hour }.thenBy { it.minute }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /**
     * D-Day 화면 1단계: 기존 `sound_groups` 중 `cardDisplayMode == "D_DAY"` 및 목표 날짜가 있는 항목을
     * `yyyy-MM-dd` 오름차순으로 제공합니다.
     */
    val dDayGroups: StateFlow<List<SoundGroup>> = soundRepository.allGroups
        .map { groups ->
            groups.filter { it.cardDisplayMode == "D_DAY" && !it.targetDate.isNullOrBlank() }
                .sortedBy { it.targetDate }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /**
     * 시험·모의고사 일정 1단계: `reservationType == "BELL"`이면서 단발 날짜(`oneTimeDate`)가 지정된 예약을 제공합니다.
     */
    val examBellSchedules: StateFlow<List<SoundSchedule>> = soundRepository.allSchedules
        .map { schedules ->
            schedules.filter { it.reservationType == "BELL" && !it.oneTimeDate.isNullOrBlank() }
                .sortedWith(
                    compareBy<SoundSchedule> { it.oneTimeDate }
                        .thenBy { it.hour }
                        .thenBy { it.minute }
                )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val liveNotificationsEnabled: StateFlow<Boolean> = settingsRepository.liveNotificationsEnabled

    private val _activeScheduleItem = MutableStateFlow(ScheduleManagementItemId.EXAM_MOCK_SCHEDULE)
    val activeScheduleItem: StateFlow<ScheduleManagementItemId> = _activeScheduleItem.asStateFlow()

    fun setActiveScheduleItem(item: ScheduleManagementItemId) {
        _activeScheduleItem.value = item
    }
}
