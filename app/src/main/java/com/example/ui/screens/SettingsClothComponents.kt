package com.example.ui.screens

import android.graphics.Paint as NativePaint
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.components.glassAmbientBackdrop
import com.example.ui.theme.ClothTier
import com.example.ui.theme.GlassTokens
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.LocalClothScrollTracker
import com.example.ui.components.clothLiftElement
import com.example.ui.utils.ViscoelasticRippleIndication
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

private val settingsScrollerIdGenerator = AtomicInteger(1000)

/**
 * 설정 화면의 스크롤 상태(대분류 LazyColumn / 세부정보 verticalScroll)를 비스냅샷 추적기에 연동하여,
 * 고속 스크롤 중에는 신규 ClothLift GPU 레이어 동기 베이크를 일시 유예하고 정지 직후 프레임별로 분산 베이크합니다.
 */
@Composable
internal fun BindScrollToClothTracker(isScrolling: Boolean) {
    val tracker = LocalClothScrollTracker.current ?: return
    val scrollerId = remember { settingsScrollerIdGenerator.incrementAndGet() }
    SideEffect {
        tracker.setScrolling(scrollerId, isScrolling)
    }
    DisposableEffect(tracker, scrollerId) {
        onDispose {
            tracker.setScrolling(scrollerId, false)
        }
    }
}

/**
 * Shape 인스턴스를 ClothLift SDF 도형 디스크립터로 변환합니다.
 */
internal fun Shape.toClothLiftShape(defaultCorner: Dp = 40.dp): ClothLiftShape {
    return if (this === CircleShape) {
        ClothLiftShape.Pill
    } else {
        ClothLiftShape.RoundedRect(defaultCorner)
    }
}

/**
 * 1계층(Tier-1) 설정 알약/대형 라운드 카드 컨테이너:
 * - 대분류 목록 항목, 상단 배너, 우측/모바일 주요 설정 외곽 카드에 사용합니다.
 * - `.clothLiftElement(..., clipOutInterior = true)`를 반드시 `.clip(shape)` 이전에 배치하여
 *   바깥 그림자 에이프런(Apron)이 잘리지 않고, 반투명 바탕 너머로 앰비언트 배경이 은은히 투과됩니다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsClothCard(
    id: String,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    clothShape: ClothLiftShape = shape.toClothLiftShape(40.dp),
    lift: Float = ClothTier.LIFT_CARD,
    isSelected: Boolean = false,
    containerColor: Color? = null,
    border: BorderStroke? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.Center,
    verticalSplitStretch: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentOverlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val effectiveLift = if (isSelected) (lift + 0.12f).coerceAtMost(1.14f) else lift
    val resolvedContainerColor = containerColor ?: GlassTokens.surface(isDark, hasBackdropBlur = true)
    val fallbackContainerColor = containerColor ?: GlassTokens.surface(isDark, hasBackdropBlur = false)
    val resolvedBorder = border

    val isInteractive = onClick != null || onLongClick != null
    val interactionSource = if (isInteractive) remember { MutableInteractionSource() } else null
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .then(if (isInteractive) Modifier.minimumInteractiveComponentSize() else Modifier)
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
            .clothLiftElement(
                id = id,
                shape = clothShape,
                lift = effectiveLift,
                clipOutInterior = true,
                verticalSplitStretch = verticalSplitStretch
            )
            .then(
                if (isInteractive && interactionSource != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onClick?.invoke() },
                        onLongClick = if (onLongClick != null) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongClick.invoke()
                            }
                        } else null
                    )
                } else {
                    Modifier
                }
            ),
        propagateMinConstraints = true
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .glassAmbientBackdrop(
                    shape = shape,
                    tintColor = resolvedContainerColor,
                    fallbackTintColor = fallbackContainerColor
                )
                .clip(shape)
                .then(if (resolvedBorder != null) Modifier.border(resolvedBorder, shape) else Modifier)
                .then(
                    if (isInteractive && interactionSource != null) {
                        Modifier.indication(interactionSource, ViscoelasticRippleIndication)
                    } else {
                        Modifier
                    }
                )
        )
        Column(
            verticalArrangement = verticalArrangement,
            content = content
        )
        if (contentOverlay != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape),
                content = contentOverlay
            )
        }
    }
}

/**
 * 2계층(Tier-2) 설정 내부 하위 선택 타일 / 서브 알약 컨테이너:
 * - 부모 카드 내부의 테마 선택지, 팔레트 항목, 진동 세부 항목, 빠른 이동 알약 등에 사용합니다.
 * - 파란 선택 배경이나 테두리 없이 중립 표면과 서브 들림 강도(lift ≈ 0.58 ~ 0.68)로 깊이감을 표현합니다.
 */
@Composable
internal fun SettingsClothSubTile(
    id: String,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    clothShape: ClothLiftShape = shape.toClothLiftShape(26.dp),
    lift: Float = ClothTier.LIFT_ROW,
    selectedLift: Float? = null,
    isSelected: Boolean = false,
    containerColor: Color? = null,
    border: BorderStroke? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.Center,
    verticalSplitStretch: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val effectiveLift = if (isSelected) {
        selectedLift ?: (lift + ClothTier.LIFT_ROW_SELECTED).coerceAtMost(0.74f)
    } else {
        lift
    }
    val resolvedContainerColor = containerColor ?: GlassTokens.subTile(isDark, isSelected)
    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null

    Box(
        modifier = modifier
            .then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier)
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
            .clothLiftElement(
                id = id,
                shape = clothShape,
                lift = effectiveLift,
                clipOutInterior = true,
                verticalSplitStretch = verticalSplitStretch
            )
            .then(
                if (onClick != null && interactionSource != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        propagateMinConstraints = true
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .background(resolvedContainerColor)
                .then(if (border != null) Modifier.border(border, shape) else Modifier)
                .then(
                    if (onClick != null && interactionSource != null) {
                        Modifier.indication(interactionSource, ViscoelasticRippleIndication)
                    } else {
                        Modifier
                    }
                )
        )
        Column(
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

/**
 * 설정 화면 전용 ClothLift 일체형 알약 슬라이더:
 * - 기본 M3 세로 막대 썸(vertical stick)으로 인한 상하 간섭을 제거하고,
 *   음각 트랙 + 매끄러운 활성 바 + 입체 캡슐 썸으로 정교한 조작감을 제공합니다.
 */
@Composable
internal fun SettingsClothSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showPercentageScale: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val rangeSpan = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val normalized = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)

    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 620f),
        label = "settingsSliderThumbScale"
    )

    fun dispatchFraction(rawFraction: Float) {
        val clamped = rawFraction.coerceIn(0f, 1f)
        val stepped = if (steps > 0) {
            val totalIntervals = steps + 1
            (clamped * totalIntervals).roundToInt().toFloat() / totalIntervals
        } else {
            (clamped * 100f).roundToInt() / 100f
        }
        val mapped = (valueRange.start + stepped * rangeSpan).coerceIn(valueRange.start, valueRange.endInclusive)
        onValueChange(mapped)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .semantics(mergeDescendants = true) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange,
                        steps = steps
                    )
                    setProgress { target ->
                        val frac = ((target - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
                        dispatchFraction(frac)
                        true
                    }
                }
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(valueRange, steps) {
                    detectTapGestures { offset ->
                        val thumbHalf = 14.dp.toPx()
                        val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                        dispatchFraction((offset.x - thumbHalf) / usable)
                    }
                }
                .pointerInput(valueRange, steps) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val thumbHalf = 14.dp.toPx()
                            val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                            dispatchFraction((offset.x - thumbHalf) / usable)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val thumbHalf = 14.dp.toPx()
                            val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                            dispatchFraction((change.position.x - thumbHalf) / usable)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val trackBgColor = colorScheme.surface.copy(alpha = if (isDark) 0.90f else 0.94f)
            val trackBorderColor = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.34f else 0.42f)
            val activeStart = colorScheme.primary.copy(alpha = 0.88f)
            val activeEnd = colorScheme.primary
            val dotActiveColor = colorScheme.onPrimary.copy(alpha = 0.55f)
            val dotInactiveColor = colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
            val thumbTopColor = if (isDark) Color(0xFFF6F6F6) else Color(0xFFFFFFFF)
            val thumbBottomColor = if (isDark) Color(0xFFE0E0E0) else Color(0xFFF2F2F2)
            val thumbBorderColor = colorScheme.primary.copy(alpha = if (isDark) 0.65f else 0.50f)
            val thumbGripColor = if (isDark) Color(0xFF222222) else colorScheme.primary.copy(alpha = 0.80f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                val trackH = 14.dp.toPx()
                val trackR = trackH * 0.5f
                val cy = size.height * 0.5f
                val thumbBaseHalfW = 14.dp.toPx()
                val thumbW = 28.dp.toPx() * thumbScale
                val thumbH = 20.dp.toPx() * thumbScale
                val usableW = (size.width - thumbBaseHalfW * 2f).coerceAtLeast(1f)
                val thumbCx = thumbBaseHalfW + usableW * normalized

                // 1) 음각 트랙 바탕 + 미세 테두리
                val trackTopLeft = Offset(0f, cy - trackH * 0.5f)
                val trackSize = Size(size.width, trackH)
                drawRoundRect(
                    color = trackBgColor,
                    topLeft = trackTopLeft,
                    size = trackSize,
                    cornerRadius = CornerRadius(trackR, trackR)
                )
                drawRoundRect(
                    color = trackBorderColor,
                    topLeft = trackTopLeft,
                    size = trackSize,
                    cornerRadius = CornerRadius(trackR, trackR),
                    style = Stroke(width = 1.dp.toPx())
                )

                // 2) 활성 채움 알약 바
                if (normalized > 0.005f) {
                    val fillW = (thumbCx + trackR * 0.35f).coerceIn(trackH, size.width)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(activeStart, activeEnd),
                            startX = 0f,
                            endX = fillW
                        ),
                        topLeft = trackTopLeft,
                        size = Size(fillW, trackH),
                        cornerRadius = CornerRadius(trackR, trackR)
                    )
                }

                // 3) 25% 단위 미세 가이드 도트
                val tickCount = 4
                for (i in 0..tickCount) {
                    val frac = i.toFloat() / tickCount
                    val dotX = thumbBaseHalfW + usableW * frac
                    val isCovered = dotX <= thumbCx
                    drawCircle(
                        color = if (isCovered) dotActiveColor else dotInactiveColor,
                        radius = 2.dp.toPx(),
                        center = Offset(dotX, cy)
                    )
                }

                // 4) 입체 캡슐 썸 + 드롭 섀도우 + 중앙 포인트 그립
                val tl = Offset(thumbCx - thumbW * 0.5f, cy - thumbH * 0.5f)
                val tr = thumbH * 0.5f
                drawIntoCanvas { canvas ->
                    val shadowPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.TRANSPARENT
                        setShadowLayer(
                            4.5.dp.toPx(),
                            0f,
                            2.dp.toPx(),
                            Color.Black.copy(alpha = if (isDark) 0.46f else 0.22f).toArgb()
                        )
                    }
                    canvas.nativeCanvas.drawRoundRect(
                        RectF(tl.x + 1f, tl.y + 1f, tl.x + thumbW - 1f, tl.y + thumbH - 1f),
                        tr,
                        tr,
                        shadowPaint
                    )
                }
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(thumbTopColor, thumbBottomColor),
                        startY = tl.y,
                        endY = tl.y + thumbH
                    ),
                    topLeft = tl,
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(tr, tr)
                )
                drawRoundRect(
                    color = thumbBorderColor,
                    topLeft = tl,
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(tr, tr),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                val gripW = 3.dp.toPx()
                val gripH = 8.dp.toPx()
                drawRoundRect(
                    color = thumbGripColor,
                    topLeft = Offset(thumbCx - gripW * 0.5f, cy - gripH * 0.5f),
                    size = Size(gripW, gripH),
                    cornerRadius = CornerRadius(gripW * 0.5f, gripW * 0.5f)
                )
            }
        }

        if (showPercentageScale) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val labels = listOf("0%", "25%", "50%", "75%", "100%")
                labels.forEachIndexed { idx, text ->
                    val target = idx * 0.25f
                    val isNear = abs(normalized - target) < 0.08f
                    Text(
                        text = text,
                        fontSize = 11.sp,
                        fontWeight = if (isNear) FontWeight.Bold else FontWeight.Medium,
                        color = if (isNear) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = when (idx) {
                            0 -> TextAlign.Start
                            labels.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        }
                    )
                }
            }
        }
    }
}

/**
 * Material3 기본 알약 컴포넌트(FilterChip, AssistChip, Button, OutlinedButton, 배지 등) 외곽에
 * Zero-Composition ClothLift 입체 음영을 부여하는 경량 Modifier.
 */
internal fun Modifier.settingsClothPill(
    id: String,
    lift: Float = 0.56f,
    shape: ClothLiftShape = ClothLiftShape.Pill
): Modifier = this
    .graphicsLayer {
        clip = false
        compositingStrategy = CompositingStrategy.Auto
    }
    .clothLiftElement(
        id = id,
        shape = shape,
        lift = lift,
        clipOutInterior = true
    )

/**
 * 둥근 사각 알약(RoundedRect) 하위 요소용 경량 ClothLift Modifier.
 */
internal fun Modifier.settingsClothRounded(
    id: String,
    cornerRadius: Dp = 24.dp,
    lift: Float = 0.56f
): Modifier = settingsClothPill(
    id = id,
    lift = lift,
    shape = ClothLiftShape.RoundedRect(cornerRadius)
)
