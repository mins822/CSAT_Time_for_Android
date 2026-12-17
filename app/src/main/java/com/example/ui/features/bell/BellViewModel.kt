package com.example.ui.features.bell

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.CustomSound
import com.example.domain.alarm.TimerCoordinator
import com.example.domain.alarm.TimerRuntimeState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 타종(CSAT Bell) 기능 전용 ViewModel.
 *
 * - Application 범위 [AppContainer] 및 [TimerRuntimeController]를 공유하여
 *   [MainActivity] 타종 탭과 독립 [com.mins822.csattime.bell.BellActivity]가
 *   동일한 음원·설정·실행 상태를 공유하도록 합니다.
 * - 타종 재생 엔진 및 예약 실행 계층의 생명주기는 Activity와 완전히 분리되어 유지됩니다.
 */
class BellViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository
    val timerRuntimeController = container.timerRuntimeController

    val customSounds: StateFlow<List<CustomSound>> = soundRepository.allCustomSounds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val themeMode: StateFlow<Int> = settingsRepository.themeMode
    val developerModeEnabled: StateFlow<Boolean> = settingsRepository.developerModeEnabled
    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume

    val timerRuntimeState: StateFlow<TimerRuntimeState> = timerRuntimeController.state
    val isCsatTimerActive: StateFlow<Boolean> = TimerCoordinator.isCsatTimerActive

    fun hasActiveTimerSession(): Boolean = timerRuntimeController.hasActiveSession()
}
