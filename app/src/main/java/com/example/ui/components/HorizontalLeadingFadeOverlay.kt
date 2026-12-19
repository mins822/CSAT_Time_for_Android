package com.example.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 카드 표면 내부(`SettingsClothCard.contentOverlay`)에 클리핑되어 그려지는 좌측 페이드 오버레이.
 * - 카드의 ClothLift 외곽 에이프런 및 그림자를 덮지 않도록 카드 로컬 X 좌표 기준으로만 그립니다.
 * - `fadeStartPx`는 카드 로컬 좌표에서 페이드가 시작되는 위치(예: `offset < 0`일 때 `-offset`)입니다.
 */
@Composable
internal fun HorizontalLeadingFadeOverlay(
    visible: Boolean,
    fadeStartPx: Float,
    modifier: Modifier = Modifier,
    fadeWidth: Dp = 48.dp
) {
    if (!visible) return

    val backgroundColor = MaterialTheme.colorScheme.background

    Spacer(
        modifier = modifier.drawBehind {
            val startX = fadeStartPx
            val widthPx = fadeWidth.toPx().coerceAtLeast(1f)
            val endX = startX + widthPx
            if (endX <= 0f || startX >= size.width) return@drawBehind

            val clampedRight = endX.coerceAtMost(size.width)
            val fadeBrush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to backgroundColor.copy(alpha = 0.96f),
                    0.42f to backgroundColor.copy(alpha = 0.76f),
                    1.00f to backgroundColor.copy(alpha = 0.00f)
                ),
                startX = startX,
                endX = endX
            )
            drawRect(
                brush = fadeBrush,
                size = Size(width = clampedRight, height = size.height)
            )
        }
    )
}
