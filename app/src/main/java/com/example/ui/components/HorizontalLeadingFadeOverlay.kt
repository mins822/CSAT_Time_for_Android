package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 가로 스크롤 카드 목록(`LazyRow`)의 왼쪽 뷰포트 경계에 고정되는 좌측 페이드 오버레이.
 * - 카드가 왼쪽으로 스크롤되어 빠져나갈 때 갑자기 잘리지 않고 배경색에 자연스럽게 섞여 사라지도록 합니다.
 * - 터치·스크롤·접근성 입력을 가로채지 않습니다.
 */
@Composable
internal fun HorizontalLeadingFadeOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fadeWidth: Dp = 48.dp
) {
    if (!visible) return

    val backgroundColor = MaterialTheme.colorScheme.background
    val fadeBrush = remember(backgroundColor) {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.00f to backgroundColor.copy(alpha = 0.96f),
                0.42f to backgroundColor.copy(alpha = 0.76f),
                1.00f to backgroundColor.copy(alpha = 0.00f)
            )
        )
    }

    Box(
        modifier = modifier
            .width(fadeWidth)
            .fillMaxHeight()
            .background(fadeBrush)
    )
}
