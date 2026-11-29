package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.tr

/**
 * 사운드 탭 카드와 동일한 비스냅샷 검색 바 최신 콜백 홀더
 * - pointerInput(gestureSearchEnabled) 클로저가 드래그 중 재할당되지 않도록 참조를 유지합니다.
 */
@Stable
private class TopSearchBarLatestRef(
    var onDragStart: () -> Unit,
    var onDragDelta: (Float) -> Unit,
    var onDragEnd: (Float) -> Unit,
    var onDragCancel: () -> Unit,
    var onOpenSearch: () -> Unit,
    var onOpenDrawer: () -> Unit
)

/**
 * 🔍 상단 플로팅 검색 바 (Floating Search Bar for Mobile & Wide Screen)
 * - 사운드 탭 카드(`ScheduleCard`)와 동일한 AGSL/Vulkan `clothLiftElement` 천 들어올림(Cloth-Lift) 표면 디자인 적용
 * - Zero-Composition `Modifier.Node` 오프스크린 GPU 텍스처 캐시 및 비스냅샷 드래그 콜백 최적화 적용
 */
@Composable
fun AppTopSearchBar(
    isWideScreen: Boolean,
    searchBarWidth: Dp,
    gestureSearchEnabled: Boolean,
    searchPullPx: Float,
    searchPullThresholdPx: Float,
    searchPullMaxPx: Float,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    horizontalOuterPadding: Dp = if (isWideScreen) 16.dp else 18.dp,
    forceDarkTheme: Boolean? = null,
    isWidthAnimating: Boolean = false,
    modifier: Modifier = Modifier
) {
    val latestRef = remember {
        TopSearchBarLatestRef(
            onDragStart = onDragStart,
            onDragDelta = onDragDelta,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
            onOpenSearch = onOpenSearch,
            onOpenDrawer = onOpenDrawer
        )
    }.apply {
        this.onDragStart = onDragStart
        this.onDragDelta = onDragDelta
        this.onDragEnd = onDragEnd
        this.onDragCancel = onDragCancel
        this.onOpenSearch = onOpenSearch
        this.onOpenDrawer = onOpenDrawer
    }

    val isPullingActive = searchPullPx > 2f
    val isExpandedPull = searchPullPx >= searchPullThresholdPx
    val clothLift = when {
        isExpandedPull -> 1.22f
        isPullingActive -> 1.14f
        else -> 1.04f
    }

    // 사운드 탭 카드와 동일한 중립 무채색 내부 데이터 박스 토큰 (타종 탭 테마 오버라이드 연동)
    val isDarkCloth = forceDarkTheme ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    val barSurfaceBg = if (isDarkCloth) Color(0xD8111216) else Color(0xF2FFFFFF)
    val innerBoxBg = if (isDarkCloth) Color(0x16FFFFFF) else Color(0x0D000000)
    val innerBoxBorder = if (isDarkCloth) Color(0x22FFFFFF) else Color(0x14000000)
    val activePullBoxBg = if (isDarkCloth) Color(0x22FFFFFF) else Color(0x14000000)
    val primaryContentColor = if (forceDarkTheme != null) {
        if (isDarkCloth) Color(0xFFF2F0EC) else Color(0xFF1A1A1A)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryContentColor = if (forceDarkTheme != null) {
        if (isDarkCloth) Color(0xB8E6E2DC) else Color(0xA6333333)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    // 모든 창에서 검색창의 높이는 동일하게 유지 (태블릿 72.dp / 모바일 68.dp)
    val barHeight = if (isWideScreen) 72.dp else 68.dp
    val barRadius = if (isWideScreen) 36.dp else 34.dp
    val barShape = RoundedCornerShape(barRadius)
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .then(if (!isWideScreen) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = horizontalOuterPadding, vertical = 12.dp)
            .width(searchBarWidth)
            .height(barHeight)
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
            // 사운드 탭 카드와 동일하게 clip 이전에 clothLiftElement 배치하여 바닥 그림자 에이프런(Apron)이 잘리지 않도록 함
            .clothLiftElement(
                id = if (isWideScreen) "app_top_search_bar_wide" else "app_top_search_bar_mobile",
                shape = ClothLiftShape.RoundedRect(barRadius),
                lift = clothLift,
                isExpandedDrag = false,
                darkThemeOverride = forceDarkTheme,
                clipOutInterior = true,
                isSizeAnimating = isWidthAnimating
            )
            .clip(barShape)
            .background(barSurfaceBg)
            .pointerInput(gestureSearchEnabled) {
                if (!gestureSearchEnabled) return@pointerInput
                var lastDragDelta = 0f
                var lastDragTime = 0L
                detectVerticalDragGestures(
                    onDragStart = {
                        latestRef.onDragStart()
                        lastDragDelta = 0f
                        lastDragTime = System.currentTimeMillis()
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (dragAmount > 0f) {
                            change.consume()
                            val now = System.currentTimeMillis()
                            val dt = (now - lastDragTime).coerceAtLeast(1L)
                            lastDragDelta = (dragAmount / dt) * 1000f
                            lastDragTime = now
                            latestRef.onDragDelta(dragAmount)
                        }
                    },
                    onDragEnd = {
                        latestRef.onDragEnd(lastDragDelta)
                    },
                    onDragCancel = {
                        latestRef.onDragCancel()
                    }
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                latestRef.onOpenSearch()
            }
    ) {
        if (isWideScreen) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                // 사운드 탭 카드 좌측 데이터 박스와 통일된 원형 내부 아이콘 박스
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (isExpandedPull) activePullBoxBg else innerBoxBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = tr("검색 열기", "Open search"),
                        tint = primaryContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Text(
                    text = if (isExpandedPull) tr("놓아서 검색", "Release to search") else tr("검색", "Search"),
                    color = if (isExpandedPull) primaryContentColor else secondaryContentColor,
                    fontSize = 18.sp,
                    fontWeight = if (isExpandedPull) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
            ) {
                // 좌측 메뉴 드로어 열기 아이콘 (사운드 탭 카드 내부 데이터 박스 스타일)
                IconButton(
                    onClick = { latestRef.onOpenDrawer() },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(innerBoxBg)
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = tr("전체 메뉴 열기", "Open menu"),
                        tint = primaryContentColor,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // 중앙 타이틀 / 놓아서 검색 안내
                Text(
                    text = if (isExpandedPull) tr("놓아서 검색", "Release to search") else tr("검색", "Search"),
                    color = if (isExpandedPull) primaryContentColor else secondaryContentColor,
                    fontSize = 18.sp,
                    fontWeight = if (isExpandedPull) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.align(Alignment.Center)
                )

                // 우측 돋보기 아이콘 (사운드 탭 카드 내부 데이터 박스 스타일)
                IconButton(
                    onClick = { latestRef.onOpenSearch() },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isExpandedPull) activePullBoxBg else innerBoxBg)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = tr("검색 열기", "Open search"),
                        tint = primaryContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/**
 * 👆 화면 어디서나 당겨서 검색하다가 손을 떼는 순간을 포착하는 포인터 입력 수정자
 */
fun Modifier.pullToSearchReleaseHandler(
    isPullingSearch: Boolean,
    searchPullPxProvider: () -> Float,
    searchPullThresholdPx: Float,
    onTriggerSearch: () -> Unit,
    onResetPull: () -> Unit
): Modifier = this.pointerInput(isPullingSearch, searchPullThresholdPx) {
    if (!isPullingSearch) return@pointerInput
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.any { it.pressed })

        val currentPull = searchPullPxProvider()
        if (currentPull >= searchPullThresholdPx) {
            onTriggerSearch()
        }
        onResetPull()
    }
}
