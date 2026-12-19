package com.example.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.theme.ClothTier
import com.example.ui.theme.GlassTokens
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.utils.GestureDragTelemetry
import com.example.ui.utils.GestureScaleState
import com.example.ui.utils.NavHapticHelper
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberSmoothNavIndicatorScale
import com.example.ui.utils.rememberViscoelasticDpAsState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.example.utils.tr

/** 대화면 고정 캡슐 사이드바 외곽 슬롯 폭 (기존 96dp 대비 +20% 확장) */
val SIDEBAR_RAIL_SLOT_WIDTH_DP: Dp = 115.dp

/** 대화면 고정 캡슐 사이드바 본체 폭 (기존 72dp 대비 +20% 확장) */
val SIDEBAR_RAIL_CAPSULE_WIDTH_DP: Dp = 86.dp

/**
 * 비스냅샷 사이드바/드로어 제스처 및 레이아웃 참조 홀더
 */
@Stable
private class SideNavLatestRef(
    var selectedTab: Int,
    var onTabSelected: (Int) -> Unit,
    var enableHaptic: Boolean,
    var onGestureStateChange: (GestureScaleState) -> Unit,
    var containerHeightPx: Float = 0f,
    var stepPx: Float = 0f,
    var isGestureMode: Boolean = false
)

/**
 * 🖥️ 태블릿 및 폴더블 내부 대화면 플로팅 3아이콘 캡슐 사이드바
 * - 기존 축소 폭 대비 +20% 넓어진 아이콘 전용 세로 캡슐 (슬롯 115dp / 본체 86dp)
 * - 높이는 전체 가용 높이의 60%로 축소되어 타종 화면 좌상단 햄버거(타종 옵션)와 좌하단 재생 설정 버튼 사이에 수직 배치
 * - 내부 구성: 1. 타종(알람시계) · 2. 스톱워치(타이머) · 3. 설정(톱니바퀴) 3등분 세로 캡슐 슬롯 + 무테두리 슬라이딩 알약
 * - clipOutInterior = true 및 연속 uB 보간을 통해 드래그 탭 전환 시 중복 음영·내부 비침·깜빡임 원천 차단
 */
@Composable
fun AppSidebarRail(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    reservationOriginTab: Int = 1,
    capsuleHeight: Dp = 420.dp,
    isSidebarExpanded: Boolean = false,
    onToggleSidebar: () -> Unit = {},
    enableHaptic: Boolean = true,
    onGestureStateChange: (GestureScaleState) -> Unit = {},
    sidebarWidth: Dp? = null,
    forceDarkTheme: Boolean? = null,
    backdropBlurHolder: NavBackdropBlurHolder? = null,
    visibilityAlpha: Float = 1f
) {
    val navItems = rememberPrimaryNavItems()
    val itemCount = navItems.size
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val localView = LocalView.current
    val scope = rememberCoroutineScope()

    val outerSlotWidth = sidebarWidth ?: SIDEBAR_RAIL_SLOT_WIDTH_DP

    var isGestureMode by remember { mutableStateOf(false) }
    var gestureScaleState by remember { mutableStateOf(GestureScaleState.NORMAL) }

    val latestRef = remember {
        SideNavLatestRef(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            enableHaptic = enableHaptic,
            onGestureStateChange = onGestureStateChange
        )
    }.apply {
        this.selectedTab = selectedTab
        this.onTabSelected = onTabSelected
        this.enableHaptic = enableHaptic
        this.onGestureStateChange = onGestureStateChange
        this.isGestureMode = isGestureMode
    }

    LaunchedEffect(gestureScaleState) {
        latestRef.onGestureStateChange(gestureScaleState)
    }

    val indicatorScaleState = rememberSmoothNavIndicatorScale(gestureScaleState)
    var dragImpulseVelocity by remember { mutableFloatStateOf(0f) }

    val effectiveSelectedTab = when (selectedTab) {
        0, 3 -> reservationOriginTab
        4 -> 5
        else -> selectedTab
    }

    val navPopAnim = remember { Animatable(1f) }
    var lastPoppedTab by remember { mutableIntStateOf(effectiveSelectedTab) }
    LaunchedEffect(effectiveSelectedTab) {
        if (effectiveSelectedTab != lastPoppedTab) {
            lastPoppedTab = effectiveSelectedTab
            navPopAnim.snapTo(0.91f)
            navPopAnim.animateTo(
                targetValue = 1f,
                initialVelocity = 1.65f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = 680f)
            )
        }
    }

    DisposableEffect(backdropBlurHolder) {
        onDispose {
            backdropBlurHolder?.clear(owner = "sidebar_rail")
        }
    }
    SideEffect {
        backdropBlurHolder?.updateAlpha(visibilityAlpha, owner = "sidebar_rail")
    }

    // 현재 열린 창의 디스플레이 모드에 연동되는 중립 무채색 캡슐 팔레트 (강조 알약 테두리 없음)
    val systemIsDarkCloth = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isDarkCloth = forceDarkTheme ?: systemIsDarkCloth
    val hasBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropBlurHolder != null
    val targetRailSurfaceBg = GlassTokens.surface(isDarkCloth, hasBackdropBlur)
    val targetActivePillBg = GlassTokens.subTile(isDarkCloth, isSelected = true)
    val targetSelectedContentColor = if (isDarkCloth == systemIsDarkCloth) {
        MaterialTheme.colorScheme.onSurface
    } else if (isDarkCloth) {
        Color(0xFFF2EFF5)
    } else {
        Color(0xFF1C1B1F)
    }
    val targetUnselectedContentColor = (if (isDarkCloth == systemIsDarkCloth) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else if (isDarkCloth) {
        Color(0xFFD0CAD6)
    } else {
        Color(0xFF49454F)
    }).copy(
        alpha = when {
            hasBackdropBlur && isDarkCloth -> 0.84f
            hasBackdropBlur -> 0.76f
            isDarkCloth -> 0.80f
            else -> 0.72f
        }
    )

    val railSurfaceBg by animateColorAsState(targetRailSurfaceBg, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "railSurfaceBg")
    val activePillBg by animateColorAsState(targetActivePillBg, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "railActivePillBg")
    val selectedContentColor by animateColorAsState(targetSelectedContentColor, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "railSelectedContent")
    val unselectedContentColor by animateColorAsState(targetUnselectedContentColor, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "railUnselectedContent")

    val capsuleShape = RoundedCornerShape(percent = 50)
    val itemSpacing = 8.dp

    Box(
        modifier = modifier
            .width(outerSlotWidth)
            .height(capsuleHeight)
            .graphicsLayer { clip = false }
            .testTag("app_sidebar_rail"),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .width(SIDEBAR_RAIL_CAPSULE_WIDTH_DP)
                .fillMaxHeight()
                .onGloballyPositioned { coords ->
                    if (backdropBlurHolder != null && coords.isAttached) {
                        val radiusPx = coords.size.width * 0.5f
                        backdropBlurHolder.updateBounds(
                            boundsInRoot = coords.boundsInRoot(),
                            radiusPx = radiusPx,
                            alpha = visibilityAlpha,
                            owner = "sidebar_rail"
                        )
                    }
                }
                .graphicsLayer {
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
                .clothLiftElement(
                    id = "app_sidebar_rail_capsule_v3",
                    shape = ClothLiftShape.Pill,
                    lift = ClothTier.LIFT_CHROME,
                    isExpandedDrag = false,
                    darkThemeOverride = isDarkCloth,
                    clipOutInterior = true
                )
                .clip(capsuleShape)
                .background(railSurfaceBg)

                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            val slotHeight = ((maxHeight - itemSpacing * (itemCount - 1)) / itemCount).coerceAtLeast(48.dp)
            val stepDp = slotHeight + itemSpacing
            val stepPx = with(density) { stepDp.toPx() }
            latestRef.stepPx = stepPx

            val rawSelectedIndex = navItems.indexOfFirst { it.tabIndex == effectiveSelectedTab }
            val hasActiveSelection = rawSelectedIndex >= 0
            val selectedSlotIndex = if (hasActiveSelection) rawSelectedIndex else 0
            val activePillAlpha by animateFloatAsState(
                targetValue = if (hasActiveSelection) 1f else 0f,
                animationSpec = tween(180),
                label = "sidebarActivePillAlpha"
            )

            val indicatorOffsetYState = rememberViscoelasticDpAsState(
                targetValue = stepDp * selectedSlotIndex,
                profile = ViscoelasticProfilePresets.NAV_INDICATOR_SLIDE,
                impulseVelocity = dragImpulseVelocity,
                label = "sidebarIndicatorOffsetY"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        latestRef.containerHeightPx = coords.size.height.toFloat()
                    }
                    .pointerInput(itemCount) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startPos = down.position
                            var isHoldActivated = false
                            var isStage1Signaled = false
                            var movedPastSlop = false

                            val stage1Job: Job = scope.launch {
                                delay(80L)
                                if (!movedPastSlop) {
                                    isStage1Signaled = true
                                    gestureScaleState = GestureScaleState.POPUP
                                    GestureDragTelemetry.onGesturePopupStarted()
                                }
                            }

                            val stage2Job: Job = scope.launch {
                                delay(240L)
                                if (!movedPastSlop) {
                                    isHoldActivated = true
                                    isGestureMode = true
                                    gestureScaleState = GestureScaleState.HOLDING
                                    NavHapticHelper.performNavHoldStartHaptic(
                                        view = localView,
                                        haptic = haptic,
                                        enabled = latestRef.enableHaptic
                                    )
                                    val currentStepPx = latestRef.stepPx
                                    if (currentStepPx > 0f) {
                                        val targetIndex = (startPos.y / currentStepPx).toInt().coerceIn(0, itemCount - 1)
                                        val targetTab = navItems[targetIndex].tabIndex
                                        val currentEffective = when (latestRef.selectedTab) {
                                            0, 3 -> 1
                                            4 -> 5
                                            else -> latestRef.selectedTab
                                        }
                                        if (targetTab != currentEffective) {
                                            dragImpulseVelocity = if (targetTab > currentEffective) 250f else -250f
                                            GestureDragTelemetry.onTabSwitchedDuringGesture()
                                            NavHapticHelper.performNavTabSwitchHaptic(
                                                view = localView,
                                                haptic = haptic,
                                                enabled = latestRef.enableHaptic,
                                                isGestureStep = true,
                                                targetTab = targetTab
                                            )
                                            latestRef.onTabSelected(targetTab)
                                        }
                                    }
                                }
                            }

                            try {
                                var lastY = startPos.y
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null || !change.pressed) {
                                        break
                                    }

                                    val currentPos = change.position
                                    val dy = currentPos.y - lastY
                                    lastY = currentPos.y
                                    if (!isHoldActivated && !movedPastSlop) {
                                        if ((currentPos - startPos).getDistance() > slop) {
                                            movedPastSlop = true
                                            stage1Job.cancel()
                                            stage2Job.cancel()
                                            if (isStage1Signaled) {
                                                gestureScaleState = GestureScaleState.NORMAL
                                                GestureDragTelemetry.onGestureEnded()
                                            }
                                        }
                                    }

                                    if (isHoldActivated) {
                                        change.consume()
                                        if (abs(dy) > 0.5f) {
                                            gestureScaleState = GestureScaleState.DRAGGING
                                        }
                                        val currentStepPx = latestRef.stepPx
                                        if (currentStepPx > 0f) {
                                            val deltaDp = with(density) { dy.toDp().value }
                                            val progressToNext = ((currentPos.y % currentStepPx) / currentStepPx).coerceIn(0f, 1f)
                                            GestureDragTelemetry.onDragMove(deltaDp, progressToNext)

                                            val targetIndex = (currentPos.y / currentStepPx).toInt().coerceIn(0, itemCount - 1)
                                            val targetTab = navItems[targetIndex].tabIndex
                                            val currentEffective = when (latestRef.selectedTab) {
                                                0, 3 -> 1
                                                4 -> 5
                                                else -> latestRef.selectedTab
                                            }
                                            if (targetTab != currentEffective) {
                                                dragImpulseVelocity = (dy * 16f).coerceIn(-650f, 650f)
                                                GestureDragTelemetry.onTabSwitchedDuringGesture()
                                                NavHapticHelper.performNavTabSwitchHaptic(
                                                    view = localView,
                                                    haptic = haptic,
                                                    enabled = latestRef.enableHaptic,
                                                    isGestureStep = true,
                                                    targetTab = targetTab
                                                )
                                                latestRef.onTabSelected(targetTab)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                stage1Job.cancel()
                                stage2Job.cancel()
                                isGestureMode = false
                                gestureScaleState = GestureScaleState.NORMAL
                                GestureDragTelemetry.onGestureEnded()
                            }
                        }
                    }
            ) {
                // 1. 세로 캡슐형 슬라이딩 강조 알약 (테두리 없음, 3등분 슬롯 전체 포용)
                if (activePillAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = 0,
                                    y = indicatorOffsetYState.value.roundToPx()
                                )
                            }
                            .fillMaxWidth()
                            .height(slotHeight)
                            .graphicsLayer {
                                val pillPop = 1f + (navPopAnim.value - 1f) * 0.55f
                                val s = indicatorScaleState.value * pillPop
                                scaleX = s
                                scaleY = s
                                alpha = activePillAlpha
                                transformOrigin = TransformOrigin.Center
                            }
                            .clip(capsuleShape)
                            .background(activePillBg)
                    )
                }

                // 2. 3아이콘 세로 슬롯 (타종 · 스톱워치 · 설정)
                Column(
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize()
                ) {
                    navItems.forEach { item ->
                        val isSelected = effectiveSelectedTab == item.tabIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val contentColor = if (isSelected) selectedContentColor else unselectedContentColor
                        val displayTitle = item.title
                        val iconVector = if (isSelected) item.selectedIcon else item.unselectedIcon

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(slotHeight)
                                .minimumInteractiveComponentSize()
                                .clip(capsuleShape)
                                .testTag("sidebar_tab_${item.tabIndex}")
                                .semantics(mergeDescendants = true) {
                                    role = Role.Tab
                                    selected = isSelected
                                    contentDescription = displayTitle
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) {
                                    if (!isGestureMode) {
                                        dragImpulseVelocity = 0f
                                        val targetTab = item.tabIndex
                                        if (targetTab != selectedTab) {
                                            NavHapticHelper.performNavTabSwitchHaptic(
                                                view = localView,
                                                haptic = haptic,
                                                enabled = enableHaptic,
                                                isGestureStep = false,
                                                targetTab = targetTab
                                            )
                                        }
                                        onTabSelected(targetTab)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = displayTitle,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(30.dp)
                                    .graphicsLayer {
                                        val iconS = if (isSelected) navPopAnim.value else 1f
                                        scaleX = iconS
                                        scaleY = iconS
                                        transformOrigin = TransformOrigin.Center
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 📋 모바일 모달 드로어 시트 (Modal Navigation Drawer Sheet for Mobile)
 * - 드래그 시 배경 스크림과 이중 합성되어 깜빡임·고스팅을 유발하던 외곽 중복 그림자(clothLiftElement) 제거
 * - 단일 정제 표면 + 상위 오프스크린 점진적 투명도(Graduated Opacity) 레이어와 결합하여 매끄러운 페이드 아웃 제공
 */
@Composable
fun AppModalDrawerSheet(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onCloseDrawer: () -> Unit,
    reservationOriginTab: Int = 1,
    enableHaptic: Boolean = true,
    onGestureStateChange: (GestureScaleState) -> Unit = {},
    forceDarkTheme: Boolean? = null
) {
    val navItems = rememberPrimaryNavItems()
    val itemCount = navItems.size
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val localView = LocalView.current
    val scope = rememberCoroutineScope()

    var isGestureMode by remember { mutableStateOf(false) }
    var gestureScaleState by remember { mutableStateOf(GestureScaleState.NORMAL) }

    val latestRef = remember {
        SideNavLatestRef(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            enableHaptic = enableHaptic,
            onGestureStateChange = onGestureStateChange
        )
    }.apply {
        this.selectedTab = selectedTab
        this.onTabSelected = onTabSelected
        this.enableHaptic = enableHaptic
        this.onGestureStateChange = onGestureStateChange
        this.isGestureMode = isGestureMode
    }

    LaunchedEffect(gestureScaleState) {
        latestRef.onGestureStateChange(gestureScaleState)
    }

    val indicatorScaleState = rememberSmoothNavIndicatorScale(gestureScaleState)
    var dragImpulseVelocity by remember { mutableFloatStateOf(0f) }

    val effectiveDrawerSelectedTab = when (selectedTab) {
        0, 3 -> reservationOriginTab
        4 -> 5
        else -> selectedTab
    }

    val navPopAnim = remember { Animatable(1f) }
    var lastPoppedTab by remember { mutableIntStateOf(effectiveDrawerSelectedTab) }
    LaunchedEffect(effectiveDrawerSelectedTab) {
        if (effectiveDrawerSelectedTab != lastPoppedTab) {
            lastPoppedTab = effectiveDrawerSelectedTab
            navPopAnim.snapTo(0.91f)
            navPopAnim.animateTo(
                targetValue = 1f,
                initialVelocity = 1.65f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = 680f)
            )
        }
    }

    val systemIsDarkCloth = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isDarkCloth = forceDarkTheme ?: systemIsDarkCloth
    val targetDrawerSurfaceBg = if (isDarkCloth) Color(0xF6131418) else Color(0xFAFFFFFF)
    val targetActivePillBg = if (isDarkCloth) Color(0x24FFFFFF) else Color(0x12000000)
    val targetInnerBoxBg = if (isDarkCloth) Color(0x16FFFFFF) else Color(0x0D000000)
    val targetInnerBoxBorder = if (isDarkCloth) Color(0x22FFFFFF) else Color(0x14000000)
    val targetSelectedContentColor = if (isDarkCloth == systemIsDarkCloth) {
        MaterialTheme.colorScheme.onSurface
    } else if (isDarkCloth) {
        Color(0xFFE6E0E9)
    } else {
        Color(0xFF1C1B1F)
    }
    val targetUnselectedContentColor = (if (isDarkCloth == systemIsDarkCloth) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else if (isDarkCloth) {
        Color(0xFFCAC4D0)
    } else {
        Color(0xFF49454F)
    }).copy(alpha = if (isDarkCloth) 0.74f else 0.70f)

    val itemHeight = 56.dp
    val itemSpacing = 8.dp
    val stepDp = itemHeight + itemSpacing
    val stepPx = with(density) { stepDp.toPx() }
    latestRef.stepPx = stepPx

    val drawerSurfaceBg by animateColorAsState(targetDrawerSurfaceBg, tween(240), label = "drawerSurfaceBg")
    val activePillBg by animateColorAsState(targetActivePillBg, tween(240), label = "drawerActivePillBg")
    val innerBoxBg by animateColorAsState(targetInnerBoxBg, tween(240), label = "drawerInnerBg")
    val innerBoxBorder by animateColorAsState(targetInnerBoxBorder, tween(240), label = "drawerInnerBorder")
    val selectedContentColor by animateColorAsState(targetSelectedContentColor, tween(240), label = "drawerSelectedContent")
    val unselectedContentColor by animateColorAsState(targetUnselectedContentColor, tween(240), label = "drawerUnselectedContent")

    val sheetShape = RoundedCornerShape(32.dp)

    Box(
        modifier = Modifier
            .width(304.dp)
            .fillMaxHeight()
            .padding(start = 10.dp, top = 14.dp, bottom = 14.dp, end = 14.dp)
            .clip(sheetShape)
            .background(drawerSurfaceBg)
            .testTag("app_mobile_drawer_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = tr("수능타임", "CSAT Time"),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = selectedContentColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tr("타종 · 스톱워치 · 설정 메뉴", "Bell · Stopwatch · Settings"),
                        style = MaterialTheme.typography.bodySmall,
                        color = unselectedContentColor
                    )
                }

                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(innerBoxBg)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("메뉴 닫기", "Close menu"),
                        tint = selectedContentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(
                color = innerBoxBorder,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))

            val rawSelectedIndex = navItems.indexOfFirst { it.tabIndex == effectiveDrawerSelectedTab }
            val hasActiveSelection = rawSelectedIndex >= 0
            val selectedSlotIndex = if (hasActiveSelection) rawSelectedIndex else 0
            val activePillAlpha by animateFloatAsState(
                targetValue = if (hasActiveSelection) 1f else 0f,
                animationSpec = tween(180),
                label = "drawerActivePillAlpha"
            )
            val indicatorOffsetYState = rememberViscoelasticDpAsState(
                targetValue = stepDp * selectedSlotIndex,
                profile = ViscoelasticProfilePresets.NAV_INDICATOR_SLIDE,
                impulseVelocity = dragImpulseVelocity,
                label = "drawerIndicatorOffsetY"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        latestRef.containerHeightPx = coords.size.height.toFloat()
                    }
                    .pointerInput(itemCount, stepPx) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startPos = down.position
                            var isHoldActivated = false
                            var isStage1Signaled = false
                            var movedPastSlop = false

                            val stage1Job: Job = scope.launch {
                                delay(80L)
                                if (!movedPastSlop) {
                                    isStage1Signaled = true
                                    gestureScaleState = GestureScaleState.POPUP
                                    GestureDragTelemetry.onGesturePopupStarted()
                                }
                            }

                            val stage2Job: Job = scope.launch {
                                delay(240L)
                                if (!movedPastSlop) {
                                    isHoldActivated = true
                                    isGestureMode = true
                                    gestureScaleState = GestureScaleState.HOLDING
                                    NavHapticHelper.performNavHoldStartHaptic(
                                        view = localView,
                                        haptic = haptic,
                                        enabled = latestRef.enableHaptic
                                    )
                                    if (stepPx > 0f) {
                                        val targetIndex = (startPos.y / stepPx).toInt().coerceIn(0, itemCount - 1)
                                        val targetTab = navItems[targetIndex].tabIndex
                                        val currentEffective = when (latestRef.selectedTab) {
                                            0, 3 -> 1
                                            4 -> 5
                                            else -> latestRef.selectedTab
                                        }
                                        if (targetTab != currentEffective) {
                                            dragImpulseVelocity = if (targetTab > currentEffective) 250f else -250f
                                            GestureDragTelemetry.onTabSwitchedDuringGesture()
                                            NavHapticHelper.performNavTabSwitchHaptic(
                                                view = localView,
                                                haptic = haptic,
                                                enabled = latestRef.enableHaptic,
                                                isGestureStep = true,
                                                targetTab = targetTab
                                            )
                                            latestRef.onTabSelected(targetTab)
                                        }
                                    }
                                }
                            }

                            try {
                                var lastY = startPos.y
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null || !change.pressed) {
                                        break
                                    }

                                    val currentPos = change.position
                                    val dy = currentPos.y - lastY
                                    lastY = currentPos.y
                                    if (!isHoldActivated && !movedPastSlop) {
                                        if ((currentPos - startPos).getDistance() > slop) {
                                            movedPastSlop = true
                                            stage1Job.cancel()
                                            stage2Job.cancel()
                                            if (isStage1Signaled) {
                                                gestureScaleState = GestureScaleState.NORMAL
                                                GestureDragTelemetry.onGestureEnded()
                                            }
                                        }
                                    }

                                    if (isHoldActivated) {
                                        change.consume()
                                        if (abs(dy) > 0.5f) {
                                            gestureScaleState = GestureScaleState.DRAGGING
                                        }
                                        if (stepPx > 0f) {
                                            val deltaDp = with(density) { dy.toDp().value }
                                            val progressToNext = ((currentPos.y % stepPx) / stepPx).coerceIn(0f, 1f)
                                            GestureDragTelemetry.onDragMove(deltaDp, progressToNext)

                                            val targetIndex = (currentPos.y / stepPx).toInt().coerceIn(0, itemCount - 1)
                                            val targetTab = navItems[targetIndex].tabIndex
                                            val currentEffective = when (latestRef.selectedTab) {
                                                0, 3 -> 1
                                                4 -> 5
                                                else -> latestRef.selectedTab
                                            }
                                            if (targetTab != currentEffective) {
                                                dragImpulseVelocity = (dy * 16f).coerceIn(-650f, 650f)
                                                GestureDragTelemetry.onTabSwitchedDuringGesture()
                                                NavHapticHelper.performNavTabSwitchHaptic(
                                                    view = localView,
                                                    haptic = haptic,
                                                    enabled = latestRef.enableHaptic,
                                                    isGestureStep = true,
                                                    targetTab = targetTab
                                                )
                                                latestRef.onTabSelected(targetTab)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                stage1Job.cancel()
                                stage2Job.cancel()
                                isGestureMode = false
                                gestureScaleState = GestureScaleState.NORMAL
                                GestureDragTelemetry.onGestureEnded()
                            }
                        }
                    }
            ) {
                // 1. Sliding Active Pill Indicator (테두리 없음)
                if (activePillAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = 0,
                                    y = indicatorOffsetYState.value.roundToPx()
                                )
                            }
                            .fillMaxWidth()
                            .height(itemHeight)
                            .graphicsLayer {
                                val pillPop = 1f + (navPopAnim.value - 1f) * 0.55f
                                val s = indicatorScaleState.value * pillPop
                                scaleX = s
                                scaleY = s
                                alpha = activePillAlpha
                                transformOrigin = TransformOrigin.Center
                            }
                            .clip(CircleShape)
                            .background(activePillBg)
                    )
                }

                // 2. Navigation Items
                Column(
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    navItems.forEach { item ->
                        val isSelected = effectiveDrawerSelectedTab == item.tabIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val contentColor = if (isSelected) selectedContentColor else unselectedContentColor
                        val displayTitle = item.title
                        val iconVector = if (isSelected) item.selectedIcon else item.unselectedIcon

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeight)
                                .clip(CircleShape)
                                .testTag("drawer_tab_${item.tabIndex}")
                                .semantics(mergeDescendants = true) {
                                    role = Role.Tab
                                    selected = isSelected
                                    contentDescription = displayTitle
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) {
                                    if (!isGestureMode) {
                                        dragImpulseVelocity = 0f
                                        val targetTab = item.tabIndex
                                        if (targetTab != selectedTab) {
                                            NavHapticHelper.performNavTabSwitchHaptic(
                                                view = localView,
                                                haptic = haptic,
                                                enabled = enableHaptic,
                                                isGestureStep = false,
                                                targetTab = targetTab
                                            )
                                        }
                                        onTabSelected(targetTab)
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Start,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 20.dp)
                            ) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = displayTitle,
                                    tint = contentColor,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .graphicsLayer {
                                            val iconS = if (isSelected) navPopAnim.value else 1f
                                            scaleX = iconS
                                            scaleY = iconS
                                            transformOrigin = TransformOrigin.Center
                                        }
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontSize = 15.sp
                                    ),
                                    color = contentColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
