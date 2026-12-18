package com.example.ui.features.stopwatch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.TimerScreen
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 스톱워치 공통 기능 화면.
 *
 * - [com.example.MainActivity] 스톱워치 탭과 독립 [com.mins822.csattime.stopwatch.StopwatchActivity]가
 *   동일한 Compose 화면([TimerScreen])을 재사용하여 UI와 실행 상태를 완벽히 일치시킵니다.
 * - [StopwatchViewModel]이 전달되면 공용 [com.example.domain.alarm.TimerRuntimeController] 실행 상태를
 *   실시간으로 구독하여 상단/하단 크롬 상태를 동기화합니다.
 */
@Composable
fun StopwatchScreen(
    onPlayAlarmSound: (String, Float) -> Unit,
    viewModel: SoundViewModel? = null,
    stopwatchViewModel: StopwatchViewModel? = null,
    csatTimerVm: CsatTimerViewModel? = null,
    isActiveTab: Boolean = true,
    contentScaleProvider: () -> Float = { 1f },
    bottomNavInsetDp: Dp = 0.dp,
    sidebarInsetDp: Dp = 0.dp,
    onFullscreenChanged: (Boolean) -> Unit = {},
    onTimerThemePrefChanged: (CsatThemePref) -> Unit = {},
    onLeftOverlayActiveChanged: (Boolean) -> Unit = {},
    onTimerRunningChanged: (Boolean) -> Unit = {},
    onTimerModalOpenChanged: (Boolean) -> Unit = {},
    onNavigateToReservationTab: () -> Unit = {},
    onSwitchToBellMode: () -> Unit = {}
) {
    if (stopwatchViewModel != null) {
        val runtimeState by stopwatchViewModel.runtimeState.collectAsStateWithLifecycle()
        LaunchedEffect(runtimeState.isStopwatchRunning) {
            onTimerRunningChanged(runtimeState.isStopwatchRunning)
        }
    }

    TimerScreen(
        onPlayAlarmSound = onPlayAlarmSound,
        viewModel = viewModel,
        csatTimerVm = csatTimerVm,
        isStopwatchMode = true,
        isActiveTab = isActiveTab,
        contentScaleProvider = contentScaleProvider,
        bottomNavInsetDp = bottomNavInsetDp,
        sidebarInsetDp = sidebarInsetDp,
        onFullscreenChanged = onFullscreenChanged,
        onTimerThemePrefChanged = onTimerThemePrefChanged,
        onLeftOverlayActiveChanged = onLeftOverlayActiveChanged,
        onTimerRunningChanged = onTimerRunningChanged,
        onTimerModalOpenChanged = onTimerModalOpenChanged,
        onNavigateToReservationTab = onNavigateToReservationTab,
        onSwitchToBellMode = onSwitchToBellMode
    )
}
