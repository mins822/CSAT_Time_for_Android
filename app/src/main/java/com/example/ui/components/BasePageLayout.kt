package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 🎨 전역 표준 디자인 시스템 규격 (Brand Standard Dimension System)
 * UI 일관성을 위해 모서리 곡률 및 여백 기준을 사전 정밀 정의합니다.
 */
object AppDesignDimensions {
    // 📐 모서리 곡률 표준 규격 (Border-Radius System)
    val StandardCardCorner: Dp = 36.dp
    val StandardCardShape = RoundedCornerShape(StandardCardCorner)
    val MediumCardCorner: Dp = 28.dp
    val MediumCardShape = RoundedCornerShape(MediumCardCorner)
    val SmallCardCorner: Dp = 20.dp
    val SmallCardShape = RoundedCornerShape(SmallCardCorner)
    val PillShape = RoundedCornerShape(100.dp)

    // 🛡️ 검색 바 및 상단 안전 영역 (Safe Zone Spacing: 검색 바 높이 72.dp + 상하 패딩 16.dp + ClothLift 에이프런 10.dp = 98.dp)
    val TopSafeZoneHeight: Dp = 98.dp
    val TopSafeZoneWithTitleHeight: Dp = 104.dp

    // 📱 화면 너비 및 하단 여백 표준
    val ScreenHorizontalPadding: Dp = 24.dp
    val MaxContentWidthMobile: Dp = 680.dp
    val MaxContentWidthTablet: Dp = 1200.dp
    val BottomNavContentPadding: Dp = 156.dp
    val BottomNavFloatingOffset: Dp = 20.dp
}

/**
 * 📦 공통 규격 카드 컨테이너 (Standard Container Dimension System)
 * 개별 페이지에서 곡률을 임의로 변경하지 않고 가로/세로 크기 속성만 조절하여 일관성을 유지합니다.
 */
@Composable
fun StandardContentCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
    borderWidth: Dp = 1.dp,
    elevation: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = AppDesignDimensions.StandardCardShape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = BorderStroke(borderWidth, borderColor),
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
            content = content
        )
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = AppDesignDimensions.StandardCardShape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = BorderStroke(borderWidth, borderColor),
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
            content = content
        )
    }
}

/**
 * 📋 표준 페이지 정보 헤더 컴포넌트 (Page Header)
 * - Title: 현재 페이지 제목 (예: 사운드, 타이머, 스톱워치, 그룹 관리 등)
 * - Description: 기능에 대한 요약 설명
 * - Options: 페이지별 상세 설정 및 액션 버튼 배치 영역
 */
@Composable
fun BasePageHeader(
    title: String,
    description: String? = null,
    options: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (options != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    content = options
                )
            }
        }
        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 🛡️ 검색 바 안전 영역 스페이서 (Top Safe Zone Spacing)
 * 최상단 검색 바 영역과 UI 요소가 겹치지 않도록 Top Spacing(안전 여백)을 확보합니다.
 */
@Composable
fun TopSafeZoneSpacer(
    modifier: Modifier = Modifier,
    height: Dp = AppDesignDimensions.TopSafeZoneHeight
) {
    Spacer(
        modifier = modifier
            .statusBarsPadding()
            .height(height)
    )
}

/**
 * 🏛️ Base Layout Frame (전역 공통 바탕 템플릿)
 * [ Base Layout Frame ]
 * ├── Top Safe Zone Spacing (검색 바 겹침 방지 레이어)
 * ├── Page Header (제목 / 설명 / 옵션)
 * └── Main Content Area (Slot)
 *     └── [ Inject Page-Specific Component ]
 */
@Composable
fun BasePageLayout(
    title: String? = null,
    description: String? = null,
    options: (@Composable RowScope.() -> Unit)? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    horizontalPadding: Dp = AppDesignDimensions.ScreenHorizontalPadding,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val maxContentWidth = if (isWideScreen) AppDesignDimensions.MaxContentWidthTablet else AppDesignDimensions.MaxContentWidthMobile

    Scaffold(
        floatingActionButton = floatingActionButton ?: {},
        containerColor = Color.Transparent
    ) { innerPadding ->
        Box(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = maxContentWidth)
                    .padding(horizontal = horizontalPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (title != null) {
                        TopSafeZoneSpacer()
                        BasePageHeader(
                            title = title,
                            description = description,
                            options = options
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        content = content
                    )
                }
            }
        }
    }
}
