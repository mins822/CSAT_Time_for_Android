package com.example.ui.screens.timer

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.alarm.CsatLiveAmbientPalette
import com.example.alarm.CsatLiveUpdateBuilder
import com.example.utils.tr
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 타종 창(`CsatClockStage`)에서 Live Update 프로그레스 바와 1:1 동기화되는 시험 구간 프로그레스 바 모델.
 *
 * - 본령(`main` / `listen`) ~ 종료령 직전(`warn` 포함) 구간에서만 생성되며,
 *   입실·예비령·준비령·종료령(쉬는 시간/점심시간)·완료·스톱워치·대기 상태에서는 null을 반환합니다.
 * - 세그먼트 개수·비율·색상은 [CsatLiveUpdateBuilder]와 완전히 동일한 기준을 사용합니다.
 */
data class CsatSyncedExamProgressModel(
    val segmentLengths: IntArray,
    val segmentColors: IntArray,
    val elapsedGrayColor: Int,
    val accentColor: Int,
    val progressFraction: Float,
    val subjectLabel: String,
    val windowStartClockSec: Double,
    val windowEndClockSec: Double
)

/**
 * 현재 타이머 상태가 본령~종료령 시험 진행 구간인지 판정하고,
 * Live Update 프로그레스 바와 동일한 세그먼트 분할/색상 모델을 산출합니다.
 */
fun resolveCsatSyncedExamProgressModel(
    phase: CsatTimerPhase,
    isStopwatchMode: Boolean,
    isFinished: Boolean,
    currentClockSec: Double,
    displayWindow: CsatSequenceEngine.CsatRemainingDisplayWindow,
    ambientPalette: CsatLiveAmbientPalette
): CsatSyncedExamProgressModel? {
    if (isStopwatchMode || isFinished) return null
    if (phase != CsatTimerPhase.RISE && phase != CsatTimerPhase.HOLD) return null

    val activeStep = displayWindow.activeStep ?: return null
    if (activeStep.stageType !in setOf("main", "listen", "warn")) return null

    val subjectWeights = CsatLiveUpdateBuilder.resolveSubjectBaseWeightsSec(activeStep) ?: return null
    val windowDurationSec = max(1, (displayWindow.endClockSec - displayWindow.startClockSec).roundToInt())
    val scaledLengths = CsatLiveUpdateBuilder.scaleWeightsProportionalSeconds(subjectWeights, windowDurationSec)
    val segmentColors = CsatLiveUpdateBuilder.assignAmbientColorsToSegments(
        coreColors = ambientPalette.coreColors,
        segmentCount = scaledLengths.size
    )
    val rawDuration = max(1.0, displayWindow.endClockSec - displayWindow.startClockSec)
    val progressFraction = ((currentClockSec - displayWindow.startClockSec) / rawDuration)
        .coerceIn(0.0, 1.0)
        .toFloat()

    return CsatSyncedExamProgressModel(
        segmentLengths = scaledLengths,
        segmentColors = segmentColors,
        elapsedGrayColor = ambientPalette.elapsedGrayColor,
        accentColor = ambientPalette.accentColor,
        progressFraction = progressFraction,
        subjectLabel = activeStep.subject,
        windowStartClockSec = displayWindow.startClockSec,
        windowEndClockSec = displayWindow.endClockSec
    )
}

/**
 * 세그먼트 비율·간격을 고려해 진행률(`0f..1f`)에 해당하는 Progress tracker의 X 좌표(바 좌측 기준)를 계산합니다.
 */
fun computeTrackerFrontierX(
    progressFraction: Float,
    segmentLengths: IntArray,
    drawWidth: Float,
    gapPx: Float,
    cornerRadiusPx: Float
): Float {
    val segCount = segmentLengths.size
    if (segCount <= 0 || drawWidth <= 0f) return 0f
    val totalUnits = segmentLengths.sum().coerceAtLeast(1).toFloat()
    val totalGapPx = gapPx * (segCount - 1)
    val usableWidth = (drawWidth - totalGapPx).coerceAtLeast(1f)
    val progress = progressFraction.coerceIn(0f, 1f)

    if (progress <= 0.001f) {
        return cornerRadiusPx.coerceAtMost(drawWidth)
    }

    var cursorX = 0f
    var cumulativeUnits = 0f
    var lastCompletedRightX = 0f

    for (i in 0 until segCount) {
        val segUnits = segmentLengths[i].toFloat().coerceAtLeast(0f)
        val segStartFrac = cumulativeUnits / totalUnits
        cumulativeUnits += segUnits
        val segEndFrac = cumulativeUnits / totalUnits
        val segWidth = usableWidth * (segUnits / totalUnits)
        val segLeft = cursorX
        val segRight = segLeft + segWidth

        if (progress >= segEndFrac) {
            lastCompletedRightX = segRight
        } else if (progress > segStartFrac) {
            val span = (segEndFrac - segStartFrac).coerceAtLeast(1e-5f)
            val localFrac = ((progress - segStartFrac) / span).coerceIn(0f, 1f)
            return (segLeft + segWidth * localFrac).coerceIn(0f, drawWidth)
        } else {
            break
        }
        cursorX += segWidth + gapPx
    }

    return if (progress >= 0.999f) {
        (lastCompletedRightX - cornerRadiusPx).coerceIn(0f, drawWidth)
    } else {
        (lastCompletedRightX + gapPx * 0.5f).coerceIn(0f, drawWidth)
    }
}

/**
 * 드래그 X 좌표(바 좌측 기준)를 세그먼트 간격과 정확히 일치하는 시험 진행률(`0f..1f`)로 역변환합니다.
 */
fun mapDragXToProgressFraction(
    dragX: Float,
    segmentLengths: IntArray,
    drawWidth: Float,
    gapPx: Float
): Float {
    val segCount = segmentLengths.size
    if (segCount <= 0 || drawWidth <= 0f) return 0f
    if (dragX <= 0f) return 0f
    if (dragX >= drawWidth) return 1f

    val totalUnits = segmentLengths.sum().coerceAtLeast(1).toFloat()
    val totalGapPx = gapPx * (segCount - 1)
    val usableWidth = (drawWidth - totalGapPx).coerceAtLeast(1f)

    var cursorX = 0f
    var cumulativeUnits = 0f

    for (i in 0 until segCount) {
        val segUnits = segmentLengths[i].toFloat().coerceAtLeast(0f)
        val segStartFrac = cumulativeUnits / totalUnits
        cumulativeUnits += segUnits
        val segEndFrac = cumulativeUnits / totalUnits
        val segWidth = usableWidth * (segUnits / totalUnits)
        val segLeft = cursorX
        val segRight = segLeft + segWidth

        if (dragX <= segLeft) {
            return segStartFrac.coerceIn(0f, 1f)
        }
        if (dragX <= segRight) {
            val localFrac = if (segWidth > 1e-4f) ((dragX - segLeft) / segWidth).coerceIn(0f, 1f) else 0f
            return (segStartFrac + localFrac * (segEndFrac - segStartFrac)).coerceIn(0f, 1f)
        }
        if (dragX <= segRight + gapPx) {
            return segEndFrac.coerceIn(0f, 1f)
        }
        cursorX += segWidth + gapPx
    }
    return 1f
}

/**
 * 앱 설정(`app_settings` -> `ambientColorPalette`) 변경을 실시간 구독하며
 * 현재 타종 화면 테마(라이트/다크/세피아)에 맞게 보정된 Live Update 앰비언트 팔레트를 반환합니다.
 */
@Composable
fun rememberCsatSyncedAmbientPalette(isDarkSurface: Boolean): CsatLiveAmbientPalette {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    }
    var paletteIndex by remember(prefs) {
        mutableIntStateOf(prefs.getInt("ambientColorPalette", 0).coerceAtLeast(0))
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == "ambientColorPalette") {
                paletteIndex = sp.getInt("ambientColorPalette", 0).coerceAtLeast(0)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return remember(context, paletteIndex, isDarkSurface) {
        val dynamicCores = if (paletteIndex == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (isDarkSurface) {
                    intArrayOf(
                        context.getColor(android.R.color.system_accent1_300),
                        context.getColor(android.R.color.system_accent2_300),
                        context.getColor(android.R.color.system_accent3_300)
                    )
                } else {
                    intArrayOf(
                        context.getColor(android.R.color.system_accent1_500),
                        context.getColor(android.R.color.system_accent2_500),
                        context.getColor(android.R.color.system_accent3_500)
                    )
                }
            }.getOrNull()
        } else {
            null
        }
        CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(
            paletteIndex = paletteIndex,
            isDarkMode = isDarkSurface,
            dynamicCoreColors = dynamicCores
        )
    }
}

internal val CSAT_PROGRESS_TOUCH_H_PAD_DP = 18.dp
internal val CSAT_PROGRESS_TOUCH_HEIGHT_DP = 48.dp

/**
 * 타종 창 중앙 하단(`다음 · ...` 바로 아래)에 배치되는 Live Update 동기화 세그먼트 프로그레스 바.
 *
 * - 본령 시작 시 아무것도 없는 상태(너비 0)에서 PAUSE 버튼 왼쪽 끝부터 CANCEL 버튼 오른쪽 끝까지 부드럽게 확장됩니다.
 * - 종료령 도달 시 다시 0으로 부드럽게 수축하며 사라집니다.
 * - Progress tracker를 180ms 길게 누른 뒤 좌우로 드래그하면 시침·분침·초침 롱프레스 드래그와
 *   완벽히 동기화되어 시험 시각을 실시간 탐색할 수 있습니다.
 */
@Composable
fun CsatSyncedExamProgressBar(
    model: CsatSyncedExamProgressModel?,
    palette: CsatVisualPalette,
    barWidthDp: Dp,
    canScrubTracker: Boolean = false,
    currentClockSec: Double = 0.0,
    onTrackerScrubStart: () -> Unit = {},
    onTrackerScrubDeltaSec: (Double) -> Unit = {},
    onTrackerScrubEnd: () -> Unit = {},
    onShortTap: () -> Unit = {},
    barHeightDp: Dp = 26.dp,
    stageLabelAlpha: Float = 1f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var lastVisibleModel by remember { mutableStateOf<CsatSyncedExamProgressModel?>(null) }
    if (model != null) {
        lastVisibleModel = model
    }

    var isTrackerGrabbed by remember { mutableStateOf(false) }

    val isVisible = model != null || isTrackerGrabbed
    val expandFraction by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isVisible) 620 else 360,
            easing = FastOutSlowInEasing
        ),
        label = "csatSyncedProgressExpand"
    )
    val trackerGrabScale by animateFloatAsState(
        targetValue = if (isTrackerGrabbed) 1.24f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "csatTrackerGrabScale"
    )

    val renderModel = model ?: lastVisibleModel
    if (renderModel == null || (expandFraction <= 0.002f && !isVisible)) {
        return
    }

    val barAlpha = ((expandFraction / 0.24f).coerceIn(0f, 1f)) * stageLabelAlpha.coerceIn(0f, 1f)
    val percentText = (renderModel.progressFraction * 100f).roundToInt().coerceIn(0, 100)
    val accessibilityDesc = tr(
        "${renderModel.subjectLabel} 시험 진행률 ${percentText}%, 트래커를 길게 눌러 시각 탐색",
        "${renderModel.subjectLabel} exam progress ${percentText}%, long-press tracker to seek time"
    )
    val segmentClipPath = remember { Path() }

    val latestModel by rememberUpdatedState(renderModel)
    val latestCanScrub by rememberUpdatedState(canScrubTracker)
    val latestClockSec by rememberUpdatedState(currentClockSec)
    val latestExpandFraction by rememberUpdatedState(expandFraction)
    val latestBarWidthDp by rememberUpdatedState(barWidthDp)
    val latestOnScrubStart by rememberUpdatedState(onTrackerScrubStart)
    val latestOnScrubDelta by rememberUpdatedState(onTrackerScrubDeltaSec)
    val latestOnScrubEnd by rememberUpdatedState(onTrackerScrubEnd)
    val latestOnShortTap by rememberUpdatedState(onShortTap)

    val touchHPadPx = with(density) { CSAT_PROGRESS_TOUCH_H_PAD_DP.toPx() }
    val touchHitRadiusPx = with(density) { 28.dp.toPx() }
    val containerHeightDp = max(barHeightDp.value, CSAT_PROGRESS_TOUCH_HEIGHT_DP.value).dp

    Box(
        modifier = modifier
            .width(barWidthDp + CSAT_PROGRESS_TOUCH_H_PAD_DP * 2)
            .height(containerHeightDp)
            .graphicsLayer { alpha = barAlpha }
            .pointerInput(Unit) {
                val tapSlopPx = viewConfiguration.touchSlop.coerceAtLeast(18f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val activeModel = latestModel
                    val barW = with(density) { latestBarWidthDp.toPx() }.coerceAtLeast(1f)
                    val curExpand = latestExpandFraction.coerceIn(0f, 1f)
                    val drawW = barW * curExpand
                    val segCount = activeModel.segmentLengths.size
                    val trackH = with(density) { 10.dp.toPx() }
                    val cornerR = trackH * 0.5f
                    val baseGapDp = when {
                        segCount >= 8 && latestBarWidthDp < 248.dp -> 2.dp
                        segCount >= 8 -> 2.5.dp
                        else -> 3.5.dp
                    }
                    val gapPx = with(density) { baseGapDp.toPx() } * curExpand
                    val frontierLocalX = computeTrackerFrontierX(
                        progressFraction = activeModel.progressFraction,
                        segmentLengths = activeModel.segmentLengths,
                        drawWidth = drawW,
                        gapPx = gapPx,
                        cornerRadiusPx = cornerR
                    )
                    val trackerCenterX = touchHPadPx + frontierLocalX
                    val trackerCenterY = size.height * 0.5f
                    val distToTracker = hypot(down.position.x - trackerCenterX, down.position.y - trackerCenterY)

                    if (!latestCanScrub || curExpand < 0.65f || distToTracker > touchHitRadiusPx) {
                        var movedTooFar = false
                        val releasedInTime = withTimeoutOrNull(550L) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull()
                                if (ch != null && hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > tapSlopPx) {
                                    movedTooFar = true
                                }
                                if (ev.changes.all { !it.pressed }) break
                            }
                        }
                        if (releasedInTime != null && !movedTooFar) latestOnShortTap()
                        return@awaitEachGesture
                    }

                    // 시침·분침·초침과 동일한 180ms 롱프레스 진입 판정
                    var cancelledBeforeLongPress = false
                    var movedTooFarBeforeLongPress = false
                    val beforeLongPress = withTimeoutOrNull(180L) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) {
                                cancelledBeforeLongPress = true
                                break
                            }
                            if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > tapSlopPx) {
                                cancelledBeforeLongPress = true
                                movedTooFarBeforeLongPress = true
                                break
                            }
                        }
                    }

                    if (cancelledBeforeLongPress || beforeLongPress != null) {
                        if (!movedTooFarBeforeLongPress) {
                            latestOnShortTap()
                        }
                        return@awaitEachGesture
                    }

                    val dragWindowStartSec = activeModel.windowStartClockSec
                    val dragWindowEndSec = activeModel.windowEndClockSec
                    val dragWindowDur = (dragWindowEndSec - dragWindowStartSec).coerceAtLeast(1.0)
                    // 종료령 직전(0.2초 여유)까지 유지하여 드래그 도중 바가 사라지지 않도록 보호
                    val safeMaxClockSec = (dragWindowEndSec - 0.2).coerceAtLeast(dragWindowStartSec)
                    val lockedSegments = activeModel.segmentLengths

                    isTrackerGrabbed = true
                    triggerShortHaptic(context)
                    latestOnScrubStart()

                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) break
                            ch.consume()

                            val curBarW = with(density) { latestBarWidthDp.toPx() }.coerceAtLeast(1f)
                            val curGapPx = with(density) { baseGapDp.toPx() }
                            val dragLocalX = (ch.position.x - touchHPadPx).coerceIn(0f, curBarW)
                            val targetFrac = mapDragXToProgressFraction(
                                dragX = dragLocalX,
                                segmentLengths = lockedSegments,
                                drawWidth = curBarW,
                                gapPx = curGapPx
                            )
                            val targetClockSec = (dragWindowStartSec + targetFrac.toDouble() * dragWindowDur)
                                .coerceIn(dragWindowStartSec, safeMaxClockSec)
                            val deltaSec = targetClockSec - latestClockSec
                            if (deltaSec != 0.0) {
                                latestOnScrubDelta(deltaSec)
                            }
                        }
                    } finally {
                        isTrackerGrabbed = false
                        latestOnScrubEnd()
                    }
                }
            }
            .semantics { contentDescription = accessibilityDesc }
            .testTag("csat_synced_live_progress_bar")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val originX = touchHPadPx
            val fullWidth = (size.width - touchHPadPx * 2f).coerceAtLeast(1f)
            val drawWidth = fullWidth * expandFraction.coerceIn(0f, 1f)
            if (drawWidth <= 1f) return@Canvas

            val lengths = renderModel.segmentLengths
            val colors = renderModel.segmentColors
            val segCount = lengths.size
            if (segCount <= 0) return@Canvas

            val totalUnits = lengths.sum().coerceAtLeast(1).toFloat()
            val trackHeight = 10.dp.toPx().coerceAtMost(barHeightDp.toPx() * 0.55f)
            val trackTop = (size.height - trackHeight) * 0.5f
            val cornerRadiusPx = trackHeight * 0.5f
            val centerY = size.height * 0.5f

            val baseGapDp = when {
                segCount >= 8 && barWidthDp < 248.dp -> 2.dp
                segCount >= 8 -> 2.5.dp
                else -> 3.5.dp
            }
            val gapPx = baseGapDp.toPx() * expandFraction.coerceIn(0f, 1f)
            val totalGapPx = gapPx * (segCount - 1)
            val usableWidth = (drawWidth - totalGapPx).coerceAtLeast(1f)

            val elapsedColor = when {
                palette.isDark -> Color(renderModel.elapsedGrayColor).copy(alpha = 0.62f)
                palette.isSepia -> Color(0xFFB7ADA0)
                else -> Color(renderModel.elapsedGrayColor).copy(alpha = 0.78f)
            }
            val specularColor = Color.White.copy(alpha = if (palette.isDark) 0.14f else 0.30f)

            val progress = renderModel.progressFraction.coerceIn(0f, 1f)
            var cursorX = originX
            var cumulativeUnits = 0f
            var frontierX = -1f
            var frontierColor = Color(renderModel.accentColor)
            var lastCompletedRightX = -1f
            var nextRemainingColor: Color? = null

            for (i in 0 until segCount) {
                val segUnits = lengths[i].toFloat().coerceAtLeast(0f)
                val segStartFrac = cumulativeUnits / totalUnits
                cumulativeUnits += segUnits
                val segEndFrac = cumulativeUnits / totalUnits

                val segWidth = usableWidth * (segUnits / totalUnits)
                if (segWidth > 0.4f) {
                    val segLeft = cursorX
                    val segRight = segLeft + segWidth
                    val segColor = Color(colors.getOrElse(i) { renderModel.accentColor })
                    val segRadius = cornerRadiusPx.coerceAtMost(segWidth * 0.5f)

                    when {
                        progress <= segStartFrac -> {
                            if (nextRemainingColor == null) {
                                nextRemainingColor = segColor
                            }
                            drawRoundRect(
                                color = segColor,
                                topLeft = Offset(segLeft, trackTop),
                                size = Size(segWidth, trackHeight),
                                cornerRadius = CornerRadius(segRadius, segRadius)
                            )
                        }
                        progress >= segEndFrac -> {
                            lastCompletedRightX = segRight
                            drawRoundRect(
                                color = elapsedColor,
                                topLeft = Offset(segLeft, trackTop),
                                size = Size(segWidth, trackHeight),
                                cornerRadius = CornerRadius(segRadius, segRadius)
                            )
                        }
                        else -> {
                            val span = (segEndFrac - segStartFrac).coerceAtLeast(1e-5f)
                            val localFrac = ((progress - segStartFrac) / span).coerceIn(0f, 1f)
                            val splitWidth = segWidth * localFrac
                            frontierX = segLeft + splitWidth
                            frontierColor = segColor

                            segmentClipPath.reset()
                            segmentClipPath.addRoundRect(
                                RoundRect(
                                    rect = Rect(segLeft, trackTop, segRight, trackTop + trackHeight),
                                    cornerRadius = CornerRadius(segRadius, segRadius)
                                )
                            )
                            clipPath(segmentClipPath) {
                                drawRect(
                                    color = segColor,
                                    topLeft = Offset(segLeft, trackTop),
                                    size = Size(segWidth, trackHeight)
                                )
                                if (splitWidth > 0.25f) {
                                    drawRect(
                                        color = elapsedColor,
                                        topLeft = Offset(segLeft, trackTop),
                                        size = Size(splitWidth, trackHeight)
                                    )
                                }
                            }
                        }
                    }

                    // Liquid Glass 미세 상단 하이라이트 라인
                    val highlightInset = segRadius.coerceAtMost(segWidth * 0.35f)
                    if (segWidth - highlightInset * 2f > 1.5f) {
                        drawLine(
                            color = specularColor,
                            start = Offset(segLeft + highlightInset, trackTop + 1.25.dp.toPx()),
                            end = Offset(segRight - highlightInset, trackTop + 1.25.dp.toPx()),
                            strokeWidth = 1.0.dp.toPx()
                        )
                    }
                }
                cursorX += segWidth + gapPx
            }

            if (frontierX < 0f) {
                when {
                    progress <= 0.001f -> {
                        frontierX = originX + cornerRadiusPx.coerceAtMost(drawWidth)
                        frontierColor = nextRemainingColor ?: Color(colors.firstOrNull() ?: renderModel.accentColor)
                    }
                    progress >= 0.999f && lastCompletedRightX >= originX -> {
                        frontierX = (lastCompletedRightX - cornerRadiusPx).coerceIn(originX, originX + drawWidth)
                        frontierColor = Color(colors.lastOrNull() ?: renderModel.accentColor)
                    }
                    lastCompletedRightX >= originX -> {
                        frontierX = (lastCompletedRightX + gapPx * 0.5f).coerceIn(originX, originX + drawWidth)
                        frontierColor = nextRemainingColor ?: Color(renderModel.accentColor)
                    }
                }
            }

            // 타종 화면 전용 확대된 Progress tracker 인디케이터 (롱프레스 그랩 시 확대·글로우 피드백)
            if (expandFraction > 0.55f && frontierX in originX..(originX + drawWidth)) {
                val dotAlpha = ((expandFraction - 0.55f) / 0.45f).coerceIn(0f, 1f)
                val ringColor = palette.stageBg
                val haloAlpha = if (isTrackerGrabbed) 0.40f else 0.24f
                drawCircle(
                    color = frontierColor.copy(alpha = haloAlpha * dotAlpha),
                    radius = 11.5.dp.toPx() * trackerGrabScale,
                    center = Offset(frontierX, centerY)
                )
                drawCircle(
                    color = ringColor.copy(alpha = 0.96f * dotAlpha),
                    radius = 9.0.dp.toPx() * trackerGrabScale,
                    center = Offset(frontierX, centerY)
                )
                drawCircle(
                    color = frontierColor.copy(alpha = dotAlpha),
                    radius = 7.2.dp.toPx() * trackerGrabScale,
                    center = Offset(frontierX, centerY)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.90f * dotAlpha),
                    radius = 2.6.dp.toPx() * trackerGrabScale,
                    center = Offset(frontierX, centerY)
                )
            }
        }
    }
}
