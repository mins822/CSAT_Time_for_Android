package com.example.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.example.ui.theme.FadeEdgeTokens

internal enum class FadeAxis { Horizontal, Vertical }

/**
 * 스크롤 컨테이너 가장자리에 `BlendMode.DstIn` 알파 마스크를 적용해,
 * 카드 본체·텍스트·테두리·ClothLift 외곽 그림자가 뒤 배경색과 무관하게 함께 투명해지도록 합니다.
 *
 * - 반드시 `verticalScroll` / `horizontalScroll` / `LazyRow` 내부가 아닌 **바깥(앞)** 순서에 배치해야 합니다.
 * - `startFadePx` / `endFadePx`는 layer·draw 단계에서만 읽히므로 스크롤 중 리컴포지션을 유발하지 않습니다.
 * - 두 끝의 페이드 길이가 모두 0이면 `CompositingStrategy.Auto`로 내려 오프스크린 버퍼를 할당하지 않습니다.
 */
internal fun Modifier.fadingScrollEdges(
    axis: FadeAxis,
    startFadePx: () -> Float,
    endFadePx: () -> Float,
    deadZone: Float = 0f
): Modifier = this
    .graphicsLayer {
        val active = startFadePx() > 0f || endFadePx() > 0f
        compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val horizontal = axis == FadeAxis.Horizontal
        val length = if (horizontal) size.width else size.height
        val maxFade = (length / 2f).coerceAtLeast(0f)
        val s = startFadePx().coerceIn(0f, maxFade)
        val e = endFadePx().coerceIn(0f, maxFade)
        val clampedDeadZone = deadZone.coerceIn(0f, 0.9f)
        if (s > 0f) {
            drawEdgeMask(
                horizontal = horizontal,
                from = 0f,
                to = s,
                transparentAtFrom = true,
                deadZone = clampedDeadZone
            )
        }
        if (e > 0f) {
            drawEdgeMask(
                horizontal = horizontal,
                from = length - e,
                to = length,
                transparentAtFrom = false,
                deadZone = clampedDeadZone
            )
        }
    }

/**
 * `LazyRow` 등 가로 `LazyListState` 전용 좌·우 알파 마스크 페이드 래퍼.
 */
@Composable
internal fun Modifier.fadingHorizontalScrollEdges(
    listState: LazyListState,
    fadeLength: Dp = FadeEdgeTokens.HorizontalFadeDp,
    deadZone: Float = FadeEdgeTokens.HORIZONTAL_DEAD_ZONE
): Modifier {
    val fadePx = with(LocalDensity.current) { fadeLength.toPx() }
    return this.fadingScrollEdges(
        axis = FadeAxis.Horizontal,
        startFadePx = { listState.leadingScrollPx().coerceAtMost(fadePx) },
        endFadePx = { listState.trailingRemainingPx().coerceAtMost(fadePx) },
        deadZone = deadZone
    )
}

/**
 * `Column.verticalScroll` 등 세로 `ScrollState` 전용 상·하 알파 마스크 페이드 래퍼.
 * 반드시 `.verticalScroll(scrollState)` **앞(바깥)** 에 배치해야 합니다.
 */
@Composable
internal fun Modifier.fadingVerticalScrollEdges(
    scrollState: ScrollState,
    fadeLength: Dp = FadeEdgeTokens.VerticalFadeDp
): Modifier {
    val fadePx = with(LocalDensity.current) { fadeLength.toPx() }
    return this.fadingScrollEdges(
        axis = FadeAxis.Vertical,
        startFadePx = { scrollState.value.toFloat().coerceAtMost(fadePx) },
        endFadePx = {
            if (scrollState.maxValue == Int.MAX_VALUE) {
                0f
            } else {
                (scrollState.maxValue - scrollState.value).toFloat().coerceAtLeast(0f).coerceAtMost(fadePx)
            }
        }
    )
}

/**
 * `LazyColumn` 등 세로 `LazyListState` 전용 상·하 알파 마스크 페이드 래퍼.
 * 카드 본체·텍스트·테두리·ClothLift 그림자가 함께 투명해집니다.
 */
@Composable
internal fun Modifier.fadingVerticalScrollEdges(
    listState: LazyListState,
    fadeLength: Dp = FadeEdgeTokens.VerticalFadeDp
): Modifier {
    val fadePx = with(LocalDensity.current) { fadeLength.toPx() }
    return this.fadingScrollEdges(
        axis = FadeAxis.Vertical,
        startFadePx = { listState.leadingScrollPx().coerceAtMost(fadePx) },
        endFadePx = { listState.trailingRemainingPx().coerceAtMost(fadePx) }
    )
}

private fun LazyListState.leadingScrollPx(): Float =
    if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()

private fun LazyListState.trailingRemainingPx(): Float {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
    if (last.index < info.totalItemsCount - 1) return Float.MAX_VALUE
    return (last.offset + last.size - info.viewportEndOffset).toFloat().coerceAtLeast(0f)
}

private fun smootherStep(t: Float): Float =
    t * t * t * (t * (t * 6f - 15f) + 10f)

private fun DrawScope.drawEdgeMask(
    horizontal: Boolean,
    from: Float,
    to: Float,
    transparentAtFrom: Boolean,
    deadZone: Float
) {
    val span = to - from
    if (span <= 0f) return

    val n = FadeEdgeTokens.CURVE_STOPS
    val stops = if (deadZone <= 0f) {
        Array(n) { i ->
            val p = i / (n - 1f)
            val d = if (transparentAtFrom) p else 1f - p
            p to Color.Black.copy(alpha = smootherStep(d))
        }
    } else if (transparentAtFrom) {
        Array(n + 1) { i ->
            when (i) {
                0 -> 0f to Color.Transparent
                1 -> deadZone to Color.Transparent
                else -> {
                    val t = (i - 1) / (n - 1f)
                    val p = deadZone + t * (1f - deadZone)
                    p to Color.Black.copy(alpha = smootherStep(t))
                }
            }
        }
    } else {
        Array(n + 1) { i ->
            when {
                i == n - 1 -> (1f - deadZone) to Color.Transparent
                i == n -> 1f to Color.Transparent
                else -> {
                    val t = i / (n - 1f)
                    val p = t * (1f - deadZone)
                    p to Color.Black.copy(alpha = smootherStep(1f - t))
                }
            }
        }
    }
    val brush = if (horizontal) {
        Brush.horizontalGradient(colorStops = stops, startX = from, endX = to)
    } else {
        Brush.verticalGradient(colorStops = stops, startY = from, endY = to)
    }
    drawRect(
        brush = brush,
        topLeft = if (horizontal) Offset(from, 0f) else Offset(0f, from),
        size = if (horizontal) Size(span, size.height) else Size(size.width, span),
        blendMode = BlendMode.DstIn
    )
}
