package com.example.ui.screens.timer

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

private enum class DragHandType { HOUR, MINUTE, SECOND }

/**
 * 중앙 시계 스테이지 (HTML `#c`, `#face`, `#title`, `#lab`, `computeTargetLayout` 1:1 매칭):
 * - 배경 전체에 HTML WebGL `evalMembrane`과 동일한 연속 천 들림 AGSL 셰이더(API 33+) 및 폴백 적용
 * - HTML `computeTargetLayout(w, h, isOpen)` 정확한 기하 수식 (우측 패널 / 모바일 시트 개폐 시 380ms 보간)
 * - SVG `-109..109` (`scaleUnit = R / 109f`) 기준 12눈금, 오프셋 캡슐 시침(x=13..77, y=-12.5..12.5), 분침(len=88), 초침(-18..92 + 중앙 캡)
 * - 라이트 피치(`-4,-22,r=70`) / 다크 3층(`-34,-26,r=68`, `-10,18,r=76`, `24,-14,r=62`) 라디얼 글로우 + 타종 전 블러/스케일 부스트
 * - 상단 명조(`Noto Serif KR Light`) 영역 타이틀 + 하단 3열 `#lab` (START TIME | 남은 시간/단계 | END TIME)
 */
@Composable
fun CsatClockStage(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    timetablePanelWidthPx: Float,
    bottomSafePx: Float,
    leftInsetPx: Float = 0f,
    pauseCancelLeftPx: Float? = null,
    pauseCancelTopPx: Float? = null,
    pauseCancelWidthPx: Float? = null,
    onHandDragStart: () -> Unit,
    onHandDragDeltaSec: (Double) -> Unit,
    onHandDragEnd: () -> Unit,
    onStageTapWhileRunning: () -> Unit,
    timetableOpenProgress: Float? = null,
    canDragTimetable: Boolean = false,
    onTimetableDragStart: () -> Unit = {},
    onTimetableDragProgress: (Float) -> Unit = {},
    onTimetableDragEnd: (shouldOpen: Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    remember(context) {
        com.example.ui.components.ClothLiftPhysicsStore.init(context)
        true
    }
    val clothPhysics = com.example.ui.components.ClothLiftPhysicsStore.constants
    val clothQuality = com.example.ui.components.ClothLiftPhysicsStore.quality

    val uB by animateFloatAsState(
        targetValue = if (palette.isDark) 0f else 1f,
        animationSpec = tween(com.example.ui.theme.ClothMotion.THEME_MS),
        label = "clothThemeB"
    )
    val uS by animateFloatAsState(
        targetValue = if (palette.isSepia) 1f else 0f,
        animationSpec = tween(com.example.ui.theme.ClothMotion.THEME_MS),
        label = "clothThemeS"
    )

    var grabbedHand by remember { mutableStateOf<DragHandType?>(null) }
    val hourShadowPath = remember { android.graphics.Path() }
    val hourGlowPath = remember { android.graphics.Path() }
    val hourHoleRect = remember { RectF() }
    val hourLayerPaint = remember { ComposePaint() }
    val hourInnerShadowPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
    }
    val hourGrabGlowPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }
    var cachedInnerBlurRadius by remember { mutableFloatStateOf(-1f) }
    var cachedGrabBlurRadius by remember { mutableFloatStateOf(-1f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("csat_clock_stage")
    ) {
        val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val dpPx = density.density

        // HTML computeTargetLayout(w, h, isOpen) 정확 재현 (외부 드래그 진행률과 1:1 동기화)
        val isRightPanelOpen = state.isTimetableOpen && metrics.useRightTimetablePanel
        val isMobileSheetOpen = state.isTimetableOpen && !metrics.useRightTimetablePanel

        val animatedRightPanelFraction by animateFloatAsState(
            targetValue = if (isRightPanelOpen) 1f else 0f,
            animationSpec = tween(380),
            label = "clockRightPanelFrac"
        )
        val animatedMobileSheetFraction by animateFloatAsState(
            targetValue = if (isMobileSheetOpen) 1f else 0f,
            animationSpec = tween(380),
            label = "clockMobileSheetFrac"
        )
        val rightPanelFraction = if (timetableOpenProgress != null) {
            if (metrics.useRightTimetablePanel) timetableOpenProgress.coerceIn(0f, 1f) else 0f
        } else {
            animatedRightPanelFraction
        }
        val mobileSheetFraction = if (timetableOpenProgress != null) {
            if (!metrics.useRightTimetablePanel) timetableOpenProgress.coerceIn(0f, 1f) else 0f
        } else {
            animatedMobileSheetFraction
        }

        val dockBottomPx = bottomSafePx + with(density) { 24.dp.toPx() }
        val dockHeightPx = with(density) { 46.dp.toPx() }

        val animR: Float
        val animCx: Float
        val animCy: Float

        if (metrics.isWide) {
            val panelW = timetablePanelWidthPx * rightPanelFraction
            val rightLimit = fullW - panelW
            val edgeMargin = 24f * dpPx + (12f * dpPx) * rightPanelFraction
            val safeSpanW = max(240f * dpPx, rightLimit - leftInsetPx - edgeMargin)
            val topClearance = 44f * dpPx
            val dockTop = fullH - dockBottomPx - dockHeightPx
            val dockClearTop = dockTop - 52f * dpPx
            val availVertSpan = max(180f * dpPx, dockClearTop - topClearance)
            val maxRByHeight = max(68f * dpPx, (availVertSpan - 76f * dpPx) / 2.5f)
            val closedAvailW = max(250f * dpPx, fullW - leftInsetPx)
            val availWForRadius = closedAvailW + (safeSpanW - closedAvailW) * rightPanelFraction
            animR = minOf(availWForRadius * 0.38f, fullH * 0.27f, maxRByHeight, 330f * dpPx)
            val minSafeCx = leftInsetPx + animR + 18f * dpPx
            val maxSafeCx = rightLimit - animR - 14f * dpPx
            val closedPreferredCx = fullW * 0.5f
            val openPreferredCx = leftInsetPx + (rightLimit - leftInsetPx) * 0.5f
            val preferredCx = closedPreferredCx + (openPreferredCx - closedPreferredCx) * rightPanelFraction
            animCx = if (minSafeCx <= maxSafeCx) {
                preferredCx.coerceIn(minSafeCx, maxSafeCx)
            } else {
                (minSafeCx + maxSafeCx) * 0.5f
            }
            val minCy = topClearance + animR * 1.3f + 20f * dpPx
            val maxCy = dockClearTop - (animR * 1.2f + 52f * dpPx)
            animCy = if (minCy <= maxCy) {
                (fullH * 0.435f).coerceIn(minCy, maxCy)
            } else {
                (minCy + maxCy) * 0.5f
            }
        } else {
            // Closed mobile sheet geometry
            val dockTop0 = fullH - dockBottomPx - dockHeightPx
            val dockClearTop0 = dockTop0 - 48f * dpPx
            val topClearance0 = 42f * dpPx
            val availVertSpan0 = max(160f * dpPx, dockClearTop0 - topClearance0)
            val maxRByHeight0 = max(64f * dpPx, (availVertSpan0 - 68f * dpPx) / 2.5f)
            val r0 = minOf(fullW * 0.38f, fullH * 0.27f, maxRByHeight0, 330f * dpPx)
            val minCy0 = topClearance0 + r0 * 1.3f + 18f * dpPx
            val maxCy0 = dockClearTop0 - (r0 * 1.2f + 48f * dpPx)
            val cy0 = if (minCy0 <= maxCy0) (fullH * 0.43f).coerceIn(minCy0, maxCy0) else (minCy0 + maxCy0) * 0.5f

            // Open mobile sheet geometry
            val panelH = with(density) { metrics.mobileSheetHeightDp.toPx() }
            val nextDockY = -(panelH + 2f * dpPx)
            val dockTop1 = fullH - dockBottomPx - dockHeightPx + nextDockY
            val dockClearTop1 = dockTop1 - 28f * dpPx
            val topClearance1 = 40f * dpPx
            val availVertSpan1 = max(140f * dpPx, dockClearTop1 - topClearance1)
            val maxRByHeight1 = max(62f * dpPx, (availVertSpan1 - 58f * dpPx) / 2.5f)
            val r1 = minOf(fullW * 0.30f, maxRByHeight1, 150f * dpPx).coerceIn(62f * dpPx, 150f * dpPx)
            val minCy1 = topClearance1 + r1 * 1.3f + 14f * dpPx
            val maxCy1 = dockClearTop1 - (r1 * 1.2f + 42f * dpPx)
            val cy1 = (minCy1 + maxCy1) * 0.5f - 4f * dpPx

            animR = r0 + (r1 - r0) * mobileSheetFraction
            animCx = fullW * 0.5f
            animCy = cy0 + (cy1 - cy0) * mobileSheetFraction
        }

        val latestClockSec by rememberUpdatedState(state.currentClockSec)
        val latestPhase by rememberUpdatedState(state.phase)
        val latestFinished by rememberUpdatedState(state.isFinished)
        val latestStopwatchMode by rememberUpdatedState(state.isStopwatchMode)
        val latestCx by rememberUpdatedState(animCx)
        val latestCy by rememberUpdatedState(animCy)
        val latestR by rememberUpdatedState(animR)
        val latestOnHandDragStart by rememberUpdatedState(onHandDragStart)
        val latestOnHandDragDeltaSec by rememberUpdatedState(onHandDragDeltaSec)
        val latestOnHandDragEnd by rememberUpdatedState(onHandDragEnd)
        val latestOnStageTap by rememberUpdatedState(onStageTapWhileRunning)
        val latestUseRightTimetable by rememberUpdatedState(metrics.useRightTimetablePanel)
        val latestPanelWidthPx by rememberUpdatedState(timetablePanelWidthPx.coerceAtLeast(1f))
        val latestMobileSheetHeightPx by rememberUpdatedState(
            with(density) { metrics.mobileSheetHeightDp.toPx() }.coerceAtLeast(1f)
        )
        val latestTimetableProgress by rememberUpdatedState(
            (timetableOpenProgress ?: if (state.isTimetableOpen) 1f else 0f).coerceIn(0f, 1f)
        )
        val latestCanDragTimetable by rememberUpdatedState(canDragTimetable && !state.isStopwatchMode)
        val latestOnTimetableDragStart by rememberUpdatedState(onTimetableDragStart)
        val latestOnTimetableDragProgress by rememberUpdatedState(onTimetableDragProgress)
        val latestOnTimetableDragEnd by rememberUpdatedState(onTimetableDragEnd)

        // 1. 연속 천 들림(Membrane) 배경 캔버스 (유휴 상태 H <= 0.002f에서는 셰이더 바인딩 없이 단색 즉시 채움)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (state.clothLiftH <= 0.002f) {
                drawRect(color = palette.stageBg)
            } else {
                val shaderReadyTick = csatMembraneShaderReadySignal.intValue
                val activeShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderReadyTick >= 0) {
                    CsatMembraneAgslHolder.peekShared()
                } else {
                    null
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activeShader != null) {
                    activeShader.draw(
                        drawScope = this,
                        width = size.width,
                        height = size.height,
                        cx = animCx,
                        cy = animCy,
                        radius = animR,
                        H = state.clothLiftH,
                        uB = uB,
                        uS = uS,
                        dpr = dpPx,
                        physics = clothPhysics,
                        shadowSteps = clothQuality.shadowSteps
                    )
                } else {
                    drawCsatMembraneFallback(
                        cx = animCx,
                        cy = animCy,
                        radius = animR,
                        H = state.clothLiftH,
                        palette = palette
                    )
                }
            }
        }

        // 2. 글로우 + SVG 1:1 눈금/바늘 + 180ms 롱프레스 원형 드래그 + 수능시간표 스와이프 제스처
        val dialBoost = state.glowBoost
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val tapSlopPx = viewConfiguration.touchSlop.coerceAtLeast(18f)

                    suspend fun AwaitPointerEventScope.tryRunTimetableDrag(
                        down: PointerInputChange,
                        firstChange: PointerInputChange,
                        useRightPanel: Boolean,
                        travelPx: Float,
                        startProgress: Float
                    ): Boolean {
                        val dx = firstChange.position.x - down.position.x
                        val dy = firstChange.position.y - down.position.y
                        val isAxisMatched = if (useRightPanel) {
                            abs(dx) > abs(dy) && when {
                                startProgress <= 0.05f -> dx < 0f
                                startProgress >= 0.95f -> dx > 0f
                                else -> true
                            }
                        } else {
                            abs(dy) > abs(dx) && when {
                                startProgress <= 0.05f -> dy < 0f
                                startProgress >= 0.95f -> dy > 0f
                                else -> true
                            }
                        }
                        if (!isAxisMatched) return false

                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        velocityTracker.addPosition(firstChange.uptimeMillis, firstChange.position)

                        val firstAxisDelta = if (useRightPanel) dx else dy
                        val anchorAxis = if (useRightPanel) {
                            down.position.x + if (firstAxisDelta < 0f) -tapSlopPx else tapSlopPx
                        } else {
                            down.position.y + if (firstAxisDelta < 0f) -tapSlopPx else tapSlopPx
                        }

                        var currentProgress = (
                            startProgress - ((if (useRightPanel) firstChange.position.x else firstChange.position.y) - anchorAxis) / travelPx
                        ).coerceIn(0f, 1f)

                        firstChange.consume()
                        latestOnTimetableDragStart()
                        latestOnTimetableDragProgress(currentProgress)

                        var completedNormally = false
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                    ?: ev.changes.firstOrNull()
                                    ?: break
                                if (!ch.pressed) {
                                    completedNormally = true
                                    break
                                }
                                val axisPos = if (useRightPanel) ch.position.x else ch.position.y
                                currentProgress = (startProgress - (axisPos - anchorAxis) / travelPx).coerceIn(0f, 1f)
                                ch.consume()
                                velocityTracker.addPosition(ch.uptimeMillis, ch.position)
                                latestOnTimetableDragProgress(currentProgress)
                            }
                        } finally {
                            val vel = velocityTracker.calculateVelocity()
                            val axisVel = if (useRightPanel) vel.x else vel.y
                            val shouldOpen = if (!completedNormally) {
                                startProgress >= 0.5f
                            } else if (startProgress < 0.5f) {
                                currentProgress >= 0.22f || axisVel <= -550f
                            } else {
                                !(currentProgress <= 0.78f || axisVel >= 550f)
                            }
                            latestOnTimetableDragEnd(shouldOpen)
                        }
                        return true
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val phase = latestPhase
                        val finished = latestFinished
                        val isStopwatch = latestStopwatchMode

                        val canHandDrag = phase == CsatTimerPhase.HOLD && !finished && !isStopwatch
                        val cx = latestCx
                        val cy = latestCy
                        val r = latestR
                        val dist = hypot(down.position.x - cx, down.position.y - cy)

                        if (!canHandDrag || dist > r * 1.18f) {
                            var movedTooFar = false
                            var handledDrag = false
                            var releasedWithinTapWindow = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                if (ch == null || ev.changes.all { !it.pressed }) {
                                    val elapsedMs = (ch?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                                    releasedWithinTapWindow = elapsedMs <= 550L
                                    break
                                }
                                if (!movedTooFar && hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > tapSlopPx) {
                                    movedTooFar = true
                                    if (!ch.isConsumed && latestCanDragTimetable) {
                                        val useRight = latestUseRightTimetable
                                        handledDrag = tryRunTimetableDrag(
                                            down = down,
                                            firstChange = ch,
                                            useRightPanel = useRight,
                                            travelPx = if (useRight) latestPanelWidthPx else latestMobileSheetHeightPx,
                                            startProgress = latestTimetableProgress
                                        )
                                        if (handledDrag) break
                                    }
                                }
                            }
                            if (!handledDrag && releasedWithinTapWindow && !movedTooFar) {
                                latestOnStageTap()
                            }
                            return@awaitEachGesture
                        }

                        val hitHand = detectHitHand(
                            px = down.position.x,
                            py = down.position.y,
                            cx = cx,
                            cy = cy,
                            r = r,
                            clockSec = latestClockSec
                        )

                        var cancelledBeforeLongPress = false
                        var movedChangeBeforeLongPress: PointerInputChange? = null
                        val beforeLongPress = withTimeoutOrNull(180L) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                    ?: ev.changes.firstOrNull()
                                    ?: break
                                if (!ch.pressed) {
                                    cancelledBeforeLongPress = true
                                    break
                                }
                                if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > tapSlopPx) {
                                    cancelledBeforeLongPress = true
                                    movedChangeBeforeLongPress = ch
                                    break
                                }
                            }
                        }

                        if (cancelledBeforeLongPress || beforeLongPress != null) {
                            val movedCh = movedChangeBeforeLongPress
                            if (movedCh != null) {
                                if (!movedCh.isConsumed && latestCanDragTimetable) {
                                    val useRight = latestUseRightTimetable
                                    tryRunTimetableDrag(
                                        down = down,
                                        firstChange = movedCh,
                                        useRightPanel = useRight,
                                        travelPx = if (useRight) latestPanelWidthPx else latestMobileSheetHeightPx,
                                        startProgress = latestTimetableProgress
                                    )
                                }
                            } else {
                                latestOnStageTap()
                            }
                            return@awaitEachGesture
                        }

                        val activeHand = hitHand ?: DragHandType.MINUTE
                        grabbedHand = activeHand
                        triggerShortHaptic(context)
                        latestOnHandDragStart()

                        try {
                            var prevAngle = atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull() ?: break
                                if (!ch.pressed) break
                                val curAngle = atan2((ch.position.y - cy).toDouble(), (ch.position.x - cx).toDouble())
                                var dAngle = curAngle - prevAngle
                                if (dAngle > PI) dAngle -= (2.0 * PI)
                                if (dAngle < -PI) dAngle += (2.0 * PI)
                                prevAngle = curAngle

                                val revSec = when (activeHand) {
                                    DragHandType.SECOND -> 60.0
                                    DragHandType.MINUTE -> 3600.0
                                    DragHandType.HOUR -> 43200.0
                                }
                                val deltaSec = (dAngle / (2.0 * PI)) * revSec
                                if (deltaSec != 0.0) {
                                    ch.consume()
                                    latestOnHandDragDeltaSec(deltaSec)
                                }
                            }
                        } finally {
                            grabbedHand = null
                            latestOnHandDragEnd()
                        }
                    }
                }
        ) {
            // HTML viewBox="-109 -109 218 218" -> 1 SVG unit = R / 109
            val scaleUnit = animR / 109f
            val kT = state.kTicks
            val kH = state.kHands

            // HTML #clockGlowBoostGroup
            if (kT > 0.01f) {
                drawClockAmbientGlow(
                    cx = animCx,
                    cy = animCy,
                    scaleUnit = scaleUnit,
                    isDark = palette.isDark,
                    alphaBase = kT,
                    boost = dialBoost
                )
            }

            // 12 Ticks: major (0/3/6/9) r=85..97 stroke=1.5; minor r=90..96 stroke=0.8
            if (kT > 0.01f) {
                for (i in 0 until 12) {
                    val angleRad = (i * 30.0) * PI / 180.0
                    val s = sin(angleRad).toFloat()
                    val c = -cos(angleRad).toFloat()
                    val isMajor = i % 3 == 0
                    val r1 = (if (isMajor) 85f else 90f) * scaleUnit
                    val r2 = (if (isMajor) 97f else 96f) * scaleUnit
                    val strokeW = (if (isMajor) 1.5f else 0.8f) * scaleUnit
                    drawLine(
                        color = (if (isMajor) palette.tickMajor else palette.tickMinor).copy(alpha = kT),
                        start = Offset(animCx + s * r1, animCy + c * r1),
                        end = Offset(animCx + s * r2, animCy + c * r2),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Butt
                    )
                }
            }

            // Analog Hands
            if (kH > 0.01f) {
                val minsTotal = ((state.currentClockSec / 60.0) % 720.0 + 720.0) % 720.0
                val minInHour = minsTotal % 60.0
                val secInMin = (((state.currentClockSec % 60.0) + 60.0) % 60.0)

                // Hour hand (HTML SVG 1:1):
                // - transform="rotate((mins/60)*30 - 90 + 7.5)"
                // - rect x=13, y=-12.5, width=64, height=25, rx=12.5
                // - #pg / #pg-dark linearGradient x1=0,y1=0 -> x2=1,y2=1 (objectBoundingBox)
                // - #in / #in-dark Gaussian inner shadow: feFlood -> composite(out) -> offset(1.8,2.6) -> blur(stdDev=1.8) -> composite(in) -> merge
                val baseHourDeg = ((minsTotal / 60.0) * 30.0 - 90.0 + 7.5).toFloat()
                rotate(degrees = baseHourDeg, pivot = Offset(animCx, animCy)) {
                    val left = animCx + 13f * scaleUnit
                    val top = animCy - 12.5f * scaleUnit
                    val w = 64f * scaleUnit
                    val h = 25f * scaleUnit
                    val right = left + w
                    val bottom = top + h
                    val rx = 12.5f * scaleUnit

                    // HTML .hour-hand-light vs .hour-hand-dark crossfade via uB (1=light/sepia, 0=dark, 420ms)
                    val darkStops = CsatPalettes.Dark.hourStops
                    val lightStops = CsatPalettes.Light.hourStops
                    val c0 = lerp(darkStops[0], lightStops[0], uB)
                    val c1 = lerp(darkStops[1], lightStops[1], uB)
                    val c2 = lerp(darkStops[2], lightStops[2], uB)
                    val midStopOffset = 0.50f + 0.05f * uB

                    // HTML .clock-hand-interactive.is-grabbed glow halo
                    if (grabbedHand == DragHandType.HOUR) {
                        val glowRadiusPx = ((if (palette.isDark) 8f else 6f) * dpPx).coerceAtLeast(1f)
                        if (kotlin.math.abs(cachedGrabBlurRadius - glowRadiusPx) > 0.25f) {
                            cachedGrabBlurRadius = glowRadiusPx
                            hourGrabGlowPaint.maskFilter = BlurMaskFilter(glowRadiusPx, BlurMaskFilter.Blur.NORMAL)
                        }
                        val grabCol = lerp(Color(0xC760D2B4), Color(0xB87C9CC5), uB)
                        hourGrabGlowPaint.color = grabCol.copy(alpha = grabCol.alpha * kH).toArgb()
                        hourGlowPath.reset()
                        hourHoleRect.set(left, top, right, bottom)
                        hourGlowPath.addRoundRect(hourHoleRect, rx, rx, android.graphics.Path.Direction.CW)
                        drawContext.canvas.nativeCanvas.drawPath(hourGlowPath, hourGrabGlowPaint)
                    }

                    // SVG <filter id="in" / "in-dark">: stdDeviation="1.8" in SVG units -> Skia BlurMaskFilter radius
                    val targetSigmaPx = 1.8f * scaleUnit
                    val innerBlurRadiusPx = ((targetSigmaPx - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
                    if (kotlin.math.abs(cachedInnerBlurRadius - innerBlurRadiusPx) > 0.15f) {
                        cachedInnerBlurRadius = innerBlurRadiusPx
                        hourInnerShadowPaint.maskFilter = BlurMaskFilter(innerBlurRadiusPx, BlurMaskFilter.Blur.NORMAL)
                    }

                    val dx = 1.8f * scaleUnit
                    val dy = 2.6f * scaleUnit
                    val blurPad = (12f * scaleUnit).coerceAtLeast(innerBlurRadiusPx * 2.5f)

                    // Single cohesive offscreen layer so SourceGraphic + SRC_ATOP inner shadow compositing
                    // matches SVG feComposite(operator="in") + feMerge with zero AA rim fringing
                    hourLayerPaint.alpha = kH.coerceIn(0f, 1f)
                    drawContext.canvas.saveLayer(
                        Rect(left - blurPad, top - blurPad, right + blurPad, bottom + blurPad),
                        hourLayerPaint
                    )
                    try {
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0f to c0,
                                    midStopOffset to c1,
                                    1f to c2
                                ),
                                start = Offset(left, top),
                                end = Offset(right, bottom)
                            ),
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(rx, rx)
                        )

                        // Inverted exterior plane (feComposite operator="out") offset by (+1.8u, +2.6u)
                        val innerColor = lerp(CsatPalettes.Dark.hourInnerShadow, CsatPalettes.Light.hourInnerShadow, uB)
                        hourInnerShadowPaint.color = innerColor.toArgb()
                        hourShadowPath.reset()
                        hourShadowPath.fillType = android.graphics.Path.FillType.EVEN_ODD
                        hourShadowPath.addRect(
                            left - blurPad * 2f,
                            top - blurPad * 2f,
                            right + blurPad * 2f,
                            bottom + blurPad * 2f,
                            android.graphics.Path.Direction.CW
                        )
                        hourHoleRect.set(left + dx, top + dy, right + dx, bottom + dy)
                        hourShadowPath.addRoundRect(hourHoleRect, rx, rx, android.graphics.Path.Direction.CW)
                        drawContext.canvas.nativeCanvas.drawPath(hourShadowPath, hourInnerShadowPaint)
                    } finally {
                        drawContext.canvas.restore()
                    }
                }

                // Minute hand: HTML line(0, 0 -> hx, hy), len=88u, stroke-width=2.3u + ds filter
                val mAngleRad = (minInHour * 6.0) * PI / 180.0
                val mTipX = animCx + (88f * scaleUnit * sin(mAngleRad)).toFloat()
                val mTipY = animCy - (88f * scaleUnit * cos(mAngleRad)).toFloat()
                drawLine(
                    color = Color.Black.copy(alpha = (if (palette.isDark) 0.34f else 0.22f) * kH),
                    start = Offset(animCx + 0.9f * scaleUnit, animCy + 1.4f * scaleUnit),
                    end = Offset(mTipX + 0.9f * scaleUnit, mTipY + 1.4f * scaleUnit),
                    strokeWidth = 2.3f * scaleUnit,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = palette.minuteHand.copy(alpha = kH),
                    start = Offset(animCx, animCy),
                    end = Offset(mTipX, mTipY),
                    strokeWidth = 2.3f * scaleUnit,
                    cap = StrokeCap.Round
                )

                // Second hand: HTML y1=+18u, y2=-92u, strokeWidth=1.4u + center cap circle r=2.7u fill(--sec-hand)
                val secDeg = (secInMin * 6.0).toFloat()
                rotate(degrees = secDeg, pivot = Offset(animCx, animCy)) {
                    drawLine(
                        color = Color.Black.copy(alpha = (if (palette.isDark) 0.32f else 0.20f) * kH),
                        start = Offset(animCx + 0.9f * scaleUnit, animCy + 18f * scaleUnit + 1.4f * scaleUnit),
                        end = Offset(animCx + 0.9f * scaleUnit, animCy - 92f * scaleUnit + 1.4f * scaleUnit),
                        strokeWidth = 1.4f * scaleUnit,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = palette.secondHand.copy(alpha = kH),
                        start = Offset(animCx, animCy + 18f * scaleUnit),
                        end = Offset(animCx, animCy - 92f * scaleUnit),
                        strokeWidth = 1.4f * scaleUnit,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    color = palette.secondHand.copy(alpha = kH),
                    radius = 2.7f * scaleUnit,
                    center = Offset(animCx, animCy)
                )
            }
        }

        // 3. #title (HTML: top = cy - R * 1.3; transform: translateY(-50%); fontSize = clamp(R*.2, minTitle, 58))
        val displayWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps = state.activePreset.steps,
            currentStepIndex = state.currentStepIndex,
            presetStartSec = state.activePreset.startSec,
            presetEndSec = state.activePreset.endSec
        )
        val activeStep = displayWindow.activeStep
        val nextStep = displayWindow.targetNextStep
        val isKo = isKoreanLocale()
        val subjectTitle = if (state.isStopwatchMode) {
            tr("스톱워치", "Stopwatch")
        } else {
            localizeCsat(activeStep?.subject ?: state.activePreset.subject)
        }

        if (state.kLabels > 0.01f) {
            val animRDp = animR / dpPx
            val minTitleSp = if (animRDp < 130f) 20f else 26f
            val titleFontSp = (animRDp * 0.20f).coerceIn(minTitleSp, 58f).sp
            var titleHeightPx by remember { mutableIntStateOf(0) }

            val panelRightReserve = if (metrics.isWide) timetablePanelWidthPx * rightPanelFraction else 0f
            val symmetricHalfClearance = min(animCx - leftInsetPx, (fullW - panelRightReserve) - animCx)
            val titleWidthPx = ((symmetricHalfClearance * 2f) - 24f * dpPx)
                .coerceIn(220f * dpPx, fullW - 24f * dpPx)
            val titleCenterYPx = (animCy - animR * 1.3f)
                .coerceAtLeast(with(density) { 42.dp.toPx() } + titleHeightPx * 0.5f)
            val titleTopPx = titleCenterYPx - titleHeightPx * 0.5f

            Box(
                modifier = Modifier
                    .onSizeChanged { titleHeightPx = it.height }
                    .offset { IntOffset((animCx - titleWidthPx * 0.5f).roundToInt(), titleTopPx.roundToInt()) }
                    .width(with(density) { titleWidthPx.toDp() })
                    .graphicsLayer {
                        alpha = state.kLabels
                        translationY = (1f - state.kLabels) * 8f
                    },
                contentAlignment = Alignment.Center
            ) {
                if (state.isDraggingHand) {
                    Box(
                        modifier = Modifier
                            .csatLiquidGlass(palette, CsatGlassTier.STAGE_PILL, cornerRadius = 999.dp)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${tr("시각 탐색", "Seek Time")} · ${CsatSequenceEngine.format24hTime(state.currentClockSec, includeSec = true)}",
                            fontFamily = CsatOutfit,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tollInk
                        )
                    }
                } else {
                    Text(
                        text = subjectTitle,
                        fontFamily = CsatNotoSerifKr,
                        fontWeight = FontWeight.Light,
                        fontSize = titleFontSp,
                        letterSpacing = (-0.025f * titleFontSp.value).sp,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("csat_subject_title")
                    )
                }
            }
        }

        // 4. #lab (HTML: top = cy + R * 1.18, width = min(W - 24, max(2.34 * R, 304)), font-size = clamp(R*.105, minLab, 19.5))
        if (state.kLabels > 0.01f) {
            val stepStartSec = displayWindow.startClockSec
            val stepEndSec = displayWindow.endClockSec
            val stepDurSec = max(1.0, stepEndSec - stepStartSec)
            val stepProgress = ((state.currentClockSec - stepStartSec) / stepDurSec).coerceIn(0.0, 1.0)

            val fadeT = ((stepProgress - 0.35) / 0.30).coerceIn(0.0, 1.0).toFloat()
            val startOpacity = if (state.isStopwatchMode) {
                state.kLabels
            } else {
                (1f - 0.52f * fadeT) * state.kLabels
            }
            val endOpacity = if (state.isStopwatchMode) {
                (if (state.stopwatchEndEpochMs != null) 1f else 0.48f) * state.kLabels
            } else {
                (0.48f + 0.52f * fadeT) * state.kLabels
            }

            val remSec = if (state.isFinished) 0.0 else max(0.0, stepEndSec - state.currentClockSec)
            val (bellStartHm, bellStartAmPm) = CsatSequenceEngine.formatAmPm(stepStartSec)
            val (bellEndHm, bellEndAmPm) = CsatSequenceEngine.formatAmPm(stepEndSec)

            val startHm = if (state.isStopwatchMode) {
                state.stopwatchStartEpochMs?.let { CsatSequenceEngine.formatWallClockHms(it) } ?: "--:--:--"
            } else {
                bellStartHm
            }
            val startAmPm = if (state.isStopwatchMode) "" else bellStartAmPm
            val endHm = if (state.isStopwatchMode) {
                state.stopwatchEndEpochMs?.let { CsatSequenceEngine.formatWallClockHms(it) } ?: "--:--:--"
            } else {
                bellEndHm
            }
            val endAmPm = if (state.isStopwatchMode) "" else bellEndAmPm
            val centerDigitsText = if (state.isStopwatchMode) {
                CsatSequenceEngine.formatElapsedClock(state.elapsedSec)
            } else {
                CsatSequenceEngine.formatDurationClock(remSec)
            }

            val stagePrimaryText = when {
                state.isStopwatchMode && state.isPaused -> tr("일시정지됨", "Paused")
                state.isStopwatchMode -> tr("측정 중", "Running")
                state.isFinished -> tr("전체 타종 완료", "All Bells Complete")
                activeStep != null -> "${localizeCsat(activeStep.period)} · ${localizeCsat(activeStep.stage)}"
                else -> localizeCsat(state.activePreset.period)
            }
            val stageNextText = when {
                state.isStopwatchMode -> tr("경과 시간", "Elapsed")
                state.isFinished -> tr("종료됨", "Finished")
                nextStep != null -> "${tr("다음", "Next")} · ${localizeCsat(nextStep.stage)}"
                else -> tr("마지막 단계", "Final Stage")
            }

            val animRDp = animR / dpPx
            val minLabFont = if (animRDp < 130f) 13f else if (animRDp < 165f) 16f else 18f
            val baseLabSp = (animRDp * 0.105f).coerceIn(minLabFont, 19.5f)
            val minDigitFont = if (animRDp < 130f) 21f else if (animRDp < 165f) 26f else 30f
            val remainDigitSp = (animRDp * 0.165f).coerceIn(minDigitFont, 34f).sp

            val labRightReserve = if (metrics.isWide) timetablePanelWidthPx * rightPanelFraction else 0f
            val labHalfClearanceDp = min(animCx - leftInsetPx, (fullW - labRightReserve) - animCx) / dpPx
            val maxSafeLabWidthDp = ((labHalfClearanceDp * 2f) - 24f).coerceAtLeast(220f)
            val labWidthDp = min(maxSafeLabWidthDp, max(2.34f * animRDp, 304f)).coerceAtLeast(220f).dp
            val labWidthPx = with(density) { labWidthDp.toPx() }
            val labTopPx = (animCy + animR * 1.18f)
                .coerceAtMost(fullH - bottomSafePx - with(density) { 104.dp.toPx() })
            val hideDividers = metrics.hideLabDividers
            val colGapDp = if (hideDividers) 6.dp else (metrics.maxWidthDp * 0.028f).coerceIn(10.dp, 24.dp)

            val kickerSp = (baseLabSp * 0.64f).coerceIn(10f, 12f).sp
            val sideTimeSp = (baseLabSp * if (state.isStopwatchMode) 0.96f else 1.14f).sp
            val meridiemSp = (baseLabSp * 1.14f * 0.64f).sp
            val stagePrimarySp = (baseLabSp * 0.74f).coerceIn(11f, 12.5f).sp
            val stageNextSp = (stagePrimarySp.value * 0.88f).sp
            val kickerTrack = if (hideDividers) 1.1.sp else (kickerSp.value * 0.16f).sp

            var labHeightPx by remember { mutableIntStateOf(0) }
            Row(
                modifier = Modifier
                    .onSizeChanged { labHeightPx = it.height }
                    .offset {
                        IntOffset(
                            (animCx - labWidthPx * 0.5f).roundToInt(),
                            labTopPx.roundToInt()
                        )
                    }
                    .width(labWidthDp)
                    .graphicsLayer {
                        alpha = state.kLabels
                        translationY = (1f - state.kLabels) * 10f
                    }
                    .testTag("csat_info_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(colGapDp)
            ) {
                // Left: START TIME
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = startOpacity },
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "START TIME",
                        fontFamily = CsatMontserrat,
                        fontSize = kickerSp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = kickerTrack,
                        color = palette.ink.copy(alpha = 0.56f),
                        maxLines = 1
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(if (hideDividers) 2.dp else 3.dp)
                    ) {
                        Text(
                            text = startHm,
                            fontFamily = CsatOutfit,
                            fontSize = sideTimeSp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.25).sp,
                            color = palette.ink,
                            maxLines = 1,
                            modifier = Modifier.testTag("csat_start_time_text")
                        )
                        if (startAmPm.isNotEmpty()) {
                            Text(
                                text = startAmPm,
                                fontFamily = CsatMontserrat,
                                fontSize = meridiemSp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (meridiemSp.value * 0.08f).sp,
                                color = palette.ink.copy(alpha = 0.58f),
                                modifier = Modifier.padding(bottom = 1.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                if (!hideDividers) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        palette.ink.copy(alpha = if (palette.isDark) 0.13f else 0.11f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }

                // Center: Remaining Digits + Stage + Next Bell
                Column(
                    modifier = Modifier
                        .weight(1.45f)
                        .padding(horizontal = if (hideDividers) 4.dp else 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (hideDividers) 3.dp else 5.dp)
                ) {
                    Text(
                        text = centerDigitsText,
                        fontFamily = CsatOutfit,
                        fontSize = remainDigitSp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (remainDigitSp.value * 0.01f).sp,
                        color = palette.ink,
                        maxLines = 1,
                        modifier = Modifier.testTag("csat_remaining_digits")
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stagePrimaryText,
                            fontSize = stagePrimarySp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink.copy(alpha = 0.76f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stageNextText,
                            fontSize = stageNextSp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink.copy(alpha = 0.46f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (!hideDividers) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        palette.ink.copy(alpha = if (palette.isDark) 0.13f else 0.11f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }

                // Right: END TIME
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = endOpacity },
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "END TIME",
                        fontFamily = CsatMontserrat,
                        fontSize = kickerSp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = kickerTrack,
                        color = palette.ink.copy(alpha = 0.56f),
                        maxLines = 1
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(if (hideDividers) 2.dp else 3.dp)
                    ) {
                        Text(
                            text = endHm,
                            fontFamily = CsatOutfit,
                            fontSize = sideTimeSp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.25).sp,
                            color = palette.ink,
                            maxLines = 1,
                            modifier = Modifier.testTag("csat_end_time_text")
                        )
                        if (endAmPm.isNotEmpty()) {
                            Text(
                                text = endAmPm,
                                fontFamily = CsatMontserrat,
                                fontSize = meridiemSp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (meridiemSp.value * 0.08f).sp,
                                color = palette.ink.copy(alpha = 0.58f),
                                modifier = Modifier.padding(bottom = 1.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 5. #lab('다음 · ...') 바로 아래: Live Update와 1:1 동기화되는 본령~종료령 세그먼트 프로그레스 바
            //    가로 구간: 하단 PAUSE 버튼 맨 왼쪽 끝 ~ CANCEL 버튼 맨 오른쪽 끝과 정확히 일치
            val syncedAmbientPalette = rememberCsatSyncedAmbientPalette(isDarkSurface = palette.isDark)
            val syncedProgressModel = resolveCsatSyncedExamProgressModel(
                phase = state.phase,
                isStopwatchMode = state.isStopwatchMode,
                isFinished = state.isFinished,
                currentClockSec = state.currentClockSec,
                displayWindow = displayWindow,
                ambientPalette = syncedAmbientPalette
            )
            val fallbackBarWidthPx = with(density) { csatPauseCancelSpanWidthDp(metrics.formFactor).toPx() }
            val resolvedBarWidthPx = (pauseCancelWidthPx ?: fallbackBarWidthPx).coerceAtLeast(1f)
            val resolvedBarLeftPx = pauseCancelLeftPx ?: (animCx - resolvedBarWidthPx * 0.5f)
            val resolvedBarWidthDp = with(density) { resolvedBarWidthPx.toDp() }
            val barHeightDp = 26.dp
            val barHeightPx = with(density) { barHeightDp.toPx() }
            val effectiveLabHeightPx = if (labHeightPx > 0) labHeightPx.toFloat() else with(density) { 68.dp.toPx() }
            val desiredBarTopPx = labTopPx + effectiveLabHeightPx + with(density) { 6.dp.toPx() }
            val dockSafeLimitTopPx = (pauseCancelTopPx ?: (fullH - dockBottomPx - dockHeightPx)) - barHeightPx - with(density) { 6.dp.toPx() }
            val resolvedBarTopPx = if (dockSafeLimitTopPx > labTopPx + effectiveLabHeightPx) {
                min(desiredBarTopPx, dockSafeLimitTopPx)
            } else {
                desiredBarTopPx
            }

            val touchHPadPx = with(density) { CSAT_PROGRESS_TOUCH_H_PAD_DP.toPx() }
            val touchExtraVPadPx = with(density) { ((CSAT_PROGRESS_TOUCH_HEIGHT_DP - barHeightDp) * 0.5f).coerceAtLeast(0.dp).toPx() }
            CsatSyncedExamProgressBar(
                model = syncedProgressModel,
                palette = palette,
                barWidthDp = resolvedBarWidthDp,
                canScrubTracker = state.phase == CsatTimerPhase.HOLD && !state.isFinished && !state.isStopwatchMode,
                currentClockSec = state.currentClockSec,
                onTrackerScrubStart = onHandDragStart,
                onTrackerScrubDeltaSec = onHandDragDeltaSec,
                onTrackerScrubEnd = onHandDragEnd,
                onShortTap = onStageTapWhileRunning,
                barHeightDp = barHeightDp,
                stageLabelAlpha = state.kLabels,
                modifier = Modifier.offset {
                    IntOffset(
                        (resolvedBarLeftPx - touchHPadPx).roundToInt(),
                        (resolvedBarTopPx - touchExtraVPadPx).roundToInt()
                    )
                }
            )
        }
    }
}

private fun detectHitHand(
    px: Float,
    py: Float,
    cx: Float,
    cy: Float,
    r: Float,
    clockSec: Double
): DragHandType? {
    val minsTotal = ((clockSec / 60.0) % 720.0 + 720.0) % 720.0
    val minRad = ((minsTotal % 60.0) * 6.0) * PI / 180.0 - PI * 0.5
    val secRad = (((clockSec % 60.0) + 60.0) % 60.0 * 6.0) * PI / 180.0 - PI * 0.5
    val hrRad = ((minsTotal / 60.0) * 30.0 - 90.0 + 7.5) * PI / 180.0

    val tol = max(24f, r * 0.22f)
    fun distToSeg(angle: Double, startFrac: Float, endFrac: Float): Float {
        val sx = cx + (cos(angle) * r * startFrac).toFloat()
        val sy = cy + (sin(angle) * r * startFrac).toFloat()
        val ex = cx + (cos(angle) * r * endFrac).toFloat()
        val ey = cy + (sin(angle) * r * endFrac).toFloat()
        val vx = ex - sx
        val vy = ey - sy
        val len2 = vx * vx + vy * vy
        val t = if (len2 > 1e-4f) (((px - sx) * vx + (py - sy) * vy) / len2).coerceIn(0f, 1f) else 0f
        return hypot(px - (sx + vx * t), py - (sy + vy * t))
    }

    val dSec = distToSeg(secRad, -0.16f, 0.85f)
    val dMin = distToSeg(minRad, 0f, 0.81f)
    val dHr = distToSeg(hrRad, 0.12f, 0.71f)

    val best = minOf(dSec, dMin, dHr)
    if (best > tol) return null
    return when (best) {
        dSec -> DragHandType.SECOND
        dMin -> DragHandType.MINUTE
        else -> DragHandType.HOUR
    }
}

internal fun triggerShortHaptic(context: android.content.Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(14L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(VibrationEffect.createOneShot(14L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v?.vibrate(14L)
            }
        }
    }
}

private fun DrawScope.drawClockAmbientGlow(
    cx: Float,
    cy: Float,
    scaleUnit: Float,
    isDark: Boolean,
    alphaBase: Float,
    boost: Float
) {
    // HTML applyClockGlowBoost: scale = 1 + boost*0.34, opMul = max(0.32, 1 + boost*1.75)
    val glowScale = (1f + boost * 0.34f).coerceIn(0.84f, 1.48f)
    val opMul = max(0.32f, 1f + boost * 1.75f) * alphaBase

    if (!isDark) {
        // HTML #gl: circle cx="-4" cy="-22" r="70" (#ffb9a4 @ .30 -> #ffd9a8 @ 0)
        val gc = Offset(cx - 4f * scaleUnit * glowScale, cy - 22f * scaleUnit * glowScale)
        val gr = 70f * scaleUnit * glowScale
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFB9A4).copy(alpha = (0.30f * opMul).coerceIn(0f, 0.96f)),
                    Color(0xFFFFD9A8).copy(alpha = 0f)
                ),
                center = gc,
                radius = gr
            ),
            radius = gr,
            center = gc
        )
    } else {
        // HTML dark: 3 exact circles matching viewBox (-109..109)
        // Blue: cx="-34" cy="-26" r="68" (#2c3a84 @ .44, .55 -> #222d66 @ .18, 1 -> #141a38 @ 0)
        val cBlue = Offset(cx - 34f * scaleUnit * glowScale, cy - 26f * scaleUnit * glowScale)
        val rBlue = 68f * scaleUnit * glowScale
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color(0xFF2C3A84).copy(alpha = (0.44f * opMul).coerceIn(0f, 0.96f)),
                    0.55f to Color(0xFF222D66).copy(alpha = (0.18f * opMul).coerceIn(0f, 0.65f)),
                    1f to Color(0xFF141A38).copy(alpha = 0f)
                ),
                center = cBlue,
                radius = rBlue
            ),
            radius = rBlue,
            center = cBlue
        )

        // Violet: cx="-10" cy="18" r="76" (#5a3d9a @ .46, .52 -> #3c2f74 @ .22, 1 -> #1d1b38 @ 0)
        val cViolet = Offset(cx - 10f * scaleUnit * glowScale, cy + 18f * scaleUnit * glowScale)
        val rViolet = 76f * scaleUnit * glowScale
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color(0xFF5A3D9A).copy(alpha = (0.46f * opMul).coerceIn(0f, 0.96f)),
                    0.52f to Color(0xFF3C2F74).copy(alpha = (0.22f * opMul).coerceIn(0f, 0.65f)),
                    1f to Color(0xFF1D1B38).copy(alpha = 0f)
                ),
                center = cViolet,
                radius = rViolet
            ),
            radius = rViolet,
            center = cViolet
        )

        // Green: cx="24" cy="-14" r="62" (#1e876c @ .48, .48 -> #1a6354 @ .22, 1 -> #122b2a @ 0)
        val cGreen = Offset(cx + 24f * scaleUnit * glowScale, cy - 14f * scaleUnit * glowScale)
        val rGreen = 62f * scaleUnit * glowScale
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color(0xFF1E876C).copy(alpha = (0.48f * opMul).coerceIn(0f, 0.96f)),
                    0.48f to Color(0xFF1A6354).copy(alpha = (0.22f * opMul).coerceIn(0f, 0.65f)),
                    1f to Color(0xFF122B2A).copy(alpha = 0f)
                ),
                center = cGreen,
                radius = rGreen
            ),
            radius = rGreen,
            center = cGreen
        )
    }
}

private fun DrawScope.drawCsatMembraneFallback(
    cx: Float,
    cy: Float,
    radius: Float,
    H: Float,
    palette: CsatVisualPalette
) {
    drawRect(color = palette.stageBg)
    if (H <= 0.002f) return

    val clampedH = H.coerceIn(0f, 1.1f)
    val apron = radius * 0.22f * clampedH
    val shadowShift = apron * 0.45f
    val hiShift = apron * 0.26f

    val shadowCol = if (palette.isDark) Color.Black else if (palette.isSepia) Color(0xFF8C735B) else Color(0xFF8C8C8C)
    val hiCol = if (palette.isDark) Color(0xFF2D2E33) else if (palette.isSepia) Color(0xFFFFFBF3) else Color(0xFFFFFFFF)

    for (i in 4 downTo 1) {
        val f = i / 4f
        drawCircle(
            color = shadowCol.copy(alpha = (if (palette.isDark) 0.15f else 0.08f) * clampedH * (1.15f - f * 0.65f)),
            radius = radius + apron * 0.42f * f,
            center = Offset(cx + shadowShift * f, cy + shadowShift * f)
        )
    }
    drawCircle(
        color = hiCol.copy(alpha = (if (palette.isDark) 0.11f else 0.36f) * clampedH),
        radius = radius + apron * 0.22f,
        center = Offset(cx - hiShift, cy - hiShift)
    )
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                hiCol.copy(alpha = (if (palette.isDark) 0.13f else 0.40f) * clampedH),
                palette.stageBg,
                shadowCol.copy(alpha = (if (palette.isDark) 0.12f else 0.07f) * clampedH)
            ),
            start = Offset(cx - radius, cy - radius),
            end = Offset(cx + radius, cy + radius)
        ),
        radius = radius,
        center = Offset(cx, cy)
    )
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                hiCol.copy(alpha = (if (palette.isDark) 0.14f else 0.42f) * clampedH),
                Color.Transparent,
                shadowCol.copy(alpha = (if (palette.isDark) 0.19f else 0.10f) * clampedH)
            ),
            start = Offset(cx - radius, cy - radius),
            end = Offset(cx + radius, cy + radius)
        ),
        radius = radius,
        center = Offset(cx, cy),
        style = Stroke(width = max(2.5f, radius * 0.032f))
    )
}

private const val CLOCK_CLOTH_HEIGHT_MULTIPLIER = 4.0f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class CsatMembraneAgslHolder(private val shader: RuntimeShader) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.shader = this@CsatMembraneAgslHolder.shader
    }

    fun draw(
        drawScope: DrawScope,
        width: Float,
        height: Float,
        cx: Float,
        cy: Float,
        radius: Float,
        H: Float,
        uB: Float,
        uS: Float,
        dpr: Float,
        physics: com.example.ui.components.ClothPhysicsConstants = com.example.ui.components.ClothLiftPhysicsStore.constants,
        shadowSteps: Int = com.example.ui.components.ClothLiftPhysicsStore.quality.shadowSteps
    ) {
        if (width <= 0f || height <= 0f) return
        val derived = com.example.ui.components.ClothLiftPhysicsMath.clothP(physics)
        // 시계는 전역 기본 높이(0.03m) 대비 4배(= 이전 0.06m의 2배인 0.12m)로 융기
        val hM = com.example.ui.components.ClothLiftPhysicsMath.hOf(H, physics) * CLOCK_CLOTH_HEIGHT_MULTIPLIER
        val lM = min(
            com.example.ui.components.ClothLiftPhysicsMath.lgOf(hM, derived.c),
            com.example.ui.components.ClothLiftPhysicsMath.R_MAX
        )
        val dlM = com.example.ui.components.ClothLiftPhysicsMath.deltaOf(lM, derived)
        // HTML 원 반지름 = 0.625 d -> 1d(1m) = radius / 0.625 px
        val pxs = max(radius / 0.625f, 1f)
        val uSh = 0.016f * 0.625f * pxs

        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uRes", width, height)
        shader.setFloatUniform("uParams", radius, hM, uB, uS)
        shader.setFloatUniform("uPhys", derived.c, derived.lb, lM, dlM)
        shader.setFloatUniform("uScale", pxs, uSh, dpr)
        shader.setIntUniform("uSteps", shadowSteps.coerceIn(4, 12))
        drawScope.drawContext.canvas.nativeCanvas.drawRect(0f, 0f, width, height, paint)
    }

    companion object {
        @Volatile
        private var shared: CsatMembraneAgslHolder? = null

        @Volatile
        private var failed: Boolean = false

        private val asyncStarted = java.util.concurrent.atomic.AtomicBoolean(false)

        fun peekShared(): CsatMembraneAgslHolder? = shared

        fun obtainShared(): CsatMembraneAgslHolder? {
            shared?.let { return it }
            if (failed) return null
            synchronized(this) {
                shared?.let { return it }
                if (failed) return null
                return runCatching {
                    CsatMembraneAgslHolder(RuntimeShader(CSAT_MEMBRANE_AGSL_SOURCE))
                }.onSuccess {
                    shared = it
                }.onFailure {
                    failed = true
                }.getOrNull()
            }
        }

        fun prewarmAsync(onReady: (() -> Unit)? = null) {
            if (shared != null || failed) {
                onReady?.invoke()
                return
            }
            if (!asyncStarted.compareAndSet(false, true)) return
            val worker = Thread({
                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                obtainShared()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    csatMembraneShaderReadySignal.intValue++
                    onReady?.invoke()
                }
            }, "CsatMembraneShaderWarmup").apply {
                priority = Thread.MIN_PRIORITY + 1
                isDaemon = true
            }
            worker.start()
        }

        fun createOrNull(): CsatMembraneAgslHolder? = obtainShared()
    }
}

internal val csatMembraneShaderReadySignal = mutableIntStateOf(0)

fun prewarmCsatMembraneShaderAsync(onReady: (() -> Unit)? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        CsatMembraneAgslHolder.prewarmAsync(onReady)
    } else {
        onReady?.invoke()
    }
}

private const val CSAT_MEMBRANE_AGSL_SOURCE = """
uniform float2 uCenter;
uniform float2 uRes;
uniform float4 uParams; // x=radius, y=hMeters, z=uB(1=light,0=dark), w=uS(1=sepia)
uniform float4 uPhys;   // x=c(1/m), y=lb(m), z=lMeters(m), w=dlMeters(m)
uniform float3 uScale;  // x=pxs, y=uSh, z=dpr
uniform int uSteps;
""" + com.example.ui.theme.CLOTH_COMMON_AGSL + """
half4 main(float2 fragCoord) {
    float R = uParams.x;
    float hM = uParams.y;
    float uB = uParams.z;
    float uS = uParams.w;
    float cM = max(uPhys.x, 0.0001);
    float lbM = max(uPhys.y, 0.0);
    float lM = max(uPhys.z, 0.0001);
    float dlM = max(uPhys.w, 0.0);
    float pxs = max(uScale.x, 1.0);
    float uSh = max(uScale.y, 1.0);
    float uDpr = max(uScale.z, 1.0);

    float3 lightBase = mix(float3(1.0, 1.0, 1.0), float3(0.9020, 0.8627, 0.7843), uS);
    float3 darkBase = float3(0.0706, 0.0706, 0.0706);
    float3 baseCol = mix(darkBase, lightBase, uB);

    if (hM <= 0.0001) {
        return half4(baseCol, 1.0);
    }

    float2 dPos = fragCoord - uCenter;
    float reachPx = lM * pxs;
    float shSpanPx = 16.0 * uSh * 0.85;
    if (dPos.x < -(R + reachPx) || dPos.y < -(R + reachPx) ||
        dPos.x > (R + reachPx + shSpanPx) || dPos.y > (R + reachPx + shSpanPx)) {
        return half4(baseCol, 1.0);
    }

    float rLen = length(dPos);
    float dPx = rLen - R;
    float dM = dPx / pxs;
    float deM = clothEffd(dM, dlM);
    float sp = clothDeffp(dM, dlM);
    float u = clamp(1.0 - deM / lM, 0.0, 1.0);
    float hbM = hM * u * u;

    // 원판에 대한 정확한 해석적 반지름 방향 법선 및 그래디언트 (HTML 1:1)
    float2 g = float2(0.0);
    if (dM > 0.0 && u > 0.0001 && sp > 0.0001 && rLen > 1e-4) {
        float2 n2 = dPos / rLen;
        g = (-2.0 * hM * u / lM * sp) * n2;
    }

    float2 mb = float2(0.0);
    if (hbM > 0.0002) {
        float wScale = 1.9 * (2.0 / uDpr);
        float2 wv = fragCoord * wScale;
        float wf = smoothstep(0.0, 0.08 * hM + 0.0005, hbM);
        mb = (0.006 * wf) * float2(cos(wv.x) * sin(wv.y), sin(wv.x) * cos(wv.y));
    }

    float3 n = normalize(float3(-g - mb, 1.0));
    float diff = dot(n, LIGHT_DIR) - LIGHT_DIR.z;

    float occ = 0.0;
    bool noShadow = (dPos.x <= 0.0 && dPos.y <= 0.0) || dPos.x <= -R || dPos.y <= -R;
    if (hM > hbM + 0.0002 && !noShadow && max(dPx, 0.0) < 16.0 * uSh + reachPx) {
        float stepScale = 12.0 / max(float(uSteps), 1.0);
        float uShM = uSh / pxs;
        for (int i = 1; i <= 12; i++) {
            if (i > uSteps) break;
            float tPx = float(i) * stepScale * uSh * 1.34;
            float2 spPos = dPos + LIGHT_DIR.xy * tPx;
            float sdM = (length(spPos) - R) / pxs;
            float hSampleM = clothProfMeters(sdM, hM, cM, lbM);
            float tM = tPx / pxs;
            occ = max(occ, max(0.0, (hSampleM - hbM) / (tM + 0.75 * uShM)));
        }
    }
    float sh = 1.0 - occ / (1.0 + 1.15 * occ);
    float gg = diff < 0.0 ? 0.36 * diff : 0.16 * diff / (1.0 + 1.6 * diff);

    float3 lightShade = baseCol * (1.0 + min(gg, 0.0)) * (1.0 - 0.24 * (1.0 - sh))
        + mix(float3(1.0, 1.0, 1.0), float3(1.0, 0.996, 0.988), uS) * max(gg, 0.0) * 0.58;

    float3 darkShade = baseCol * (1.0 - 0.42 * (1.0 - sh) - 0.20 * max(-diff, 0.0))
        + float3(0.28, 0.29, 0.32) * max(diff, 0.0) * 0.28;

    float3 outCol = mix(darkShade, lightShade, uB) + (clothHash(fragCoord) - 0.5) / 255.0;
    return half4(clamp(outCol, 0.0, 1.0), 1.0);
}
"""
