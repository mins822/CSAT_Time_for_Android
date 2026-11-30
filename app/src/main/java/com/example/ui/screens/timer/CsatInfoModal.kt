package com.example.ui.screens.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr
import kotlin.math.roundToInt

/**
 * HTML #modalBackdrop / #modalCard 1:1 정렬:
 * - 스크림: rgba(15,15,18,.45) (palette.infoModalScrim)
 * - 카드: width min(740dp, 100%), maxHeight min(86dvh, 720dp), radius 26dp,
 *         var(--modal-border), var(--modal-bg)
 * - .modal-head: padding 16dp 22dp, title 16sp bold, pill "닫기" 버튼
 * - .modal-body: 3단 통합 스크롤 섹션 (전체 시간표 .tt-table / 37개 타종 목록 .tt-table / 타종·버전 .info-grid)
 */
@Composable
fun CsatInfoModal(
    isOpen: Boolean,
    previewState: CsatPreviewState,
    developerModeEnabled: Boolean,
    audioController: CsatAudioController,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    onJumpToNodeId: (String) -> Unit,
    onTogglePreviewBell: (String) -> Unit,
    onClose: () -> Unit,
    activeNodeId: String? = null,
    englishAudioName: String? = null,
    initialSectionIndex: Int = 0
) {
    if (!isOpen) return

    val listState = rememberLazyListState()
    LaunchedEffect(isOpen, initialSectionIndex) {
        if (isOpen) {
            val targetIndex = when (initialSectionIndex) {
                1 -> 1 + CsatEmbeddedData.FULL_TIMETABLE.size
                2 -> 2 + CsatEmbeddedData.FULL_TIMETABLE.size + CsatEmbeddedData.BELLS.size
                else -> 0
            }
            listState.scrollToItem(targetIndex)
        }
    }

    val displayVersion = remember(developerModeEnabled) {
        val raw = BuildConfig.VERSION_NAME
        if (developerModeEnabled) {
            raw
        } else {
            val parts = raw.split(".")
            if (parts.size >= 3) "${parts[0]}.${parts[1]}.${parts[2]}" else raw
        }
    }

    val realBellCount = remember(isOpen) {
        CsatEmbeddedData.BELLS.count { audioController.hasRealBellAsset(it.code) }
    }

    val maxCardHeight = (metrics.maxHeightDp * 0.86f).coerceAtMost(720.dp)
    val isTwoColInfo = metrics.maxWidthDp > 600.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.infoModalScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .padding(
                horizontal = 16.dp,
                vertical = 14.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 740.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(palette.infoModalBgTop, palette.infoModalBgBottom)
                    )
                )
                .border(1.dp, palette.infoModalBorder, RoundedCornerShape(26.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("csat_info_modal")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // .modal-head
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (metrics.isWide) 22.dp else 16.dp,
                            vertical = if (metrics.isWide) 16.dp else 14.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val isKo = isKoreanLocale()
                    Text(
                        text = tr(
                            "대학수학능력시험 전체 시간표 · 37개 타종 · 정보",
                            "CSAT Full Timetable · 37 Bells · Info"
                        ),
                        fontSize = if (metrics.isWide) 16.sp else 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = palette.tollInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.infoModalSurface)
                            .clickable(onClick = onClose)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("csat_info_close_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("닫기", "Close"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollInk
                        )
                    }
                }
                HorizontalDivider(color = palette.infoModalSurface)

                // .modal-body (통합 단일 스크롤 영역)
                val bodyPadH = if (metrics.isWide) 22.dp else 14.dp
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f, fill = false),
                    contentPadding = PaddingValues(horizontal = bodyPadH, vertical = 18.dp)
                ) {
                    // Section 1: 전체 시간표 (.tt-table)
                    item(key = "sec_tt_head") {
                        Text(
                            text = tr(
                                "대학수학능력시험 전체 시간표 (구간 선택 시 즉시 이동)",
                                "Full CSAT Timetable (Tap to jump immediately)"
                            ),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollMuted,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.infoModalSurface)
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableHeaderCell(tr("교시", "Period"), Modifier.weight(0.14f), palette)
                            TableHeaderCell(tr("시각", "Time"), Modifier.weight(0.21f), palette)
                            TableHeaderCell(tr("구분", "Section"), Modifier.weight(0.22f), palette)
                            TableHeaderCell(tr("진행 내용", "Stage"), Modifier.weight(0.28f), palette)
                            TableHeaderCell(tr("선택", "Go"), Modifier.width(52.dp), palette, alignEnd = true)
                        }
                        HorizontalDivider(color = palette.infoModalSurface)
                    }

                    items(CsatEmbeddedData.FULL_TIMETABLE, key = { "tt_${it.id}" }) { row ->
                        val isActiveRow = activeNodeId != null && row.startNodeId == activeNodeId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isActiveRow) Color(0x26D9568A) else Color.Transparent
                                )
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isKoRow = isKoreanLocale()
                            Text(
                                text = localizeCsat(row.period),
                                fontSize = 11.5.sp,
                                fontWeight = if (isActiveRow) FontWeight.SemiBold else FontWeight.Normal,
                                color = palette.tollInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.14f)
                            )
                            Text(
                                text = "${row.start}~${row.end}",
                                fontFamily = CsatOutfit,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk,
                                maxLines = 1,
                                modifier = Modifier.weight(0.21f)
                            )
                            Text(
                                text = localizeCsat(row.subject),
                                fontSize = 11.5.sp,
                                fontWeight = if (isActiveRow) FontWeight.SemiBold else FontWeight.Normal,
                                color = palette.tollInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.22f)
                            )
                            Text(
                                text = "${localizeCsat(row.event)} (${AppLocale.formatShortMinutes(row.dur, isKoRow)})",
                                fontSize = 11.5.sp,
                                fontWeight = if (isActiveRow) FontWeight.SemiBold else FontWeight.Normal,
                                color = palette.tollInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(0.28f)
                                    .padding(end = 4.dp)
                            )
                            Box(
                                modifier = Modifier.width(52.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                InfoJumpPillButton(
                                    label = tr("선택", "Go"),
                                    palette = palette,
                                    onClick = {
                                        onJumpToNodeId(row.startNodeId)
                                        onClose()
                                    }
                                )
                            }
                        }
                        HorizontalDivider(color = palette.infoModalSurface)
                    }

                    // Section 2: 37개 타종 목록 (.tt-table)
                    item(key = "sec_bell_head") {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = tr(
                                "수능타종 37개 기본 음원 내장 목록 (연결됨: $realBellCount / ${CsatEmbeddedData.BELLS.size}개)",
                                "37 Built-in CSAT Bell Tracks (Linked: $realBellCount / ${CsatEmbeddedData.BELLS.size})"
                            ),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollMuted,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.infoModalSurface)
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableHeaderCell(tr("번호", "No."), Modifier.weight(0.12f), palette)
                            TableHeaderCell(tr("시각", "Time"), Modifier.weight(0.15f), palette)
                            TableHeaderCell(tr("파일명", "Filename"), Modifier.weight(0.35f), palette)
                            TableHeaderCell(tr("상태", "Status"), Modifier.weight(0.18f), palette)
                            TableHeaderCell(tr("미리듣기", "Preview"), Modifier.width(84.dp), palette, alignEnd = true)
                        }
                        HorizontalDivider(color = palette.infoModalSurface)
                    }

                    items(CsatEmbeddedData.BELLS, key = { "bell_${it.code}" }) { bell ->
                        val isKoBell = isKoreanLocale()
                        val hasRealFile = remember(bell.code) { audioController.hasRealBellAsset(bell.code) }
                        val isPlaying = previewState.isPlaying && previewState.code == bell.code
                        val durInt = bell.durSec.roundToInt().coerceAtLeast(1)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bell.code,
                                fontFamily = CsatOutfit,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk,
                                maxLines = 1,
                                modifier = Modifier.weight(0.12f)
                            )
                            Text(
                                text = bell.time,
                                fontFamily = CsatOutfit,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk,
                                maxLines = 1,
                                modifier = Modifier.weight(0.15f)
                            )
                            Text(
                                text = if (isKoBell) "${bell.file} (${durInt}초)" else "${bell.file} (${durInt}s)",
                                fontSize = 11.sp,
                                color = palette.tollInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(0.35f)
                                    .padding(end = 4.dp)
                            )
                            Text(
                                text = if (hasRealFile) tr("음원 연결", "Linked") else tr("기본 차임", "Chime"),
                                fontFamily = CsatOutfit,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasRealFile) palette.tollInk else palette.tollMuted,
                                maxLines = 1,
                                modifier = Modifier.weight(0.18f)
                            )
                            Box(
                                modifier = Modifier.width(84.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                InfoJumpPillButton(
                                    label = if (isPlaying) {
                                        tr("중지", "Stop")
                                    } else {
                                        if (isKoBell) "미리듣기(${durInt}초)" else "Play (${durInt}s)"
                                    },
                                    palette = palette,
                                    isActive = isPlaying,
                                    progress = if (isPlaying) previewState.progress else 0f,
                                    onClick = { onTogglePreviewBell(bell.code) }
                                )
                            }
                        }
                        HorizontalDivider(color = palette.infoModalSurface)
                    }

                    // Section 3: 애플리케이션 설정 및 버전 정보 (.info-grid)
                    item(key = "sec_info_grid") {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = tr("애플리케이션 설정 및 버전 정보", "App Settings & Version Info"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tollMuted,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.infoModalSurface)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val itemsList = listOf(
                                tr("앱 내부 표시 버전", "App Version") to displayVersion,
                                tr("개발자 모드", "Developer Mode") to if (developerModeEnabled) {
                                    tr("활성화됨 (빌드 타임스탬프 표시)", "Enabled (Shows build timestamp)")
                                } else {
                                    tr("비활성화 (시스템 설정에서 전환)", "Disabled (Toggle in Settings)")
                                },
                                tr("3교시 영어 듣기 음원", "P3 English Listening Track") to (englishAudioName ?: tr("미선택", "Not selected")),
                                tr("패키징 구조", "Runtime") to "Android Native (Offline)"
                            )
                            if (isTwoColInfo) {
                                itemsList.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        pair.forEach { (k, v) ->
                                            InfoGridPairRow(
                                                label = k,
                                                value = v,
                                                palette = palette,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            } else {
                                itemsList.forEach { (k, v) ->
                                    InfoGridPairRow(
                                        label = k,
                                        value = v,
                                        palette = palette,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableHeaderCell(
    text: String,
    modifier: Modifier,
    palette: CsatVisualPalette,
    alignEnd: Boolean = false
) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        color = palette.tollMuted,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun InfoJumpPillButton(
    label: String,
    palette: CsatVisualPalette,
    isActive: Boolean = false,
    progress: Float = 0f,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 26.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (isActive) palette.controlActiveBg else palette.infoModalSurface)
            .border(
                1.dp,
                if (isActive) palette.controlActiveRim else palette.glassRim,
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isActive && progress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .background(Color.White.copy(alpha = 0.20f))
                    .align(Alignment.CenterStart)
            )
        }
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isActive) palette.controlActiveInk else palette.tollInk,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun InfoGridPairRow(
    label: String,
    value: String,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.tollInk2,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontFamily = CsatOutfit,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.tollInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
