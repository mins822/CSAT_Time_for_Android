package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.alarm.TimerWakeLockService
import com.example.data.local.AppContainer
import com.example.ui.components.ClothLiftSurface
import com.example.ui.components.LocalClothLiftConfig
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.screens.timer.CsatAdaptiveTimetablePanel
import com.example.ui.screens.timer.CsatBottomDock
import com.example.ui.screens.timer.CsatBottomLeftPlaybackButton
import com.example.ui.screens.timer.CsatBuilderModal
import com.example.ui.screens.timer.CsatClockStage
import com.example.ui.screens.timer.CsatFormFactor
import com.example.ui.screens.timer.CsatInfoModal
import com.example.ui.screens.timer.CsatPalettes
import com.example.ui.screens.timer.CsatTimerPhase
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.screens.timer.CsatToastOverlay
import com.example.ui.screens.timer.CsatTopLeftMenuOverlay
import com.example.ui.screens.timer.CsatTopRightTimetableToggle
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

@Composable
fun TimerScreen(
    onPlayAlarmSound: (String, Float) -> Unit,
    viewModel: SoundViewModel? = null,
    isStopwatchMode: Boolean = false,
    isActiveTab: Boolean = true,
    contentScaleProvider: () -> Float = { 1f },
    bottomNavInsetDp: Dp = 0.dp,
    sidebarInsetDp: Dp = 0.dp,
    onFullscreenChanged: (Boolean) -> Unit = {},
    onTimerThemePrefChanged: (com.example.ui.screens.timer.CsatThemePref) -> Unit = {},
    onLeftOverlayActiveChanged: (Boolean) -> Unit = {},
    onTimerRunningChanged: (Boolean) -> Unit = {},
    onTimerModalOpenChanged: (Boolean) -> Unit = {},
    onNavigateToReservationTab: () -> Unit = {},
    onSwitchToBellMode: () -> Unit = {},
    csatTimerVm: CsatTimerViewModel? = null
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val view = LocalView.current
    val density = LocalDensity.current

    val timerVm: CsatTimerViewModel = csatTimerVm ?: viewModel()
    val liveState by timerVm.uiState.collectAsStateWithLifecycle()
    val runtimeTimerState by timerVm.timerRuntimeState.collectAsStateWithLifecycle()
    val studySessionController = remember(context) { AppContainer.get(context).studySessionController }
    val conflictScope = rememberCoroutineScope()
    var pendingStudyConflictAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun runWithStudyConflictCheck(action: () -> Unit) {
        if (studySessionController.hasActiveSession()) {
            pendingStudyConflictAction = action
        } else {
            action()
        }
    }

    LaunchedEffect(isActiveTab, isStopwatchMode) {
        if (isActiveTab) {
            timerVm.setStopwatchMode(isStopwatchMode)
        }
    }

    // 슬라이드 전환 중 퇴장 중인 이전 탭(타종 ↔ 스톱워치)이 새 탭의 모드로 돌변하지 않도록
    // 활성 상태의 마지막 스냅샷을 유지하고, 진입 첫 프레임에도 목표 모드로 즉시 정렬
    val frozenStateHolder = remember { mutableStateOf(liveState) }
    if (isActiveTab) {
        val alignedLive = if (liveState.isStopwatchMode == isStopwatchMode) {
            liveState
        } else {
            liveState.copy(
                isStopwatchMode = isStopwatchMode,
                phase = CsatTimerPhase.IDLE,
                isPaused = false,
                isFinished = false,
                isTimetableOpen = false,
                clothLiftH = 0f,
                kTicks = 0f,
                kHands = 0f,
                kLabels = 0f,
                elapsedSec = 0.0,
                currentClockSec = if (isStopwatchMode) 0.0 else liveState.activePreset.startSec.toDouble()
            )
        }
        frozenStateHolder.value = alignedLive
    }
    val state = frozenStateHolder.value

    // Sync custom sounds & developer mode from SoundViewModel so uploaded bell files work seamlessly
    val customSounds = if (viewModel != null) {
        viewModel.allCustomSounds.collectAsState(initial = emptyList()).value
    } else emptyList()
    val developerModeEnabled = if (viewModel != null) {
        viewModel.developerModeEnabled.collectAsState().value
    } else false

    SideEffect {
        if (isActiveTab) {
            timerVm.syncCustomSounds(customSounds)
        }
    }
    LaunchedEffect(isActiveTab, customSounds) {
        if (isActiveTab) {
            timerVm.syncCustomSounds(customSounds)
        }
    }

    val systemIsDark = isSystemInDarkTheme()
    val appThemeMode = if (viewModel != null) {
        viewModel.themeMode.collectAsState().value
    } else 0
    val effectiveSystemDark = when (appThemeMode) {
        1 -> false
        2 -> true
        else -> systemIsDark
    }
    val palette = CsatPalettes.resolve(state.themePref, effectiveSystemDark)
    val animatedStageBg by animateColorAsState(
        targetValue = palette.stageBg,
        animationSpec = tween(420),
        label = "timerStageBackdropBg"
    )

    LaunchedEffect(isActiveTab, state.themePref) {
        if (isActiveTab) {
            onTimerThemePrefChanged(state.themePref)
        }
    }

    val isLeftOverlayActive = state.isMenuOpen || state.isPlaybackSettingsOpen || state.isBuilderOpen || state.isInfoModalOpen
    LaunchedEffect(isActiveTab, isLeftOverlayActive) {
        if (isActiveTab) {
            onLeftOverlayActiveChanged(isLeftOverlayActive)
        }
    }

    val isTimerActive = state.phase == CsatTimerPhase.RISE || state.phase == CsatTimerPhase.HOLD
    SideEffect {
        if (isActiveTab) {
            onTimerRunningChanged(isTimerActive)
        }
    }
    LaunchedEffect(isActiveTab, isTimerActive) {
        if (isActiveTab) {
            onTimerRunningChanged(isTimerActive)
        }
    }

    val isModalBlockingTopBar = state.isBuilderOpen || state.isInfoModalOpen || state.isMenuOpen
    LaunchedEffect(isActiveTab, isModalBlockingTopBar) {
        if (isActiveTab) {
            onTimerModalOpenChanged(isModalBlockingTopBar)
        }
    }

    val shouldKeepWindowAwake = isActiveTab && (state.isFullscreen || state.keepScreenOn || isTimerActive)

    // Keep screen on flag & sync WakeLock service while full-screen timer or study session is active
    DisposableEffect(shouldKeepWindowAwake, view) {
        val window = (view.context as? Activity)?.window
        if (shouldKeepWindowAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else if (isActiveTab) {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (shouldKeepWindowAwake) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // Immersive Fullscreen mode sync (system bars + parent MainLayout chrome)
    LaunchedEffect(isActiveTab, state.isFullscreen, view) {
        if (isActiveTab) {
            onFullscreenChanged(state.isFullscreen)
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (state.isFullscreen) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    DisposableEffect(view) {
        onDispose {
            if (state.isFullscreen) {
                val w = (view.context as? Activity)?.window
                if (w != null) {
                    WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // SAF Launcher: Export Stopwatch Split Times (.txt)
    val exportSplitsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val exportText = timerVm.buildSplitTimesExportText()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(exportText.toByteArray(Charsets.UTF_8))
                }
                timerVm.showToast(if (isKo) "구간 기록을 텍스트 파일로 저장했습니다." else "Saved split times to text file.")
            }.onFailure {
                timerVm.showToast(if (isKo) "구간 기록 저장 중 오류가 발생했습니다." else "Failed to save split times.")
            }
        }
    }

    // Back handling hierarchy: Modal -> Menu -> Timetable -> PlaybackPopup -> Fullscreen
    val hasOverlayOpen = isActiveTab && (state.isBuilderOpen || state.isInfoModalOpen || state.isMenuOpen ||
        state.isTimetableOpen || state.isPlaybackSettingsOpen || state.isFullscreen)
    BackHandler(enabled = hasOverlayOpen) {
        when {
            state.isBuilderOpen -> timerVm.closeBuilder()
            state.isInfoModalOpen -> timerVm.closeInfoModal()
            state.isMenuOpen -> timerVm.closeMenu()
            state.isTimetableOpen -> timerVm.closeTimetablePanel()
            state.isPlaybackSettingsOpen -> timerVm.closePlaybackSettings()
            state.isFullscreen -> timerVm.setFullscreen(false)
        }
    }

    // 타종·스톱워치 고유 배경(animatedStageBg)을 전체 화면에 채워 제스처 축소 시에도 외부 배경과 불일치 방지
    val hasClothSurface = LocalClothLiftConfig.current != null
    val timerRootContent: @Composable () -> Unit = {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(animatedStageBg)
                .testTag("csat_timer_screen")
        ) {
        val fullscreenInsetScale by rememberViscoelasticFloatAsState(
            targetValue = if (state.isFullscreen) 0f else 1f,
            profile = ViscoelasticProfilePresets.SIDEBAR_MORPH,
            speedMultiplier = 0.55,
            label = "timerFullscreenInsetScale"
        )
        val effectiveSidebarInset = sidebarInsetDp * fullscreenInsetScale
        val stageMaxWidth = maxWidth
        val collapsedReserve = if (sidebarInsetDp > 0.dp) sidebarInsetDp else 0.dp
        val stableMetricsWidth = (stageMaxWidth - collapsedReserve).coerceAtLeast(320.dp)
        val metrics = remember(stableMetricsWidth, maxHeight) {
            CsatAdaptiveMetrics.from(stableMetricsWidth, maxHeight)
        }
        val leftColumnTopBtnStart = if (sidebarInsetDp > 0.dp) {
            lerp(
                metrics.sideEdgePadDp,
                ((sidebarInsetDp - metrics.topCircleBtnDp) * 0.5f).coerceAtLeast(14.dp),
                fullscreenInsetScale
            )
        } else {
            metrics.sideEdgePadDp
        }
        val leftColumnBottomBtnStart = if (sidebarInsetDp > 0.dp) {
            lerp(
                metrics.sideEdgePadDp,
                ((sidebarInsetDp - metrics.playbackBtnDp) * 0.5f).coerceAtLeast(14.dp),
                fullscreenInsetScale
            )
        } else {
            metrics.sideEdgePadDp
        }
        val mobileSheetHeight = metrics.mobileSheetHeightDp
        val effectiveBottomInset = if (state.isFullscreen) 0.dp else bottomNavInsetDp
        val isRunning = state.phase == CsatTimerPhase.RISE || state.phase == CsatTimerPhase.HOLD
        // 상단 검색 바(모바일 68.dp · 태블릿 72.dp, 상단 여백 12.dp)와 좌·우 원형 버튼의 수평 중심선을 1:1 정렬 (12 + (68-40)/2 = 26.dp, 12 + (72-44)/2 = 26.dp)
        val topControlPadDp = if (state.isFullscreen) metrics.topEdgePadDp else 26.dp

        val timetableWidthPx = with(density) { metrics.timetableWideWidthDp.toPx() }
        val bottomSafePx = with(density) { effectiveBottomInset.toPx() }
        val leftInsetPx = with(density) { effectiveSidebarInset.toPx() }

        val stageBlurRadius by animateDpAsState(
            targetValue = when {
                state.isBuilderOpen || state.isInfoModalOpen -> 18.dp
                state.isMenuOpen -> 8.dp
                else -> 0.dp
            },
            animationSpec = tween(if (state.isBuilderOpen || state.isInfoModalOpen) 260 else 440),
            label = "stageModalBlur"
        )
        val modalOnlyBlurRadius by animateDpAsState(
            targetValue = when {
                state.isBuilderOpen || state.isInfoModalOpen -> 18.dp
                else -> 0.dp
            },
            animationSpec = tween(240),
            label = "topLeftMenuModalBlur"
        )
        val menuBackdropScrim by animateColorAsState(
            targetValue = when {
                !state.isMenuOpen -> Color.Transparent
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    if (palette.isDark) Color.Black.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.04f)
                else ->
                    if (palette.isDark) Color.Black.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.16f)
            },
            animationSpec = tween(420),
            label = "topLeftMenuBackdropScrim"
        )

        val stageCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val pauseCancelCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
        var pauseCancelLeftPx by remember { mutableStateOf<Float?>(null) }
        var pauseCancelTopPx by remember { mutableStateOf<Float?>(null) }
        var pauseCancelWidthPx by remember { mutableStateOf<Float?>(null) }
        val syncPauseCancelBounds: () -> Unit = remember {
            {
                val sc = stageCoordsHolder[0]
                val pc = pauseCancelCoordsHolder[0]
                if (sc != null && pc != null && sc.isAttached && pc.isAttached && pc.size.width > 0) {
                    val localPos = sc.localPositionOf(pc, Offset.Zero)
                    pauseCancelLeftPx = localPos.x
                    pauseCancelTopPx = localPos.y
                    pauseCancelWidthPx = pc.size.width.toFloat()
                }
            }
        }
        LaunchedEffect(isRunning, state.isStopwatchMode) {
            if (!isRunning || state.isStopwatchMode) {
                pauseCancelCoordsHolder[0] = null
                pauseCancelLeftPx = null
                pauseCancelTopPx = null
                pauseCancelWidthPx = null
            }
        }

        val coroutineScope = rememberCoroutineScope()
        val timetableOpenAnim = remember { Animatable(if (state.isTimetableOpen) 1f else 0f) }
        var timetableDragProgressOverride by remember { mutableStateOf<Float?>(null) }
        var timetableSettleTarget by remember { mutableStateOf<Boolean?>(null) }

        LaunchedEffect(state.isTimetableOpen, state.isStopwatchMode) {
            if (timetableDragProgressOverride != null) return@LaunchedEffect
            if (timetableSettleTarget == state.isTimetableOpen) return@LaunchedEffect
            timetableSettleTarget = null
            timetableOpenAnim.animateTo(
                targetValue = if (state.isTimetableOpen) 1f else 0f,
                animationSpec = tween(380)
            )
        }

        val timetableOpenProgress = (timetableDragProgressOverride ?: timetableOpenAnim.value).coerceIn(0f, 1f)
        val canDragTimetable = !state.isStopwatchMode &&
            !state.isMenuOpen &&
            !state.isPlaybackSettingsOpen &&
            !state.isBuilderOpen &&
            !state.isInfoModalOpen

        val handleTimetableDragStart: () -> Unit = {
            val currentVal = (timetableDragProgressOverride ?: timetableOpenAnim.value).coerceIn(0f, 1f)
            timetableSettleTarget = null
            timetableDragProgressOverride = currentVal
            coroutineScope.launch {
                timetableOpenAnim.stop()
                timetableOpenAnim.snapTo(currentVal)
            }
        }
        val handleTimetableDragProgress: (Float) -> Unit = { nextProgress ->
            timetableDragProgressOverride = nextProgress.coerceIn(0f, 1f)
        }
        val handleTimetableDragEnd: (Boolean) -> Unit = { shouldOpen ->
            val releaseProgress = (timetableDragProgressOverride ?: timetableOpenAnim.value).coerceIn(0f, 1f)
            val target = if (shouldOpen) 1f else 0f
            timetableSettleTarget = shouldOpen
            if (shouldOpen) {
                timerVm.openTimetablePanel()
            } else {
                timerVm.closeTimetablePanel()
            }
            coroutineScope.launch {
                timetableOpenAnim.snapTo(releaseProgress)
                timetableDragProgressOverride = null
                try {
                    timetableOpenAnim.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)
                    )
                } finally {
                    if (timetableSettleTarget == shouldOpen) {
                        timetableSettleTarget = null
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    stageCoordsHolder[0] = it
                    syncPauseCancelBounds()
                }
                .graphicsLayer {
                    val s = contentScaleProvider()
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin.Center
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
        ) {
            // Stage layer blurred behind Top-Left Options Menu, Builder Modal, and Info Modal
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stageBlurRadius > 0.dp) {
                            Modifier.blur(stageBlurRadius)
                        } else {
                            Modifier
                        }
                    )
            ) {
                // 1. Center Clock Stage + Full-Screen Cloth Lift Membrane Background
                CsatClockStage(
                    state = state,
                    palette = palette,
                    metrics = metrics,
                    timetablePanelWidthPx = timetableWidthPx,
                    bottomSafePx = bottomSafePx,
                    leftInsetPx = leftInsetPx,
                    pauseCancelLeftPx = pauseCancelLeftPx,
                    pauseCancelTopPx = pauseCancelTopPx,
                    pauseCancelWidthPx = pauseCancelWidthPx,
                    onHandDragStart = timerVm::onHandDragStart,
                    onHandDragDeltaSec = timerVm::onHandDragDeltaSeconds,
                    onHandDragEnd = timerVm::onHandDragEnd,
                    onStageTapWhileRunning = timerVm::onStageTapped,
                    timetableOpenProgress = timetableOpenProgress,
                    canDragTimetable = canDragTimetable,
                    onTimetableDragStart = handleTimetableDragStart,
                    onTimetableDragProgress = handleTimetableDragProgress,
                    onTimetableDragEnd = handleTimetableDragEnd
                )

            // 2. Bottom Dock (smoothly shifts left on tablet/foldable or lifts above mobile sheet in 1:1 sync with timetableOpenProgress)
            val rightPanelFactor = if (metrics.useRightTimetablePanel) timetableOpenProgress else 0f
            val mobileSheetFactor = if (!metrics.useRightTimetablePanel) timetableOpenProgress else 0f
            val closedDockBottom = effectiveBottomInset + if (metrics.isWide) 24.dp else 20.dp
            val openMobileDockBottom = effectiveBottomInset + mobileSheetHeight + 22.dp
            val dockBottomPadding = lerp(closedDockBottom, openMobileDockBottom, mobileSheetFactor)
            val dockStartPadding = lerp(0.dp, effectiveSidebarInset, rightPanelFactor)
            val dockEndPadding = (metrics.timetableWideWidthDp + metrics.sideEdgePadDp * 2) * rightPanelFactor

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = dockStartPadding, end = dockEndPadding, bottom = dockBottomPadding)
            ) {
                CsatBottomDock(
                    state = state,
                    palette = palette,
                    metrics = metrics,
                    onStart = { runWithStudyConflictCheck { timerVm.startTimer() } },
                    onTogglePauseResume = timerVm::togglePauseResume,
                    onCancel = timerVm::cancelTimer,
                    onRecordSplit = timerVm::recordStopwatchSplit,
                    onPrevBell = { timerVm.jumpToStepDelta(-1) },
                    onReplayBell = timerVm::replayLastBell,
                    onNextBell = { timerVm.jumpToStepDelta(1) },
                    onClearSchedule = { timerVm.toggleScheduledStart(false) },
                    onResetTempStart = timerVm::resetTemporaryStartPoint,
                    stopwatchPlanLabel = runtimeTimerState.stopwatchContext.label,
                    onFinishStopwatchRecord = {
                        timerVm.finishStopwatchSessionAndSaveRecord()
                    },
                    onPauseCancelRowPositioned = {
                        pauseCancelCoordsHolder[0] = it
                        syncPauseCancelBounds()
                    }
                )
            }

            // 3. Bottom-Left Playback Settings Floating Button & Popup
            // 스마트폰에서 실행 중일 때(PAUSE/CANCEL 표시) 또는 좁은 커버 화면에서는 하단 독과 겹치지 않도록 상향 이동
            val mobileBottomBtnsAlpha = if (metrics.useRightTimetablePanel) {
                1f
            } else {
                (1f - timetableOpenProgress * 2.2f).coerceIn(0f, 1f)
            }
            val showBottomLeftBtn = mobileBottomBtnsAlpha > 0.02f
            val playbackBottomPad by animateDpAsState(
                targetValue = when {
                    sidebarInsetDp > 0.dp ->
                        effectiveBottomInset + 24.dp
                    !metrics.isWide && isRunning && metrics.formFactor == CsatFormFactor.NARROW_PHONE ->
                        effectiveBottomInset + 84.dp
                    !metrics.isWide && isRunning ->
                        effectiveBottomInset + 76.dp
                    !metrics.isWide && metrics.formFactor == CsatFormFactor.NARROW_PHONE ->
                        effectiveBottomInset + 72.dp
                    metrics.isWide ->
                        effectiveBottomInset + 24.dp
                    else ->
                        effectiveBottomInset + 20.dp
                },
                animationSpec = tween(260),
                label = "playbackBtnLift"
            )
            // 모바일에서 재생 설정창이 상단 검색 바(높이 68.dp + 상단 여백 12.dp + 안전 간격 14.dp = 94.dp)를 침범하지 않도록 최대 높이 제한
            val topPopupClearance = if (state.isFullscreen) {
                metrics.topEdgePadDp + metrics.topCircleBtnDp + 12.dp
            } else if (metrics.isWide) {
                92.dp
            } else {
                96.dp
            }
            val safePlaybackPopupMaxHeight = (
                metrics.maxHeightDp - topPopupClearance - playbackBottomPad - metrics.playbackBtnDp - 14.dp
            ).coerceIn(180.dp, if (metrics.isWide) 548.dp else 440.dp)

            if (showBottomLeftBtn) {
                CsatBottomLeftPlaybackButton(
                    state = state,
                    palette = palette,
                    metrics = metrics,
                    maxPopupHeightDp = safePlaybackPopupMaxHeight,
                    onToggleOpen = timerVm::togglePlaybackSettings,
                    onClose = timerVm::closePlaybackSettings,
                    onToggleExamHallEnabled = timerVm::setExamHallEnabled,
                    onClickExamHallPlayAction = timerVm::onExamHallPrimaryButtonClick,
                    onSelectSeat = timerVm::selectExamHallSeat,
                    onNoiseVolumeChange = timerVm::setExamHallVolume,
                    onStudentCountChange = timerVm::setExamHallStudentCount,
                    onSkillMeanChange = timerVm::setExamHallSkillMean,
                    onSkillStdChange = timerVm::setExamHallSkillStd,
                    onStandaloneSpeedChange = timerVm::setExamHallStandaloneSpeed,
                    onToggleAmbientAir = timerVm::setExamHallAmbientAir,
                    onReseedSchedule = timerVm::reseedExamHallSchedule,
                    onTestSound = timerVm::testExamHallSound,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = leftColumnBottomBtnStart, bottom = playbackBottomPad)
                        .graphicsLayer { alpha = mobileBottomBtnsAlpha }
                )
            }

            // 4. Adaptive Collapsible Timetable Panel (Right Slide-In on Tablet/Foldable or Mobile Bottom Sheet)
            CsatAdaptiveTimetablePanel(
                state = state,
                palette = palette,
                metrics = metrics,
                mobileHeightDp = mobileSheetHeight,
                bottomInsetDp = effectiveBottomInset,
                onClose = timerVm::closeTimetablePanel,
                onSelectMode = timerVm::setTimetableMode,
                onToggleOptionsCollapsed = timerVm::toggleTimetableOptionsCollapsed,
                onOpenBuilder = { timerVm.openBuilder(initialStep = 2) },
                onStartFromNodeId = { nodeId ->
                    runWithStudyConflictCheck {
                        if (isStopwatchMode) {
                            onSwitchToBellMode()
                            timerVm.setStopwatchMode(false)
                        }
                        timerVm.startFromTimetableNodeId(nodeId)
                    }
                },
                onStartFromRowIndex = { rowIdx ->
                    runWithStudyConflictCheck {
                        if (isStopwatchMode) {
                            onSwitchToBellMode()
                            timerVm.setStopwatchMode(false)
                        }
                        timerVm.startFromSequenceRowIndex(rowIdx)
                    }
                },
                onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
                onExportSplits = {
                    if (state.stopwatchSplits.isEmpty()) {
                        timerVm.showToast(if (isKo) "내보낼 구간 기록이 없습니다." else "No split records to export.")
                    } else {
                        exportSplitsLauncher.launch(timerVm.buildSplitTimesExportFileName())
                    }
                },
                openProgress = timetableOpenProgress,
                onDragStart = handleTimetableDragStart,
                onDragProgress = handleTimetableDragProgress,
                onDragEnd = handleTimetableDragEnd
            )

            // 5. Timetable Toggle Button (태블릿·폴더블: 우측 상단, 스마트폰: 재생 설정 버튼과 동일한 높이의 우측 하단으로 평행이동)
            if (metrics.useRightTimetablePanel) {
                CsatTopRightTimetableToggle(
                    isOpen = state.isTimetableOpen,
                    palette = palette,
                    metrics = metrics,
                    onToggle = timerVm::toggleTimetablePanel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = topControlPadDp, end = metrics.sideEdgePadDp)
                )
            } else if (showBottomLeftBtn) {
                CsatTopRightTimetableToggle(
                    isOpen = state.isTimetableOpen,
                    palette = palette,
                    metrics = metrics,
                    onToggle = timerVm::toggleTimetablePanel,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = metrics.sideEdgePadDp, bottom = playbackBottomPad)
                        .graphicsLayer { alpha = mobileBottomBtnsAlpha }
                )
            }
            }

            // Dismiss backdrop for Top-Left Options Menu (sits above blurred stage, below menu overlay)
            if (state.isMenuOpen || menuBackdropScrim.alpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(menuBackdropScrim)
                        .then(
                            if (state.isMenuOpen) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = timerVm::closeMenu
                                )
                            } else {
                                Modifier
                            }
                        )
                )
            }

            // 6. Top-Left Hamburger + Fullscreen + List-Detail Pill Menu Overlay (stays crisp above blurred stage; blurs behind full-screen modals)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && modalOnlyBlurRadius > 0.dp) {
                            Modifier.blur(modalOnlyBlurRadius)
                        } else {
                            Modifier
                        }
                    )
            ) {
                CsatTopLeftMenuOverlay(
                    state = state,
                    palette = palette,
                    metrics = metrics,
                    onToggleMenu = timerVm::toggleMenu,
                    onToggleFullscreen = timerVm::toggleFullscreen,
                    onSelectTheme = timerVm::setThemePref,
                    onToggleKeepScreenOn = timerVm::setKeepScreenOn,
                    onToggleMainBlur = timerVm::setMainBellBlurAnim,
                    onTogglePrepBlur = timerVm::setPrepBellBlurAnim,
                    onOpenReservation = {
                        timerVm.closeMenu()
                        onNavigateToReservationTab()
                    },
                    onOpenBuilder = {
                        timerVm.openBuilder(initialStep = 1)
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = topControlPadDp, start = leftColumnTopBtnStart)
                )
            }
        }

        // 7. 3-Step Custom Sequence Builder Modal
        CsatBuilderModal(
            state = state,
            palette = palette,
            metrics = metrics,
            previewState = state.previewState,
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeBuilder,
            onSetStep = timerVm::setBuilderStep,
            onMutateDraft = timerVm::mutateBuilderDraft,
            onUndo = timerVm::undoBuilderDraft,
            onRedo = timerVm::redoBuilderDraft,
            onApplyBookmarkToDraft = { bm -> timerVm.applyBookmark(bm, toDraftOnly = true) },
            onSaveDraftAsBookmark = { name -> timerVm.saveCurrentAsBookmark(name, useBuilderDraft = true) },
            onCreateFolder = timerVm::createBookmarkFolder,
            onSelectBookmarkFolder = timerVm::setActiveBookmarkFolder,
            onRequestSave = timerVm::requestSaveBuilderDraft,
            onDismissRunningConfirm = timerVm::dismissRunningSaveConfirm,
            onConfirmRunningSave = timerVm::confirmRunningSaveAndRestart,
            onDeleteBookmark = timerVm::deleteBookmarkWithUndo,
            onMoveBookmarkToFolder = timerVm::moveBookmarkToFolder,
            onRenameFolder = timerVm::renameBookmarkFolder,
            onDeleteFolder = timerVm::deleteBookmarkFolder,
            onSaveDraftBookmarkToFolder = { name, folderId ->
                timerVm.saveCurrentAsBookmark(name = name, folderId = folderId, useBuilderDraft = true)
            }
        )

        // 8. Full Timetable · 37 Bells · Version Info Modal
        CsatInfoModal(
            isOpen = state.isInfoModalOpen,
            previewState = state.previewState,
            developerModeEnabled = developerModeEnabled,
            audioController = timerVm.audioController,
            palette = palette,
            metrics = metrics,
            onJumpToNodeId = { nodeId ->
                runWithStudyConflictCheck {
                    if (isStopwatchMode) {
                        onSwitchToBellMode()
                        timerVm.setStopwatchMode(false)
                    }
                    timerVm.startFromTimetableNodeId(nodeId)
                }
            },
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeInfoModal,
            activeNodeId = state.activePreset.steps.getOrNull(state.currentStepIndex)?.nodeId,
            englishAudioName = state.englishAudioName
        )

        // 9. Floating Toast Overlay
        CsatToastOverlay(
            message = state.toastMessage,
            palette = palette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = topControlPadDp + metrics.topCircleBtnDp + 12.dp)
        )

        // U7: 활성 학습 기록 세션과 타종/스톱워치 시작 간 충돌 확인
        val conflictAction = pendingStudyConflictAction
        if (conflictAction != null) {
            AlertDialog(
                onDismissRequest = { pendingStudyConflictAction = null },
                title = {
                    Text(
                        text = tr("진행 중인 학습 세션 종료", "Finish Active Study Session"),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        tr(
                            "현재 진행 중인 학습 기록 세션을 저장하고 종료한 뒤 시작할까요?",
                            "Save and finish your active study session before starting?"
                        )
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingStudyConflictAction = null
                            conflictScope.launch {
                                studySessionController.saveAndFinishForConflict()
                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                conflictAction()
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_opposite_conflict_confirm_btn")
                    ) {
                        Text(tr("저장 후 시작", "Save & Start"))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingStudyConflictAction = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(tr("취소", "Cancel"))
                    }
                }
            )
        }
        }
    }
    if (hasClothSurface) {
        timerRootContent()
    } else {
        ClothLiftSurface(
            ambientEnabled = false,
            isDarkTheme = palette.isDark,
            modifier = Modifier.fillMaxSize()
        ) {
            timerRootContent()
        }
    }
}
