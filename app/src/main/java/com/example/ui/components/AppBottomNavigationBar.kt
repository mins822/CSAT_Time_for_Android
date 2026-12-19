package com.example.ui.components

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.positionInRoot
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
import kotlin.math.roundToInt

/**
 * 사운드 탭(ScheduleCard / GroupCard)과 동일한 비스냅샷 최신 콜백·레이아웃 홀더
 * - pointerInput(itemCount) 클로저가 탭 전환이나 제스처 중 재할당되지 않도록 참조를 유지합니다.
 */
@Stable
private class BottomNavLatestRef(
    var selectedTab: Int,
    var onTabSelected: (Int) -> Unit,
    var enableHaptic: Boolean,
    var onGestureStateChange: (GestureScaleState) -> Unit,
    var barWidthPx: Float = 0f,
    var isGestureMode: Boolean = false
)

/**
 * 📱 모바일 플로팅 하단 네비게이션 바 (Floating Bottom Navigation Bar for Mobile)
 * - 사운드 탭 카드(`ScheduleCard`)와 동일한 AGSL/Vulkan `clothLiftElement` 천 들어올림(Cloth-Lift) 표면 디자인 적용
 * - Zero-Composition `Modifier.Node` 오프스크린 GPU 텍스처 캐시 및 비스냅샷 포인터/드로우 최적화 적용
 */
@Composable
fun AppBottomNavigationBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    reservationOriginTab: Int = 1,
    enableHaptic: Boolean = true,
    onGestureStateChange: (GestureScaleState) -> Unit = {},
    forceDarkTheme: Boolean? = null,
    pillCutoutHolder: BottomNavPillCutoutHolder? = null,
    backdropBlurHolder: NavBackdropBlurHolder? = null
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
        BottomNavLatestRef(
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

    // 탭 전환 시 선택된 아이콘과 활성 알약이 동시에 경쾌하게 떠오르는 미세 팝(Pop) 스프링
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

    val pillRadiusPx = with(density) { 38.dp.toPx() }
    DisposableEffect(pillCutoutHolder, backdropBlurHolder) {
        onDispose {
            pillCutoutHolder?.clear()
            backdropBlurHolder?.clear(owner = "bottom_nav")
        }
    }

    // 사이드바·검색바와 통일된 중립 반투명 글래스 표면 토큰 (현재 열린 창 디스플레이 모드 연동)
    val systemIsDarkCloth = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isDarkCloth = forceDarkTheme ?: systemIsDarkCloth
    val hasBackdropBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && backdropBlurHolder != null
    val targetNavSurfaceBg = com.example.ui.theme.GlassTokens.surface(isDarkCloth, hasBackdropBlur)
    val targetActivePillBg = com.example.ui.theme.GlassTokens.subTile(isDarkCloth, isSelected = true)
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
    }).copy(
        alpha = if (isDarkCloth) 0.78f else 0.74f
    )

    val navSurfaceBg by animateColorAsState(targetNavSurfaceBg, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "bottomNavSurfaceBg")
    val activePillBg by animateColorAsState(targetActivePillBg, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "bottomNavActivePillBg")
    val selectedContentColor by animateColorAsState(targetSelectedContentColor, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "bottomNavSelectedContent")
    val unselectedContentColor by animateColorAsState(targetUnselectedContentColor, tween(com.example.ui.theme.ClothMotion.THEME_MS), label = "bottomNavUnselectedContent")

    // ClothLift 표면 높이: 컨테이너 자체는 고정 배율을 유지하고 내부 인디케이터 알약만 확대·슬라이드하여 외곽 그림자 비대칭 팽창 방지
    val clothLift = com.example.ui.theme.ClothTier.LIFT_CHROME
    val pillWidth = 56.dp
    val pillHeight = 32.dp

    BoxWithConstraints(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = AppDesignDimensions.ScreenHorizontalPadding)
            .padding(bottom = 18.dp)
            .widthIn(max = AppDesignDimensions.MaxContentWidthMobile - AppDesignDimensions.ScreenHorizontalPadding * 2)
            .fillMaxWidth()
            .height(76.dp)
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
    ) {
        val fallbackPillTopPx = with(density) { 8.dp.toPx() }
        val maxPillTopPx = with(density) { 44.dp.toPx() }
        var innerBarTopInRootPx by remember { mutableStateOf<Float?>(null) }
        var slot0IconBoxTopInRootPx by remember { mutableStateOf<Float?>(null) }
        val activePillTopPx = remember(innerBarTopInRootPx, slot0IconBoxTopInRootPx, fallbackPillTopPx, maxPillTopPx) {
            val barTop = innerBarTopInRootPx
            val iconTop = slot0IconBoxTopInRootPx
            if (barTop != null && iconTop != null) {
                (iconTop - barTop).coerceIn(0f, maxPillTopPx)
            } else {
                fallbackPillTopPx
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val rootBounds = coords.boundsInRoot()
                        pillCutoutHolder?.updatePillBounds(rootBounds, pillRadiusPx)
                        if (hasBackdropBlur) {
                            backdropBlurHolder?.updateBounds(
                                boundsInRoot = rootBounds,
                                radiusPx = pillRadiusPx,
                                alpha = 1f,
                                owner = "bottom_nav"
                            )
                        } else {
                            backdropBlurHolder?.clear(owner = "bottom_nav")
                        }
                    }
                }
                .graphicsLayer {
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
                // 사운드 탭 카드와 동일하게 clip 이전에 clothLiftElement 배치하여 바닥 그림자 에이프런(Apron)이 잘리지 않도록 함
                .clothLiftElement(
                    id = "app_bottom_nav_bar",
                    shape = ClothLiftShape.RoundedRect(38.dp),
                    lift = clothLift,
                    isExpandedDrag = false,
                    darkThemeOverride = isDarkCloth,
                    clipOutInterior = true
                )
                .clip(RoundedCornerShape(38.dp))
                .background(navSurfaceBg)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
                    .onGloballyPositioned { coords ->
                        latestRef.barWidthPx = coords.size.width.toFloat()
                        if (coords.isAttached) {
                            val topY = coords.positionInRoot().y
                            val cur = innerBarTopInRootPx
                            if (cur == null || abs(topY - cur) > 0.5f) {
                                innerBarTopInRootPx = topY
                            }
                        }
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
                                    val w = latestRef.barWidthPx
                                    if (w > 0f) {
                                        val slotWidthPx = w / itemCount
                                        val targetIndex = (startPos.x / slotWidthPx).toInt().coerceIn(0, itemCount - 1)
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
                                var lastX = startPos.x
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null || !change.pressed) {
                                        break
                                    }

                                    val currentPos = change.position
                                    val dx = currentPos.x - lastX
                                    lastX = currentPos.x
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
                                        if (abs(dx) > 0.5f) {
                                            gestureScaleState = GestureScaleState.DRAGGING
                                        }
                                        val w = latestRef.barWidthPx
                                        if (w > 0f) {
                                            val slotWidthPx = w / itemCount
                                            val deltaDp = with(density) { dx.toDp().value }
                                            val progressToNext = ((currentPos.x % slotWidthPx) / slotWidthPx).coerceIn(0f, 1f)
                                            GestureDragTelemetry.onDragMove(deltaDp, progressToNext)

                                            val targetIndex = (currentPos.x / slotWidthPx).toInt().coerceIn(0, itemCount - 1)
                                            val targetTab = navItems[targetIndex].tabIndex
                                            val currentEffective = when (latestRef.selectedTab) {
                                                0, 3 -> 1
                                                4 -> 5
                                                else -> latestRef.selectedTab
                                            }
                                            if (targetTab != currentEffective) {
                                                dragImpulseVelocity = (dx * 16f).coerceIn(-650f, 650f)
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
                val slotWidth = maxWidth / itemCount
                val rawSelectedIndex = navItems.indexOfFirst { it.tabIndex == effectiveSelectedTab }
                val hasActiveSelection = rawSelectedIndex >= 0
                val selectedSlotIndex = if (hasActiveSelection) rawSelectedIndex else 0
                val activePillAlpha by animateFloatAsState(
                    targetValue = if (hasActiveSelection) 1f else 0f,
                    animationSpec = tween(180),
                    label = "bottomNavActivePillAlpha"
                )

                val targetIndicatorX = remember(slotWidth, selectedSlotIndex) {
                    slotWidth * selectedSlotIndex + (slotWidth - pillWidth) / 2
                }
                val indicatorOffsetXState = rememberViscoelasticDpAsState(
                    targetValue = targetIndicatorX,
                    profile = ViscoelasticProfilePresets.NAV_INDICATOR_SLIDE,
                    impulseVelocity = dragImpulseVelocity,
                    label = "bottomNavIndicatorOffsetX"
                )

                // 1. Sliding Active Pill Indicator (3아이콘 타종·스톱워치·설정 공통 지원 + 아이콘 박스 수직 정밀 정렬)
                if (activePillAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = indicatorOffsetXState.value.roundToPx(),
                                    y = activePillTopPx.roundToInt()
                                )
                            }
                            .size(width = pillWidth, height = pillHeight)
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

                // 2. Navigation Item Slots
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    navItems.forEachIndexed { slotIndex, item ->
                        val isSelected = effectiveSelectedTab == item.tabIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val contentColor = if (isSelected) selectedContentColor else unselectedContentColor
                        val displayTitle = item.title
                        val iconVector = if (isSelected) item.selectedIcon else item.unselectedIcon

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(28.dp))
                                .testTag("bottom_nav_tab_${item.tabIndex}")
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
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = pillWidth, height = pillHeight)
                                        .then(
                                            if (slotIndex == 0) {
                                                Modifier.onGloballyPositioned { coords ->
                                                    if (coords.isAttached) {
                                                        val topY = coords.positionInRoot().y
                                                        val cur = slot0IconBoxTopInRootPx
                                                        if (cur == null || abs(topY - cur) > 0.5f) {
                                                            slot0IconBoxTopInRootPx = topY
                                                        }
                                                    }
                                                }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconVector,
                                        contentDescription = displayTitle,
                                        tint = contentColor,
                                        modifier = Modifier
                                            .size(25.dp)
                                            .graphicsLayer {
                                                val iconS = if (isSelected) navPopAnim.value else 1f
                                                scaleX = iconS
                                                scaleY = iconS
                                                transformOrigin = TransformOrigin.Center
                                            }
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = displayTitle,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
