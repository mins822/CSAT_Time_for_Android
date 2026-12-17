package com.example.ui.features.stopwatch

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.subject.LearningRecordEntity
import com.example.domain.alarm.TimerPlanContext
import com.example.domain.alarm.TimerRuntimeState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 스톱워치 기능 전용 ViewModel.
 *
 * - 실행 중 경과 시간, 랩(구간) 기록, 학습 계획 연동 컨텍스트의 소유권은
 *   Application 범위 [com.example.domain.alarm.TimerRuntimeController]에 단일 위임합니다.
 * - [MainActivity] 스톱워치 탭과 독립 [com.mins822.csattime.stopwatch.StopwatchActivity]가
 *   동일한 타이머 세션을 중복 생성 없이 실시간으로 공유합니다.
 */
class StopwatchViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val timerRuntimeController = container.timerRuntimeController
    val settingsRepository = container.appSettingsRepository

    val runtimeState: StateFlow<TimerRuntimeState> = timerRuntimeController.state
    val themeMode: StateFlow<Int> = settingsRepository.themeMode

    fun attachPlanContext(
        planId: String?,
        planItemId: String?,
        subjectId: String?,
        materialId: String?,
        chapterId: String?,
        label: String = ""
    ) {
        if (planId != null ||
            planItemId != null ||
            subjectId != null ||
            materialId != null ||
            chapterId != null ||
            label.isNotBlank()
        ) {
            timerRuntimeController.attachPlanContext(
                planId = planId,
                planItemId = planItemId,
                subjectId = subjectId,
                materialId = materialId,
                chapterId = chapterId,
                label = label
            )
        }
    }

    fun currentPlanContext(): TimerPlanContext = runtimeState.value.stopwatchContext

    fun startStopwatch() {
        timerRuntimeController.launchStartStopwatch()
    }

    fun pauseStopwatch() {
        timerRuntimeController.launchPauseStopwatch()
    }

    fun resumeStopwatch() {
        timerRuntimeController.launchResumeStopwatch()
    }

    fun recordLap() {
        timerRuntimeController.recordStopwatchLap()
    }

    fun cancelStopwatch() {
        timerRuntimeController.launchCancelStopwatch()
    }

    fun finishAndSaveRecord(
        memo: String? = null,
        amountStudied: Int = 0,
        explicitTitle: String? = null,
        onCompleted: (LearningRecordEntity?) -> Unit = {}
    ) {
        viewModelScope.launch {
            val saved = timerRuntimeController.finishStopwatchAndSaveRecord(
                memo = memo,
                amountStudied = amountStudied,
                explicitTitle = explicitTitle
            )
            onCompleted(saved)
        }
    }
}
