package com.example.ui.features.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.data.local.AppContainer
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import kotlinx.coroutines.flow.StateFlow

/**
 * 앱 전역 설정 상태 전용 ViewModel.
 *
 * - [AppContainer.appSettingsRepository]를 단일 진실 공급원(Single Source of Truth)으로 사용하여
 *   [MainActivity]와 모든 기능별 독립 Activity가 테마·동적 색상·진도 표시·개발자 설정을 실시간 동기화합니다.
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val settingsRepository = container.appSettingsRepository

    val themeMode: StateFlow<Int> = settingsRepository.themeMode
    val dynamicColorEnabled: StateFlow<Boolean> = settingsRepository.dynamicColorEnabled
    val developerModeEnabled: StateFlow<Boolean> = settingsRepository.developerModeEnabled
    val defaultVibrate: StateFlow<Boolean> = settingsRepository.defaultVibrate
    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume
    val liveNotificationsEnabled: StateFlow<Boolean> = settingsRepository.liveNotificationsEnabled
    val progressAllDisplayMode: StateFlow<ProgressAllDisplayMode> = settingsRepository.progressAllDisplayMode
    val progressPrimaryFirstType: StateFlow<MaterialType> = settingsRepository.progressPrimaryFirstType
    val studyGoalReachedAlertEnabled: StateFlow<Boolean> = settingsRepository.studyGoalReachedAlertEnabled
    val mockExamLogRange: StateFlow<com.example.data.repository.MockExamLogRange> = settingsRepository.mockExamLogRange

    fun setThemeMode(mode: Int) = settingsRepository.setThemeMode(mode)
    fun setDynamicColorEnabled(enabled: Boolean) = settingsRepository.setDynamicColorEnabled(enabled)
    fun setDeveloperModeEnabled(enabled: Boolean) = settingsRepository.setDeveloperModeEnabled(enabled)
    fun setDefaultVibrate(enabled: Boolean) = settingsRepository.setDefaultVibrate(enabled)
    fun setDefaultVolume(volume: Float) = settingsRepository.setDefaultVolume(volume)
    fun setStudyGoalReachedAlertEnabled(enabled: Boolean) = settingsRepository.setStudyGoalReachedAlertEnabled(enabled)
    fun setMockExamLogRange(range: com.example.data.repository.MockExamLogRange) = settingsRepository.setMockExamLogRange(range)
}
