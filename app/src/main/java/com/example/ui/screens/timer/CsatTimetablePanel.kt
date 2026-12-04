package com.example.ui.screens.timer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr
import kotlin.math.roundToInt

/**
 * 우측 상단 원형 아이콘 전용 시간표 토글 버튼 (#timetableToggleBtn)
 * HTML: width/height 44dp(wide) / 40dp(compact), .is-selected 시 --btn-rim-active + hover shadow
 */
@Composable
fun CsatTopRightTimetableToggle(
    isOpen: Boolean,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    CsatGlassCircleButton(
        palette = palette,
        sizeDp = metrics.topCircleBtnDp,
        tier = CsatGlassTier.STAGE_PILL,
        onClick = onToggle,
        modifier = modifier
            .then(
                if (isOpen) {
                    Modifier.border(1.2.dp, palette.btnRimActive, CircleShape)
                } else {
                    Modifier
                }
            )
            .testTag("csat_timetable_toggle_btn")
    ) {
        CsatTimetableListIcon(
            color = palette.btnInk,
            sizeDp = if (metrics.isWide) 18.dp else 17.dp
        )
    }
}

/**
 * 적응형 수능 시간표 패널 (#rightTimetablePanel):
 * - 태블릿 · 폴더블 내부 화면(>=720dp): 우측 슬라이드인 유리 패널 (top: 72dp, end: 18dp, bottom: 18dp, width: min(410, max(320, 34vw)))
 * - 스마트폰(<720dp): 하단 유리 시트 (start/end/bottom: 10dp, height: var(--tt-mobile-h, ~42dvh), radius: 22dp)
 */
@Composable
fun BoxScope.CsatAdaptiveTimetablePanel(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    mobileHeightDp: Dp,
    bottomInsetDp: Dp,
    onClose: () -> Unit,
    onSelectMode: (CsatTimetableMode) -> Unit,
    onToggleOptionsCollapsed: () -> Unit,
    onOpenBuilder: () -> Unit,
    onStartFromNodeId: (String) -> Unit,
    onStartFromRowIndex: (Int) -> Unit,
    onTogglePreviewBell: (String) -> Unit,
    onExportSplits: () -> Unit = {},
    openProgress: Float? = null,
    onDragStart: () -> Unit = {},
    onDragProgress: (Float) -> Unit = {},
    onDragEnd: (shouldOpen: Boolean) -> Unit = {}
) {
    val density = LocalDensity.current
    val latestOnClose by rememberUpdatedState(onClose)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragProgress by rememberUpdatedState(onDragProgress)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val fallbackProgress by animateFloatAsState(
        targetValue = if (state.isTimetableOpen) 1f else 0f,
        animationSpec = tween(380),
        label = "rtFallbackOpenProgress"
    )
    val progress = (openProgress ?: fallbackProgress).coerceIn(0f, 1f)
    val latestProgress by rememberUpdatedState(progress)

    if (progress <= 0.002f && !state.isTimetableOpen) {
        return
    }

    if (metrics.useRightTimetablePanel) {
        val panelWidthPx = with(density) { metrics.timetableWideWidthDp.toPx() }.coerceAtLeast(1f)
        val totalSlidePx = with(density) { (metrics.timetableWideWidthDp + metrics.sideEdgePadDp).toPx() }.coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .statusBarsPadding()
                .padding(
                    top = if (state.isFullscreen) {
                        metrics.topEdgePadDp + metrics.topCircleBtnDp + 10.dp
                    } else {
                        92.dp
                    },
                    end = metrics.sideEdgePadDp,
                    bottom = bottomInsetDp + 18.dp
                )
                .width(metrics.timetableWideWidthDp)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = (1f - progress) * totalSlidePx
                    alpha = (progress / 0.35f).coerceIn(0f, 1f)
                }
                .pointerInput(panelWidthPx, openProgress != null) {
                    val velocityTracker = VelocityTracker()
                    var startProg = 1f
                    var currentProg = 1f
                    var cumulativeDx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            startProg = latestProgress
                            currentProg = startProg
                            cumulativeDx = 0f
                            latestOnDragStart()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            cumulativeDx += dragAmount
                            val next = (startProg - cumulativeDx / panelWidthPx).coerceIn(0f, 1f)
                            if (next < 1f || dragAmount > 0f) {
                                change.consume()
                                currentProg = next
                                velocityTracker.addPosition(change.uptimeMillis, Offset(cumulativeDx, 0f))
                                latestOnDragProgress(next)
                            }
                        },
                        onDragEnd = {
                            val vx = velocityTracker.calculateVelocity().x
                            val shouldDismiss = currentProg <= 0.72f || (vx >= 650f && currentProg <= 0.94f)
                            if (openProgress != null) {
                                latestOnDragEnd(!shouldDismiss)
                            } else if (shouldDismiss) {
                                latestOnClose()
                            }
                        },
                        onDragCancel = {
                            if (openProgress != null) {
                                latestOnDragEnd(startProg >= 0.5f)
                            }
                        }
                    )
                }
        ) {
            TimetablePanelContent(
                state = state,
                palette = palette,
                isCompactMobile = false,
                cornerRadius = 24.dp,
                onSelectMode = onSelectMode,
                onToggleOptionsCollapsed = onToggleOptionsCollapsed,
                onOpenBuilder = onOpenBuilder,
                onStartFromNodeId = onStartFromNodeId,
                onStartFromRowIndex = onStartFromRowIndex,
                onTogglePreviewBell = onTogglePreviewBell,
                onExportSplits = onExportSplits
            )
        }
    } else {
        val sheetHeightPx = with(density) { mobileHeightDp.toPx() }.coerceAtLeast(1f)
        val totalSlidePx = with(density) { (mobileHeightDp + bottomInsetDp + 10.dp).toPx() }.coerceAtLeast(1f)

        var nestedDragging by remember { mutableStateOf(false) }
        var nestedProgress by remember { mutableFloatStateOf(1f) }

        LaunchedEffect(state.isTimetableOpen) {
            if (!state.isTimetableOpen) {
                nestedDragging = false
            }
        }

        val finishMobileDrag: (Float, Float) -> Unit = { dragProgress, velocityY ->
            val shouldDismiss = dragProgress <= 0.75f || (velocityY >= 650f && dragProgress <= 0.94f)
            if (openProgress != null) {
                latestOnDragEnd(!shouldDismiss)
            } else if (shouldDismiss) {
                latestOnClose()
            }
        }

        val mobileNestedScrollConnection = remember(sheetHeightPx, openProgress != null) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput && nestedDragging && available.y < 0f) {
                        val next = (nestedProgress - available.y / sheetHeightPx).coerceIn(0f, 1f)
                        val deltaProgress = next - nestedProgress
                        val consumedY = -deltaProgress * sheetHeightPx
                        nestedProgress = next
                        latestOnDragProgress(next)
                        if (next >= 0.999f) {
                            nestedDragging = false
                            if (openProgress != null) {
                                latestOnDragEnd(true)
                            }
                        }
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0f) {
                        if (!nestedDragging) {
                            nestedDragging = true
                            nestedProgress = latestProgress
                            latestOnDragStart()
                        }
                        val next = (nestedProgress - available.y / sheetHeightPx).coerceIn(0f, 1f)
                        nestedProgress = next
                        latestOnDragProgress(next)
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (nestedDragging) {
                        nestedDragging = false
                        finishMobileDrag(nestedProgress, available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        val mobileDismissDragModifier = Modifier.pointerInput(sheetHeightPx, openProgress != null) {
            val velocityTracker = VelocityTracker()
            var startProg = 1f
            var currentProg = 1f
            var cumulativeDy = 0f
            detectVerticalDragGestures(
                onDragStart = {
                    velocityTracker.resetTracking()
                    startProg = latestProgress
                    currentProg = startProg
                    cumulativeDy = 0f
                    latestOnDragStart()
                },
                onVerticalDrag = { change, dragAmount ->
                    cumulativeDy += dragAmount
                    val next = (startProg - cumulativeDy / sheetHeightPx).coerceIn(0f, 1f)
                    if (next < 1f || dragAmount > 0f) {
                        change.consume()
                        currentProg = next
                        velocityTracker.addPosition(change.uptimeMillis, Offset(0f, cumulativeDy))
                        latestOnDragProgress(next)
                    }
                },
                onDragEnd = {
                    finishMobileDrag(currentProg, velocityTracker.calculateVelocity().y)
                },
                onDragCancel = {
                    if (openProgress != null) {
                        latestOnDragEnd(startProg >= 0.5f)
                    }
                }
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 10.dp, end = 10.dp, bottom = bottomInsetDp + 10.dp)
                .fillMaxWidth()
                .height(mobileHeightDp)
                .graphicsLayer {
                    translationY = (1f - progress) * totalSlidePx
                    alpha = (progress / 0.35f).coerceIn(0f, 1f)
                }
                .nestedScroll(mobileNestedScrollConnection)
        ) {
            TimetablePanelContent(
                state = state,
                palette = palette,
                isCompactMobile = true,
                cornerRadius = 22.dp,
                onSelectMode = onSelectMode,
                onToggleOptionsCollapsed = onToggleOptionsCollapsed,
                onOpenBuilder = onOpenBuilder,
                onStartFromNodeId = onStartFromNodeId,
                onStartFromRowIndex = onStartFromRowIndex,
                onTogglePreviewBell = onTogglePreviewBell,
                onExportSplits = onExportSplits,
                mobileDismissDragModifier = mobileDismissDragModifier
            )
        }
    }
}

@Composable
private fun TimetablePanelContent(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    isCompactMobile: Boolean,
    cornerRadius: Dp,
    onSelectMode: (CsatTimetableMode) -> Unit,
    onToggleOptionsCollapsed: () -> Unit,
    onOpenBuilder: () -> Unit,
    onStartFromNodeId: (String) -> Unit,
    onStartFromRowIndex: (Int) -> Unit,
    onTogglePreviewBell: (String) -> Unit,
    onExportSplits: () -> Unit = {},
    mobileDismissDragModifier: Modifier = Modifier
) {
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var infoExpandedKey by remember { mutableStateOf<String?>(null) }

    val analysis = remember(state.customConfig) {
        CsatSequenceEngine.analyzeSequenceConfig(state.customConfig)
    }

    val isKo = isKoreanLocale()
    val countText = when {
        state.isStopwatchMode -> tr("${state.stopwatchSplits.size}개 기록", "${state.stopwatchSplits.size} splits")
        state.timetableMode == CsatTimetableMode.ALL -> tr("전체 ${CsatEmbeddedData.FULL_TIMETABLE.size}구간", "All ${CsatEmbeddedData.FULL_TIMETABLE.size} slots")
        else -> tr("선택 ${analysis.rows.size}단계", "Selected ${analysis.rows.size} steps")
    }

    // HTML CSS 변수(--toll-pill, --toll-glass-soft, --toll-glass-inner) 1:1 색조
    val rtHeadBg = when {
        palette.isDark -> Color.White.copy(alpha = 0.03f)
        palette.isSepia -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.07f)
    }
    val rtOptionsBg = when {
        palette.isDark -> Color.White.copy(alpha = 0.02f)
        palette.isSepia -> Color.White.copy(alpha = 0.07f)
        else -> Color.White.copy(alpha = 0.04f)
    }
    val tollGlassSoft = when {
        palette.isDark -> Color(0xD1262626)
        palette.isSepia -> Color(0x7AFFFAF0)
        else -> Color(0x61FFFFFF)
    }
    val tollGlassInner = when {
        palette.isDark -> Color(0xB82E2E2E)
        palette.isSepia -> Color(0x9EFFFAF0)
        else -> Color(0x78FFFFFF)
    }
    val tollPill = when {
        palette.isDark -> Color(0x18FFFFFF)
        palette.isSepia -> Color(0x8FFFFAF2)
        else -> Color(0x57FFFFFF)
    }
    val tollGlassEdgeLow = when {
        palette.isDark -> Color(0x0FFFFFFF)
        palette.isSepia -> Color(0xADFFFAF2)
        else -> Color(0x12181819)
    }

    val arrowRotation by animateFloatAsState(
        targetValue = if (state.timetableOptionsCollapsed) 180f else 0f,
        animationSpec = tween(240),
        label = "rtCollapseArrow"
    )

    CsatGlassSurface(
        palette = palette,
        tier = CsatGlassTier.MODAL_SHELL,
        cornerRadius = cornerRadius,
        modifier = Modifier
            .fillMaxSize()
            .testTag("csat_timetable_panel")
    ) {
        // #rightTimetablePanel::before 은은한 대각선 유리 하이라이트
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = if (palette.isDark) {
                            listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent,
                                Color.White.copy(alpha = 0.02f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.Transparent,
                                Color.White.copy(alpha = 0.05f)
                            )
                        }
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // .rt-head
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rtHeadBg)
                    .then(mobileDismissDragModifier)
            ) {
                if (isCompactMobile) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.tollMuted.copy(alpha = 0.28f))
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isCompactMobile) 14.dp else 16.dp,
                            end = if (isCompactMobile) 14.dp else 16.dp,
                            top = if (isCompactMobile) 5.dp else 13.dp,
                            bottom = if (isCompactMobile) 9.dp else 11.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (state.isStopwatchMode) "Split times" else tr("수능 시간표", "CSAT Timetable"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            color = palette.tollInk,
                            maxLines = 1,
                            modifier = Modifier.alignByBaseline()
                        )
                        AnimatedContent(
                            targetState = countText,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInVertically(tween(220)) { 6 }) togetherWith
                                    fadeOut(tween(140))
                            },
                            modifier = Modifier.alignByBaseline(),
                            label = "rtCountMeta"
                        ) { label ->
                            Text(
                                text = label,
                                fontFamily = CsatOutfit,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // .rt-arrow-btn (28dp) — 스톱워치 Split times 창에서는 아코디언 버튼 대신 구간 기록 TXT 내보내기 버튼 표시
                    if (state.isStopwatchMode) {
                        if (state.stopwatchSplits.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 28.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(tollPill)
                                    .border(1.dp, palette.btnRim, RoundedCornerShape(999.dp))
                                    .clickable(onClick = onExportSplits)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("csat_split_export_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("TXT 내보내기", "Export TXT"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.15).sp,
                                    color = palette.tollInk,
                                    maxLines = 1
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(tollPill)
                                .border(1.dp, palette.btnRim, CircleShape)
                                .clickable(onClick = onToggleOptionsCollapsed)
                                .testTag("csat_rt_collapse_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(modifier = Modifier.graphicsLayer { rotationZ = arrowRotation }) {
                                CsatChevronIcon(
                                    direction = ChevronDir.UP,
                                    color = palette.tollInk,
                                    sizeDp = 12.dp
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
            }

            if (state.isStopwatchMode) {
                StopwatchSplitTimesBody(
                    splits = state.stopwatchSplits,
                    isPanelOpen = state.isTimetableOpen,
                    isCompactMobile = isCompactMobile,
                    palette = palette,
                    tollGlassSoft = tollGlassSoft,
                    tollGlassInner = tollGlassInner,
                    mobileDismissDragModifier = mobileDismissDragModifier,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
            // .rt-options-outer / .rt-options-bar
            AnimatedVisibility(
                visible = !state.timetableOptionsCollapsed,
                enter = expandVertically(tween(260)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(220)) + fadeOut(tween(160))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(rtOptionsBg)
                        .then(mobileDismissDragModifier)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (isCompactMobile) 12.dp else 14.dp,
                                end = if (isCompactMobile) 12.dp else 14.dp,
                                top = if (isCompactMobile) 8.dp else 10.dp,
                                bottom = if (isCompactMobile) 9.dp else 11.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 6.dp else 8.dp)
                    ) {
                        // .rt-mode-seg (14dp radius, glider 11dp radius)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tollGlassSoft)
                                .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                                .padding(3.dp)
                        ) {
                            val gap = 5.dp
                            val segW = ((maxWidth - gap).coerceAtLeast(80.dp)) / 2f
                            val gliderOffset by animateDpAsState(
                                targetValue = if (state.timetableMode == CsatTimetableMode.ALL) 0.dp else segW + gap,
                                animationSpec = tween(320),
                                label = "rtModeGlider"
                            )
                            val gliderBg = when {
                                palette.isDark -> Color.White.copy(alpha = 0.13f)
                                palette.isSepia -> Color(0xD1FFFAF2)
                                else -> Color(0x94FFFFFF)
                            }
                            val gliderBorder = when {
                                palette.isDark -> Color.White.copy(alpha = 0.22f)
                                else -> palette.glassRim
                            }

                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = gliderOffset)
                                        .width(segW)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(gliderBg)
                                        .border(1.dp, gliderBorder, RoundedCornerShape(11.dp))
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gap)
                            ) {
                                listOf(
                                    CsatTimetableMode.ALL to tr("모든 시간표", "Full Timetable"),
                                    CsatTimetableMode.SELECTED to tr("선택된 영역 시간표", "Selected Steps")
                                ).forEach { (mode, label) ->
                                    val active = state.timetableMode == mode
                                    val textColor by animateColorAsState(
                                        targetValue = if (active) {
                                            if (palette.isDark) Color(0xFFF4F4F6) else palette.tollInk
                                        } else {
                                            palette.tollInk2
                                        },
                                        animationSpec = tween(220),
                                        label = "rtTabText_${mode.key}"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(11.dp))
                                            .clickable {
                                                expandedKey = null
                                                infoExpandedKey = null
                                                onSelectMode(mode)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 7.dp)
                                            .testTag("csat_rt_tab_${mode.key}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.2).sp,
                                            color = textColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // .rt-sub-actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("항목 클릭 시 시작·편집·정보 액션 표시", "Tap an item to start, edit, or view info"),
                                fontSize = 10.5.sp,
                                letterSpacing = (-0.2).sp,
                                color = palette.tollMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(tollPill)
                                    .border(1.dp, palette.btnRim, RoundedCornerShape(999.dp))
                                    .clickable(onClick = onOpenBuilder)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("csat_rt_edit_seq_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("체크박스 선택 · 편집", "Select & Edit"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.15).sp,
                                    color = palette.tollInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = palette.divider)
                }
            }

            // .rt-scroll-list
            val effectiveStepIdx = if (state.phase == CsatTimerPhase.IDLE && state.startFromRowIndex != null) {
                state.startFromRowIndex.coerceIn(0, (state.activePreset.steps.size - 1).coerceAtLeast(0))
            } else {
                state.currentStepIndex
            }
            val activeStep = state.activePreset.steps.getOrNull(effectiveStepIdx)
            val currentNodeId = activeStep?.nodeId

            val listStateAll = rememberLazyListState()
            val listStateSelected = rememberLazyListState()

            val activeAllIdx = remember(activeStep) {
                if (activeStep == null) -1
                else {
                    CsatEmbeddedData.FULL_TIMETABLE.indexOfFirst { it.startNodeId == activeStep.nodeId }
                        .takeIf { it >= 0 }
                        ?: CsatEmbeddedData.FULL_TIMETABLE.indexOfFirst {
                            activeStep.bellCode != null && it.bell == activeStep.bellCode
                        }
                }
            }
            val activeSelectedIdx = remember(analysis.rows, currentNodeId) {
                if (analysis.rows.isEmpty()) -1
                else if (currentNodeId != null) {
                    val found = analysis.rows.indexOfFirst { it.id == currentNodeId }
                    if (found >= 0) found else 0
                } else 0
            }

            LaunchedEffect(state.isTimetableOpen, state.timetableMode, activeAllIdx, activeSelectedIdx) {
                if (!state.isTimetableOpen) return@LaunchedEffect
                if (state.timetableMode == CsatTimetableMode.ALL && activeAllIdx >= 0) {
                    val target = (activeAllIdx - 1).coerceIn(0, CsatEmbeddedData.FULL_TIMETABLE.lastIndex)
                    listStateAll.animateScrollToItem(target)
                } else if (state.timetableMode == CsatTimetableMode.SELECTED && activeSelectedIdx >= 0 && analysis.rows.isNotEmpty()) {
                    val target = (activeSelectedIdx - 1).coerceIn(0, analysis.rows.lastIndex)
                    listStateSelected.animateScrollToItem(target)
                }
            }

            AnimatedContent(
                targetState = state.timetableMode,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    val dir = if (targetState == CsatTimetableMode.SELECTED) 1 else -1
                    (slideInHorizontally(tween(300)) { width -> dir * (width / 6).coerceAtLeast(18) } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally(tween(220)) { width -> -dir * (width / 8).coerceAtLeast(14) } + fadeOut(tween(160)))
                },
                label = "rtListModeSwitch"
            ) { mode ->
                val listPad = if (isCompactMobile) {
                    PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 12.dp)
                } else {
                    PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)
                }

                if (mode == CsatTimetableMode.ALL) {
                    LazyColumn(
                        state = listStateAll,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = listPad,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(CsatEmbeddedData.FULL_TIMETABLE, key = { _, r -> r.id }) { idx, row ->
                            val itemKey = "all_${idx}_${row.id}"
                            val isCurrent = idx == activeAllIdx
                            val isExpanded = expandedKey == itemKey
                            val isInfoOpen = infoExpandedKey == itemKey
                            val bellCode = row.bell
                            val isPreviewing = bellCode != null && state.previewState.isPlaying && state.previewState.code == bellCode
                            val bellMeta = bellCode?.let { CsatEmbeddedData.BELL_BY_CODE[it] }
                            val periodLabel = localizeCsat(row.period)
                            val subjectLabel = localizeCsat(row.subject)
                            val eventLabel = localizeCsat(row.event)
                            val prefix = if (row.period != "-") "$periodLabel · " else ""
                            val subDesc = localizeCsat(row.description)
                            val durLabel = localizeCsat(row.dur)

                            TimetableRowCard(
                                indexNumber = idx + 1,
                                title = "$prefix$subjectLabel · $eventLabel",
                                subtitle = subDesc,
                                timeRange = "${row.start} ~ ${row.end}",
                                isCurrent = isCurrent,
                                isExpanded = isExpanded,
                                isInfoOpen = isInfoOpen,
                                isCompactMobile = isCompactMobile,
                                bellCode = bellCode,
                                isPreviewing = isPreviewing,
                                previewProgress = if (isPreviewing) state.previewState.progress else 0f,
                                palette = palette,
                                tollGlassSoft = tollGlassSoft,
                                tollGlassInner = tollGlassInner,
                                tollPill = tollPill,
                                tollGlassEdgeLow = tollGlassEdgeLow,
                                infoRows = listOf(
                                    tr("교시 · 영역", "Period · Subject") to "$prefix$subjectLabel",
                                    tr("진행 시각", "Schedule") to "${row.start} ~ ${row.end} ($durLabel)",
                                    tr("상세 설명", "Details") to subDesc
                                ),
                                audioLabelText = when {
                                    bellMeta != null -> {
                                        val sInt = bellMeta.durSec.roundToInt().coerceAtLeast(1)
                                        if (isKo) "[${bellMeta.code}] (${sInt}초)" else "[${bellMeta.code}] (${sInt}s)"
                                    }
                                    row.startNodeId == "ENG_1307" -> tr("13:07 영어 듣기평가 음원 재생", "13:07 English Listening Audio")
                                    else -> tr("타종 없음", "No bell")
                                },
                                audioDurSec = bellMeta?.durSec?.roundToInt()?.coerceAtLeast(1) ?: 10,
                                onToggleExpand = {
                                    expandedKey = if (isExpanded) null else itemKey
                                    infoExpandedKey = null
                                },
                                onStartHere = {
                                    expandedKey = null
                                    infoExpandedKey = null
                                    onStartFromNodeId(row.startNodeId)
                                },
                                onEditSequence = onOpenBuilder,
                                onToggleInfo = { infoExpandedKey = if (isInfoOpen) null else itemKey },
                                onTogglePreview = { if (bellCode != null) onTogglePreviewBell(bellCode) }
                            )
                        }
                    }
                } else {
                    if (analysis.rows.isEmpty()) {
                        // .rt-empty-box
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(mobileDismissDragModifier)
                                .padding(listPad),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val dashColor = palette.divider
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(tollGlassSoft)
                                    .drawBehind {
                                        drawRoundRect(
                                            color = dashColor,
                                            cornerRadius = CornerRadius(16.dp.toPx()),
                                            style = Stroke(
                                                width = 1.dp.toPx(),
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                                            )
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = tr("현재 체크박스로 선택된 영역 · 타종 단계가 없습니다.", "No subjects or bell steps are currently selected."),
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.5.sp,
                                    color = palette.tollMuted,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(tollPill)
                                        .border(1.dp, palette.btnRim, RoundedCornerShape(999.dp))
                                        .clickable(onClick = onOpenBuilder)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr("타종 선택 열기", "Open Bell Selection"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.tollInk
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listStateSelected,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = listPad,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(analysis.rows, key = { _, r -> r.id }) { idx, row ->
                                val itemKey = "sel_${row.id}_$idx"
                                val isCurrent = idx == activeSelectedIdx
                                val isExpanded = expandedKey == itemKey
                                val isInfoOpen = infoExpandedKey == itemKey
                                val bellCode = row.node.bellCode
                                val bellMeta = bellCode?.let { CsatEmbeddedData.BELL_BY_CODE[it] }
                                val isPreviewing = bellCode != null && state.previewState.isPlaying && state.previewState.code == bellCode

                                val dispTime = CsatSequenceEngine.format24hTime(row.baseTimeSec.toDouble())
                                val waitUnit = CsatSequenceEngine.formatIntervalShort(row.intervalSec, isKorean = isKo)
                                val subDetail = if (row.nextId != null) {
                                    tr("다음까지 $waitUnit 대기", "Wait $waitUnit until next")
                                } else {
                                    tr("마지막 단계 ($waitUnit)", "Final step ($waitUnit)")
                                }
                                val periodLabel = localizeCsat(row.node.period)
                                val subjectLabel = localizeCsat(row.node.subject)
                                val stageLabel = localizeCsat(row.node.stageLabel)
                                val prefix = if (row.node.period != "-") "$periodLabel · " else ""
                                val durInt = (row.bellDurSec.takeIf { it > 0 } ?: 10.0).roundToInt()

                                TimetableRowCard(
                                    indexNumber = idx + 1,
                                    title = "$prefix$subjectLabel · $stageLabel",
                                    subtitle = subDetail,
                                    timeRange = dispTime,
                                    isCurrent = isCurrent,
                                    isExpanded = isExpanded,
                                    isInfoOpen = isInfoOpen,
                                    isCompactMobile = isCompactMobile,
                                    bellCode = bellCode,
                                    isPreviewing = isPreviewing,
                                    previewProgress = if (isPreviewing) state.previewState.progress else 0f,
                                    palette = palette,
                                    tollGlassSoft = tollGlassSoft,
                                    tollGlassInner = tollGlassInner,
                                    tollPill = tollPill,
                                    tollGlassEdgeLow = tollGlassEdgeLow,
                                    infoRows = listOf(
                                        tr("단계 명칭", "Step Name") to localizeCsat(row.node.title),
                                        tr("시각 비교", "Time Compare") to tr("원래 ${row.node.timeStr} / 구성 $dispTime", "Default ${row.node.timeStr} / Custom $dispTime"),
                                        tr("대기 시간", "Wait Time") to if (row.nextId != null) {
                                            tr("다음 단계까지 $waitUnit", "$waitUnit to next step")
                                        } else {
                                            tr("단독/마지막 진행 $waitUnit", "Single/Final step $waitUnit")
                                        }
                                    ),
                                    audioLabelText = if (bellCode != null) {
                                        if (isKo) "[$bellCode] (${durInt}초)" else "[$bellCode] (${durInt}s)"
                                    } else {
                                        tr("13:07 영어 듣기평가 음원 재생", "13:07 English Listening Audio")
                                    },
                                    audioDurSec = bellMeta?.durSec?.roundToInt() ?: durInt,
                                    onToggleExpand = {
                                        expandedKey = if (isExpanded) null else itemKey
                                        infoExpandedKey = null
                                    },
                                    onStartHere = {
                                        expandedKey = null
                                        infoExpandedKey = null
                                        onStartFromRowIndex(idx)
                                    },
                                    onEditSequence = onOpenBuilder,
                                    onToggleInfo = { infoExpandedKey = if (isInfoOpen) null else itemKey },
                                    onTogglePreview = { if (bellCode != null) onTogglePreviewBell(bellCode) }
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun StopwatchSplitTimesBody(
    splits: List<CsatStopwatchSplit>,
    isPanelOpen: Boolean,
    isCompactMobile: Boolean,
    palette: CsatVisualPalette,
    tollGlassSoft: Color,
    tollGlassInner: Color,
    mobileDismissDragModifier: Modifier = Modifier,
    modifier: Modifier = Modifier
) {
    val listPad = if (isCompactMobile) {
        PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 12.dp)
    } else {
        PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)
    }
    val listState = rememberLazyListState()
    val reversedSplits = remember(splits) { splits.asReversed() }

    LaunchedEffect(isPanelOpen, splits.size) {
        if (isPanelOpen && splits.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    if (reversedSplits.isEmpty()) {
        Box(
            modifier = modifier
                .then(mobileDismissDragModifier)
                .padding(listPad),
            contentAlignment = Alignment.TopCenter
        ) {
            val dashColor = palette.divider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(tollGlassSoft)
                    .drawBehind {
                        drawRoundRect(
                            color = dashColor,
                            cornerRadius = CornerRadius(16.dp.toPx()),
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                            )
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 28.dp)
                    .testTag("csat_split_times_empty"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("저장된 구간 기록이 없습니다.", "No split times recorded."),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollInk,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = tr("스톱워치 실행 중 Split times 버튼을 눌러\n구간별 경과 시간을 기록할 수 있습니다.", "Tap Split times while running\nto record each lap duration."),
                    fontSize = 11.sp,
                    lineHeight = 16.5.sp,
                    color = palette.tollMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = modifier.testTag("csat_split_times_list"),
            contentPadding = listPad,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(reversedSplits, key = { _, split -> split.index }) { idx, split ->
                val isLatest = idx == 0
                StopwatchSplitRowCard(
                    split = split,
                    isLatest = isLatest,
                    isCompactMobile = isCompactMobile,
                    palette = palette,
                    tollGlassInner = tollGlassInner
                )
            }
        }
    }
}

@Composable
private fun StopwatchSplitRowCard(
    split: CsatStopwatchSplit,
    isLatest: Boolean,
    isCompactMobile: Boolean,
    palette: CsatVisualPalette,
    tollGlassInner: Color
) {
    val normalBgBrush = Brush.linearGradient(
        colors = listOf(palette.rtItemFillStart, palette.rtItemFillEnd)
    )
    val currentBgBrush = Brush.linearGradient(
        colors = listOf(palette.rtCurrentStart, palette.rtCurrentMid, palette.rtCurrentEnd)
    )
    val normalBorderColor = if (palette.isDark) Color.White.copy(alpha = 0.06f) else palette.btnRim
    val currentBorderColor = Color.White.copy(alpha = if (palette.isDark) 0.28f else 0.78f)
    val haloColor = if (palette.isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF6E7078).copy(alpha = 0.18f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(if (isLatest) currentBgBrush else normalBgBrush)
            .border(
                width = 1.dp,
                color = if (isLatest) currentBorderColor else normalBorderColor,
                shape = RoundedCornerShape(15.dp)
            )
            .testTag("csat_split_row_${split.index}")
    ) {
        if (isLatest) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (palette.isDark) 0.20f else 0.56f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.14f, 0f),
                        radius = (size.width * 0.75f).coerceAtLeast(80f)
                    )
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (isCompactMobile) 46.dp else 50.dp)
                .padding(
                    horizontal = if (isCompactMobile) 10.dp else 12.dp,
                    vertical = if (isCompactMobile) 8.dp else 9.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .then(
                        if (isLatest) {
                            Modifier.drawBehind {
                                drawRoundRect(
                                    color = haloColor,
                                    topLeft = Offset(-2.5.dp.toPx(), -2.5.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(
                                        size.width + 5.dp.toPx(),
                                        size.height + 5.dp.toPx()
                                    ),
                                    cornerRadius = CornerRadius(11.dp.toPx())
                                )
                            }
                        } else Modifier
                    )
                    .defaultMinSize(minWidth = 26.dp, minHeight = 26.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .then(
                        if (isLatest) {
                            Modifier
                                .background(
                                    Brush.verticalGradient(
                                        listOf(palette.rtCurrentIndexTop, palette.rtCurrentIndexBottom)
                                    )
                                )
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = if (palette.isDark) 0.65f else 0.32f),
                                    RoundedCornerShape(9.dp)
                                )
                        } else {
                            Modifier
                                .background(tollGlassInner)
                                .border(1.dp, palette.divider, RoundedCornerShape(9.dp))
                        }
                    )
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${split.index}",
                    fontFamily = CsatOutfit,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isLatest) palette.rtCurrentIndexFg else palette.tollInk2
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tr(
                        "구간 ${split.index} · +${CsatSequenceEngine.formatSplitClock(split.splitElapsedSec)}",
                        "Split ${split.index} · +${CsatSequenceEngine.formatSplitClock(split.splitElapsedSec)}"
                    ),
                    fontFamily = CsatOutfit,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = palette.tollInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tr(
                        "기록 시각 ${CsatSequenceEngine.formatWallClockHms(split.recordedEpochMs)}",
                        "Recorded ${CsatSequenceEngine.formatWallClockHms(split.recordedEpochMs)}"
                    ),
                    fontFamily = CsatOutfit,
                    fontSize = 10.sp,
                    color = palette.tollMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = CsatSequenceEngine.formatSplitClock(split.totalElapsedSec),
                    fontFamily = CsatOutfit,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollInk2,
                    maxLines = 1,
                    textAlign = TextAlign.End
                )
                Text(
                    text = tr("누적", "Total"),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimetableRowCard(
    indexNumber: Int,
    title: String,
    subtitle: String,
    timeRange: String,
    isCurrent: Boolean,
    isExpanded: Boolean,
    isInfoOpen: Boolean,
    isCompactMobile: Boolean,
    bellCode: String?,
    isPreviewing: Boolean,
    previewProgress: Float,
    palette: CsatVisualPalette,
    tollGlassSoft: Color,
    tollGlassInner: Color,
    tollPill: Color,
    tollGlassEdgeLow: Color,
    infoRows: List<Pair<String, String>>,
    audioLabelText: String,
    audioDurSec: Int,
    onToggleExpand: () -> Unit,
    onStartHere: () -> Unit,
    onEditSequence: () -> Unit,
    onToggleInfo: () -> Unit,
    onTogglePreview: () -> Unit
) {
    val cardScale by animateFloatAsState(
        targetValue = if (isCurrent) 1.008f else 1f,
        animationSpec = tween(360),
        label = "rtCardScale"
    )
    val idxScale by animateFloatAsState(
        targetValue = if (isCurrent) 1.08f else 1f,
        animationSpec = tween(360),
        label = "rtIdxScale"
    )

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // .rt-item-btn
        val normalBgBrush = Brush.linearGradient(
            colors = listOf(palette.rtItemFillStart, palette.rtItemFillEnd)
        )
        val currentBgBrush = Brush.linearGradient(
            colors = listOf(palette.rtCurrentStart, palette.rtCurrentMid, palette.rtCurrentEnd)
        )
        val normalBorderColor = if (palette.isDark) Color.White.copy(alpha = 0.06f) else palette.btnRim
        val currentBorderColor = Color.White.copy(alpha = if (palette.isDark) 0.28f else 0.78f)
        val haloColor = if (palette.isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF6E7078).copy(alpha = 0.18f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                }
                .clip(RoundedCornerShape(15.dp))
                .background(if (isCurrent) currentBgBrush else normalBgBrush)
                .border(
                    width = 1.dp,
                    color = if (isCurrent) currentBorderColor else normalBorderColor,
                    shape = RoundedCornerShape(15.dp)
                )
                .clickable(onClick = onToggleExpand)
        ) {
            // .rt-item-btn.is-current::before radial top-left sheen
            if (isCurrent) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (palette.isDark) 0.20f else 0.56f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.14f, 0f),
                            radius = (size.width * 0.75f).coerceAtLeast(80f)
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = if (isCompactMobile) 46.dp else 50.dp)
                    .padding(
                        horizontal = if (isCompactMobile) 10.dp else 12.dp,
                        vertical = if (isCompactMobile) 8.dp else 9.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // .rt-item-idx (26dp x 26dp, radius 9dp)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = idxScale
                            scaleY = idxScale
                        }
                        .then(
                            if (isCurrent) {
                                Modifier
                                    .drawBehind {
                                        drawRoundRect(
                                            color = haloColor,
                                            topLeft = Offset(-2.5.dp.toPx(), -2.5.dp.toPx()),
                                            size = androidx.compose.ui.geometry.Size(
                                                size.width + 5.dp.toPx(),
                                                size.height + 5.dp.toPx()
                                            ),
                                            cornerRadius = CornerRadius(11.dp.toPx())
                                        )
                                    }
                            } else Modifier
                        )
                        .defaultMinSize(minWidth = 26.dp, minHeight = 26.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .then(
                            if (isCurrent) {
                                Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(palette.rtCurrentIndexTop, palette.rtCurrentIndexBottom)
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = if (palette.isDark) 0.65f else 0.32f),
                                        RoundedCornerShape(9.dp)
                                    )
                            } else {
                                Modifier
                                    .background(tollGlassInner)
                                    .border(1.dp, palette.divider, RoundedCornerShape(9.dp))
                            }
                        )
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$indexNumber",
                        fontFamily = CsatOutfit,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isCurrent) palette.rtCurrentIndexFg else palette.tollInk2
                    )
                }

                // .rt-item-main (title FIRST, sub SECOND)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = palette.tollInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        letterSpacing = (-0.15).sp,
                        color = palette.tollMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // .rt-item-time
                Text(
                    text = timeRange,
                    fontFamily = CsatOutfit,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollInk2,
                    maxLines = 1,
                    textAlign = TextAlign.End
                )
            }
        }

        // .rt-row-actions
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(tollGlassSoft)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    TimetableActionChip(
                        label = tr("이 단계부터 시작", "Start Here"),
                        isPrimary = true,
                        palette = palette,
                        tollPill = tollPill,
                        tollGlassEdgeLow = tollGlassEdgeLow,
                        onClick = onStartHere
                    )
                    TimetableActionChip(
                        label = tr("선택 구성 편집", "Edit Sequence"),
                        isPrimary = false,
                        palette = palette,
                        tollPill = tollPill,
                        tollGlassEdgeLow = tollGlassEdgeLow,
                        onClick = onEditSequence
                    )
                    TimetableActionChip(
                        label = tr("단계 정보 · 미리듣기", "Info · Preview"),
                        isPrimary = isInfoOpen,
                        palette = palette,
                        tollPill = tollPill,
                        tollGlassEdgeLow = tollGlassEdgeLow,
                        onClick = onToggleInfo
                    )
                }

                if (isInfoOpen) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(tollGlassInner)
                            .border(1.dp, palette.dividerSoft, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        infoRows.forEach { (label, value) ->
                            InfoMetaRow(label = label, value = value, palette = palette)
                        }
                        // 타종 음원 + 인라인 미리듣기 진행 칩
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("타종 음원", "Bell Audio"),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollMuted
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = audioLabelText,
                                    fontFamily = CsatOutfit,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.tollInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (bellCode != null) {
                                    TimetablePreviewChip(
                                        isPlaying = isPreviewing,
                                        progress = previewProgress,
                                        durationSec = audioDurSec,
                                        palette = palette,
                                        tollPill = tollPill,
                                        tollGlassEdgeLow = tollGlassEdgeLow,
                                        onClick = onTogglePreview
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableActionChip(
    label: String,
    isPrimary: Boolean,
    palette: CsatVisualPalette,
    tollPill: Color,
    tollGlassEdgeLow: Color,
    onClick: () -> Unit
) {
    val bgBrush = when {
        isPrimary && palette.isDark -> Brush.linearGradient(
            listOf(Color(0xF5F0F0F0), Color(0xDBCDCDCD))
        )
        isPrimary -> Brush.linearGradient(
            listOf(palette.timetablePrimaryBtnBg, palette.timetablePrimaryBtnBg)
        )
        else -> Brush.linearGradient(listOf(tollPill, tollPill))
    }
    val borderColor = when {
        isPrimary && palette.isDark -> Color.White.copy(alpha = 0.62f)
        isPrimary -> palette.timetablePrimaryBtnBg
        else -> tollGlassEdgeLow
    }
    val fgColor = if (isPrimary) palette.timetablePrimaryBtnFg else palette.tollInk

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 25.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1
        )
    }
}

@Composable
private fun TimetablePreviewChip(
    isPlaying: Boolean,
    progress: Float,
    durationSec: Int,
    palette: CsatVisualPalette,
    tollPill: Color,
    tollGlassEdgeLow: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 25.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (isPlaying) palette.controlActiveBg else tollPill)
            .border(
                1.dp,
                if (isPlaying) palette.controlActiveRim else tollGlassEdgeLow,
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isPlaying && progress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .background(Color.White.copy(alpha = 0.18f))
                    .align(Alignment.CenterStart)
            )
        }
        Text(
            text = if (isPlaying) tr("■ 중지", "■ Stop") else tr("미리듣기 (${durationSec}초)", "Preview (${durationSec}s)"),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isPlaying) palette.controlActiveInk else palette.tollInk,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun InfoMetaRow(label: String, value: String, palette: CsatVisualPalette) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.tollMuted
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.tollInk,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
