package com.example.ui.screens.timer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.billing.PremiumBillingManager
import com.example.billing.PremiumFeatureArea
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 좌측 하단 '재생 설정' 플로팅 팝업 본문 UI (시험장 모드 · 4×7 자리 선택 · 음량/인원/실력/배속 슬라이더 · 분당 소리 밀도 차트)
 */
@Composable
fun CsatExamHallPlaybackPopupCard(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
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
    maxPopupHeightOverride: Dp? = null,
    modifier: Modifier = Modifier
) {
    val popupWidth: Dp = (metrics.maxWidthDp - if (metrics.isWide) 36.dp else 24.dp).coerceIn(264.dp, 352.dp)
    val defaultMaxPopupHeight: Dp = (metrics.maxHeightDp - if (metrics.isWide) 136.dp else 240.dp).coerceIn(200.dp, 548.dp)
    val maxPopupHeight: Dp = maxPopupHeightOverride ?: defaultMaxPopupHeight
    val scrollState = rememberScrollState()

    val ehSettings = state.examHallSettings
    val ehRuntime = state.examHallRuntime
    val ehSchedule = state.examHallSchedule
    val subjMeta = CsatExamHallSimulation.SUBJECTS[ehRuntime.subjectKey]
        ?: CsatExamHallSimulation.SUBJECTS.getValue("kor")

    val isRunningMain = state.phase == CsatTimerPhase.RISE || state.phase == CsatTimerPhase.HOLD
    val isPausedOrDone = state.isPaused || state.isFinished

    val isKo = isKoreanLocale()
    val modeSubtitle: String? = remember(
        isKo,
        isRunningMain,
        isPausedOrDone,
        ehSettings.enabled,
        ehSettings.standaloneSpeed,
        ehRuntime.syncPhase,
        ehRuntime.syncElapsedSec,
        ehRuntime.prepareWindowStartSec,
        ehRuntime.prepareWindowEndSec,
        ehRuntime.standaloneRunning
    ) {
        if (isKo) {
            when {
                isRunningMain -> when {
                    !ehSettings.enabled -> "켜면 진행 중인 타이머에 연동됩니다"
                    isPausedOrDone -> "타이머 일시정지됨"
                    ehRuntime.syncPhase == CsatExamHallSyncPhase.PREPARE -> when {
                        ehRuntime.syncElapsedSec < ehRuntime.prepareWindowStartSec -> "준비령 대기 중"
                        ehRuntime.syncElapsedSec <= ehRuntime.prepareWindowEndSec -> "시험지 넘김 재생 중"
                        else -> "정숙 유지"
                    }
                    ehRuntime.syncPhase == CsatExamHallSyncPhase.MAIN -> "타이머 연동 중"
                    else -> "정숙 구간"
                }
                ehRuntime.standaloneRunning -> "미리 듣기 중 · ${ehSettings.standaloneSpeed}×"
                else -> null
            }
        } else {
            when {
                isRunningMain -> when {
                    !ehSettings.enabled -> "Enable to sync with the active timer"
                    isPausedOrDone -> "Timer paused"
                    ehRuntime.syncPhase == CsatExamHallSyncPhase.PREPARE -> when {
                        ehRuntime.syncElapsedSec < ehRuntime.prepareWindowStartSec -> "Waiting for prep bell"
                        ehRuntime.syncElapsedSec <= ehRuntime.prepareWindowEndSec -> "Playing page rustle"
                        else -> "Quiet until start"
                    }
                    ehRuntime.syncPhase == CsatExamHallSyncPhase.MAIN -> "Timer synced"
                    else -> "Quiet interval"
                }
                ehRuntime.standaloneRunning -> "Previewing · ${ehSettings.standaloneSpeed}×"
                else -> null
            }
        }
    }

    val activeElapsedClockSec: Double? = when {
        ehRuntime.standaloneRunning -> ehRuntime.standaloneElapsedSec
        isRunningMain && ehSettings.enabled &&
            (ehRuntime.syncPhase == CsatExamHallSyncPhase.MAIN || ehRuntime.syncPhase == CsatExamHallSyncPhase.PREPARE) ->
            ehRuntime.syncElapsedSec
        else -> null
    }

    val playBtnLabel = if (isRunningMain) {
        if (ehSettings.enabled) tr("연동 중", "Synced") else tr("연동 켜기", "Sync On")
    } else {
        if (ehRuntime.standaloneRunning) tr("정지", "Stop") else tr("미리 듣기", "Preview")
    }
    val playBtnActive = if (isRunningMain) ehSettings.enabled else ehRuntime.standaloneRunning

    val seatMetaText = ehRuntime.lastSeatFeedback?.let { fb ->
        "${(fb.seatIndex % 4) + 1}-${(fb.seatIndex / 4) + 1} · ${fb.label}"
    } ?: if (isKo) {
        "내 자리 ${ehSettings.mySeatCol + 1}-${ehSettings.mySeatRow + 1}"
    } else {
        "My seat ${ehSettings.mySeatCol + 1}-${ehSettings.mySeatRow + 1}"
    }

    CsatGlassSurface(
        palette = palette,
        tier = CsatGlassTier.MODAL_SHELL,
        cornerRadius = 22.dp,
        modifier = modifier
            .width(popupWidth)
            .heightIn(max = maxPopupHeight)
            .testTag("csat_playback_popup")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // .ps-head
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("재생 설정", "Playback Settings"),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = palette.tollInk
                )
                CsatGlassCircleButton(
                    palette = palette,
                    sizeDp = 28.dp,
                    tier = CsatGlassTier.MODAL_CONTROL,
                    onClick = onClose,
                    modifier = Modifier.testTag("csat_playback_close_btn")
                ) {
                    CsatHamburgerOrCloseIcon(isOpen = true, color = palette.controlInk, sizeDp = 12.dp)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.divider)
            )

            // .ps-body 스크롤 컨테이너 + 미세 우측 스크롤바 표시
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .drawPopupScrollbar(scrollState, palette)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. 시험장 모드 마스터 토글 + 현재 타이머 과목 자동 적용 + 단독 재생 바
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Checkbox,
                                    onClick = {
                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                            onToggleExamHallEnabled(!ehSettings.enabled)
                                        }
                                    }
                                )
                                .padding(vertical = 2.dp)
                                .testTag("eh_enabled_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tr("시험장 모드", "Exam Room Mode"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    color = palette.tollInk
                                )
                                if (modeSubtitle != null) {
                                    Text(
                                        text = modeSubtitle,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 14.sp,
                                        color = palette.tollMuted
                                    )
                                }
                            }
                            CsatGlassCheckbox(
                                checked = ehSettings.enabled,
                                onCheckedChange = { enabled ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onToggleExamHallEnabled(enabled)
                                    }
                                },
                                palette = palette,
                                sizeDp = 18.dp,
                                modifier = Modifier.testTag("eh_enabled_checkbox")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = localizeCsat(subjMeta.shortLabel),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.tollInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (activeElapsedClockSec != null) {
                                        Text(
                                            text = "·",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tollMuted
                                        )
                                        Text(
                                            text = CsatExamHallSimulation.formatSecClock(activeElapsedClockSec),
                                            fontFamily = CsatOutfit,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tollInk2
                                        )
                                    }
                                }
                            }

                            ExamHallActionButton(
                                label = playBtnLabel,
                                isActive = playBtnActive,
                                palette = palette,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onClickExamHallPlayAction()
                                    }
                                },
                                heightDp = 33.dp,
                                cornerRadius = 10.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.testTag("eh_play_btn")
                            )
                        }
                    }

                    PopupSectionDivider(palette)

                    // 2. 자리 선택 (4열×7행)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("자리 선택", "Seat Position"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                                color = palette.tollInk
                            )
                            Text(
                                text = seatMetaText,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.tollInk2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = tr("▲ 교탁", "▲ Front"),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tollInk2,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val occupiedOthers = remember(ehSchedule) { ehSchedule.otherSeats.toSet() }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("eh_seat_grid"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (row in 0 until 7) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    for (col in 0 until 4) {
                                        val seatIdx = row * 4 + col
                                        val isMe = ehSettings.mySeatCol == col && ehSettings.mySeatRow == row
                                        val isOccupied = isMe || seatIdx in occupiedOthers
                                        val pulseCat = ehRuntime.activeSeatPulses[seatIdx]

                                        ExamHallSeatButton(
                                            col = col,
                                            row = row,
                                            isMe = isMe,
                                            isOccupied = isOccupied,
                                            pulseCategory = if (isMe) null else pulseCat,
                                            palette = palette,
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                                    onSelectSeat(col, row)
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("eh_seat_${col + 1}_${row + 1}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PopupSectionDivider(palette)

                    // 3. 5개 핵심 설정 슬라이더 그룹 (보정용 기술 슬라이더 제외, 최적 프리셋 내장 적용)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExamHallSliderRow(
                            label = tr("소음 크기", "Volume"),
                            fraction = ehSettings.volume / 100f,
                            valueText = "${ehSettings.volume}%",
                            palette = palette,
                            onFractionChange = { frac ->
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                    onNoiseVolumeChange((frac * 100f).roundToInt().coerceIn(0, 100))
                                }
                            },
                            sliderTag = "eh_slider_volume"
                        )

                        ExamHallSliderRow(
                            label = tr("시험실 인원", "Students"),
                            fraction = (ehSettings.studentCount - 1) / 27f,
                            valueText = if (isKo) "${ehSettings.studentCount}명" else "${ehSettings.studentCount}",
                            palette = palette,
                            onFractionChange = { frac ->
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                    onStudentCountChange((1 + frac * 27f).roundToInt().coerceIn(1, 28))
                                }
                            },
                            sliderTag = "eh_slider_count"
                        )

                        ExamHallSliderRow(
                            label = tr("주변 학생 실력", "Peer Skill"),
                            fraction = ehSettings.skillMean.coerceIn(0f, 1f),
                            valueText = "${CsatExamHallSimulation.formatSkillLabel(ehSettings.skillMean, isKo)} ${(ehSettings.skillMean * 100f).roundToInt()}%",
                            palette = palette,
                            onFractionChange = { frac ->
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                    val rounded = (frac * 100f).roundToInt() / 100f
                                    onSkillMeanChange(rounded.coerceIn(0f, 1f))
                                }
                            },
                            sliderTag = "eh_slider_mean"
                        )

                        ExamHallSliderRow(
                            label = tr("실력 차이", "Skill Gap"),
                            fraction = (ehSettings.skillStd / 0.35f).coerceIn(0f, 1f),
                            valueText = "±${(ehSettings.skillStd * 100f).roundToInt()}%",
                            palette = palette,
                            onFractionChange = { frac ->
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                    val rounded = ((frac * 0.35f) * 100f).roundToInt() / 100f
                                    onSkillStdChange(rounded.coerceIn(0f, 0.35f))
                                }
                            },
                            sliderTag = "eh_slider_std"
                        )

                        ExamHallSliderRow(
                            label = tr("재생 속도", "Speed"),
                            fraction = if (isRunningMain) 0f else (ehSettings.standaloneSpeed - 1) / 29f,
                            valueText = if (isRunningMain) "1×" else "${ehSettings.standaloneSpeed}×",
                            palette = palette,
                            locked = isRunningMain,
                            onFractionChange = { frac ->
                                if (!isRunningMain) {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onStandaloneSpeedChange((1 + frac * 29f).roundToInt().coerceIn(1, 30))
                                    }
                                }
                            },
                            sliderTag = "eh_slider_speed"
                        )
                    }

                    PopupSectionDivider(palette)

                    // 4. 실내 공기 · 에어컨 소음 + 스케줄 다시 뽑기 / 소리 테스트 + 분당 소리 밀도 차트
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Checkbox,
                                    onClick = {
                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                            onToggleAmbientAir(!ehSettings.ambientAir)
                                        }
                                    }
                                )
                                .padding(vertical = 2.dp)
                                .testTag("eh_air_toggle_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("실내 공기 · 에어컨 소음", "Room Air & HVAC Noise"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk
                            )
                            CsatGlassCheckbox(
                                checked = ehSettings.ambientAir,
                                onCheckedChange = { enabled ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onToggleAmbientAir(enabled)
                                    }
                                },
                                palette = palette,
                                sizeDp = 18.dp,
                                modifier = Modifier.testTag("eh_air_checkbox")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ExamHallActionButton(
                                label = tr("스케줄 다시 뽑기", "Reseed Schedule"),
                                isActive = false,
                                palette = palette,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onReseedSchedule()
                                    }
                                },
                                heightDp = 31.dp,
                                cornerRadius = 9.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("eh_reseed_btn")
                            )
                            ExamHallActionButton(
                                label = tr("소리 테스트", "Test Sound"),
                                isActive = false,
                                palette = palette,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.EXAM_HALL_SIMULATION) {
                                        onTestSound()
                                    }
                                },
                                heightDp = 31.dp,
                                cornerRadius = 9.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("eh_test_btn")
                            )
                        }

                        val playheadSec: Double? = when {
                            ehRuntime.standaloneRunning -> ehRuntime.standaloneElapsedSec
                            isRunningMain && ehSettings.enabled && ehRuntime.syncPhase == CsatExamHallSyncPhase.MAIN ->
                                ehRuntime.syncElapsedSec
                            else -> null
                        }

                        ExamHallDensityChart(
                            schedule = ehSchedule,
                            playheadSec = playheadSec,
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .testTag("eh_density_chart")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PopupSectionDivider(palette: CsatVisualPalette) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.divider)
    )
}

@Composable
private fun ExamHallActionButton(
    label: String,
    isActive: Boolean,
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    heightDp: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp)
) {
    if (isActive) {
        Box(
            modifier = modifier
                .height(heightDp)
                .clip(RoundedCornerShape(cornerRadius))
                .background(palette.timetablePrimaryBtnBg)
                .clickable(onClick = onClick)
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = palette.timetablePrimaryBtnFg,
                maxLines = 1
            )
        }
    } else {
        Box(
            modifier = modifier
                .height(heightDp)
                .csatLiquidGlass(palette, CsatGlassTier.MODAL_CONTROL, cornerRadius = cornerRadius)
                .clickable(onClick = onClick)
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = palette.tollInk,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExamHallSeatButton(
    col: Int,
    row: Int,
    isMe: Boolean,
    isOccupied: Boolean,
    pulseCategory: String?,
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = when (pulseCategory) {
            "turn" -> 1.03f
            "write" -> 1.02f
            else -> 1f
        },
        animationSpec = tween(140),
        label = "seatScale"
    )

    val turnBorder = if (palette.isDark) Color(0xD97AB2EE) else Color(0xBF2F5D8A)
    val writeBorder = if (palette.isDark) Color(0xCCECBE6A) else Color(0xB89A7030)

    val borderColor by animateColorAsState(
        targetValue = when {
            isMe -> Color.Transparent
            pulseCategory == "turn" -> turnBorder
            pulseCategory == "write" -> writeBorder
            else -> palette.divider
        },
        animationSpec = tween(140),
        label = "seatBorder"
    )

    val seatBg = when {
        isMe -> palette.timetablePrimaryBtnBg
        pulseCategory == "turn" -> turnBorder.copy(alpha = 0.16f)
        pulseCategory == "write" -> writeBorder.copy(alpha = 0.14f)
        else -> if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.72f)
    }

    val textColor = if (isMe) palette.timetablePrimaryBtnFg else palette.tollInk
    val shape = RoundedCornerShape(7.5.dp)

    Box(
        modifier = modifier
            .height(26.dp)
            .scale(scale)
            .alpha(if (isOccupied) 1f else 0.42f)
            .clip(shape)
            .background(seatBg)
            .border(
                width = if (pulseCategory != null) 1.5.dp else 1.dp,
                color = borderColor,
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isMe) "★ ${col + 1}-${row + 1}" else "${col + 1}-${row + 1}",
            fontFamily = CsatOutfit,
            fontSize = 11.sp,
            fontWeight = if (isMe) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun ExamHallSliderRow(
    label: String,
    fraction: Float,
    valueText: String,
    palette: CsatVisualPalette,
    onFractionChange: (Float) -> Unit,
    sliderTag: String,
    locked: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (locked) 0.56f else 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = palette.tollInk,
            maxLines = 1,
            modifier = Modifier.width(80.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            CsatGlassSlider(
                value = fraction.coerceIn(0f, 1f),
                onValueChange = { next -> if (!locked) onFractionChange(next) },
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(sliderTag)
            )
        }
        Text(
            text = valueText,
            fontFamily = CsatOutfit,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = palette.tollInk2,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.defaultMinSize(minWidth = 54.dp)
        )
    }
}

/**
 * 분당 소리 밀도 차트:
 * - 막대 그래프(파랑 넘김 · 회색 필기) + 기준선
 * - 기준선 바로 아래에 겹침 없이 정확히 배치되는 시간 눈금 라벨(0분, 20분, 40분, 60분, 80분 등)
 * - 하단 요약(타 수험생 N명 · 넘김 X회 · 1인당 Y회)
 */
@Composable
private fun ExamHallDensityChart(
    schedule: CsatExamHallSchedule,
    playheadSec: Double?,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier
) {
    val totalMin = schedule.durationMin.coerceAtLeast(1)
    val writeCol = when {
        palette.isDark -> Color(0xFFA5A5AE).copy(alpha = 0.34f)
        palette.isSepia -> Color(0xFF665440).copy(alpha = 0.28f)
        else -> Color(0xFF787880).copy(alpha = 0.30f)
    }
    val turnCol = when {
        palette.isDark -> Color(0xFF7AB2EE).copy(alpha = 0.86f)
        palette.isSepia -> Color(0xFF406A96).copy(alpha = 0.82f)
        else -> Color(0xFF2F5D8A).copy(alpha = 0.84f)
    }
    val baselineCol = if (palette.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.09f)
    val playheadCol = if (palette.isDark) Color(0xFFFFD666).copy(alpha = 0.92f) else Color(0xFFD2522E).copy(alpha = 0.88f)

    val stepMin = if (totalMin >= 80) 20 else 10
    val tickMinutes = remember(totalMin, stepMin) {
        val list = mutableListOf<Int>()
        var m = 0
        while (m <= totalMin) {
            list.add(m)
            m += stepMin
        }
        if (list.lastOrNull() != totalMin) {
            if (list.size > 1 && totalMin - list.last() < stepMin / 2) {
                list[list.lastIndex] = totalMin
            } else {
                list.add(totalMin)
            }
        }
        list
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val isKo = isKoreanLocale()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("분당 소리 밀도", "Sound Density / Min"),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = palette.tollInk
            )
            Text(
                text = tr("파랑 넘김 · 회색 필기", "Blue: Turns · Gray: Writing"),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = palette.tollInk2
            )
        }

        // 막대 차트 본체 + 하단 기준선 (X축 텍스트와 완전히 분리된 높이로 레이블 침범 원천 차단)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            val w = size.width
            val h = size.height
            val padTop = 4.dp.toPx()
            val baselineH = 1.dp.toPx().coerceAtLeast(1f)
            val chartH = (h - padTop - baselineH).coerceAtLeast(8f)

            var maxDensity = 1f
            for (i in 0 until totalMin) {
                val tVal = schedule.turnDensityPerMin.getOrElse(i) { 0 }.toFloat()
                val wVal = schedule.writeDensityPerMin.getOrElse(i) { 0 } / 6f
                if (tVal > maxDensity) maxDensity = tVal
                if (wVal > maxDensity) maxDensity = wVal
            }

            val slotW = w / totalMin.toFloat()
            val barGap = minOf(1.2.dp.toPx(), slotW * 0.18f)
            val barW = (slotW - barGap).coerceAtLeast(1f)
            val baseY = h - baselineH

            for (i in 0 until totalMin) {
                val x = i * slotW
                val hW = ((schedule.writeDensityPerMin.getOrElse(i) { 0 } / 6f) / maxDensity) * chartH
                val hT = (schedule.turnDensityPerMin.getOrElse(i) { 0 }.toFloat() / maxDensity) * chartH

                if (hW > 0.5f) {
                    drawRect(
                        color = writeCol,
                        topLeft = Offset(x, baseY - hW),
                        size = Size(barW, hW)
                    )
                }
                if (hT > 0.5f) {
                    drawRect(
                        color = turnCol,
                        topLeft = Offset(x, baseY - hT),
                        size = Size(barW, hT)
                    )
                }
            }

            // 하단 기준선
            drawRect(
                color = baselineCol,
                topLeft = Offset(0f, baseY),
                size = Size(w, baselineH)
            )

            // 재생 중 현재 위치 지시선
            if (playheadSec != null && playheadSec >= 0.0) {
                val frac = (playheadSec / (totalMin * 60.0)).toFloat().coerceIn(0f, 1f)
                val lineW = 1.6.dp.toPx()
                val px = (frac * (w - lineW)).coerceIn(0f, (w - lineW).coerceAtLeast(0f))
                drawRect(
                    color = playheadCol,
                    topLeft = Offset(px, 2.dp.toPx()),
                    size = Size(lineW, (baseY - 2.dp.toPx()).coerceAtLeast(4f))
                )
            }
        }

        // 기준선 아래 X축 분 눈금 라벨 (0분 · 20분 · 40분 · 60분 · 80분)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(15.dp)
        ) {
            val widthDp = maxWidth
            tickMinutes.forEachIndexed { idx, minute ->
                val label = if (isKo) "${minute}분" else "${minute}m"
                when (idx) {
                    0 -> Text(
                        text = label,
                        fontFamily = CsatOutfit,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.tollMuted,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    tickMinutes.lastIndex -> Text(
                        text = label,
                        fontFamily = CsatOutfit,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.tollMuted,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                    else -> {
                        val frac = minute.toFloat() / totalMin.toFloat()
                        val approxLabelHalf = 14.dp
                        val xOff = (widthDp * frac - approxLabelHalf)
                            .coerceIn(0.dp, (widthDp - approxLabelHalf * 2).coerceAtLeast(0.dp))
                        Text(
                            text = label,
                            fontFamily = CsatOutfit,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.tollMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .width(approxLabelHalf * 2)
                                .offset(x = xOff)
                                .align(Alignment.CenterStart)
                        )
                    }
                }
            }
        }

        Text(
            text = if (isKo) {
                String.format(
                    Locale.KOREA,
                    "타 수험생 %d명 · 넘김 %d회 · 1인당 %.1f회",
                    schedule.otherSeats.size,
                    schedule.totalTurns,
                    schedule.turnsPerStudent
                )
            } else {
                String.format(
                    Locale.US,
                    "%d peers · %d turns · %.1f/student",
                    schedule.otherSeats.size,
                    schedule.totalTurns,
                    schedule.turnsPerStudent
                )
            },
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Normal,
            color = palette.tollInk2
        )
    }
}

private fun Modifier.drawPopupScrollbar(
    scrollState: ScrollState,
    palette: CsatVisualPalette
): Modifier = this.drawWithContent {
    drawContent()
    val maxVal = scrollState.maxValue
    if (maxVal > 4) {
        val viewportH = size.height
        val totalH = viewportH + maxVal
        val thumbH = (viewportH * (viewportH / totalH)).coerceIn(28.dp.toPx(), viewportH * 0.8f)
        val scrollableTrack = (viewportH - thumbH - 12.dp.toPx()).coerceAtLeast(1f)
        val thumbY = 6.dp.toPx() + (scrollState.value.toFloat() / maxVal.toFloat()) * scrollableTrack
        val barW = 3.5.dp.toPx()
        val barX = size.width - barW - 3.dp.toPx()
        val thumbColor = if (palette.isDark) {
            Color.White.copy(alpha = 0.24f)
        } else {
            Color.Black.copy(alpha = 0.20f)
        }
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(barX, thumbY),
            size = Size(barW, thumbH),
            cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
        )
    }
}
