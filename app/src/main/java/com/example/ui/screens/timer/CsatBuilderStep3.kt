package com.example.ui.screens.timer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.ClothLiftSurface
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 3단계: 선택된 타종 진행 순서 및 시간 간격 · 시각 설정 (HTML 1:1 대조 구현)
 * - `.pane-title`: "선택된 타종 진행 순서 및 시간 간격 · 시각 설정"
 * - `.batch-interval-bar`: 준비→본령 1분 / 쉬는시간 3분 / 전체 10초(테스트) + 기존 N분 → M분 일괄 변경
 * - `.diag-strip`: 자동 진단 배너 (경고: 웜 앰버 / 정보: 무채색 반투명 + 우측 fix-btn)
 * - `.omitted-steps-box`: 점선 테두리 접이식 누락 단계 (이전 / 구간 사이 / 이후) + "+추가" 알약
 * - `.alarm-card`: 번호 원형 배지 + 타종 전체명(+N일) · 서브 메타 + "타종 시각" 트리거 + 원형 음소거 토글
 * - `.interval-row`: 좌측 2dp 라인 커넥터 + -5분/-1분/[직접입력]분 뒤/+1분/+5분/+10분
 * - `.custom-time-popover`: 오전/오후 + 시:분 스테퍼/입력 + ±1/5/10분 빠른 넛지 + 정시 초기화 + 유효성 검증
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CsatBuilderStep3Content(
    draft: CsatSequenceConfig,
    analysis: CsatSequenceAnalysis,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    previewState: CsatPreviewState = CsatPreviewState(),
    onTogglePreviewBell: (String) -> Unit = {},
    onGoStep2: () -> Unit = {},
    onMutateDraft: ((CsatSequenceConfig) -> CsatSequenceConfig) -> Unit
) {
    // unused warning prevention while keeping modal signature compatible
    @Suppress("UNUSED_EXPRESSION")
    previewState
    @Suppress("UNUSED_EXPRESSION")
    onTogglePreviewBell

    var batchFromMin by remember { mutableStateOf("80") }
    var batchToMin by remember { mutableStateOf("60") }
    val expandedOmittedMap = remember { mutableStateMapOf<String, Boolean>() }
    var editingTimeRowIndex by remember { mutableStateOf<Int?>(null) }

    val selectedIdSet = remember(draft.selectedIds) { draft.selectedIds.toSet() }
    val allNodes = CsatEmbeddedData.CUE_NODES
    val orderedIndices = remember(selectedIdSet) {
        allNodes.indices.filter { allNodes[it].id in selectedIdSet }
    }
    val omittedBeforeFirst = remember(orderedIndices) {
        if (orderedIndices.isEmpty()) emptyList() else allNodes.subList(0, orderedIndices.first())
    }
    val omittedAfterLast = remember(orderedIndices) {
        if (orderedIndices.isEmpty()) emptyList() else allNodes.subList(orderedIndices.last() + 1, allNodes.size)
    }
    val omittedAfterByRowIdx = remember(orderedIndices, analysis.rows) {
        analysis.rows.indices.map { idx ->
            val currPos = orderedIndices.getOrNull(idx)
            val nextPos = orderedIndices.getOrNull(idx + 1)
            if (currPos != null && nextPos != null && nextPos > currPos + 1) {
                allNodes.subList(currPos + 1, nextPos)
            } else {
                emptyList()
            }
        }
    }

    val compactBuilder = metrics.isCompactBuilder
    val wideCards = metrics.useWideStep3Cards // > 960.dp
    val sidePad = if (compactBuilder) 12.dp else 22.dp
    val topPad = if (compactBuilder) 12.dp else 16.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("builder_step3_list"),
        contentPadding = PaddingValues(
            start = sidePad,
            end = sidePad,
            top = topPad,
            bottom = 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. .pane-title
        item(key = "pane_title") {
            Text(
                text = tr("선택된 타종 진행 순서 및 시간 간격 · 시각 설정", "Bell Order, Intervals & Times"),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.25).sp,
                color = palette.tollInk2,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        // 2. .batch-interval-bar
        item(key = "batch_bar") {
            Step3BatchIntervalBar(
                palette = palette,
                batchFromMin = batchFromMin,
                batchToMin = batchToMin,
                onBatchFromChange = { batchFromMin = it },
                onBatchToChange = { batchToMin = it },
                onApplyPrep1 = {
                    onMutateDraft { cur ->
                        val curAnalysis = CsatSequenceEngine.analyzeSequenceConfig(cur)
                        val nextMap = cur.intervalSecMap.toMutableMap()
                        curAnalysis.rows.forEachIndexed { idx, r ->
                            val pk = r.pairKey ?: return@forEachIndexed
                            val nextNode = curAnalysis.rows.getOrNull(idx + 1)?.node ?: return@forEachIndexed
                            if ((r.node.stageType == "prep" || r.node.stageType == "prepare") &&
                                (nextNode.stageType == "main" || nextNode.stageType == "listen")
                            ) {
                                nextMap[pk] = 60
                            }
                        }
                        cur.copy(intervalSecMap = nextMap)
                    }
                },
                onApplyBreak3 = {
                    onMutateDraft { cur ->
                        val curAnalysis = CsatSequenceEngine.analyzeSequenceConfig(cur)
                        val nextMap = cur.intervalSecMap.toMutableMap()
                        curAnalysis.rows.forEachIndexed { idx, r ->
                            val pk = r.pairKey ?: return@forEachIndexed
                            val nextNode = curAnalysis.rows.getOrNull(idx + 1)?.node ?: return@forEachIndexed
                            if (r.node.groupId != nextNode.groupId) {
                                nextMap[pk] = 180
                            }
                        }
                        cur.copy(intervalSecMap = nextMap)
                    }
                },
                onApplyTest10s = {
                    onMutateDraft { cur ->
                        val curAnalysis = CsatSequenceEngine.analyzeSequenceConfig(cur)
                        val nextMap = cur.intervalSecMap.toMutableMap()
                        curAnalysis.rows.forEach { r ->
                            val pk = r.pairKey ?: return@forEach
                            nextMap[pk] = 10
                        }
                        cur.copy(intervalSecMap = nextMap)
                    }
                },
                onApplyReplace = {
                    val fromMin = (batchFromMin.toIntOrNull() ?: 80).coerceIn(1, 600)
                    val toMin = (batchToMin.toIntOrNull() ?: 60).coerceIn(1, 600)
                    batchFromMin = fromMin.toString()
                    batchToMin = toMin.toString()
                    onMutateDraft { cur ->
                        val curAnalysis = CsatSequenceEngine.analyzeSequenceConfig(cur)
                        val nextMap = cur.intervalSecMap.toMutableMap()
                        curAnalysis.rows.forEach { r ->
                            val pk = r.pairKey ?: return@forEach
                            val rowMin = (r.intervalSec / 60.0).roundToInt()
                            if (rowMin == fromMin) {
                                nextMap[pk] = toMin * 60
                            }
                        }
                        cur.copy(intervalSecMap = nextMap)
                    }
                }
            )
        }

        // 3. .diag-strip
        if (analysis.diagnostics.isNotEmpty()) {
            item(key = "diag_strip") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    analysis.diagnostics.forEach { diag ->
                        val isWarn = diag.level == "warn"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isWarn) palette.warnBg else palette.modalNestedBoxFill)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = diag.message,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 16.sp,
                                color = if (isWarn) palette.warnInk else palette.tollInk2,
                                modifier = Modifier.weight(1f)
                            )
                            if (diag.actionLabel != null && diag.addIds.isNotEmpty()) {
                                val fixInk = if (isWarn) palette.warnInk else palette.controlInk
                                Box(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .csatClothLift(
                                            palette = palette,
                                            tier = CsatGlassTier.MODAL_CONTROL,
                                            cornerRadius = 999.dp,
                                            clothId = "csat_step3_diag_fix",
                                            surfaceOverride = if (isWarn) palette.warnBg else palette.controlTop,
                                            liftOverride = 0.38f
                                        )
                                        .clickable {
                                            onMutateDraft { cur ->
                                                cur.copy(selectedIds = (cur.selectedIds + diag.addIds).distinct())
                                            }
                                        }
                                        .padding(horizontal = 11.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = diag.actionLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = fixInk,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. .empty-state or schedule rows
        if (analysis.rows.isEmpty()) {
            item(key = "empty_state") {
                Step3EmptyStateBox(
                    palette = palette,
                    onGoStep2 = onGoStep2
                )
            }
        } else {
            // 이전 생략된 단계 (__BEFORE_FIRST__)
            if (omittedBeforeFirst.isNotEmpty()) {
                item(key = "omitted_before_first") {
                    val expanded = expandedOmittedMap["__BEFORE_FIRST__"] == true
                    Step3OmittedStepsBox(
                        title = tr(
                            "이전 생략된 단계 ${omittedBeforeFirst.size}개",
                            "${omittedBeforeFirst.size} Earlier Omitted Stages"
                        ),
                        nodes = omittedBeforeFirst,
                        expanded = expanded,
                        leftIndent = if (wideCards) 22.dp else 12.dp,
                        palette = palette,
                        onToggleExpand = {
                            expandedOmittedMap["__BEFORE_FIRST__"] = !expanded
                        },
                        onAddNode = { nodeId ->
                            onMutateDraft { cur -> cur.copy(selectedIds = (cur.selectedIds + nodeId).distinct()) }
                        }
                    )
                }
            }

            // 선택된 타종 카드 (.alarm-card) + 간격 커넥터 (.interval-row) + 구간 사이 생략 단계
            itemsIndexed(analysis.rows, key = { _, r -> r.id }) { idx, row ->
                val isLast = idx == analysis.rows.lastIndex
                val nextRow = analysis.rows.getOrNull(idx + 1)
                val omittedAfter = omittedAfterByRowIdx.getOrElse(idx) { emptyList() }
                val rowLeftIndent = if (wideCards) 22.dp else 12.dp

                Column(modifier = Modifier.fillMaxWidth()) {
                    Step3AlarmCard(
                        idx = idx,
                        row = row,
                        wideLayout = wideCards,
                        palette = palette,
                        onOpenTimeEditor = { editingTimeRowIndex = idx },
                        onToggleMute = {
                            onMutateDraft { cur ->
                                val nextMuted = if (row.isMuted) {
                                    cur.mutedIds.filterNot { it == row.id }
                                } else {
                                    (cur.mutedIds + row.id).distinct()
                                }
                                cur.copy(mutedIds = nextMuted)
                            }
                        }
                    )

                    if (!isLast || analysis.rows.size == 1) {
                        Spacer(modifier = Modifier.height(7.dp))
                        Step3IntervalConnectorRow(
                            row = row,
                            nextRow = nextRow,
                            isSingleNode = analysis.rows.size == 1,
                            wideLayout = wideCards,
                            leftIndent = rowLeftIndent,
                            palette = palette,
                            onChangeIntervalSec = { nextSec ->
                                val pk = row.pairKey ?: return@Step3IntervalConnectorRow
                                onMutateDraft { cur ->
                                    cur.copy(intervalSecMap = cur.intervalSecMap + (pk to nextSec.coerceIn(0, 86400)))
                                }
                            },
                            onAddEngListening = {
                                onMutateDraft { cur ->
                                    cur.copy(selectedIds = (cur.selectedIds + "ENG_1307").distinct())
                                }
                            }
                        )
                    }

                    if (omittedAfter.isNotEmpty() && row.pairKey != null) {
                        val omKey = row.pairKey
                        val expanded = expandedOmittedMap[omKey] == true
                        Spacer(modifier = Modifier.height(6.dp))
                        Step3OmittedStepsBox(
                            title = tr(
                                "이 구간 사이 생략된 단계 ${omittedAfter.size}개",
                                "${omittedAfter.size} Omitted Stages Between"
                            ),
                            nodes = omittedAfter,
                            expanded = expanded,
                            leftIndent = rowLeftIndent,
                            palette = palette,
                            onToggleExpand = {
                                expandedOmittedMap[omKey] = !expanded
                            },
                            onAddNode = { nodeId ->
                                onMutateDraft { cur -> cur.copy(selectedIds = (cur.selectedIds + nodeId).distinct()) }
                            }
                        )
                    }
                }
            }

            // 이후 생략된 단계 (__AFTER_LAST__)
            if (omittedAfterLast.isNotEmpty()) {
                item(key = "omitted_after_last") {
                    val expanded = expandedOmittedMap["__AFTER_LAST__"] == true
                    Step3OmittedStepsBox(
                        title = tr(
                            "이후 생략된 단계 ${omittedAfterLast.size}개",
                            "${omittedAfterLast.size} Later Omitted Stages"
                        ),
                        nodes = omittedAfterLast,
                        expanded = expanded,
                        leftIndent = if (wideCards) 22.dp else 12.dp,
                        palette = palette,
                        onToggleExpand = {
                            expandedOmittedMap["__AFTER_LAST__"] = !expanded
                        },
                        onAddNode = { nodeId ->
                            onMutateDraft { cur -> cur.copy(selectedIds = (cur.selectedIds + nodeId).distinct()) }
                        }
                    )
                }
            }
        }
    }

    // HTML .custom-time-popover 1:1 커스텀 시각 편집 팝오버 다이얼로그
    editingTimeRowIndex?.let { rowIdx ->
        val row = analysis.rows.getOrNull(rowIdx)
        val prevRow = if (rowIdx > 0) analysis.rows.getOrNull(rowIdx - 1) else null
        val nextRow = analysis.rows.getOrNull(rowIdx + 1)
        if (row != null) {
            Step3CustomTimePopoverDialog(
                rowIdx = rowIdx,
                row = row,
                prevRow = prevRow,
                nextRow = nextRow,
                palette = palette,
                onDismiss = { editingTimeRowIndex = null },
                onApplyTargetSec = { targetSec ->
                    if (rowIdx == 0) {
                        onMutateDraft { cur ->
                            val nextMap = cur.intervalSecMap.toMutableMap()
                            val pk = row.pairKey
                            if (nextRow != null && pk != null) {
                                val afterSec = nextRow.baseTimeSec - targetSec
                                if (afterSec in 10..36000) {
                                    nextMap[pk] = afterSec
                                }
                            }
                            cur.copy(
                                startTimeSec = targetSec,
                                intervalSecMap = nextMap
                            )
                        }
                    } else if (prevRow != null && prevRow.pairKey != null) {
                        val diffSec = targetSec - prevRow.baseTimeSec
                        onMutateDraft { cur ->
                            val nextMap = cur.intervalSecMap.toMutableMap()
                            nextMap[prevRow.pairKey] = diffSec
                            val currPk = row.pairKey
                            if (nextRow != null && currPk != null) {
                                val newCurrSec = prevRow.baseTimeSec + diffSec
                                val afterSec = nextRow.baseTimeSec - newCurrSec
                                if (afterSec in 10..36000) {
                                    nextMap[currPk] = afterSec
                                }
                            }
                            cur.copy(intervalSecMap = nextMap)
                        }
                    }
                    editingTimeRowIndex = null
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step3BatchIntervalBar(
    palette: CsatVisualPalette,
    batchFromMin: String,
    batchToMin: String,
    onBatchFromChange: (String) -> Unit,
    onBatchToChange: (String) -> Unit,
    onApplyPrep1: () -> Unit,
    onApplyBreak3: () -> Unit,
    onApplyTest10s: () -> Unit,
    onApplyReplace: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .csatClothLift(
                palette = palette,
                tier = CsatGlassTier.MODAL_CARD,
                cornerRadius = 15.dp,
                clothId = "csat_step3_batch_bar"
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Group 1: 일괄 간격 프리셋
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("일괄 간격", "Batch Interval"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = palette.tollMuted,
                    modifier = Modifier.padding(end = 2.dp)
                )
                Step3NudgePill(label = tr("준비→본령 1분", "Prep→Main 1m"), palette = palette, onClick = onApplyPrep1)
                Step3NudgePill(label = tr("쉬는시간 3분", "Break 3m"), palette = palette, onClick = onApplyBreak3)
                Step3NudgePill(label = tr("전체 10초(테스트)", "All 10s (Test)"), palette = palette, onClick = onApplyTest10s)
            }

            // Group 2: 기존 N분 -> M분 일괄 변경
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("기존", "From"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk2
                )
                Step3MiniNumberField(
                    value = batchFromMin,
                    onValueChange = { s -> onBatchFromChange(s.filter { it.isDigit() }.take(3)) },
                    palette = palette,
                    widthDp = 54.dp,
                    heightDp = 31.dp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = tr("분 →", "m →"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk2
                )
                Step3MiniNumberField(
                    value = batchToMin,
                    onValueChange = { s -> onBatchToChange(s.filter { it.isDigit() }.take(3)) },
                    palette = palette,
                    widthDp = 54.dp,
                    heightDp = 31.dp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = tr("분", "m"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk2
                )
                Step3NudgePill(label = tr("일괄 변경", "Replace All"), palette = palette, onClick = onApplyReplace)
            }
        }
    }
}

@Composable
private fun Step3AlarmCard(
    idx: Int,
    row: CsatSequenceRow,
    wideLayout: Boolean,
    palette: CsatVisualPalette,
    onOpenTimeEditor: () -> Unit,
    onToggleMute: () -> Unit
) {
    val isKo = isKoreanLocale()
    val normSec = ((row.baseTimeSec % 86400) + 86400) % 86400
    val dayOffset = Math.floorDiv(row.baseTimeSec, 86400)
    val h24 = normSec / 3600
    val mm = (normSec % 3600) / 60
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    val hmStr = String.format("%02d:%02d", h24, mm)
    val triggerText = if (isKo) {
        val ampmKo = if (h24 < 12) "오전" else "오후"
        "$ampmKo ${String.format("%02d:%02d", h12, mm)}"
    } else {
        val ampmEn = if (h24 < 12) "AM" else "PM"
        "${String.format("%02d:%02d", h12, mm)} $ampmEn"
    }
    val durStr = if (row.bellDurSec > 0.0) {
        val rounded = (row.bellDurSec * 10.0).roundToInt() / 10.0
        if (isKo) {
            if (rounded % 1.0 == 0.0) "${rounded.toInt()}초" else String.format("%.1f초", rounded)
        } else {
            if (rounded % 1.0 == 0.0) "${rounded.toInt()}s" else String.format("%.1fs", rounded)
        }
    } else {
        if (isKo) "10초" else "10s"
    }
    val audioMeta = if (row.node.bellCode != null) {
        if (isKo) "타종 ${row.node.bellCode} ($durStr)" else "Bell ${row.node.bellCode} ($durStr)"
    } else {
        if (isKo) "13:07 듣기 음원" else "13:07 Listening Audio"
    }
    val subLine = if (isKo) {
        "정시 ${row.node.timeStr} · 타종 $hmStr" +
            (if (dayOffset > 0) " (+${dayOffset}일)" else "") +
            " · $audioMeta"
    } else {
        "Std ${row.node.timeStr} · Bell $hmStr" +
            (if (dayOffset > 0) " (+${dayOffset}d)" else "") +
            " · $audioMeta"
    }

    val numberBadge: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(palette.badgeInactiveBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${idx + 1}",
                fontFamily = CsatOutfit,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.badgeInactiveFg
            )
        }
    }

    val titleBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = localizeCsat(row.node.title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.35).sp,
                    color = if (row.isMuted) palette.tollMuted else palette.tollInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (dayOffset > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.warnBg)
                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                    ) {
                        Text(
                            text = if (isKo) "+${dayOffset}일" else "+${dayOffset}d",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.warnInk
                        )
                    }
                }
            }
            Text(
                text = subLine,
                fontSize = 11.5.sp,
                letterSpacing = (-0.2).sp,
                color = palette.tollMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    val clockTrigger: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = tr("타종 시각", "Bell Time"),
                fontSize = 12.sp,
                color = palette.tollMuted
            )
            CsatGlassPillButton(
                palette = palette,
                tier = CsatGlassTier.MODAL_CONTROL,
                contentPadding = PaddingValues(horizontal = 13.dp),
                modifier = Modifier
                    .height(36.dp)
                    .testTag("step3_time_trigger_$idx"),
                onClick = onOpenTimeEditor
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = triggerText,
                        fontFamily = CsatOutfit,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.controlInk,
                        maxLines = 1
                    )
                    CsatChevronIcon(
                        direction = ChevronDir.DOWN,
                        color = palette.controlInk.copy(alpha = 0.78f),
                        sizeDp = 11.dp
                    )
                }
            }
        }
    }

    val muteButton: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(35.dp)
                .csatClothLift(
                    palette = palette,
                    tier = CsatGlassTier.MODAL_CONTROL,
                    cornerRadius = 999.dp,
                    clothId = "csat_step3_mute_${row.id}",
                    surfaceOverride = if (row.isMuted) palette.mutedPillBg else palette.controlTop,
                    liftOverride = if (row.isMuted) 0.40f else 0.44f
                )
                .clickable(onClick = onToggleMute)
                .testTag("step3_mute_btn_$idx"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (row.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (row.isMuted) tr("타종 소리 켜기", "Unmute bell") else tr("타종 무음 처리", "Mute bell"),
                tint = if (row.isMuted) palette.mutedPillInk else palette.controlInk,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .csatClothLift(
                palette = palette,
                tier = CsatGlassTier.MODAL_CARD,
                cornerRadius = 18.dp,
                clothId = "csat_step3_alarm_${row.id}",
                surfaceOverride = palette.alarmCardFill,
                liftOverride = 0.54f
            )
            .padding(horizontal = 13.dp, vertical = 10.dp)
    ) {
        if (wideLayout) {
            // > 960.dp: 4열 가로 1행 (32dp | title | clock-control | mute-toggle-btn)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                numberBadge()
                titleBlock(Modifier.weight(1f))
                clockTrigger()
                muteButton()
            }
        } else {
            // <= 960.dp: 3열 그리드 (30dp | title + 아래 clock-control | 우측 중앙 mute-toggle-btn)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                numberBadge()
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    titleBlock(Modifier.fillMaxWidth())
                    clockTrigger()
                }
                muteButton()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step3IntervalConnectorRow(
    row: CsatSequenceRow,
    nextRow: CsatSequenceRow?,
    isSingleNode: Boolean,
    wideLayout: Boolean,
    leftIndent: Dp,
    palette: CsatVisualPalette,
    onChangeIntervalSec: (Int) -> Unit,
    onAddEngListening: () -> Unit
) {
    val isKo = isKoreanLocale()
    val isSecMode = row.intervalSec % 60 != 0
    val intervalMinutes = (row.intervalSec / 60.0).roundToInt()
    val waitLabel = if (isSecMode) {
        if (isKo) "${row.intervalSec}초" else "${row.intervalSec}s"
    } else {
        if (isKo) "${intervalMinutes}분" else "${intervalMinutes}m"
    }
    val nextNode = nextRow?.node
    val isJump = nextNode != null && nextNode.groupId != row.node.groupId
    val origDiffMin = (row.defaultIntervalSec / 60.0).roundToInt()

    val missingEngListening = row.node.id == "016" && nextNode != null && nextNode.id != "ENG_1307"

    val currStageLoc = localizeCsat(row.node.stageLabel)
    val titleCopy = if (nextNode != null) {
        val nextStageLoc = localizeCsat(nextNode.stageLabel)
        val targetPrefix = if (isJump) "[${localizeCsat(nextNode.subject)}] " else ""
        if (isKo) {
            "$currStageLoc 후 $waitLabel 뒤 → $targetPrefix$nextStageLoc"
        } else {
            "$waitLabel after $currStageLoc → $targetPrefix$nextStageLoc"
        }
    } else {
        if (isKo) {
            "$currStageLoc 단독 타이머 진행 시간 (${if (isSingleNode) "3분" else waitLabel})"
        } else {
            "$currStageLoc standalone duration (${if (isSingleNode) "3m" else waitLabel})"
        }
    }

    val shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
    val leftStripeColor = if (row.isTruncated) palette.warnInk else palette.intervalRowLeftStripe
    val rowBgColor = if (row.isTruncated) palette.warnBg else palette.intervalRowStart

    val copyBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = titleCopy,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.25).sp,
                color = if (row.isTruncated) palette.warnInk else palette.tollInk
            )
            if (nextNode != null) {
                Text(
                    text = if (isKo) {
                        "원래 수능 간격: ${origDiffMin}분${if (isJump) " (과목/교시 전환 구간)" else ""}"
                    } else {
                        "Official interval: ${origDiffMin}m${if (isJump) " (Section transition)" else ""}"
                    },
                    fontSize = 11.sp,
                    color = palette.tollMuted
                )
            }
            if (row.isTruncated) {
                Text(
                    text = if (isKo) {
                        "다음 타종까지 간격(${row.intervalSec}초)이 음원 길이(${String.format("%.1f", row.bellDurSec)}초)보다 짧아 음원이 중간에 잘립니다."
                    } else {
                        "Interval (${row.intervalSec}s) is shorter than bell audio (${String.format("%.1f", row.bellDurSec)}s) and will cut off playback."
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.warnInk
                )
            }
            if (missingEngListening) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = tr(
                            "3교시 영어 13:07 듣기평가 시점이 빠져 있습니다.",
                            "P3 English 13:07 listening cue is missing."
                        ),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.warnInk,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .height(26.dp)
                            .csatClothLift(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                cornerRadius = 999.dp,
                                clothId = "csat_step3_add_eng",
                                surfaceOverride = palette.warnBg,
                                liftOverride = 0.36f
                            )
                            .clickable(onClick = onAddEngListening)
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("+ 13:07 듣기 추가", "+ Add 13:07 Listening"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.warnInk
                        )
                    }
                }
            }
        }
    }

    val actionsBlock: @Composable () -> Unit = {
        if (nextRow != null && row.pairKey != null) {
            val focusManager = LocalFocusManager.current
            val displayVal = remember(row.pairKey, row.intervalSec) {
                if (isSecMode) {
                    "${row.intervalSec / 60}:${String.format("%02d", row.intervalSec % 60)}"
                } else {
                    intervalMinutes.toString()
                }
            }
            var inputText by remember(row.pairKey, row.intervalSec) { mutableStateOf(displayVal) }

            fun commitInput() {
                val parsed = CsatSequenceEngine.parseIntervalText(inputText)
                if (parsed != null) {
                    onChangeIntervalSec(parsed.coerceIn(10, 36000))
                } else {
                    inputText = displayVal
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                val negPills = if (isKo) listOf("-5분" to -5, "-1분" to -1) else listOf("-5m" to -5, "-1m" to -1)
                negPills.forEach { (lbl, deltaMin) ->
                    Step3NudgePill(
                        label = lbl,
                        palette = palette,
                        minWidthDp = 44.dp,
                        onClick = {
                            val nextMin = (intervalMinutes + deltaMin).coerceIn(1, 600)
                            onChangeIntervalSec(nextMin * 60)
                        }
                    )
                }

                BasicTextField(
                    value = inputText,
                    onValueChange = { s ->
                        val filtered = s.filter { it.isDigit() || it == ':' }.take(6)
                        inputText = filtered
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            commitInput()
                            focusManager.clearFocus()
                        }
                    ),
                    textStyle = TextStyle(
                        fontFamily = CsatOutfit,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.tollInk,
                        textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(palette.tollInk),
                    modifier = Modifier
                        .width(66.dp)
                        .height(33.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.inputFill)
                        .onFocusChanged { fs ->
                            if (!fs.isFocused && inputText != displayVal) {
                                commitInput()
                            }
                        },
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            inner()
                        }
                    }
                )

                Text(
                    text = if (isSecMode) tr("분:초", "m:s") else tr("분 뒤", "m later"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk2,
                    modifier = Modifier.padding(end = 1.dp)
                )

                val posPills = if (isKo) {
                    listOf("+1분" to 1, "+5분" to 5, "+10분" to 10)
                } else {
                    listOf("+1m" to 1, "+5m" to 5, "+10m" to 10)
                }
                posPills.forEach { (lbl, deltaMin) ->
                    Step3NudgePill(
                        label = lbl,
                        palette = palette,
                        minWidthDp = 44.dp,
                        onClick = {
                            val nextMin = (intervalMinutes + deltaMin).coerceIn(1, 600)
                            onChangeIntervalSec(nextMin * 60)
                        }
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = leftIndent)
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(rowBgColor)
    ) {
        // 2dp left accent stripe matching HTML border-left: 2px solid ...
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .background(leftStripeColor)
        )
        if (wideLayout) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                copyBlock(Modifier.weight(1f))
                actionsBlock()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                copyBlock(Modifier.fillMaxWidth())
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    actionsBlock()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step3OmittedStepsBox(
    title: String,
    nodes: List<CsatCueNode>,
    expanded: Boolean,
    leftIndent: Dp,
    palette: CsatVisualPalette,
    onToggleExpand: () -> Unit,
    onAddNode: (String) -> Unit
) {
    val dashColor = palette.divider
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = leftIndent)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.modalNestedBoxFill.copy(alpha = 0.55f))
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val r = 12.dp.toPx()
            drawRoundRect(
                color = dashColor,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                ),
                cornerRadius = CornerRadius(r, r)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    color = palette.tollMuted
                )
                CsatGlassPillButton(
                    palette = palette,
                    tier = CsatGlassTier.MODAL_CONTROL,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.height(26.dp),
                    onClick = onToggleExpand
                ) {
                    Text(
                        text = if (expanded) tr("숨기기", "Hide") else tr("펼치기", "Expand"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.controlInk
                    )
                }
            }

            if (expanded) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    nodes.forEach { node ->
                        Row(
                            modifier = Modifier
                                .csatClothLift(
                                    palette = palette,
                                    tier = CsatGlassTier.MODAL_CONTROL,
                                    cornerRadius = 999.dp,
                                    clothId = "csat_step3_omit_${node.id}",
                                    liftOverride = 0.32f
                                )
                                .clickable { onAddNode(node.id) }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${localizeCsat(node.subject)} ${localizeCsat(node.stageLabel)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk2
                            )
                            Text(
                                text = tr("+추가", "+Add"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.tollInk
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Step3EmptyStateBox(
    palette: CsatVisualPalette,
    onGoStep2: () -> Unit
) {
    val dashColor = palette.divider
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.modalNestedBoxFill)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val r = 18.dp.toPx()
            drawRoundRect(
                color = dashColor,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                ),
                cornerRadius = CornerRadius(r, r)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr(
                    "2단계에서 진행할 영역과 타종 단계를 하나 이상 선택해 주세요.",
                    "Please select at least one section and bell stage in Step 2."
                ),
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = palette.tollMuted,
                textAlign = TextAlign.Center
            )
            CsatGlassPillButton(
                palette = palette,
                tier = CsatGlassTier.MODAL_CONTROL,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                onClick = onGoStep2
            ) {
                Text(
                    text = tr("2단계(영역·단계 선택)로 이동", "Go to Step 2 (Select Stages)"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.controlInk
                )
            }
        }
    }
}

/**
 * HTML `.custom-time-popover` 1:1 구현:
 * - 상단: `#N 타종 시각` + `[HH:mm]` 배지 + `닫기`
 * - 오전 / 오후 2분할 세그먼트
 * - 시 : 분 숫자 박스 (− / 입력 / + 스테퍼)
 * - 3x2 빠른 넛지 그리드 (-10분, -5분, -1분, +1분, +5분, +10분)
 * - 검증 메시지 (.custom-time-error)
 * - 하단: `정시 (HH:mm)` 리셋 + `적용`
 */
@Composable
private fun Step3CustomTimePopoverDialog(
    rowIdx: Int,
    row: CsatSequenceRow,
    prevRow: CsatSequenceRow?,
    nextRow: CsatSequenceRow?,
    palette: CsatVisualPalette,
    onDismiss: () -> Unit,
    onApplyTargetSec: (Int) -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    nextRow

    val initNormSec = ((row.baseTimeSec % 86400) + 86400) % 86400
    val initH24 = initNormSec / 3600
    val initMin = (initNormSec % 3600) / 60

    var isPm by remember(row.id) { mutableStateOf(initH24 >= 12) }
    var hourText by remember(row.id) {
        val h12 = if (initH24 % 12 == 0) 12 else initH24 % 12
        mutableStateOf(String.format("%02d", h12))
    }
    var minText by remember(row.id) { mutableStateOf(String.format("%02d", initMin)) }
    var errorMsg by remember(row.id) { mutableStateOf<String?>(null) }

    fun computeCurrent24(): Pair<Int, Int>? {
        val hRaw = hourText.toIntOrNull() ?: return null
        val mRaw = minText.toIntOrNull() ?: return null
        if (hRaw !in 1..12 || mRaw !in 0..59) return null
        val h24 = when {
            !isPm && hRaw == 12 -> 0
            isPm && hRaw == 12 -> 12
            isPm -> hRaw + 12
            else -> hRaw
        }
        return h24 to mRaw
    }

    fun setFromMinutesOfDay(totalMinRaw: Int) {
        val clamped = totalMinRaw.coerceIn(0, 1439)
        val h24 = clamped / 60
        val mm = clamped % 60
        isPm = h24 >= 12
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        hourText = String.format("%02d", h12)
        minText = String.format("%02d", mm)
        errorMsg = null
    }

    fun nudgeMinutes(deltaMin: Int) {
        val cur = computeCurrent24()
        val curMinOfDay = if (cur != null) cur.first * 60 + cur.second else initH24 * 60 + initMin
        setFromMinutesOfDay(curMinOfDay + deltaMin)
    }

    val isKo = isKoreanLocale()
    fun validateAndApply(targetSec: Int) {
        if (rowIdx > 0 && prevRow != null) {
            if (prevRow.baseTimeSec >= 86400) {
                errorMsg = if (isKo) {
                    "자정(+1일) 이후 단계는 간격(분/초) 입력란으로만 조정할 수 있습니다."
                } else {
                    "Stages past midnight (+1d) can only be adjusted via the interval field."
                }
                return
            }
            val diffSec = targetSec - prevRow.baseTimeSec
            if (diffSec <= 0) {
                val prevHm = CsatSequenceEngine.format24hTime(prevRow.baseTimeSec.toDouble())
                errorMsg = if (isKo) {
                    "직전 단계($prevHm)보다 이후 시각을 입력해 주세요."
                } else {
                    "Please enter a time after the previous stage ($prevHm)."
                }
                return
            }
            if (diffSec < 10) {
                errorMsg = if (isKo) {
                    "직전 단계와 최소 10초 이상 간격이 필요합니다."
                } else {
                    "At least 10 seconds are required after the previous stage."
                }
                return
            }
            if (diffSec > 36000) {
                errorMsg = if (isKo) {
                    "직전 단계와의 간격은 최대 600분을 넘을 수 없습니다."
                } else {
                    "Interval from the previous stage cannot exceed 600 minutes."
                }
                return
            }
        }
        onApplyTargetSec(targetSec)
    }

    val previewHm = computeCurrent24()?.let { (h, m) -> String.format("%02d:%02d", h, m) }
        ?: String.format("%02d:%02d", initH24, initMin)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ClothLiftSurface(
            ambientEnabled = false,
            isDarkTheme = palette.isDark,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(296.dp)
                        .widthIn(max = 320.dp)
                        .csatClothLift(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_SHELL,
                            cornerRadius = 18.dp,
                            clothId = "csat_step3_time_popover",
                            surfaceOverride = palette.popoverBg
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header: #N 타종 시각 [HH:mm] + 닫기
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isKo) "#${rowIdx + 1} 타종 시각" else "#${rowIdx + 1} Bell Time",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.2).sp,
                                color = palette.tollInk
                            )
                            Box(
                                modifier = Modifier
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.controlActiveBg)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = previewHm,
                                    fontFamily = CsatOutfit,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.controlActiveInk
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .csatClothLift(
                                    palette = palette,
                                    tier = CsatGlassTier.MODAL_CONTROL,
                                    cornerRadius = 999.dp,
                                    clothId = "csat_time_pop_close",
                                    liftOverride = 0.36f
                                )
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("닫기", "Close"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.controlInk
                            )
                        }
                    }

                    // 오전 / 오후 2분할 세그먼트
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.modalNestedBoxFill)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(tr("오전", "AM") to false, tr("오후", "PM") to true).forEach { (label, pmVal) ->
                            val active = isPm == pmVal
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .then(
                                        if (active) {
                                            Modifier.csatClothLift(
                                                palette = palette,
                                                tier = CsatGlassTier.MODAL_ACTIVE,
                                                cornerRadius = 9.dp,
                                                clothId = "csat_time_ampm_${if (pmVal) "pm" else "am"}",
                                                surfaceOverride = palette.timetablePrimaryBtnBg,
                                                liftOverride = 0.36f
                                            )
                                        } else {
                                            Modifier.clip(RoundedCornerShape(9.dp))
                                        }
                                    )
                                    .clickable {
                                        isPm = pmVal
                                        errorMsg = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                                    color = if (active) palette.timetablePrimaryBtnFg else palette.tollMuted
                                )
                            }
                        }
                    }

                    // 시 : 분 숫자 박스 + 스테퍼
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.modalNestedBoxFill)
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                    // 시 박스
                    TimeDigitStepperBox(
                        label = tr("시", "Hour"),
                        value = hourText,
                        onValueChange = { s ->
                            val clean = s.filter { it.isDigit() }.take(2)
                            hourText = clean
                            errorMsg = null
                        },
                        onDecrement = { nudgeMinutes(-60) },
                        onIncrement = { nudgeMinutes(60) },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = ":",
                        fontFamily = CsatOutfit,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.tollMuted,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                    // 분 박스
                    TimeDigitStepperBox(
                        label = tr("분", "Min"),
                        value = minText,
                        onValueChange = { s ->
                            val clean = s.filter { it.isDigit() }.take(2)
                            minText = clean
                            errorMsg = null
                        },
                        onDecrement = { nudgeMinutes(-1) },
                        onIncrement = { nudgeMinutes(1) },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                }

                // 3x2 빠른 넛지 그리드
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val nudgeRows = if (isKo) {
                        listOf(
                            listOf("−10분" to -10, "−5분" to -5, "−1분" to -1),
                            listOf("+1분" to 1, "+5분" to 5, "+10분" to 10)
                        )
                    } else {
                        listOf(
                            listOf("−10m" to -10, "−5m" to -5, "−1m" to -1),
                            listOf("+1m" to 1, "+5m" to 5, "+10m" to 10)
                        )
                    }
                    nudgeRows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            rowItems.forEach { (lbl, delta) ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .csatClothLift(
                                            palette = palette,
                                            tier = CsatGlassTier.MODAL_CONTROL,
                                            cornerRadius = 9.dp,
                                            clothId = "csat_time_nudge_$delta",
                                            liftOverride = 0.36f
                                        )
                                        .clickable { nudgeMinutes(delta) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        fontFamily = CsatOutfit,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.controlInk
                                    )
                                }
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFD93838).copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = errorMsg ?: "",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.dangerInk
                        )
                    }
                }

                // Footer row: 정시(HH:mm) 리셋 + 적용
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .csatClothLift(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                cornerRadius = 10.dp,
                                clothId = "csat_time_reset",
                                liftOverride = 0.38f
                            )
                            .clickable {
                                val origMin = floor(row.node.defaultTimeSec / 60.0).toInt()
                                setFromMinutesOfDay(origMin)
                                validateAndApply((origMin * 60).coerceIn(0, 86340))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isKo) "정시 (${row.node.timeStr})" else "Default (${row.node.timeStr})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.controlInk,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .csatClothLift(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_ACTIVE,
                                cornerRadius = 10.dp,
                                clothId = "csat_time_apply",
                                surfaceOverride = palette.timetablePrimaryBtnBg,
                                liftOverride = 0.50f
                            )
                            .clickable {
                                val parsed = computeCurrent24()
                                if (parsed == null) {
                                    errorMsg = if (isKo) {
                                        "당일 시각(시 1~12, 분 00~59) 형식으로 입력해 주세요."
                                    } else {
                                        "Enter a valid time (Hour 1–12, Min 00–59)."
                                    }
                                    return@clickable
                                }
                                validateAndApply(parsed.first * 3600 + parsed.second * 60)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("적용", "Apply"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.timetablePrimaryBtnFg
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TimeDigitStepperBox(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.tollMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(36.dp)
                    .csatClothLift(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_CONTROL,
                        cornerRadius = 8.dp,
                        clothId = "csat_time_step_${label}_dec",
                        liftOverride = 0.32f
                    )
                    .clickable(onClick = onDecrement),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "−",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.controlInk
                )
            }

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(
                    fontFamily = CsatOutfit,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.tollInk,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(palette.tollInk),
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.inputFill),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        inner()
                    }
                }
            )

            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(36.dp)
                    .csatClothLift(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_CONTROL,
                        cornerRadius = 8.dp,
                        clothId = "csat_time_step_${label}_inc",
                        liftOverride = 0.32f
                    )
                    .clickable(onClick = onIncrement),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.controlInk
                )
            }
        }
    }
}

@Composable
private fun Step3NudgePill(
    label: String,
    palette: CsatVisualPalette,
    minWidthDp: Dp = 44.dp,
    onClick: () -> Unit
) {
    CsatGlassPillButton(
        palette = palette,
        tier = CsatGlassTier.MODAL_CONTROL,
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = Modifier
            .height(32.dp)
            .widthIn(min = minWidthDp),
        onClick = onClick
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = palette.controlInk,
            maxLines = 1
        )
    }
}

@Composable
private fun Step3MiniNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    palette: CsatVisualPalette,
    widthDp: Dp,
    heightDp: Dp,
    textAlign: TextAlign = TextAlign.Center
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(
            fontFamily = CsatOutfit,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.tollInk,
            textAlign = textAlign
        ),
        cursorBrush = SolidColor(palette.tollInk),
        modifier = Modifier
            .width(widthDp)
            .height(heightDp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.inputFill),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                inner()
            }
        }
    )
}
