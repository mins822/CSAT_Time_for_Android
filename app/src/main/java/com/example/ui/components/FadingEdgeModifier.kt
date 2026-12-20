package com.example.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.example.ui.theme.FadeEdgeTokens

internal enum class FadeAxis { Horizontal, Vertical }

private val FadingLayerPaint = Paint()

internal fun computeFadingLayerRect(
    horizontal: Boolean,
    width: Float,
    height: Float,
    crossBleedPx: Float
): Rect {
    val bleed = crossBleedPx.coerceAtLeast(0f)
    return if (horizontal) {
        Rect(left = 0f, top = -bleed, right = width, bottom = height + bleed)
    } else {
        Rect(left = -bleed, top = 0f, right = width + bleed, bottom = height)
    }
}

internal fun computeEdgeMaskBounds(
    horizontal: Boolean,
    from: Float,
    to: Float,
    width: Float,
    height: Float,
    crossBleedPx: Float
): Pair<Offset, Size> {
    val span = (to - from).coerceAtLeast(0f)
    val bleed = crossBleedPx.coerceAtLeast(0f)
    return if (horizontal) {
        Offset(from, -bleed) to Size(span, height + bleed * 2f)
    } else {
        Offset(-bleed, from) to Size(width + bleed * 2f, span)
    }
}

/**
 * 스크롤 컨테이너 가장자리에 `BlendMode.DstIn` 알파 마스크를 적용해,
 * 카드 본체·텍스트·테두리·ClothLift 외곽 그림자가 뒤 배경색과 무관하게 함께 투명해지도록 합니다.
 *
 * - `CompositingStrategy.Offscreen`은 레이어 바운드를 `(0, 0, width, height)`로 강제 클리핑하여
 *   컨테이너 교차축(세로 스크롤의 좌우, 가로 스크롤의 상하) 밖으로 번지는 ClothLift 그림자를 잘라내므로,
 *   `canvas.saveLayer` 바운드를 교차축으로 `CrossAxisBleedDp`만큼 확장하여 ClothLift 번짐을 보존합니다.
 * - 반드시 `verticalScroll` / `horizontalScroll` / `LazyRow` 내부가 아닌 **바깥(앞)** 순서에 배치해야 합니다.
 * - `startFadePx` / `endFadePx`는 draw 단계에서만 읽히므로 스크롤 중 리컴포지션을 유발하지 않습니다.
 * - 두 끝의 페이드 길이가 모두 0이면 `saveLayer`를 생성하지 않고 그대로 `drawContent()`만 수행합니다.
 */
internal fun Modifier.fadingScrollEdges(
    axis: FadeAxis,
    startFadePx: () -> Float,
    endFadePx: () -> Float,
    deadZone: Float = 0f,
    crossAxisBleed: Dp = FadeEdgeTokens.CrossAxisBleedDp
): Modifier = this
    .drawWithContent {
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent
        val horizontal = axis == FadeAxis.Horizontal
        val length = if (horizontal) size.width else size.height
        val maxFade = (length / 2f).coerceAtLeast(0f)
        val s = startFadePx().coerceIn(0f, maxFade)
        val e = endFadePx().coerceIn(0f, maxFade)
        if (s <= 0f && e <= 0f) {
            drawContent()
            return@drawWithContent
        }

        val crossBleedPx = crossAxisBleed.toPx().coerceAtLeast(0f)
        val layerRect = computeFadingLayerRect(
            horizontal = horizontal,
            width = size.width,
            height = size.height,
            crossBleedPx = crossBleedPx
        )
        val clampedDeadZone = deadZone.coerceIn(0f, 0.9f)

        drawIntoCanvas { canvas ->
            canvas.saveLayer(layerRect, FadingLayerPaint)
            try {
                drawContent()
                if (s > 0f) {
                    drawEdgeMask(
                        horizontal = horizontal,
                        from = 0f,
                        to = s,
                        transparentAtFrom = true,
                        deadZone = clampedDeadZone,
                        crossBleedPx = crossBleedPx
                    )
                }
                if (e > 0f) {
                    drawEdgeMask(
                        horizontal = horizontal,
                        from = length - e,
                        to = length,
                        transparentAtFrom = false,
                        deadZone = clampedDeadZone,
                        crossBleedPx = crossBleedPx
                    )
                }
            } finally {
                canvas.restore()
            }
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
    deadZone: Float,
    crossBleedPx: Float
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
    val (maskTopLeft, maskSize) = computeEdgeMaskBounds(
        horizontal = horizontal,
        from = from,
        to = to,
        width = size.width,
        height = size.height,
        crossBleedPx = crossBleedPx
    )
    drawRect(
        brush = brush,
        topLeft = maskTopLeft,
        size = maskSize,
        blendMode = BlendMode.DstIn
    )
}
