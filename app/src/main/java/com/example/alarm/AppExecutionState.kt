package com.example.alarm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 애플리케이션 실행 상태 및 생명주기 관리 열거형
 *
 * A: FOREGROUND - 사용자가 화면을 직접 보고 상호작용하는 상태
 * B: BACKGROUND - 화면에서 벗어났으나 프로세스가 살아있는 상태 (UI 렌더링/애니메이션 중단)
 * C: SCREEN_OFF - 기기 화면이 꺼진 상태
 */
enum class AppExecutionState {
    FOREGROUND,
    BACKGROUND,
    SCREEN_OFF
}

/**
 * 앱 전역 실행 상태 관리자
 * UI 계층의 그리기, 애니메이션, 센서, 불필요한 관찰 루프를 제어합니다.
 */
object AppStateManager {

    private val _executionState = MutableStateFlow(AppExecutionState.BACKGROUND)
    val executionState: StateFlow<AppExecutionState> = _executionState.asStateFlow()

    @Volatile
    private var isScreenInteractive: Boolean = true

    @Volatile
    private var isActivityInForeground: Boolean = false

    /**
     * 액티비티 가시성 변경 반영 (onStart, onResume, onPause, onStop)
     */
    fun setForegroundVisible(visible: Boolean) {
        isActivityInForeground = visible
        evaluateState()
    }

    /**
     * 화면 켜짐/꺼짐 상태 반영
     */
    fun setScreenInteractive(interactive: Boolean) {
        isScreenInteractive = interactive
        evaluateState()
    }

    private fun evaluateState() {
        val newState = when {
            !isScreenInteractive -> AppExecutionState.SCREEN_OFF
            isActivityInForeground -> AppExecutionState.FOREGROUND
            else -> AppExecutionState.BACKGROUND
        }
        if (_executionState.value != newState) {
            _executionState.value = newState
        }
    }

    /**
     * 현재 UI 그리기 및 애니메이션이 활성화되어야 하는 상태인지 판정
     * 오직 앱이 화면 전면에 떠 있을 때(FOREGROUND)만 UI 연산 및 애니메이션을 허용합니다.
     */
    fun isUiRenderingActive(): Boolean {
        return _executionState.value == AppExecutionState.FOREGROUND
    }

    /**
     * 기기 화면이 켜져 있는지(Interactive) 즉시 반환합니다.
     */
    fun isScreenInteractiveNow(): Boolean {
        return isScreenInteractive
    }

    /**
     * 앱이 백그라운드이거나 기기 화면이 꺼진 상태인지 반환합니다.
     */
    fun isBackgroundOrScreenOff(): Boolean {
        return _executionState.value != AppExecutionState.FOREGROUND
    }
}
