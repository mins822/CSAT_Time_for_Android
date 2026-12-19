package com.example.ui.screens.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ClothMotion
import com.example.ui.theme.ClothTier
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

private enum class MenuClothPhase {
    CLOSED,
    RISING,
    OPEN,
    DROPPING
}

private fun menuClothCosineRise(elapsedMs: Float, startMs: Float, durMs: Float): Float {
    if (elapsedMs <= startMs) return 0f
    if (elapsedMs >= startMs + durMs) return 1f
    val p = ((elapsedMs - startMs) / durMs).coerceIn(0f, 1f)
    return (0.5 - 0.5 * cos(PI * p)).toFloat()
}

private fun menuClothCosineDrop(elapsedMs: Float, startMs: Float, durMs: Float): Float {
    if (elapsedMs <= startMs) return 1f
    if (elapsedMs >= startMs + durMs) return 0f
    val p = ((elapsedMs - startMs) / durMs).coerceIn(0f, 1f)
    return (0.5 + 0.5 * cos(PI * p)).toFloat()
}

private fun menuStageRamp(elapsedMs: Float, startMs: Float, durMs: Float): Float {
    if (elapsedMs <= startMs) return 0f
    if (elapsedMs >= startMs + durMs) return 1f
    val p = ((elapsedMs - startMs) / durMs).coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}

/**
 * 멤브레인 들림 높이(0 -> 1)에 맞추어 카드 매트 서피스가 평면에서 자연스럽게 응집·소멸되도록 보간합니다.
 * 들림 초기(0..0.03)에는 완전히 평탄·투명 상태를 유지하고, 천 림이 올라오는 구간(0.03..0.57)에 부드럽게 실체화됩니다.
 */
private fun clothSurfaceMaterialize(liftProgress: Float): Float {
    val t = ((liftProgress - 0.03f) / 0.54f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * 타종/스톱워치 좌측 상단 빠른 화면 설정 & 핵심 바로가기 오버레이:
 * - Start 버튼 시계 등장/취소 하강과 동일한 2단계 ClothLift 멤브레인 연출 적용:
 *   1) 열림(RISING): 천 멤브레인이 코사인 S-커브(0.5 - 0.5*cos(pi*p))로 평면에서 먼저 솟아오른 뒤,
 *      들림 정점 부근부터 내부 텍스트·아이콘·옵션이 stageRamp(smoothstep)로 순차 등장합니다.
 *   2) 닫힘(DROPPING): 내부 콘텐츠가 역순으로 먼저 사라진 뒤, 천 멤브레인이 코사인 곡선으로 평면에 완전히 스며듭니다.
 */
@Composable
fun CsatTopLeftMenuOverlay(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    onToggleMenu: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectTheme: (CsatThemePref) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleMainBlur: (Boolean) -> Unit,
    onTogglePrepBlur: (Boolean) -> Unit,
    onOpenReservation: () -> Unit = {},
    onOpenBuilder: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isKo = isKoreanLocale()
    val drawerCardW = metrics.drawerCardWidthDp
    val maxDrawerH = (metrics.maxHeightDp - 88.dp).coerceIn(300.dp, 820.dp)

    var phase by remember {
        mutableStateOf(if (state.isMenuOpen) MenuClothPhase.OPEN else MenuClothPhase.CLOSED)
    }
    val initialProgress = if (state.isMenuOpen) 1f else 0f
    var liftFullscreen by remember { mutableFloatStateOf(initialProgress) }
    var liftBuilder by remember { mutableFloatStateOf(initialProgress) }
    var liftReservation by remember { mutableFloatStateOf(initialProgress) }
    var liftTheme by remember { mutableFloatStateOf(initialProgress) }
    var liftOptions by remember { mutableFloatStateOf(initialProgress) }

    var kStage1 by remember { mutableFloatStateOf(initialProgress) }
    var kStage2 by remember { mutableFloatStateOf(initialProgress) }
    var kStage3 by remember { mutableFloatStateOf(initialProgress) }

    // 120Hz 네이티브 프레임 페이싱 기반 ClothLift 등강(RISE) / 역순 하강(DROP) 엔진
    LaunchedEffect(state.isMenuOpen) {
        if (state.isMenuOpen) {
            if (phase == MenuClothPhase.OPEN) return@LaunchedEffect
            phase = MenuClothPhase.RISING
            val startFs = liftFullscreen
            val startBld = liftBuilder
            val startRes = liftReservation
            val startThm = liftTheme
            val startOpt = liftOptions
            val startK1 = kStage1
            val startK2 = kStage2
            val startK3 = kStage3

            val cardRiseDur = ClothMotion.CARD_RISE_MS // 680ms
            val totalRiseMs = 850f
            var firstFrameNs = 0L

            while (true) {
                var finished = false
                withFrameNanos { frameNs ->
                    if (firstFrameNs == 0L) firstFrameNs = frameNs
                    val dtMs = ((frameNs - firstFrameNs) / 1_000_000.0).toFloat()

                    // 1단계: 천 멤브레인 들림 (좌상단 ☰ 버튼에서 바깥·아래로 미세한 파동으로 솟아오름)
                    liftFullscreen = startFs + (1f - startFs) * menuClothCosineRise(dtMs, 0f, 520f)
                    liftBuilder = startBld + (1f - startBld) * menuClothCosineRise(dtMs, 28f, 580f)
                    liftReservation = startRes + (1f - startRes) * menuClothCosineRise(dtMs, 56f, 610f)
                    liftTheme = startThm + (1f - startThm) * menuClothCosineRise(dtMs, 84f, 640f)
                    liftOptions = startOpt + (1f - startOpt) * menuClothCosineRise(dtMs, 112f, cardRiseDur)

                    // 2단계: 시계 눈금·바늘·숫자(stageRamp)와 동일하게 천 들림 정점 부근부터 내부 콘텐츠 순차 등장
                    kStage1 = startK1 + (1f - startK1) * menuStageRamp(dtMs, 420f, 230f)
                    kStage2 = startK2 + (1f - startK2) * menuStageRamp(dtMs, 515f, 230f)
                    kStage3 = startK3 + (1f - startK3) * menuStageRamp(dtMs, 610f, 240f)

                    if (dtMs >= totalRiseMs) {
                        liftFullscreen = 1f
                        liftBuilder = 1f
                        liftReservation = 1f
                        liftTheme = 1f
                        liftOptions = 1f
                        kStage1 = 1f
                        kStage2 = 1f
                        kStage3 = 1f
                        phase = MenuClothPhase.OPEN
                        finished = true
                    }
                }
                if (finished) break
            }
        } else {
            if (phase == MenuClothPhase.CLOSED) return@LaunchedEffect
            phase = MenuClothPhase.DROPPING
            val startFs = liftFullscreen
            val startBld = liftBuilder
            val startRes = liftReservation
            val startThm = liftTheme
            val startOpt = liftOptions
            val startK1 = kStage1
            val startK2 = kStage2
            val startK3 = kStage3

            // 중간 취소 시 이미 콘텐츠가 보이지 않으면 대기 없이 즉시 멤브레인 하강 시작
            val maxStartK = max(startK1, max(startK2, startK3))
            val dropLeadMs = if (maxStartK > 0.05f) 140f else 0f
            val cardDropDur = ClothMotion.CARD_DROP_MS // 500ms
            val totalDropMs = dropLeadMs + cardDropDur
            var firstFrameNs = 0L

            while (true) {
                var finished = false
                withFrameNanos { frameNs ->
                    if (firstFrameNs == 0L) firstFrameNs = frameNs
                    val dtMs = ((frameNs - firstFrameNs) / 1_000_000.0).toFloat()

                    // 1단계(역순): 하단 옵션 카드 -> 테마 -> 상단 바로가기/전체화면 아이콘 순으로 먼저 퇴장
                    kStage3 = startK3 * (1f - menuStageRamp(dtMs, 0f, 160f))
                    kStage2 = startK2 * (1f - menuStageRamp(dtMs, 45f, 160f))
                    kStage1 = startK1 * (1f - menuStageRamp(dtMs, 90f, 160f))

                    // 2단계(역순): 천 멤브레인이 코사인 곡선(0.5 + 0.5*cos(pi*p))으로 평면에 완전히 가라앉음
                    liftOptions = startOpt * menuClothCosineDrop(dtMs, dropLeadMs, cardDropDur)
                    liftTheme = startThm * menuClothCosineDrop(dtMs, dropLeadMs + 24f, 470f)
                    liftReservation = startRes * menuClothCosineDrop(dtMs, dropLeadMs + 48f, 450f)
                    liftBuilder = startBld * menuClothCosineDrop(dtMs, dropLeadMs + 72f, 428f)
                    liftFullscreen = startFs * menuClothCosineDrop(dtMs, dropLeadMs + 90f, 400f)

                    if (dtMs >= totalDropMs) {
                        liftFullscreen = 0f
                        liftBuilder = 0f
                        liftReservation = 0f
                        liftTheme = 0f
                        liftOptions = 0f
                        kStage1 = 0f
                        kStage2 = 0f
                        kStage3 = 0f
                        phase = MenuClothPhase.CLOSED
                        finished = true
                    }
                }
                if (finished) break
            }
        }
    }

    val isMenuMounted = phase != MenuClothPhase.CLOSED
    val isTransitioning = phase == MenuClothPhase.RISING || phase == MenuClothPhase.DROPPING
    val interactiveEnabled = state.isMenuOpen
    val pillTargetLift = 0.78f
    val drawerCardTargetLift = ClothTier.LIFT_CARD
    val fullscreenTargetLift = if (state.isFullscreen) 0.56f else pillTargetLift

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start
    ) {
        // 1. 상단 원형 버튼 행: ☰/✕ + 메뉴 오픈 시 ClothLift로 솟아오르는 전체화면(⤢) 버튼
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            CsatGlassCircleButton(
                palette = palette,
                sizeDp = metrics.topCircleBtnDp,
                tier = CsatGlassTier.STAGE_PILL,
                onClick = onToggleMenu,
                modifier = Modifier.testTag("csat_menu_toggle_btn")
            ) {
                CsatHamburgerOrCloseIcon(
                    isOpen = state.isMenuOpen,
                    color = palette.btnInk,
                    sizeDp = if (metrics.isWide) 17.dp else 16.dp
                )
            }

            if (isMenuMounted) {
                CsatGlassCircleButton(
                    palette = palette,
                    sizeDp = metrics.fullscreenBtnDp,
                    tier = if (state.isFullscreen) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.STAGE_PILL,
                    enabled = interactiveEnabled,
                    onClick = onToggleFullscreen,
                    clothId = "csat_menu_fullscreen_cloth",
                    liftOverride = fullscreenTargetLift * liftFullscreen,
                    surfaceAlpha = clothSurfaceMaterialize(liftFullscreen),
                    directLift = true,
                    isLiftAnimating = isTransitioning,
                    modifier = Modifier.testTag("csat_fullscreen_btn")
                ) {
                    Box(modifier = Modifier.graphicsLayer { alpha = kStage1 }) {
                        CsatFullscreenArrowsIcon(
                            isFullscreen = state.isFullscreen,
                            color = if (state.isFullscreen) palette.controlActiveInk else palette.btnInk,
                            sizeDp = if (metrics.isWide) 15.dp else 14.dp
                        )
                    }
                }
            }
        }

        // 2. 핵심 바로가기(예약, 영역 · 타종 선택 구성) + 화면 설정 ClothLift 플로팅 카드 스택
        if (isMenuMounted) {
            // 스톱워치 모드에서는 '타종 선택' 버튼이 없으므로 예약 알약이 첫 번째 들림·등장 슬롯을 자연스럽게 이어받음
            val reservationLift = if (state.isStopwatchMode) liftBuilder else liftReservation
            val reservationContentK = if (state.isStopwatchMode) kStage1 else kStage2
            // ClothLift 최대 그림자 도달 범위(MAX_REF_DP=120dp 기준 하단·우측 ~72dp, 좌측 에이프런 ~32dp)를
            // verticalScroll 클리핑 영역 내부에 충분히 확보하고, unbounded 폭으로 카드 폭 축소를 방지합니다.
            val apronMarginStart = 32.dp

            Column(
                modifier = Modifier
                    .offset(x = -apronMarginStart)
                    .padding(top = 2.dp)
                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                    .heightIn(max = maxDrawerH)
                    .verticalScroll(rememberScrollState())
                    .padding(start = apronMarginStart, top = 14.dp, bottom = 76.dp, end = 76.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // [섹션 1] 핵심 바로가기 (타종 선택 + 예약)
                Text(
                    text = tr("바로가기", "Quick Shortcuts"),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollMuted,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .graphicsLayer { alpha = kStage1 }
                )

                // 타종 선택 바로가기 알약 버튼 (타종 모드에서 표시)
                if (!state.isStopwatchMode) {
                    val selectedCount = state.customConfig.selectedIds.size
                    CsatGlassSurface(
                        palette = palette,
                        tier = CsatGlassTier.STAGE_PILL,
                        cornerRadius = 999.dp,
                        clothId = "csat_menu_builder_cloth",
                        liftOverride = pillTargetLift * liftBuilder,
                        surfaceAlpha = clothSurfaceMaterialize(liftBuilder),
                        directLift = true,
                        isLiftAnimating = isTransitioning,
                        modifier = Modifier
                            .width(drawerCardW)
                            .clickable(enabled = interactiveEnabled, onClick = onOpenBuilder)
                            .testTag("csat_menu_builder_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = kStage1 }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = tr("타종 선택", "Bell Selection"),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.tollInk
                                )
                                Text(
                                    text = if (isKo) {
                                        "응시 조합 · 진행 타종 단계 · 시간 간격 설정 (${selectedCount}개 선택됨)"
                                    } else {
                                        "Configure exam sections, steps & intervals ($selectedCount selected)"
                                    },
                                    fontSize = 10.sp,
                                    color = palette.tollMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            CsatChevronIcon(
                                direction = ChevronDir.RIGHT,
                                color = palette.tollInk2,
                                sizeDp = 12.dp
                            )
                        }
                    }
                }

                // 예약 화면 이동 알약 버튼
                CsatGlassSurface(
                    palette = palette,
                    tier = CsatGlassTier.STAGE_PILL,
                    cornerRadius = 999.dp,
                    clothId = "csat_menu_reservation_cloth",
                    liftOverride = pillTargetLift * reservationLift,
                    surfaceAlpha = clothSurfaceMaterialize(reservationLift),
                    directLift = true,
                    isLiftAnimating = isTransitioning,
                    modifier = Modifier
                        .width(drawerCardW)
                        .clickable(enabled = interactiveEnabled, onClick = onOpenReservation)
                        .testTag("csat_menu_reservation_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = reservationContentK }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = tr("예약", "Schedule"),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.tollInk
                            )
                            Text(
                                text = tr("타종 · 알람 자동 시작 예약 관리", "Manage scheduled bell & alarm triggers"),
                                fontSize = 10.sp,
                                color = palette.tollMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        CsatChevronIcon(
                            direction = ChevronDir.RIGHT,
                            color = palette.tollInk2,
                            sizeDp = 12.dp
                        )
                    }
                }

                // 타종 테마 4종 선택 알약 (자동 / 라이트 / 다크 / 세피아)
                CsatGlassSurface(
                    palette = palette,
                    tier = CsatGlassTier.STAGE_PILL,
                    cornerRadius = 999.dp,
                    clothId = "csat_menu_theme_cloth",
                    liftOverride = pillTargetLift * liftTheme,
                    surfaceAlpha = clothSurfaceMaterialize(liftTheme),
                    directLift = true,
                    isLiftAnimating = isTransitioning,
                    modifier = Modifier.width(drawerCardW)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = kStage2 }
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf(
                            CsatThemePref.AUTO to tr("자동", "Auto"),
                            CsatThemePref.LIGHT to tr("라이트", "Light"),
                            CsatThemePref.DARK to tr("다크", "Dark"),
                            CsatThemePref.SEPIA to tr("세피아", "Sepia")
                        ).forEach { (pref, label) ->
                            val selected = state.themePref == pref
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) palette.controlActiveBg else Color.Transparent)
                                    .clickable(enabled = interactiveEnabled) { onSelectTheme(pref) }
                                    .padding(vertical = 8.dp)
                                    .testTag("csat_theme_${pref.key}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) palette.controlActiveInk else palette.tollInk
                                )
                            }
                        }
                    }
                }

                // 화면 켜짐 유지 · 블러 애니메이션 · 시계 바늘 조작 안내 카드
                CsatGlassSurface(
                    palette = palette,
                    tier = CsatGlassTier.DRAWER_CARD,
                    cornerRadius = 20.dp,
                    clothId = "csat_menu_options_cloth",
                    liftOverride = drawerCardTargetLift * liftOptions,
                    surfaceAlpha = clothSurfaceMaterialize(liftOptions),
                    directLift = true,
                    isLiftAnimating = isTransitioning,
                    modifier = Modifier.width(drawerCardW)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = kStage3 }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("시침·분침·초침 길게 눌러 회전 가능", "Long-press clock hands to drag and seek time"),
                            fontSize = 10.sp,
                            color = palette.tollMuted
                        )
                        DrawerCheckOptionRow(
                            title = tr("화면 켜짐 유지", "Keep Screen On"),
                            subtitle = tr("타종 및 대기 중 기기 화면 자동 꺼짐 방지", "Prevent screen sleep while bell timer is active or waiting"),
                            checked = state.keepScreenOn,
                            onCheckedChange = { if (interactiveEnabled) onToggleKeepScreenOn(it) },
                            palette = palette
                        )
                        DrawerCheckOptionRow(
                            title = tr("본령 종료 전 블러 애니메이션", "Pre-End Blur Animation (Main)"),
                            subtitle = tr("종료 10분~1분 전 +10%, 1분~10초 전 +40%, 10초~0초 +90% 연속 강화 후 타종 시 완화", "Gradually increases glow +10% (10m–1m), +40% (1m–10s), +90% (10s–0s) before bell"),
                            checked = state.mainBellBlurAnim,
                            onCheckedChange = { if (interactiveEnabled) onToggleMainBlur(it) },
                            palette = palette
                        )
                        DrawerCheckOptionRow(
                            title = tr("준비령 종료 전 블러 애니메이션", "Pre-Start Blur Animation (Prep)"),
                            subtitle = tr("본령 시작 1분~10초 전 +10%, 10초~0초 +40% 연속 강화 후 타종 시 완화", "Gradually increases glow +10% (1m–10s) and +40% (10s–0s) before main bell"),
                            checked = state.prepBellBlurAnim,
                            onCheckedChange = { if (interactiveEnabled) onTogglePrepBlur(it) },
                            palette = palette
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerCheckOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: CsatVisualPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tollInk
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                lineHeight = 13.5.sp,
                color = palette.tollMuted
            )
        }
        CsatGlassCheckbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            palette = palette,
            sizeDp = 17.dp
        )
    }
}

/**
 * 타종 모드 실행 중 하단 PAUSE / CANCEL 개별 버튼 폭 및 전체 가로 구간(PAUSE 왼쪽 끝 ~ CANCEL 오른쪽 끝) 계산.
 */
fun csatPauseCancelRunBtnWidthDp(formFactor: CsatFormFactor): Dp = when (formFactor) {
    CsatFormFactor.TABLET_WIDE, CsatFormFactor.FOLDABLE_INNER -> 136.dp
    CsatFormFactor.COMPACT_PHONE -> 124.dp
    CsatFormFactor.NARROW_PHONE -> 114.dp
}

fun csatPauseCancelSpanWidthDp(formFactor: CsatFormFactor): Dp =
    csatPauseCancelRunBtnWidthDp(formFactor) * 2 + 10.dp

/**
 * 하단 중앙 START / PAUSE / CANCEL 독 + 실행 중 보조 원형 컨트롤
 * - 좁은 스마트폰/커버 화면(useTopArcRunAux): 보조 버튼 3개를 PAUSE/CANCEL 상단 1행에 배치 (HTML 358px/44:100 규칙)
 * - 일반 스마트폰 · 폴더블 · 태블릿: Replay 상단 중앙 + Prev/Next 좌우 배치
 */
@Composable
fun CsatBottomDock(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    onStart: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onCancel: () -> Unit,
    onRecordSplit: () -> Unit = {},
    onPrevBell: () -> Unit,
    onReplayBell: () -> Unit,
    onNextBell: () -> Unit,
    onClearSchedule: () -> Unit,
    onResetTempStart: () -> Unit,
    stopwatchPlanLabel: String = "",
    onFinishStopwatchRecord: (() -> Unit)? = null,
    onPauseCancelRowPositioned: ((LayoutCoordinates) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isKo = isKoreanLocale()
    val isRunning = state.phase == CsatTimerPhase.RISE || state.phase == CsatTimerPhase.HOLD
    val canPrev = state.currentStepIndex > 0
    val canNext = state.currentStepIndex < state.activePreset.steps.lastIndex
    val runBtnWidth = csatPauseCancelRunBtnWidthDp(metrics.formFactor)
    val runBtnHeight = if (metrics.isWide) 46.dp else 44.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 상태 배지 행 (.dock-status-badges: height 24dp 알약 + 밑줄 버튼)
        val hasTempStart = state.startFromRowIndex != null || state.isTemporaryStartPoint
        val showBellAux = !state.isStopwatchMode && isRunning && state.isRunAuxVisible
        if (state.isStopwatchMode && stopwatchPlanLabel.isNotBlank()) {
            Row(
                modifier = Modifier
                    .heightIn(min = 24.dp)
                    .csatLiquidGlass(palette, CsatGlassTier.STAGE_PILL, cornerRadius = 999.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stopwatchPlanLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (state.isStopwatchMode && isRunning && state.isPaused && state.elapsedSec >= 1.0 && onFinishStopwatchRecord != null) {
            CsatGlassPillButton(
                palette = palette,
                tier = CsatGlassTier.STAGE_PILL,
                contentPadding = PaddingValues(horizontal = 16.dp),
                onClick = onFinishStopwatchRecord,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("finish_stopwatch_record_btn")
            ) {
                Text(
                    text = tr("학습 종료 · 기록 저장", "Save Study Record"),
                    fontFamily = CsatMontserrat,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.btnInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        if (!state.isStopwatchMode && (state.scheduledStartActive || hasTempStart)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.scheduledStartActive) {
                    Row(
                        modifier = Modifier
                            .height(24.dp)
                            .csatLiquidGlass(palette, CsatGlassTier.STAGE_PILL, cornerRadius = 999.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "${tr("예약", "Sched")} ${formatKoreanAmPmFull(state.scheduledStartHm, isKo)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollInk
                        )
                        Text(
                            text = tr("해제", "Clear"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.tollInk,
                            modifier = Modifier.clickable(onClick = onClearSchedule)
                        )
                    }
                }
                if (hasTempStart) {
                    Row(
                        modifier = Modifier
                            .height(24.dp)
                            .csatLiquidGlass(palette, CsatGlassTier.STAGE_PILL, cornerRadius = 999.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = tr("임시 시작 지점", "Temp Start"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollInk
                        )
                        Text(
                            text = tr("복귀", "Reset"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.tollInk,
                            modifier = Modifier.clickable(onClick = onResetTempStart)
                        )
                    }
                }
            }
        }

        // 실행 중 보조 원형 버튼 (상단 행: useTopArcRunAux 시 3개 모두 상단, 그 외 Replay만 상단 중앙)
        AnimatedVisibility(
            visible = showBellAux,
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.86f)
        ) {
            if (metrics.useTopArcRunAux) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CsatGlassCircleButton(
                        palette = palette,
                        sizeDp = 38.dp,
                        tier = CsatGlassTier.STAGE_PILL,
                        enabled = canPrev,
                        onClick = onPrevBell,
                        modifier = Modifier.testTag("csat_aux_prev_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = tr("이전 타종 단계로 이동", "Previous bell stage"),
                            tint = palette.btnInk.copy(alpha = if (canPrev) 1f else 0.36f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    CsatGlassCircleButton(
                        palette = palette,
                        sizeDp = 38.dp,
                        tier = CsatGlassTier.STAGE_PILL,
                        onClick = onReplayBell,
                        modifier = Modifier.testTag("csat_aux_replay_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = tr("방금 울린 타종 다시 재생", "Replay last bell"),
                            tint = palette.btnInk,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    CsatGlassCircleButton(
                        palette = palette,
                        sizeDp = 38.dp,
                        tier = CsatGlassTier.STAGE_PILL,
                        enabled = canNext,
                        onClick = onNextBell,
                        modifier = Modifier.testTag("csat_aux_next_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = tr("다음 타종 단계로 이동", "Next bell stage"),
                            tint = palette.btnInk.copy(alpha = if (canNext) 1f else 0.36f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                CsatGlassCircleButton(
                    palette = palette,
                    sizeDp = 40.dp,
                    tier = CsatGlassTier.STAGE_PILL,
                    onClick = onReplayBell,
                    modifier = Modifier.testTag("csat_aux_replay_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = tr("방금 울린 타종 다시 재생", "Replay last bell"),
                        tint = palette.btnInk,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // 메인 액션 버튼 행 (타종 모드는 좌우 대칭 52dp 슬롯으로 중앙 흔들림 차단, 스톱워치 모드는 최대 폭 확보)
        val showSideAuxSlots = !metrics.useTopArcRunAux && !state.isStopwatchMode
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (showSideAuxSlots) {
                Box(
                    modifier = Modifier.width(52.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showBellAux,
                        enter = fadeIn() + scaleIn(initialScale = 0.86f),
                        exit = fadeOut() + scaleOut(targetScale = 0.86f)
                    ) {
                        CsatGlassCircleButton(
                            palette = palette,
                            sizeDp = 40.dp,
                            tier = CsatGlassTier.STAGE_PILL,
                            enabled = canPrev,
                            onClick = onPrevBell,
                            modifier = Modifier.testTag("csat_aux_prev_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = tr("이전 타종 단계로 이동", "Previous bell stage"),
                                tint = palette.btnInk.copy(alpha = if (canPrev) 1f else 0.36f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (!isRunning) {
                CsatGlassPillButton(
                    palette = palette,
                    tier = CsatGlassTier.STAGE_PILL,
                    contentPadding = PaddingValues(0.dp),
                    onClick = onStart,
                    modifier = Modifier
                        .width(154.dp)
                        .height(46.dp)
                        .testTag("csat_start_btn")
                ) {
                    Text(
                        text = "START",
                        fontFamily = CsatMontserrat,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.8.sp,
                        color = palette.btnInk
                    )
                }
            } else if (state.isStopwatchMode) {
                val isThreeBtn = state.isPaused
                val gapDp = if (isThreeBtn && !metrics.isWide) 8.dp else 10.dp
                val desiredBtnWidth = if (isThreeBtn) {
                    when (metrics.formFactor) {
                        CsatFormFactor.TABLET_WIDE, CsatFormFactor.FOLDABLE_INNER -> 124.dp
                        CsatFormFactor.COMPACT_PHONE -> 108.dp
                        CsatFormFactor.NARROW_PHONE -> 96.dp
                    }
                } else {
                    runBtnWidth
                }
                val btnFontSize = if (isThreeBtn && !metrics.isWide) 11.5.sp else 12.5.sp
                val splitLetterSpacing = if (isThreeBtn && !metrics.isWide) 0.4.sp else 0.9.sp
                val stdLetterSpacing = if (isThreeBtn && !metrics.isWide) 1.1.sp else 1.6.sp

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val count = if (isThreeBtn) 3 else 2
                    val maxRowWidth = (desiredBtnWidth * count + gapDp * (count - 1)).coerceAtMost(maxWidth)
                    Row(
                        modifier = Modifier.width(maxRowWidth),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(gapDp)
                    ) {
                        if (!state.isPaused) {
                            // 실행 중: [Split times] [PAUSE] (Pause 버튼 왼쪽에 Split times)
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.STAGE_PILL,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                onClick = onRecordSplit,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(runBtnHeight)
                                    .testTag("csat_split_times_btn")
                            ) {
                                Text(
                                    text = "Split times",
                                    fontFamily = CsatMontserrat,
                                    fontSize = btnFontSize,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = splitLetterSpacing,
                                    color = palette.btnInk,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.STAGE_PILL,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                onClick = onTogglePauseResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(runBtnHeight)
                                    .testTag("csat_pause_btn")
                            ) {
                                Text(
                                    text = "PAUSE",
                                    fontFamily = CsatMontserrat,
                                    fontSize = btnFontSize,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = stdLetterSpacing,
                                    color = palette.btnInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            // 일시정지 중: [RESUME] [Split times] [CANCEL] (Resume과 Cancel 사이에 Split times)
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.STAGE_PILL,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                onClick = onTogglePauseResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(runBtnHeight)
                                    .testTag("csat_pause_btn")
                            ) {
                                Text(
                                    text = "RESUME",
                                    fontFamily = CsatMontserrat,
                                    fontSize = btnFontSize,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = stdLetterSpacing,
                                    color = palette.btnInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.STAGE_PILL,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                onClick = onRecordSplit,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(runBtnHeight)
                                    .testTag("csat_split_times_btn")
                            ) {
                                Text(
                                    text = "Split times",
                                    fontFamily = CsatMontserrat,
                                    fontSize = btnFontSize,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = splitLetterSpacing,
                                    color = palette.btnInk,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.STAGE_PILL,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                onClick = onCancel,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(runBtnHeight)
                                    .testTag("csat_cancel_btn")
                            ) {
                                Text(
                                    text = "CANCEL",
                                    fontFamily = CsatMontserrat,
                                    fontSize = btnFontSize,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = stdLetterSpacing,
                                    color = palette.btnInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        onPauseCancelRowPositioned?.invoke(coords)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.STAGE_PILL,
                        contentPadding = PaddingValues(0.dp),
                        onClick = onTogglePauseResume,
                        modifier = Modifier
                            .width(runBtnWidth)
                            .height(runBtnHeight)
                            .testTag("csat_pause_btn")
                    ) {
                        Text(
                            text = when {
                                state.isFinished -> "DONE"
                                state.isPaused -> "RESUME"
                                else -> "PAUSE"
                            },
                            fontFamily = CsatMontserrat,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.8.sp,
                            color = palette.btnInk
                        )
                    }

                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.STAGE_PILL,
                        contentPadding = PaddingValues(0.dp),
                        onClick = onCancel,
                        modifier = Modifier
                            .width(runBtnWidth)
                            .height(runBtnHeight)
                            .testTag("csat_cancel_btn")
                    ) {
                        Text(
                            text = "CANCEL",
                            fontFamily = CsatMontserrat,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.8.sp,
                            color = palette.btnInk
                        )
                    }
                }
            }

            if (showSideAuxSlots) {
                Box(
                    modifier = Modifier.width(52.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showBellAux,
                        enter = fadeIn() + scaleIn(initialScale = 0.86f),
                        exit = fadeOut() + scaleOut(targetScale = 0.86f)
                    ) {
                        CsatGlassCircleButton(
                            palette = palette,
                            sizeDp = 40.dp,
                            tier = CsatGlassTier.STAGE_PILL,
                            enabled = canNext,
                            onClick = onNextBell,
                            modifier = Modifier.testTag("csat_aux_next_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = tr("다음 타종 단계로 이동", "Next bell stage"),
                                tint = palette.btnInk.copy(alpha = if (canNext) 1f else 0.36f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 좌측 하단 재생 설정 원형 아이콘 버튼 및 비차단 플로팅 팝업 (#playbackSettingsPanel · 시험장 모드)
 */
@Composable
fun CsatBottomLeftPlaybackButton(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    onToggleOpen: () -> Unit,
    onClose: () -> Unit,
    onToggleExamHallEnabled: (Boolean) -> Unit,
    onClickExamHallPlayAction: () -> Unit,
    onSelectSeat: (col: Int, row: Int) -> Unit,
    onNoiseVolumeChange: (Int) -> Unit,
    onStudentCountChange: (Int) -> Unit,
    onSkillMeanChange: (Float) -> Unit,
    onSkillStdChange: (Float) -> Unit,
    onStandaloneSpeedChange: (Int) -> Unit,
    onToggleAmbientAir: (Boolean) -> Unit,
    onReseedSchedule: () -> Unit,
    onTestSound: () -> Unit,
    maxPopupHeightDp: Dp? = null,
    modifier: Modifier = Modifier
) {
    val isRunningMain = state.phase == CsatTimerPhase.RISE || state.phase == CsatTimerPhase.HOLD
    val isNoisePlaying = state.examHallRuntime.standaloneRunning || (
        isRunningMain &&
            state.examHallSettings.enabled &&
            !state.isPaused &&
            !state.isDraggingHand &&
            !state.isFinished &&
            (state.examHallRuntime.syncPhase == CsatExamHallSyncPhase.MAIN ||
                state.examHallRuntime.syncPhase == CsatExamHallSyncPhase.PREPARE)
        )
    val isBtnHighlighted = state.isPlaybackSettingsOpen || isNoisePlaying

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(
            visible = state.isPlaybackSettingsOpen,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            CsatExamHallPlaybackPopupCard(
                state = state,
                palette = palette,
                metrics = metrics,
                onClose = onClose,
                onToggleExamHallEnabled = onToggleExamHallEnabled,
                onClickExamHallPlayAction = onClickExamHallPlayAction,
                onSelectSeat = onSelectSeat,
                onNoiseVolumeChange = onNoiseVolumeChange,
                onStudentCountChange = onStudentCountChange,
                onSkillMeanChange = onSkillMeanChange,
                onSkillStdChange = onSkillStdChange,
                onStandaloneSpeedChange = onStandaloneSpeedChange,
                onToggleAmbientAir = onToggleAmbientAir,
                onReseedSchedule = onReseedSchedule,
                onTestSound = onTestSound,
                maxPopupHeightOverride = maxPopupHeightDp
            )
        }

        CsatGlassCircleButton(
            palette = palette,
            sizeDp = metrics.playbackBtnDp,
            tier = if (isBtnHighlighted) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.STAGE_PILL,
            clothId = "csat_playback_settings_btn",
            onClick = onToggleOpen,
            modifier = Modifier
                .testTag("csat_playback_settings_btn")
        ) {
            CsatSlidersIcon(
                color = if (isBtnHighlighted) palette.controlActiveInk else palette.btnInk,
                sizeDp = if (metrics.isWide) 18.dp else 17.dp
            )
        }
    }
}

fun formatKoreanAmPmFull(timeStr: String, isKorean: Boolean = AppLocale.isSystemKorean()): String {
    val parts = timeStr.split(":")
    val h24 = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 5
    val s = parts.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val ampm = AppLocale.formatAmPm(h24 >= 12, isKorean)
    val h12 = when {
        h24 == 0 -> 12
        h24 > 12 -> h24 - 12
        else -> h24
    }
    return if (isKorean) {
        String.format("%s %d:%02d:%02d", ampm, h12, m, s)
    } else {
        String.format("%d:%02d:%02d %s", h12, m, s, ampm)
    }
}

@Composable
fun CsatGlassTimePickerDialog(
    title: String,
    initialTimeStr: String,
    includeSeconds: Boolean,
    palette: CsatVisualPalette,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val parts = initialTimeStr.split(":")
    val initH24 = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    var isPm by remember { mutableStateOf(initH24 >= 12) }
    var hour12 by remember {
        mutableIntStateOf(
            when {
                initH24 == 0 -> 12
                initH24 > 12 -> initH24 - 12
                else -> initH24
            }
        )
    }
    var minute by remember { mutableIntStateOf(parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0) }
    var second by remember { mutableIntStateOf(parts.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0) }

    Dialog(onDismissRequest = onDismiss) {
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_SHELL,
            cornerRadius = 22.dp,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollInk
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(false to tr("오전", "AM"), true to tr("오후", "PM")).forEach { (pm, label) ->
                        val active = isPm == pm
                        CsatGlassPillButton(
                            palette = palette,
                            tier = if (active) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.MODAL_CONTROL,
                            contentPadding = PaddingValues(vertical = 8.dp),
                            onClick = { isPm = pm },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) palette.controlActiveInk else palette.tollInk
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TimeSpinnerColumn(
                        label = tr("시", "Hr"),
                        valueText = String.format("%02d", hour12),
                        palette = palette,
                        onUp = { hour12 = if (hour12 >= 12) 1 else hour12 + 1 },
                        onDown = { hour12 = if (hour12 <= 1) 12 else hour12 - 1 },
                        modifier = Modifier.weight(1f)
                    )
                    TimeSpinnerColumn(
                        label = tr("분", "Min"),
                        valueText = String.format("%02d", minute),
                        palette = palette,
                        onUp = { minute = (minute + 1) % 60 },
                        onDown = { minute = (minute + 59) % 60 },
                        modifier = Modifier.weight(1f)
                    )
                    if (includeSeconds) {
                        TimeSpinnerColumn(
                            label = tr("초", "Sec"),
                            valueText = String.format("%02d", second),
                            palette = palette,
                            onUp = { second = (second + 1) % 60 },
                            onDown = { second = (second + 59) % 60 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_CONTROL,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                        onClick = onDismiss
                    ) {
                        Text(tr("취소", "Cancel"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.tollInk)
                    }
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_ACTIVE,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                        onClick = {
                            val h24 = when {
                                !isPm && hour12 == 12 -> 0
                                isPm && hour12 == 12 -> 12
                                isPm -> hour12 + 12
                                else -> hour12
                            }
                            val result = if (includeSeconds) {
                                String.format("%02d:%02d:%02d", h24, minute, second)
                            } else {
                                String.format("%02d:%02d", h24, minute)
                            }
                            onConfirm(result)
                        }
                    ) {
                        Text(tr("적용", "Apply"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.controlActiveInk)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeSpinnerColumn(
    label: String,
    valueText: String,
    palette: CsatVisualPalette,
    onUp: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .csatLiquidGlass(palette, CsatGlassTier.MODAL_NESTED, cornerRadius = 16.dp)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.tollMuted)
        CsatGlassCircleButton(
            palette = palette,
            sizeDp = 32.dp,
            tier = CsatGlassTier.MODAL_CONTROL,
            onClick = onUp
        ) {
            CsatChevronIcon(direction = ChevronDir.UP, color = palette.tollInk, sizeDp = 11.dp)
        }
        Text(
            text = valueText,
            fontFamily = CsatOutfit,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = palette.tollInk
        )
        CsatGlassCircleButton(
            palette = palette,
            sizeDp = 32.dp,
            tier = CsatGlassTier.MODAL_CONTROL,
            onClick = onDown
        ) {
            CsatChevronIcon(direction = ChevronDir.DOWN, color = palette.tollInk, sizeDp = 11.dp)
        }
    }
}

@Composable
fun CsatGlassTextInputDialog(
    title: String,
    placeholder: String,
    initialText: String = "",
    confirmLabel: String? = null,
    palette: CsatVisualPalette,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val resolvedConfirmLabel = confirmLabel ?: tr("확인", "OK")
    var text by remember { mutableStateOf(initialText) }
    Dialog(onDismissRequest = onDismiss) {
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_SHELL,
            cornerRadius = 22.dp,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.tollInk
                )
                CsatGlassPillTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = placeholder,
                    palette = palette,
                    heightDp = 38.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_CONTROL,
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp),
                        onClick = onDismiss
                    ) {
                        Text(tr("취소", "Cancel"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.tollInk)
                    }
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_ACTIVE,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        onClick = { onConfirm(text) }
                    ) {
                        Text(resolvedConfirmLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.controlActiveInk)
                    }
                }
            }
        }
    }
}
