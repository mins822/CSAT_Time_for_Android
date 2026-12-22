package com.example.ui.utils

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 가로 방향 디스플레이 컷아웃(카메라 홀·노치) 영역을 피해 콘텐츠를 배치합니다.
 * windowInsetsPadding은 소비한 인셋을 자식에게 전달하지 않으므로,
 * 내부의 statusBarsPadding()/navigationBarsPadding() 또는 중첩된 CutoutSafeBox와 이중 적용되지 않습니다.
 * 배경(Ambient 등)은 이 래퍼 바깥에 두어 화면 끝까지(Edge-to-Edge) 그리세요.
 */
@Composable
fun CutoutSafeBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        content = content
    )
}
