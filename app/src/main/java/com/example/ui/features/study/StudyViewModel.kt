package com.example.ui.features.study

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.data.local.AppContainer
import com.example.data.local.LearningDataReadiness
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.domain.alarm.TimerRuntimeState
import kotlinx.coroutines.flow.StateFlow

/**
 * 학습 관리(학습 계획 · 학습 기록 · 진도 관리 · 과목 관리) 공용 ViewModel.
 *
 * - [AppContainer]의 학습 저장소([com.example.data.repository.SubjectManagementRepository],
 *   [com.example.data.repository.ProgressManagementRepository]) 및 표시 설정,
 *   스톱워치 실행 상태를 독립 학습 Activity와 태블릿 2분할 화면에서 일관되게 제공합니다.
 */
class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val subjectRepository = container.subjectRepository
    val progressRepository = container.progressRepository
    val settingsRepository = container.appSettingsRepository
    val timerRuntimeController = container.timerRuntimeController

    val learningReadiness: StateFlow<LearningDataReadiness> = container.learningReadiness
    val progressAllDisplayMode: StateFlow<ProgressAllDisplayMode> = settingsRepository.progressAllDisplayMode
    val progressPrimaryFirstType: StateFlow<MaterialType> = settingsRepository.progressPrimaryFirstType
    val timerRuntimeState: StateFlow<TimerRuntimeState> = timerRuntimeController.state
}
