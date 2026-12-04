package com.example.ui.screens.timer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.billing.PremiumBillingManager
import com.example.billing.PremiumFeatureArea
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

/**
 * HTML #builderModalBackdrop / .toll-dialog 1:1 재구현:
 * - 투명 스크림(#builderModalBackdrop) 위 26dp/20dp 둥근 반투명 리퀴드 글래스 다이얼로그
 * - 헤더: 제목(18sp) + 설명(13sp) + 38dp 원형 Undo/Redo/Close 버튼
 * - 3열 균등 높이 스테퍼 카드 (680dp 초과 가로 / 이하 세로 스택, 활성 실버 카드 #E2E4E8 / 다크 #E0E2E7)
 * - 본문(paddingBottom = 96dp)이 하단 절대 고정 반투명 푸터(.dialog-footer) 뒤로 자연스럽게 스크롤
 * - 1단계(.quickbar-step): 3개의 MODAL_QUICKLINE 카드 + 중첩 .subj-auto-box + 폴더/이동 포함 북마크 바
 * - 2단계(.left-pane): 검색 + 단계 유형 일괄 토글 칩 + 2열/1열 .area-card + 스케일/리퀴드 애니메이션 .stage-row 알약
 * - 3단계(.right-pane): CsatBuilderStep3Content 위임
 * - 실행 중 저장 확인 모달(#runningSaveConfirmScrim)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CsatBuilderModal(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    previewState: CsatPreviewState,
    onTogglePreviewBell: (String) -> Unit,
    onClose: () -> Unit,
    onSetStep: (Int) -> Unit,
    onMutateDraft: ((CsatSequenceConfig) -> CsatSequenceConfig) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onApplyBookmarkToDraft: (CsatBookmark) -> Unit,
    onSaveDraftAsBookmark: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onSelectBookmarkFolder: (String) -> Unit,
    onRequestSave: () -> Unit,
    onDismissRunningConfirm: () -> Unit,
    onConfirmRunningSave: () -> Unit,
    onDeleteBookmark: (CsatBookmark) -> Unit = {},
    onMoveBookmarkToFolder: (String, String?) -> Unit = { _, _ -> },
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    onSaveDraftBookmarkToFolder: ((String, String?) -> Unit)? = null
) {
    if (!state.isBuilderOpen) return

    val draft = state.builderDraft
    val analysis = remember(draft) { CsatSequenceEngine.analyzeSequenceConfig(draft) }
    val compactBuilder = metrics.isCompactBuilder // <= 680.dp

    // 1단계 응시 조합 상태 (draft 기반 자동 동기화)
    var comboGroups by remember(state.isBuilderOpen, draft.selectedIds) {
        val selectedGroupIds = draft.selectedIds.mapNotNull { CsatEmbeddedData.CUE_NODE_BY_ID[it]?.groupId }.toSet()
        val init = buildSet {
            if ("kor" in selectedGroupIds) add("kor")
            if ("math" in selectedGroupIds) add("math")
            if ("eng" in selectedGroupIds) add("eng")
            if ("hist" in selectedGroupIds) add("hist")
            if ("inq1" in selectedGroupIds || "inq2" in selectedGroupIds) add("inq")
            if ("lang" in selectedGroupIds) add("lang")
        }
        mutableStateOf(init)
    }
    var comboInqCount by remember(state.isBuilderOpen, draft.selectedIds) {
        val hasInq2 = draft.selectedIds.any { CsatEmbeddedData.CUE_NODE_BY_ID[it]?.groupId == "inq2" }
        mutableIntStateOf(if (hasInq2) 2 else 1)
    }
    var comboDensity by remember(state.isBuilderOpen) { mutableStateOf("all") }

    // 2단계에 표시할 과목 그룹 ID 목록
    val visibleGroupIds = remember(comboGroups, comboInqCount) {
        buildSet {
            if ("kor" in comboGroups) add("kor")
            if ("math" in comboGroups) add("math")
            if ("eng" in comboGroups) add("eng")
            if ("hist" in comboGroups) add("hist")
            if ("inq" in comboGroups) {
                add("inq1")
                if (comboInqCount >= 2) add("inq2")
            }
            if ("lang" in comboGroups) add("lang")
        }
    }

    fun applyComboUpdate(groups: Set<String>, inqCount: Int, density: String, resetIntervals: Boolean = false) {
        comboGroups = groups
        comboInqCount = inqCount
        comboDensity = density
        if (groups.isNotEmpty()) {
            onMutateDraft { cur ->
                CsatSequenceEngine.buildComboConfig(
                    selectedGroups = groups,
                    inquiryCount = inqCount,
                    density = density,
                    keepIntervalsFrom = if (resetIntervals) null else cur
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.modalBackdrop)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .padding(
                horizontal = if (compactBuilder) 8.dp else 20.dp,
                vertical = if (compactBuilder) 8.dp else 15.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_SHELL,
            cornerRadius = 28.dp,
            modifier = Modifier
                .widthIn(max = 960.dp)
                .heightIn(max = 780.dp)
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("csat_builder_modal")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. 헤더 (.dialog-header): 18sp 제목 + 13sp 설명 + 38dp 원형 Undo/Redo/Close 버튼
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (compactBuilder) 16.dp else 22.dp,
                                end = if (compactBuilder) 14.dp else 22.dp,
                                top = if (compactBuilder) 14.dp else 15.dp,
                                bottom = if (compactBuilder) 12.dp else 13.dp
                            ),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = tr("타종 설정", "Bell Settings"),
                                fontSize = 18.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                color = palette.tollInk
                            )
                            Text(
                                text = tr(
                                    "원하는 영역과 타종 단계를 선택하고, 각 타종 사이의 간격과 타종 시각을 조정하세요.",
                                    "Choose exam sections and bell stages, then adjust intervals and bell times."
                                ),
                                fontSize = 13.sp,
                                lineHeight = 19.5.sp,
                                letterSpacing = (-0.25).sp,
                                color = palette.tollMuted
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CsatGlassCircleButton(
                                palette = palette,
                                sizeDp = 38.dp,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                enabled = state.canUndoDraft,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onUndo()
                                    }
                                },
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (state.canUndoDraft) 1f else 0.36f }
                                    .testTag("csat_builder_undo_btn")
                            ) {
                                CsatUndoRedoIcon(isRedo = false, color = palette.controlInk, sizeDp = 15.dp)
                            }

                            CsatGlassCircleButton(
                                palette = palette,
                                sizeDp = 38.dp,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                enabled = state.canRedoDraft,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onRedo()
                                    }
                                },
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (state.canRedoDraft) 1f else 0.36f }
                                    .testTag("csat_builder_redo_btn")
                            ) {
                                CsatUndoRedoIcon(isRedo = true, color = palette.controlInk, sizeDp = 15.dp)
                            }

                            CsatGlassCircleButton(
                                palette = palette,
                                sizeDp = 38.dp,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                onClick = onClose,
                                modifier = Modifier.testTag("csat_builder_close_btn")
                            ) {
                                CsatHamburgerOrCloseIcon(isOpen = true, color = palette.controlInk, sizeDp = 15.dp)
                            }
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    // 2. 3열 스테퍼 바 (.builder-stepper): 3열 균등 높이(IntrinsicSize.Max) + #E2E4E8 / #E0E2E7 활성 탭
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max)
                            .padding(
                                horizontal = if (metrics.useHorizontalStepper) 22.dp else 10.dp,
                                vertical = if (metrics.useHorizontalStepper) 10.dp else 8.dp
                            ),
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.useHorizontalStepper) 8.dp else 5.dp)
                    ) {
                        val steps = listOf(
                            1 to tr("응시 조합 · 빠른 설정", "Subjects · Quick Setup"),
                            2 to tr("진행할 영역 및 타종 단계 선택", "Select Sections & Stages"),
                            3 to tr("선택된 타종 진행 순서 및 시간 간격 · 시각 설정", "Order, Intervals & Times")
                        )
                        steps.forEach { (stepNum, title) ->
                            val active = state.builderStep == stepNum
                            val done = stepNum < state.builderStep
                            val tabBg = if (active) palette.stepTabActiveBg else palette.stepTabInactiveBg
                            val tabInk = if (active) palette.stepTabActiveInk else palette.stepTabInactiveInk
                            val tabCorner = if (metrics.useHorizontalStepper) 14.dp else 12.dp

                            val tabModifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .drawBehind {
                                    val rPx = tabCorner.toPx()
                                    drawRoundRect(
                                        color = tabBg,
                                        cornerRadius = CornerRadius(rPx, rPx)
                                    )
                                    // HTML inset specular top edge + subtle bottom lip
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            0.0f to Color.White.copy(alpha = if (palette.isDark && !active) 0.22f else 0.42f),
                                            0.22f to Color.Transparent,
                                            0.86f to Color.Transparent,
                                            1.0f to Color.Black.copy(alpha = if (palette.isDark) 0.14f else 0.06f)
                                        ),
                                        cornerRadius = CornerRadius(rPx, rPx)
                                    )
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = if (palette.isDark && !active) 0.14f else 0.36f),
                                        topLeft = Offset(0.5f, 0.5f),
                                        size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                                        cornerRadius = CornerRadius(rPx, rPx),
                                        style = Stroke(width = 1.dp.toPx())
                                    )
                                }
                                .clip(RoundedCornerShape(tabCorner))
                                .clickable {
                                    if (stepNum >= 2) {
                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                            onSetStep(stepNum)
                                        }
                                    } else {
                                        onSetStep(stepNum)
                                    }
                                }
                                .padding(
                                    horizontal = if (metrics.useHorizontalStepper) 13.dp else 9.dp,
                                    vertical = if (metrics.useHorizontalStepper) 9.dp else 7.dp
                                )
                                .testTag("csat_builder_step_$stepNum")

                            if (metrics.useHorizontalStepper) {
                                Row(
                                    modifier = tabModifier,
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StepNumberBadge(
                                        number = stepNum,
                                        active = active,
                                        done = done,
                                        sizeDp = 25.dp,
                                        palette = palette
                                    )
                                    Text(
                                        text = title,
                                        fontSize = 12.5.sp,
                                        lineHeight = 16.5.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                                        letterSpacing = (-0.25).sp,
                                        color = tabInk,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Column(
                                    modifier = tabModifier,
                                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Top),
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    StepNumberBadge(
                                        number = stepNum,
                                        active = active,
                                        done = done,
                                        sizeDp = 22.dp,
                                        palette = palette
                                    )
                                    Text(
                                        text = title,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                                        letterSpacing = (-0.25).sp,
                                        color = tabInk,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    // 3. 단계별 본문 (.builder-step-body: paddingBottom 96dp 확보로 플로팅 푸터 뒤 자연 스크롤)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (state.builderStep) {
                            1 -> BuilderStep1View(
                                state = state,
                                palette = palette,
                                compactBuilder = compactBuilder,
                                comboGroups = comboGroups,
                                comboInqCount = comboInqCount,
                                comboDensity = comboDensity,
                                onApplyQuickTemplate = { tpl ->
                                    onMutateDraft { cur -> CsatSequenceEngine.applyQuickTemplate(tpl, cur) }
                                    when (tpl) {
                                        "all" -> {
                                            comboGroups = setOf("kor", "math", "eng", "hist", "inq", "lang")
                                            comboInqCount = 2
                                            comboDensity = "all"
                                        }
                                        "core_kmi" -> {
                                            comboGroups = setOf("kor", "math", "inq")
                                            comboInqCount = 1
                                            comboDensity = "core"
                                        }
                                        "kor_4" -> {
                                            comboGroups = setOf("kor")
                                            comboDensity = "core"
                                        }
                                        "eng_listen" -> {
                                            comboGroups = setOf("eng")
                                            comboDensity = "core"
                                        }
                                        "all_core" -> {
                                            comboGroups = setOf("kor", "math", "eng", "hist", "inq", "lang")
                                            comboInqCount = 2
                                            comboDensity = "core"
                                        }
                                    }
                                },
                                onToggleComboGroup = { groupKey ->
                                    val next = if (groupKey in comboGroups) {
                                        comboGroups - groupKey
                                    } else {
                                        comboGroups + groupKey
                                    }
                                    comboGroups = next
                                    if (next.isEmpty()) {
                                        onMutateDraft { it.copy(selectedIds = emptyList()) }
                                    } else {
                                        applyComboUpdate(next, comboInqCount, comboDensity)
                                    }
                                },
                                onChangeInqCount = { cnt ->
                                    applyComboUpdate(comboGroups + "inq", cnt, comboDensity)
                                },
                                onChangeDensity = { dens ->
                                    applyComboUpdate(comboGroups, comboInqCount, dens)
                                },
                                onResetComboIntervals = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        applyComboUpdate(comboGroups, comboInqCount, comboDensity, resetIntervals = true)
                                    }
                                },
                                onSelectBookmarkFolder = { folderId ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onSelectBookmarkFolder(folderId)
                                    }
                                },
                                onCreateFolder = { folderName ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onCreateFolder(folderName)
                                    }
                                },
                                onRenameFolder = { fId, fName ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onRenameFolder(fId, fName)
                                    }
                                },
                                onDeleteFolder = { fId ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onDeleteFolder(fId)
                                    }
                                },
                                onApplyBookmark = { bm ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onApplyBookmarkToDraft(bm)
                                    }
                                },
                                onDeleteBookmark = { bm ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onDeleteBookmark(bm)
                                    }
                                },
                                onMoveBookmarkToFolder = { bmId, fId ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onMoveBookmarkToFolder(bmId, fId)
                                    }
                                },
                                onSaveBookmark = { name, folderId ->
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        if (onSaveDraftBookmarkToFolder != null) {
                                            onSaveDraftBookmarkToFolder(name, folderId)
                                        } else {
                                            onSaveDraftAsBookmark(name)
                                        }
                                    }
                                }
                            )

                            2 -> BuilderStep2View(
                                draft = draft,
                                visibleGroupIds = visibleGroupIds,
                                palette = palette,
                                metrics = metrics,
                                compactBuilder = compactBuilder,
                                onGoStep1 = { onSetStep(1) },
                                onMutateDraft = onMutateDraft
                            )

                            else -> CsatBuilderStep3Content(
                                draft = draft,
                                analysis = analysis,
                                palette = palette,
                                metrics = metrics,
                                previewState = previewState,
                                onTogglePreviewBell = onTogglePreviewBell,
                                onGoStep2 = { onSetStep(2) },
                                onMutateDraft = onMutateDraft
                            )
                        }
                    }
                }

                // 4. 하단 플로팅 반투명 푸터 (.dialog-footer: 본문 위로 겹쳐지는 프로스티드 바 + CTA Wrap)
                val isKo = isKoreanLocale()
                val totalMin = analysis.totalSec / 60
                val hrPart = totalMin / 60
                val minPart = totalMin % 60
                val durationStr = if (isKo) {
                    if (analysis.totalSec in 1..59) {
                        "${analysis.totalSec}초"
                    } else if (hrPart > 0) {
                        "${hrPart}시간 ${minPart}분 (${totalMin}분)"
                    } else {
                        "${totalMin}분"
                    }
                } else {
                    if (analysis.totalSec in 1..59) {
                        "${analysis.totalSec}s"
                    } else if (hrPart > 0) {
                        "${hrPart}h ${minPart}m (${totalMin}m)"
                    } else {
                        "${totalMin}m"
                    }
                }
                val summaryText = buildAnnotatedString {
                    append(if (isKo) "선택된 타종: " else "Selected Bells: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = palette.tollInk)) {
                        append(if (isKo) "${analysis.rows.size}개" else "${analysis.rows.size}")
                    }
                    append(if (isKo) " · 총 진행 대기 시간: " else " · Total Wait: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = palette.tollInk)) {
                        append(durationStr)
                    }
                }

                val btnH = if (compactBuilder) 38.dp else 42.dp
                val footerActions: @Composable () -> Unit = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(if (compactBuilder) 6.dp else 10.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        FooterControlPillButton(
                            label = tr("취소", "Cancel"),
                            palette = palette,
                            heightDp = btnH,
                            horizontalPadDp = if (compactBuilder) 15.dp else 20.dp,
                            onClick = onClose
                        )

                        if (state.builderStep > 1) {
                            FooterControlPillButton(
                                label = tr("이전", "Back"),
                                palette = palette,
                                heightDp = btnH,
                                horizontalPadDp = if (compactBuilder) 15.dp else 20.dp,
                                onClick = { onSetStep(state.builderStep - 1) }
                            )
                        }

                        if (state.builderStep < 3) {
                            BuilderPillCtaButton(
                                label = tr("다음", "Next"),
                                isSave = true,
                                showRightChevron = true,
                                enabled = true,
                                compact = compactBuilder,
                                palette = palette,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        onSetStep(state.builderStep + 1)
                                    }
                                },
                                modifier = Modifier.testTag("csat_builder_next_btn")
                            )
                        } else {
                            BuilderPillCtaButton(
                                label = tr("선택 구성 저장", "Save Setup"),
                                isSave = true,
                                showRightChevron = false,
                                enabled = analysis.rows.isNotEmpty(),
                                compact = compactBuilder,
                                palette = palette,
                                onClick = onRequestSave,
                                modifier = Modifier.testTag("csat_builder_save_btn")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .drawBehind {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to palette.modalBgBottom.copy(alpha = 0.72f),
                                    0.35f to palette.modalBgBottom.copy(alpha = 0.88f),
                                    1.0f to palette.modalBgBottom.copy(alpha = 0.94f)
                                )
                            )
                            drawLine(
                                color = palette.dividerSoft,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx()
                            )
                            drawLine(
                                color = Color.White.copy(alpha = if (palette.isDark) 0.12f else 0.42f),
                                start = Offset(0f, 1.dp.toPx()),
                                end = Offset(size.width, 1.dp.toPx()),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        .padding(
                            horizontal = if (compactBuilder) 12.dp else 22.dp,
                            vertical = if (compactBuilder) 8.dp else 10.dp
                        )
                ) {
                    if (metrics.useStackedFooter || compactBuilder) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = summaryText,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                letterSpacing = (-0.25).sp,
                                color = palette.tollInk2
                            )
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                footerActions()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = summaryText,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                letterSpacing = (-0.25).sp,
                                color = palette.tollInk2,
                                modifier = Modifier.weight(1f)
                            )
                            footerActions()
                        }
                    }
                }

                // 5. 타이머 실행 중 저장 확인 모달 (#runningSaveConfirmScrim)
                if (state.showRunningSaveConfirm) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (palette.isDark) Color(0x75060709) else Color(0x47121316)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismissRunningConfirm
                            )
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CsatGlassSurface(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_SHELL,
                            cornerRadius = 24.dp,
                            modifier = Modifier
                                .widthIn(max = 390.dp)
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                        ) {
                            Column(
                                modifier = Modifier.padding(
                                    start = 22.dp,
                                    end = 22.dp,
                                    top = 20.dp,
                                    bottom = 18.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .csatLiquidGlass(palette, CsatGlassTier.MODAL_CONTROL, cornerRadius = 999.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Canvas(modifier = Modifier.size(15.dp)) {
                                            val r = size.minDimension * 0.44f
                                            drawCircle(
                                                color = palette.controlInk,
                                                radius = r,
                                                style = Stroke(width = 1.7.dp.toPx())
                                            )
                                            drawLine(
                                                color = palette.controlInk,
                                                start = Offset(size.width * 0.5f, size.height * 0.28f),
                                                end = Offset(size.width * 0.5f, size.height * 0.54f),
                                                strokeWidth = 1.8.dp.toPx(),
                                                cap = StrokeCap.Round
                                            )
                                            drawCircle(
                                                color = palette.controlInk,
                                                radius = 1.05.dp.toPx(),
                                                center = Offset(size.width * 0.5f, size.height * 0.72f)
                                            )
                                        }
                                    }
                                    Text(
                                        text = tr("실행 중인 타이머 종료 및 구성 변경", "Stop Active Timer & Apply"),
                                        fontSize = 17.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.3).sp,
                                        color = palette.tollInk
                                    )
                                }

                                Text(
                                    text = tr(
                                        "현재 타이머가 실행 중입니다. 수락하면 실행 중인 타이머를 자동으로 종료하고 편집한 타종 구성을 즉시 적용합니다.",
                                        "A timer is currently running. Accepting will stop it and immediately apply your updated bell sequence."
                                    ),
                                    fontSize = 14.5.sp,
                                    lineHeight = 22.5.sp,
                                    color = palette.tollInk2
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FooterControlPillButton(
                                        label = tr("취소", "Cancel"),
                                        palette = palette,
                                        heightDp = 40.dp,
                                        horizontalPadDp = 18.dp,
                                        onClick = onDismissRunningConfirm
                                    )
                                    BuilderPillCtaButton(
                                        label = tr("수락", "Accept"),
                                        isSave = true,
                                        showRightChevron = false,
                                        enabled = true,
                                        compact = false,
                                        palette = palette,
                                        onClick = onConfirmRunningSave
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
private fun StepNumberBadge(
    number: Int,
    active: Boolean,
    done: Boolean,
    sizeDp: androidx.compose.ui.unit.Dp,
    palette: CsatVisualPalette
) {
    val bg = when {
        active -> palette.badgeActiveBg
        done -> if (palette.isDark) Color.White.copy(alpha = 0.20f) else Color(0x3334363C)
        else -> palette.badgeInactiveBg
    }
    val fg = when {
        active -> palette.badgeActiveFg
        done -> if (palette.isDark) Color.White else Color(0xF01C1D20)
        else -> palette.badgeInactiveFg
    }
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$number",
            fontFamily = CsatOutfit,
            fontSize = if (sizeDp >= 25.dp) 12.sp else 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = fg
        )
    }
}

@Composable
private fun FooterControlPillButton(
    label: String,
    palette: CsatVisualPalette,
    heightDp: androidx.compose.ui.unit.Dp,
    horizontalPadDp: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(heightDp)
            .csatLiquidGlass(palette, CsatGlassTier.MODAL_CONTROL, cornerRadius = 999.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadDp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = palette.controlInk,
            maxLines = 1
        )
    }
}

/**
 * HTML .lg-pill-cta-wrap (.is-next / .is-save) 1:1 구현:
 * - 다크 모드에서도 실버 포슬린 배경 + 어두운 잉크 대비 유지
 * - 외곽 컨투어 림 + 상단 스페큘러 하이라이트 + 미세 바닥 섀도우
 */
@Composable
private fun BuilderPillCtaButton(
    label: String,
    isSave: Boolean,
    showRightChevron: Boolean,
    enabled: Boolean,
    compact: Boolean,
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val h = if (compact) 38.dp else 42.dp
    val padH = when {
        isSave && compact -> 18.dp
        isSave -> 22.dp
        compact -> 16.dp
        else -> 20.dp
    }
    val textColor = if (isSave) palette.ctaSaveInk else palette.controlInk
    val fillBrush = if (isSave) {
        Brush.verticalGradient(
            listOf(
                palette.ctaSaveBg.copy(alpha = (palette.ctaSaveBg.alpha * 1.03f).coerceAtMost(0.95f)),
                palette.ctaSaveBg
            )
        )
    } else {
        Brush.verticalGradient(listOf(palette.controlTop, palette.controlBottom))
    }

    Box(
        modifier = modifier
            .height(h)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
            .drawBehind {
                val r = size.height * 0.5f
                // Soft CTA bottom elevation highlight
                drawRoundRect(
                    color = palette.controlShadow,
                    topLeft = Offset(1.dp.toPx(), 2.5.dp.toPx()),
                    size = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), size.height),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = fillBrush,
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.36f),
                        0.28f to Color.Transparent,
                        0.85f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.06f)
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.34f)
                        )
                    ),
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = padH),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                fontSize = if (compact) 12.5.sp else 14.sp,
                fontWeight = if (isSave) FontWeight.ExtraBold else FontWeight.Bold,
                letterSpacing = (-0.25).sp,
                color = textColor,
                maxLines = 1
            )
            if (showRightChevron) {
                CsatChevronIcon(
                    direction = ChevronDir.RIGHT,
                    color = textColor,
                    sizeDp = 12.dp,
                    strokeWidthDp = 2.dp
                )
            }
        }
    }
}

/**
 * 1단계: 응시 조합 및 빠른 설정 (.quickbar.quickbar-step)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderStep1View(
    state: CsatTimerUiState,
    palette: CsatVisualPalette,
    compactBuilder: Boolean,
    comboGroups: Set<String>,
    comboInqCount: Int,
    comboDensity: String,
    onApplyQuickTemplate: (String) -> Unit,
    onToggleComboGroup: (String) -> Unit,
    onChangeInqCount: (Int) -> Unit,
    onChangeDensity: (String) -> Unit,
    onResetComboIntervals: () -> Unit,
    onSelectBookmarkFolder: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onApplyBookmark: (CsatBookmark) -> Unit,
    onDeleteBookmark: (CsatBookmark) -> Unit,
    onMoveBookmarkToFolder: (String, String?) -> Unit,
    onSaveBookmark: (String, String?) -> Unit
) {
    var bmName by remember { mutableStateOf("") }
    var isFolderCreateOpen by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var editingFolderId by remember { mutableStateOf<String?>(null) }
    var editingFolderDraft by remember { mutableStateOf("") }
    var movingBookmarkId by remember { mutableStateOf<String?>(null) }
    var saveTargetFolderId by remember { mutableStateOf<String?>(null) }

    val validFolderIds = remember(state.bookmarkFolders) { state.bookmarkFolders.map { it.id }.toSet() }
    val uncatCount = remember(state.bookmarks, validFolderIds) {
        state.bookmarks.count { it.folderId == null || it.folderId !in validFolderIds }
    }
    val activeFolderObj = remember(state.bookmarkFolders, state.activeBookmarkFolderId) {
        state.bookmarkFolders.firstOrNull { it.id == state.activeBookmarkFolderId }
    }
    val filteredBookmarks = remember(state.bookmarks, state.activeBookmarkFolderId, validFolderIds) {
        when (state.activeBookmarkFolderId) {
            "ALL" -> state.bookmarks
            "UNFILED" -> state.bookmarks.filter { it.folderId == null || it.folderId !in validFolderIds }
            else -> state.bookmarks.filter { it.folderId == state.activeBookmarkFolderId }
        }
    }

    val cardRadius = if (compactBuilder) 15.dp else 18.dp
    val cardPadH = if (compactBuilder) 11.dp else 14.dp
    val cardPadV = if (compactBuilder) 10.dp else 12.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = if (compactBuilder) 12.dp else 22.dp,
                end = if (compactBuilder) 12.dp else 22.dp,
                top = if (compactBuilder) 12.dp else 16.dp,
                bottom = 96.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (compactBuilder) 8.dp else 11.dp)
    ) {
        // 상단 .pane-title
        val isKo = isKoreanLocale()
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = tr("응시 조합 및 빠른 설정", "Subject Combination & Quick Setup"),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.35).sp,
                color = palette.tollInk2
            )
            Text(
                text = tr(
                    "여기서 체크한 과목만 다음(2단계) 목록에 표시됩니다",
                    "Only checked subjects appear in Step 2"
                ),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.tollMuted
            )
        }

        // 카드 1: 빠른 선택 (.quick-line — MODAL_QUICKLINE 투명도 & 정확한 HTML 라벨)
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_QUICKLINE,
            cornerRadius = cardRadius,
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = cardPadH, vertical = cardPadV),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("빠른 선택", "Quick Presets"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                    color = palette.tollMuted,
                    modifier = Modifier.widthIn(min = 80.dp)
                )
                listOf(
                    "all" to tr("전체 타종 선택 (기본)", "All Bells (Default)"),
                    "core_kmi" to tr("국·수·탐1 핵심 (준비·본령·종료전·종료)", "Kor·Math·Inq1 Core"),
                    "kor_4" to tr("1교시 국어 4단계", "P1 Korean (4 Stages)"),
                    "eng_listen" to tr("3교시 영어 (13:07 듣기평가 안내방송 및 본령)", "P3 English (13:07 Listening & Main)"),
                    "all_core" to tr("전 영역 핵심 단계", "All Sections (Core)"),
                    "reset_intervals" to tr("기본 간격 초기화", "Reset Intervals")
                ).forEach { (tpl, label) ->
                    CsatGlassPillButton(
                        palette = palette,
                        tier = CsatGlassTier.MODAL_CONTROL,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                        onClick = { onApplyQuickTemplate(tpl) }
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.controlInk
                        )
                    }
                }
            }
        }

        // 카드 2: 응시 조합 (.quick-line + 중첩 .subj-auto-box)
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_QUICKLINE,
            cornerRadius = cardRadius,
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = cardPadH, vertical = cardPadV),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("응시 조합", "Subjects"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                    color = palette.tollMuted,
                    modifier = Modifier.widthIn(min = 80.dp)
                )

                CsatGlassSurface(
                    palette = palette,
                    tier = CsatGlassTier.MODAL_NESTED,
                    cornerRadius = if (compactBuilder) 16.dp else 22.dp,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        SubjectComboCheckItem(tr("국어", "Korean"), "kor" in comboGroups, palette) { onToggleComboGroup("kor") }
                        SubjectComboCheckItem(tr("수학", "Math"), "math" in comboGroups, palette) { onToggleComboGroup("math") }
                        SubjectComboCheckItem(tr("영어", "English"), "eng" in comboGroups, palette) { onToggleComboGroup("eng") }
                        SubjectComboCheckItem(tr("한국사", "Korean History"), "hist" in comboGroups, palette) { onToggleComboGroup("hist") }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubjectComboCheckItem(tr("탐구", "Inquiry"), "inq" in comboGroups, palette) { onToggleComboGroup("inq") }
                            CsatGlassDropdownPill(
                                selectedLabel = if (isKo) "${comboInqCount}과목" else "$comboInqCount Subj.",
                                options = listOf(
                                    1 to tr("1과목", "1 Subj."),
                                    2 to tr("2과목", "2 Subj.")
                                ),
                                onSelect = onChangeInqCount,
                                palette = palette,
                                heightDp = 30.dp
                            )
                        }

                        SubjectComboCheckItem(tr("제2외국어/한문", "2nd Foreign Lang."), "lang" in comboGroups, palette) { onToggleComboGroup("lang") }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("밀도", "Density"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tollInk2
                            )
                            CsatGlassDropdownPill(
                                selectedLabel = when (comboDensity) {
                                    "core" -> tr("핵심 단계", "Core Stages")
                                    "min" -> tr("실전 최소", "Essential")
                                    else -> tr("전체 타종", "All Bells")
                                },
                                options = listOf(
                                    "all" to tr("전체 타종", "All Bells"),
                                    "core" to tr("핵심 단계 (예비·입실 제외)", "Core (No Entry/Prelim)"),
                                    "min" to tr("실전 최소 (본령·듣기·종료전·종료)", "Essential (Main·Listen·Warn·End)")
                                ),
                                onSelect = onChangeDensity,
                                palette = palette,
                                heightDp = 30.dp
                            )
                        }

                        CsatGlassPillButton(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                            onClick = onResetComboIntervals
                        ) {
                            Text(
                                text = tr("조합 간격 초기화", "Reset Intervals"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.controlInk
                            )
                        }
                    }
                }
            }
        }

        // 카드 3: 자주 쓰는 구성 (.quick-line.bookmark-modal-quickline)
        CsatGlassSurface(
            palette = palette,
            tier = CsatGlassTier.MODAL_QUICKLINE,
            cornerRadius = cardRadius,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = cardPadH, vertical = cardPadV),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 폴더 바 (.bookmark-modal-folder-bar)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("자주 쓰는 구성", "Saved Presets"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.25).sp,
                            color = palette.tollMuted,
                            modifier = Modifier.widthIn(min = 80.dp)
                        )
                        BookmarkFolderFilterPill(
                            label = if (isKo) "전체 (${state.bookmarks.size})" else "All (${state.bookmarks.size})",
                            active = state.activeBookmarkFolderId == "ALL",
                            palette = palette,
                            onClick = { onSelectBookmarkFolder("ALL") }
                        )
                        if (state.bookmarkFolders.isNotEmpty()) {
                            BookmarkFolderFilterPill(
                                label = if (isKo) "미분류 ($uncatCount)" else "Unfiled ($uncatCount)",
                                active = state.activeBookmarkFolderId == "UNFILED",
                                palette = palette,
                                onClick = { onSelectBookmarkFolder("UNFILED") }
                            )
                        }
                        state.bookmarkFolders.forEach { folder ->
                            val cnt = state.bookmarks.count { it.folderId == folder.id }
                            BookmarkFolderFilterPill(
                                label = "📁 ${folder.name} ($cnt)",
                                active = state.activeBookmarkFolderId == folder.id,
                                palette = palette,
                                onClick = { onSelectBookmarkFolder(folder.id) }
                            )
                        }
                        BookmarkFolderFilterPill(
                            label = if (isFolderCreateOpen) tr("닫기", "Close") else tr("+ 새 폴더", "+ New Folder"),
                            active = isFolderCreateOpen,
                            palette = palette,
                            onClick = { isFolderCreateOpen = !isFolderCreateOpen }
                        )
                    }
                }

                // 선택된 폴더 이름 변경 / 삭제 바
                if (activeFolderObj != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        if (editingFolderId == activeFolderObj.id) {
                            CsatGlassPillTextField(
                                value = editingFolderDraft,
                                onValueChange = { editingFolderDraft = it },
                                placeholder = tr("폴더 이름", "Folder name"),
                                palette = palette,
                                heightDp = 32.dp,
                                modifier = Modifier.width(160.dp)
                            )
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = {
                                    onRenameFolder(activeFolderObj.id, editingFolderDraft)
                                    editingFolderId = null
                                }
                            ) {
                                Text(tr("확인", "OK"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.controlInk)
                            }
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = { editingFolderId = null }
                            ) {
                                Text(tr("취소", "Cancel"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.controlInk)
                            }
                        } else {
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = {
                                    editingFolderId = activeFolderObj.id
                                    editingFolderDraft = activeFolderObj.name
                                }
                            ) {
                                Text(tr("폴더 이름 변경", "Rename Folder"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.controlInk)
                            }
                            CsatGlassPillButton(
                                palette = palette,
                                tier = CsatGlassTier.MODAL_CONTROL,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = { onDeleteFolder(activeFolderObj.id) }
                            ) {
                                Text(tr("폴더 삭제", "Delete Folder"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.dangerInk)
                            }
                        }
                    }
                }

                // 새 폴더 생성 인라인 행 (.bookmark-modal-folder-create)
                if (isFolderCreateOpen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CsatGlassPillTextField(
                            value = newFolderName,
                            onValueChange = { if (it.length <= 30) newFolderName = it },
                            placeholder = tr("새 북마크 폴더 이름", "New folder name"),
                            palette = palette,
                            heightDp = 32.dp,
                            modifier = Modifier.width(175.dp)
                        )
                        CsatGlassPillButton(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
                            onClick = {
                                if (newFolderName.isNotBlank()) {
                                    onCreateFolder(newFolderName.trim())
                                    newFolderName = ""
                                    isFolderCreateOpen = false
                                }
                            }
                        ) {
                            Text(tr("폴더 생성", "Create"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.controlInk)
                        }
                    }
                }

                // 북마크 목록 + 저장 입력 (.bookmark-modal-items-bar)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (filteredBookmarks.isEmpty()) {
                        Text(
                            text = if (state.bookmarks.isEmpty()) {
                                tr("저장된 구성이 없습니다.", "No saved presets.")
                            } else {
                                tr("이 폴더에 저장된 구성이 없습니다.", "No presets in this folder.")
                            },
                            fontSize = 12.sp,
                            color = palette.tollMuted,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    } else {
                        filteredBookmarks.forEach { bm ->
                            val folderName = bm.folderId?.let { fid ->
                                state.bookmarkFolders.firstOrNull { it.id == fid }?.name
                            }
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 30.dp)
                                    .csatLiquidGlass(palette, CsatGlassTier.MODAL_CONTROL, cornerRadius = 999.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable { onApplyBookmark(bm) }
                                        .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isKo) "${bm.name} (${bm.config.selectedIds.size}개)" else "${bm.name} (${bm.config.selectedIds.size})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.controlInk
                                    )
                                    if (state.activeBookmarkFolderId == "ALL" && folderName != null) {
                                        Text(
                                            text = "📁 $folderName",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.controlInk.copy(alpha = 0.78f),
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.07f))
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (state.bookmarkFolders.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 3.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (movingBookmarkId == bm.id) Color.Black.copy(alpha = 0.16f)
                                                else Color.Black.copy(alpha = 0.06f)
                                            )
                                            .clickable {
                                                movingBookmarkId = if (movingBookmarkId == bm.id) null else bm.id
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("📁", fontSize = 10.sp)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(14.dp)
                                        .background(palette.controlInk.copy(alpha = 0.18f))
                                )
                                Box(
                                    modifier = Modifier
                                        .clickable { onDeleteBookmark(bm) }
                                        .padding(start = 7.dp, end = 9.dp, top = 6.dp, bottom = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "×",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.controlInk.copy(alpha = 0.74f)
                                    )
                                }
                            }
                        }
                    }

                    // 저장 그룹 (.bookmark-modal-save-group)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.bookmarkFolders.isNotEmpty()) {
                            val unfiledLabel = tr("미분류", "Unfiled")
                            val targetLabel = saveTargetFolderId?.let { fid ->
                                state.bookmarkFolders.firstOrNull { it.id == fid }?.let { "📁 ${it.name}" }
                            } ?: unfiledLabel
                            val folderOptions = listOf<Pair<String?, String>>(null to unfiledLabel) +
                                state.bookmarkFolders.map { it.id to "📁 ${it.name}" }
                            CsatGlassDropdownPill(
                                selectedLabel = targetLabel,
                                options = folderOptions,
                                onSelect = { saveTargetFolderId = it },
                                palette = palette,
                                heightDp = 32.dp
                            )
                        }
                        CsatGlassPillTextField(
                            value = bmName,
                            onValueChange = { if (it.length <= 28) bmName = it },
                            placeholder = tr("현재 구성을 저장할 이름", "Preset name"),
                            palette = palette,
                            heightDp = 32.dp,
                            modifier = Modifier.width(175.dp)
                        )
                        CsatGlassPillButton(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
                            onClick = {
                                onSaveBookmark(bmName, saveTargetFolderId)
                                bmName = ""
                            }
                        ) {
                            Text(
                                text = tr("현재 구성 저장", "Save Preset"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.controlInk
                            )
                        }
                    }
                }

                // 폴더 이동 바 (.bookmark-modal-move-bar)
                val movingBm = movingBookmarkId?.let { mid -> state.bookmarks.firstOrNull { it.id == mid } }
                if (movingBm != null && state.bookmarkFolders.isNotEmpty()) {
                    HorizontalDivider(color = palette.divider)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isKo) "'${movingBm.name}' 이동할 폴더:" else "Move '${movingBm.name}' to:",
                            fontSize = 11.5.sp,
                            color = palette.tollMuted
                        )
                        BookmarkFolderFilterPill(
                            label = tr("미분류", "Unfiled"),
                            active = movingBm.folderId == null,
                            palette = palette,
                            onClick = {
                                onMoveBookmarkToFolder(movingBm.id, null)
                                movingBookmarkId = null
                            }
                        )
                        state.bookmarkFolders.forEach { folder ->
                            BookmarkFolderFilterPill(
                                label = "📁 ${folder.name}",
                                active = movingBm.folderId == folder.id,
                                palette = palette,
                                onClick = {
                                    onMoveBookmarkToFolder(movingBm.id, folder.id)
                                    movingBookmarkId = null
                                }
                            )
                        }
                        BookmarkFolderFilterPill(
                            label = tr("닫기", "Close"),
                            active = false,
                            palette = palette,
                            onClick = { movingBookmarkId = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkFolderFilterPill(
    label: String,
    active: Boolean,
    palette: CsatVisualPalette,
    onClick: () -> Unit
) {
    CsatGlassPillButton(
        palette = palette,
        tier = if (active) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.MODAL_CONTROL,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        onClick = onClick
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (active) palette.controlActiveInk else palette.controlInk
        )
    }
}

@Composable
private fun SubjectComboCheckItem(
    label: String,
    checked: Boolean,
    palette: CsatVisualPalette,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier.clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        CsatGlassCheckbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            palette = palette,
            sizeDp = 17.dp,
            isStep1Variant = true
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.tollInk2
        )
    }
}

/**
 * 2단계: 진행할 영역 및 타종 단계 선택 (.left-pane.step-single-pane)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderStep2View(
    draft: CsatSequenceConfig,
    visibleGroupIds: Set<String>,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    compactBuilder: Boolean,
    onGoStep1: () -> Unit,
    onMutateDraft: ((CsatSequenceConfig) -> CsatSequenceConfig) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var collapsedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectedSet = remember(draft.selectedIds) { draft.selectedIds.toSet() }

    val enabledGroups = remember(visibleGroupIds) {
        CsatEmbeddedData.SUBJECT_GROUPS.filter { it.id in visibleGroupIds }
    }
    val enabledNodes = remember(visibleGroupIds) {
        CsatEmbeddedData.CUE_NODES.filter { it.groupId in visibleGroupIds }
    }

    val displayedGroupsWithNodes = remember(enabledGroups, searchQuery) {
        val q = searchQuery.trim()
        enabledGroups.mapNotNull { group ->
            val nodes = CsatEmbeddedData.CUE_NODES.filter { node ->
                node.groupId == group.id &&
                    (q.isBlank() ||
                        node.period.contains(q, ignoreCase = true) ||
                        node.subject.contains(q, ignoreCase = true) ||
                        node.title.contains(q, ignoreCase = true) ||
                        node.stageLabel.contains(q, ignoreCase = true) ||
                        AppLocale.localizeCsatText(node.subject, false).contains(q, ignoreCase = true) ||
                        AppLocale.localizeCsatText(node.title, false).contains(q, ignoreCase = true) ||
                        AppLocale.localizeCsatText(node.stageLabel, false).contains(q, ignoreCase = true) ||
                        (node.bellCode?.contains(q, ignoreCase = true)
                            ?: ("영어 듣기".contains(q, ignoreCase = true) || "listening".contains(q, ignoreCase = true))) ||
                        node.timeStr.contains(q, ignoreCase = true))
            }
            if (q.isNotBlank() && nodes.isEmpty()) null else group to nodes
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = if (compactBuilder) 12.dp else 22.dp,
            end = if (compactBuilder) 12.dp else 22.dp,
            top = if (compactBuilder) 12.dp else 16.dp,
            bottom = 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(if (compactBuilder) 10.dp else 12.dp)
    ) {
        // .pane-title
        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tr("진행할 영역 및 타종 단계 선택", "Select Exam Sections & Bell Stages"),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.35).sp,
                    color = palette.tollInk2
                )
                Text(
                    text = tr(
                        "응시 조합에서 체크한 과목만 표시됩니다 · 영역별 필요한 단계만 선택",
                        "Shows subjects checked in Step 1 · Pick needed stages per section"
                    ),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.tollMuted
                )
            }
        }

        if (enabledGroups.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                        .background(palette.quickLineFill, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = tr(
                                "1단계(응시 조합)에서 체크된 과목이 없습니다. 이전 단계에서 진행할 과목을 먼저 체크해 주세요.",
                                "No subjects selected in Step 1. Please select subjects first."
                            ),
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = palette.tollMuted
                        )
                        CsatGlassPillButton(
                            palette = palette,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                            onClick = onGoStep1
                        ) {
                            Text(tr("1단계(응시 조합)로 이동", "Go to Step 1 (Subjects)"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.controlInk)
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // .left-tools-panel (검색 + 단계 유형별 일괄 토글 칩)
        item {
            CsatGlassSurface(
                palette = palette,
                tier = CsatGlassTier.MODAL_CARD,
                cornerRadius = 15.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(35.dp)
                            .csatLiquidGlass(palette, CsatGlassTier.MODAL_INPUT, cornerRadius = 999.dp)
                            .padding(start = 11.dp, end = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Canvas(modifier = Modifier.size(15.dp)) {
                                val r = size.minDimension * 0.34f
                                val c = Offset(size.width * 0.42f, size.height * 0.42f)
                                drawCircle(
                                    color = palette.tollMuted,
                                    radius = r,
                                    center = c,
                                    style = Stroke(width = 1.8.dp.toPx())
                                )
                                drawLine(
                                    color = palette.tollMuted,
                                    start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
                                    end = Offset(size.width * 0.88f, size.height * 0.88f),
                                    strokeWidth = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = tr("과목명, 단계명, 타종 번호, 시각 검색", "Search subject, stage, bell code, or time"),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.tollMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.tollInk
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.tollInk),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // .stage-type-bar (HTML: 클릭 시 보이는 그룹 내 해당 유형 전체 일괄 토글)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CsatEmbeddedData.STAGE_TYPE_META.forEach { meta ->
                            val matchingIds = enabledNodes.filter { it.stageType == meta.id }.map { it.id }
                            if (matchingIds.isEmpty()) return@forEach
                            val allActive = matchingIds.all { it in selectedSet }
                            CsatGlassPillButton(
                                palette = palette,
                                tier = if (allActive) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.MODAL_CONTROL,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                onClick = {
                                    onMutateDraft { cur ->
                                        val set = cur.selectedIds.toMutableSet()
                                        if (allActive) set.removeAll(matchingIds.toSet()) else set.addAll(matchingIds)
                                        cur.copy(selectedIds = set.toList())
                                    }
                                },
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text(
                                    text = localizeCsat(meta.label),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (allActive) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (allActive) palette.controlActiveInk else palette.controlInk
                                )
                            }
                        }
                    }
                }
            }
        }

        if (displayedGroupsWithNodes.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                        .background(palette.quickLineFill, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("검색 조건에 일치하는 타종 단계가 없습니다.", "No bell stages match your search."),
                        fontSize = 13.sp,
                        color = palette.tollMuted
                    )
                }
            }
        } else if (metrics.useTwoColAreaGrid) {
            val pairedGroups = displayedGroupsWithNodes.chunked(2)
            items(pairedGroups.size, key = { idx -> pairedGroups[idx].joinToString("_") { it.first.id } }) { pairIdx ->
                val pair = pairedGroups[pairIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    pair.forEach { (group, groupNodes) ->
                        BuilderStep2AreaCard(
                            group = group,
                            groupNodes = groupNodes,
                            selectedSet = selectedSet,
                            isCollapsed = group.id in collapsedGroups && searchQuery.isBlank(),
                            palette = palette,
                            onToggleCollapse = {
                                collapsedGroups = if (group.id in collapsedGroups) {
                                    collapsedGroups - group.id
                                } else {
                                    collapsedGroups + group.id
                                }
                            },
                            onMutateDraft = onMutateDraft,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(displayedGroupsWithNodes, key = { it.first.id }) { (group, groupNodes) ->
                BuilderStep2AreaCard(
                    group = group,
                    groupNodes = groupNodes,
                    selectedSet = selectedSet,
                    isCollapsed = group.id in collapsedGroups && searchQuery.isBlank(),
                    palette = palette,
                    onToggleCollapse = {
                        collapsedGroups = if (group.id in collapsedGroups) {
                            collapsedGroups - group.id
                        } else {
                            collapsedGroups + group.id
                        }
                    },
                    onMutateDraft = onMutateDraft,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BuilderStep2AreaCard(
    group: CsatSubjectGroup,
    groupNodes: List<CsatCueNode>,
    selectedSet: Set<String>,
    isCollapsed: Boolean,
    palette: CsatVisualPalette,
    onToggleCollapse: () -> Unit,
    onMutateDraft: ((CsatSequenceConfig) -> CsatSequenceConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val allGroupNodes = remember(group.id) {
        CsatEmbeddedData.CUE_NODES.filter { it.groupId == group.id }
    }
    val allGroupIds = remember(allGroupNodes) { allGroupNodes.map { it.id } }
    val selectedInGroup = allGroupIds.count { it in selectedSet }
    val allChecked = allGroupIds.isNotEmpty() && selectedInGroup == allGroupIds.size
    val indeterminate = selectedInGroup in 1 until allGroupIds.size
    val coreIds = remember(allGroupNodes) {
        allGroupNodes.filter { it.isCoreExamStage }.map { it.id }
    }
    val allCoreSelected = coreIds.isNotEmpty() && coreIds.all { it in selectedSet } && selectedInGroup == coreIds.size

    val cardRadius = 17.dp
    Column(
        modifier = modifier
            .drawBehind {
                val r = cardRadius.toPx()
                drawRoundRect(
                    color = palette.areaCardFill,
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = if (palette.isDark) 0.08f else 0.34f),
                        0.28f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = if (palette.isDark) 0.08f else 0.02f)
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    color = palette.areaCardRim,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .clip(RoundedCornerShape(cardRadius))
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 9.dp)
    ) {
        // .area-head
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
                .padding(bottom = if (isCollapsed) 0.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        onMutateDraft { cur ->
                            val next = if (allChecked) {
                                cur.selectedIds.filterNot { it in allGroupIds }
                            } else {
                                (cur.selectedIds + allGroupIds).distinct()
                            }
                            cur.copy(selectedIds = next)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CsatGlassCheckbox(
                    checked = allChecked,
                    indeterminate = indeterminate,
                    onCheckedChange = {
                        onMutateDraft { cur ->
                            val next = if (allChecked) {
                                cur.selectedIds.filterNot { it in allGroupIds }
                            } else {
                                (cur.selectedIds + allGroupIds).distinct()
                            }
                            cur.copy(selectedIds = next)
                        }
                    },
                    palette = palette,
                    sizeDp = 19.dp,
                    isStep1Variant = false
                )
                Text(
                    text = "${localizeCsat(group.label)} ($selectedInGroup/${allGroupIds.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = palette.tollInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CsatGlassPillButton(
                    palette = palette,
                    tier = if (allCoreSelected) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.MODAL_CONTROL,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    onClick = {
                        onMutateDraft { cur ->
                            val set = cur.selectedIds.toMutableSet()
                            set.removeAll(allGroupIds.toSet())
                            if (!allCoreSelected) set.addAll(coreIds)
                            cur.copy(selectedIds = set.toList())
                        }
                    }
                ) {
                    Text(
                        text = tr("핵심 단계", "Core"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (allCoreSelected) palette.controlActiveInk else palette.controlInk
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleCollapse)
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isCollapsed) tr("펼치기", "Expand") else tr("접기", "Collapse"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tollMuted
                    )
                }
            }
        }

        if (!isCollapsed) {
            HorizontalDivider(color = palette.dividerSoft, modifier = Modifier.padding(bottom = 5.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                groupNodes.forEach { node ->
                    val isChecked = node.id in selectedSet
                    val rowScale by animateFloatAsState(
                        targetValue = if (isChecked) 1.0f else 0.945f,
                        animationSpec = tween(220),
                        label = "stageRowScale"
                    )
                    val rowAlpha by animateFloatAsState(
                        targetValue = if (isChecked) 1.0f else 0.88f,
                        animationSpec = tween(200),
                        label = "stageRowAlpha"
                    )
                    val rowBg = if (isChecked) palette.stageRowSelectedFill else palette.stageRowFill
                    val codeTag = if (node.bellCode != null) "[${node.bellCode}] " else tr("[영어 듣기] ", "[Listening] ")

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .graphicsLayer {
                                scaleX = rowScale
                                scaleY = rowScale
                                alpha = rowAlpha
                            }
                            .drawBehind {
                                val r = size.height * 0.5f
                                drawRoundRect(
                                    color = rowBg,
                                    cornerRadius = CornerRadius(r, r)
                                )
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to Color.White.copy(alpha = if (palette.isDark) 0.14f else 0.42f),
                                        0.26f to Color.Transparent,
                                        0.86f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = if (palette.isDark) 0.14f else 0.06f)
                                    ),
                                    cornerRadius = CornerRadius(r, r)
                                )
                            }
                            .clip(CircleShape)
                            .clickable {
                                onMutateDraft { cur ->
                                    val next = if (isChecked) {
                                        cur.selectedIds.filterNot { it == node.id }
                                    } else {
                                        cur.selectedIds + node.id
                                    }
                                    cur.copy(selectedIds = next)
                                }
                            }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        CsatGlassCheckbox(
                            checked = isChecked,
                            onCheckedChange = {
                                onMutateDraft { cur ->
                                    val next = if (isChecked) {
                                        cur.selectedIds.filterNot { it == node.id }
                                    } else {
                                        cur.selectedIds + node.id
                                    }
                                    cur.copy(selectedIds = next)
                                }
                            },
                            palette = palette,
                            sizeDp = 18.dp,
                            isStep1Variant = false
                        )
                        Text(
                            text = localizeCsat(node.stageLabel),
                            fontSize = 12.5.sp,
                            lineHeight = 16.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.25).sp,
                            color = palette.tollInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$codeTag${node.timeStr}",
                            fontFamily = CsatOutfit,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.tollMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 타종 예약 설정 1단계 전용:
 * - 타종 창의 옵션 -> 타종 설정(3단계 빌더)을 그대로 제공하되,
 *   타종 창의 독립 색상 모드(라이트/다크/세피아)가 아닌 앱 메인 '설정'에서 지정한 색상 모드 팔레트로 렌더링합니다.
 * - 하단에 '어떤 시점부터 울릴 것인지(시작 시점 설정)' 선택 바를 제공하여 예약 시각 도달 시 지정한 타종 시점부터 자동 Start 되도록 구성합니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CsatReservationBuilderContent(
    headerTitle: String,
    headerRightControls: @Composable () -> Unit,
    initialConfig: CsatSequenceConfig,
    selectedStartNodeId: String?,
    onSelectStartNodeId: (String) -> Unit,
    palette: CsatVisualPalette,
    metrics: CsatAdaptiveMetrics,
    previewState: CsatPreviewState,
    onTogglePreviewBell: (String) -> Unit,
    onCancel: () -> Unit,
    onProceedToOptions: (CsatSequenceConfig, String?) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var builderStep by remember { mutableIntStateOf(1) }
    var draft by remember(initialConfig) {
        mutableStateOf(CsatSequenceEngine.validateConfig(initialConfig))
    }
    val undoStack = remember { androidx.compose.runtime.mutableStateListOf<CsatSequenceConfig>() }
    val redoStack = remember { androidx.compose.runtime.mutableStateListOf<CsatSequenceConfig>() }

    var bookmarks by remember { mutableStateOf(CsatPrefsStorage.loadBookmarks(context)) }
    var bookmarkFolders by remember { mutableStateOf(CsatPrefsStorage.loadBookmarkFolders(context)) }
    var activeBookmarkFolderId by remember { mutableStateOf("ALL") }

    fun mutateDraft(mutator: (CsatSequenceConfig) -> CsatSequenceConfig) {
        val next = CsatSequenceEngine.validateConfig(mutator(draft))
        if (next != draft) {
            undoStack.add(draft)
            if (undoStack.size > 40) undoStack.removeAt(0)
            redoStack.clear()
            draft = next
        }
    }

    val analysis = remember(draft) { CsatSequenceEngine.analyzeSequenceConfig(draft) }
    val compactBuilder = metrics.isCompactBuilder

    // 시작 시점이 현재 선택된 타종 목록에 없으면 첫 번째 타종으로 자동 보정
    val effectiveStartNodeId = remember(analysis.rows, selectedStartNodeId) {
        val exists = selectedStartNodeId != null && analysis.rows.any { it.node.id == selectedStartNodeId }
        if (exists) selectedStartNodeId else analysis.rows.firstOrNull()?.node?.id
    }

    androidx.compose.runtime.LaunchedEffect(effectiveStartNodeId) {
        if (effectiveStartNodeId != null && effectiveStartNodeId != selectedStartNodeId) {
            onSelectStartNodeId(effectiveStartNodeId)
        }
    }

    var comboGroups by remember(draft.selectedIds) {
        val selectedGroupIds = draft.selectedIds.mapNotNull { CsatEmbeddedData.CUE_NODE_BY_ID[it]?.groupId }.toSet()
        val init = buildSet {
            if ("kor" in selectedGroupIds) add("kor")
            if ("math" in selectedGroupIds) add("math")
            if ("eng" in selectedGroupIds) add("eng")
            if ("hist" in selectedGroupIds) add("hist")
            if ("inq1" in selectedGroupIds || "inq2" in selectedGroupIds) add("inq")
            if ("lang" in selectedGroupIds) add("lang")
        }
        mutableStateOf(init)
    }
    var comboInqCount by remember(draft.selectedIds) {
        val hasInq2 = draft.selectedIds.any { CsatEmbeddedData.CUE_NODE_BY_ID[it]?.groupId == "inq2" }
        mutableIntStateOf(if (hasInq2) 2 else 1)
    }
    var comboDensity by remember { mutableStateOf("all") }

    val visibleGroupIds = remember(comboGroups, comboInqCount) {
        buildSet {
            if ("kor" in comboGroups) add("kor")
            if ("math" in comboGroups) add("math")
            if ("eng" in comboGroups) add("eng")
            if ("hist" in comboGroups) add("hist")
            if ("inq" in comboGroups) {
                add("inq1")
                if (comboInqCount >= 2) add("inq2")
            }
            if ("lang" in comboGroups) add("lang")
        }
    }

    fun applyComboUpdate(groups: Set<String>, inqCount: Int, density: String, resetIntervals: Boolean = false) {
        comboGroups = groups
        comboInqCount = inqCount
        comboDensity = density
        if (groups.isNotEmpty()) {
            mutateDraft { cur ->
                CsatSequenceEngine.buildComboConfig(
                    selectedGroups = groups,
                    inquiryCount = inqCount,
                    density = density,
                    keepIntervalsFrom = if (resetIntervals) null else cur
                )
            }
        }
    }

    val syntheticState = remember(
        draft,
        builderStep,
        undoStack.size,
        redoStack.size,
        bookmarks,
        bookmarkFolders,
        activeBookmarkFolderId
    ) {
        CsatTimerUiState(
            customConfig = draft,
            builderDraft = draft,
            isBuilderOpen = true,
            builderStep = builderStep,
            canUndoDraft = undoStack.isNotEmpty(),
            canRedoDraft = redoStack.isNotEmpty(),
            bookmarks = bookmarks,
            bookmarkFolders = bookmarkFolders,
            activeBookmarkFolderId = activeBookmarkFolderId
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. 상단 헤더: 좌측 제목 + Undo/Redo, 우측 [타종 | 사운드] 세그먼트 버튼 및 켜짐/꺼짐 토글
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compactBuilder) 14.dp else 20.dp,
                        end = if (compactBuilder) 12.dp else 20.dp,
                        top = if (compactBuilder) 12.dp else 14.dp,
                        bottom = if (compactBuilder) 10.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = headerTitle,
                            fontSize = if (compactBuilder) 16.sp else 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            color = palette.tollInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tr(
                                "1단계: 예약할 타종 구성 및 울림 시작 시점 설정",
                                "Step 1: Configure bell sequence & start stage"
                            ),
                            fontSize = 11.5.sp,
                            color = palette.tollMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        CsatGlassCircleButton(
                            palette = palette,
                            sizeDp = 32.dp,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            enabled = undoStack.isNotEmpty(),
                            onClick = {
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                    if (undoStack.isNotEmpty()) {
                                        val prev = undoStack.removeAt(undoStack.lastIndex)
                                        redoStack.add(draft)
                                        draft = prev
                                    }
                                }
                            },
                            modifier = Modifier.graphicsLayer { alpha = if (undoStack.isNotEmpty()) 1f else 0.36f }
                        ) {
                            CsatUndoRedoIcon(isRedo = false, color = palette.controlInk, sizeDp = 13.dp)
                        }
                        CsatGlassCircleButton(
                            palette = palette,
                            sizeDp = 32.dp,
                            tier = CsatGlassTier.MODAL_CONTROL,
                            enabled = redoStack.isNotEmpty(),
                            onClick = {
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                    if (redoStack.isNotEmpty()) {
                                        val next = redoStack.removeAt(redoStack.lastIndex)
                                        undoStack.add(draft)
                                        draft = next
                                    }
                                }
                            },
                            modifier = Modifier.graphicsLayer { alpha = if (redoStack.isNotEmpty()) 1f else 0.36f }
                        ) {
                            CsatUndoRedoIcon(isRedo = true, color = palette.controlInk, sizeDp = 13.dp)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))
                headerRightControls()
            }

            HorizontalDivider(color = palette.divider)

            // 2. 3열 스테퍼 바 (.builder-stepper)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .padding(
                        horizontal = if (metrics.useHorizontalStepper) 18.dp else 10.dp,
                        vertical = if (metrics.useHorizontalStepper) 8.dp else 6.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (metrics.useHorizontalStepper) 8.dp else 5.dp)
            ) {
                val steps = listOf(
                    1 to tr("응시 조합 · 빠른 설정", "Subjects · Quick Setup"),
                    2 to tr("진행할 영역 및 타종 단계 선택", "Select Sections & Stages"),
                    3 to tr("선택된 타종 진행 순서 및 시간 간격 · 시각 설정", "Order, Intervals & Times")
                )
                steps.forEach { (stepNum, title) ->
                    val active = builderStep == stepNum
                    val done = stepNum < builderStep
                    val tabBg = if (active) palette.stepTabActiveBg else palette.stepTabInactiveBg
                    val tabInk = if (active) palette.stepTabActiveInk else palette.stepTabInactiveInk
                    val tabCorner = if (metrics.useHorizontalStepper) 14.dp else 12.dp

                    val tabModifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .drawBehind {
                            val rPx = tabCorner.toPx()
                            drawRoundRect(
                                color = tabBg,
                                cornerRadius = CornerRadius(rPx, rPx)
                            )
                            drawRoundRect(
                                color = palette.divider,
                                topLeft = Offset(0.5f, 0.5f),
                                size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius(rPx, rPx),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        .clip(RoundedCornerShape(tabCorner))
                        .clickable {
                            if (stepNum >= 2) {
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                    builderStep = stepNum
                                }
                            } else {
                                builderStep = stepNum
                            }
                        }
                        .padding(
                            horizontal = if (metrics.useHorizontalStepper) 11.dp else 8.dp,
                            vertical = if (metrics.useHorizontalStepper) 7.dp else 6.dp
                        )

                    if (metrics.useHorizontalStepper) {
                        Row(
                            modifier = tabModifier,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            StepNumberBadge(
                                number = stepNum,
                                active = active,
                                done = done,
                                sizeDp = 23.dp,
                                palette = palette
                            )
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                lineHeight = 15.5.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                                letterSpacing = (-0.25).sp,
                                color = tabInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column(
                            modifier = tabModifier,
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Top),
                            horizontalAlignment = Alignment.Start
                        ) {
                            StepNumberBadge(
                                number = stepNum,
                                active = active,
                                done = done,
                                sizeDp = 20.dp,
                                palette = palette
                            )
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                                letterSpacing = (-0.25).sp,
                                color = tabInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            // 3. 단계별 본문
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (builderStep) {
                    1 -> BuilderStep1View(
                        state = syntheticState,
                        palette = palette,
                        compactBuilder = compactBuilder,
                        comboGroups = comboGroups,
                        comboInqCount = comboInqCount,
                        comboDensity = comboDensity,
                        onApplyQuickTemplate = { tpl ->
                            mutateDraft { cur -> CsatSequenceEngine.applyQuickTemplate(tpl, cur) }
                            when (tpl) {
                                "all" -> {
                                    comboGroups = setOf("kor", "math", "eng", "hist", "inq", "lang")
                                    comboInqCount = 2
                                    comboDensity = "all"
                                }
                                "core_kmi" -> {
                                    comboGroups = setOf("kor", "math", "inq")
                                    comboInqCount = 1
                                    comboDensity = "core"
                                }
                                "kor_4" -> {
                                    comboGroups = setOf("kor")
                                    comboDensity = "core"
                                }
                                "eng_listen" -> {
                                    comboGroups = setOf("eng")
                                    comboDensity = "core"
                                }
                                "all_core" -> {
                                    comboGroups = setOf("kor", "math", "eng", "hist", "inq", "lang")
                                    comboInqCount = 2
                                    comboDensity = "core"
                                }
                            }
                        },
                        onToggleComboGroup = { groupKey ->
                            val next = if (groupKey in comboGroups) comboGroups - groupKey else comboGroups + groupKey
                            comboGroups = next
                            if (next.isEmpty()) {
                                mutateDraft { it.copy(selectedIds = emptyList()) }
                            } else {
                                applyComboUpdate(next, comboInqCount, comboDensity)
                            }
                        },
                        onChangeInqCount = { cnt ->
                            applyComboUpdate(comboGroups + "inq", cnt, comboDensity)
                        },
                        onChangeDensity = { dens ->
                            applyComboUpdate(comboGroups, comboInqCount, dens)
                        },
                        onResetComboIntervals = {
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                applyComboUpdate(comboGroups, comboInqCount, comboDensity, resetIntervals = true)
                            }
                        },
                        onSelectBookmarkFolder = { folderId ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                activeBookmarkFolderId = folderId
                            }
                        },
                        onCreateFolder = { name ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val trimmed = name.trim()
                                if (trimmed.isNotEmpty()) {
                                    val folder = CsatBookmarkFolder(id = "fld_${System.currentTimeMillis()}", name = trimmed)
                                    val updated = bookmarkFolders + folder
                                    bookmarkFolders = updated
                                    activeBookmarkFolderId = folder.id
                                    CsatPrefsStorage.saveBookmarkFolders(context, updated)
                                }
                            }
                        },
                        onRenameFolder = { folderId, newName ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val trimmed = newName.trim()
                                if (trimmed.isNotEmpty()) {
                                    val updated = bookmarkFolders.map { if (it.id == folderId) it.copy(name = trimmed) else it }
                                    bookmarkFolders = updated
                                    CsatPrefsStorage.saveBookmarkFolders(context, updated)
                                }
                            }
                        },
                        onDeleteFolder = { folderId ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val updatedFolders = bookmarkFolders.filterNot { it.id == folderId }
                                val updatedBookmarks = bookmarks.map { if (it.folderId == folderId) it.copy(folderId = null) else it }
                                bookmarkFolders = updatedFolders
                                bookmarks = updatedBookmarks
                                if (activeBookmarkFolderId == folderId) activeBookmarkFolderId = "ALL"
                                CsatPrefsStorage.saveBookmarkFolders(context, updatedFolders)
                                CsatPrefsStorage.saveBookmarks(context, updatedBookmarks)
                            }
                        },
                        onApplyBookmark = { bm ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                mutateDraft { bm.config }
                            }
                        },
                        onDeleteBookmark = { bm ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val updated = bookmarks.filterNot { it.id == bm.id }
                                bookmarks = updated
                                CsatPrefsStorage.saveBookmarks(context, updated)
                            }
                        },
                        onMoveBookmarkToFolder = { bmId, targetFolderId ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val updated = bookmarks.map { if (it.id == bmId) it.copy(folderId = targetFolderId) else it }
                                bookmarks = updated
                                CsatPrefsStorage.saveBookmarks(context, updated)
                            }
                        },
                        onSaveBookmark = { name, folderId ->
                            PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                val trimmed = name.trim()
                                if (trimmed.isNotEmpty()) {
                                    val resolvedFolder = folderId ?: activeBookmarkFolderId.takeIf { it != "ALL" && it != "UNFILED" }
                                    val newBm = CsatBookmark(
                                        id = "bm_${System.currentTimeMillis()}",
                                        name = trimmed,
                                        folderId = resolvedFolder,
                                        config = draft
                                    )
                                    val updated = bookmarks + newBm
                                    bookmarks = updated
                                    CsatPrefsStorage.saveBookmarks(context, updated)
                                }
                            }
                        }
                    )

                    2 -> BuilderStep2View(
                        draft = draft,
                        visibleGroupIds = visibleGroupIds,
                        palette = palette,
                        metrics = metrics,
                        compactBuilder = compactBuilder,
                        onGoStep1 = { builderStep = 1 },
                        onMutateDraft = ::mutateDraft
                    )

                    else -> CsatBuilderStep3Content(
                        draft = draft,
                        analysis = analysis,
                        palette = palette,
                        metrics = metrics,
                        previewState = previewState,
                        onTogglePreviewBell = onTogglePreviewBell,
                        onGoStep2 = { builderStep = 2 },
                        onMutateDraft = ::mutateDraft
                    )
                }
            }

            // 4. 하단 시작 시점 설정 바 (어떤 시점부터 울릴 것인지 선택) + 플로팅 푸터
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.modalBgBottom)
            ) {
                HorizontalDivider(color = palette.divider)

                // 어떤 시점부터 울릴 것인지 선택 바
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (compactBuilder) 12.dp else 18.dp,
                            vertical = if (compactBuilder) 7.dp else 9.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val isKo = isKoreanLocale()
                    val selectedRowIndex = analysis.rows.indexOfFirst { it.node.id == effectiveStartNodeId }.let { if (it >= 0) it else 0 }
                    val selectedRow = analysis.rows.getOrNull(selectedRowIndex)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("울림 시작 시점 설정 (예약 시각에 시작할 타종 단계)", "Start Stage (First bell at scheduled time)"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.tollInk
                        )
                        if (selectedRow != null) {
                            Text(
                                text = "${if (isKo) "시작" else "Start"}: #${selectedRowIndex + 1} ${localizeCsat(selectedRow.node.groupLabel)} · ${localizeCsat(selectedRow.node.stageLabel)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.tollInk2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (analysis.rows.isEmpty()) {
                        Text(
                            text = tr("타종 단계를 1개 이상 선택하면 시작 시점을 지정할 수 있습니다.", "Select at least 1 bell stage to pick a start point."),
                            fontSize = 11.sp,
                            color = palette.tollMuted
                        )
                    } else {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(analysis.rows.size) { idx ->
                                val row = analysis.rows[idx]
                                val isStartTarget = row.node.id == effectiveStartNodeId
                                val chipBg = if (isStartTarget) palette.ctaSaveBg else palette.stepTabInactiveBg
                                val chipFg = if (isStartTarget) palette.ctaSaveInk else palette.tollInk
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(chipBg)
                                        .border(
                                            width = 1.dp,
                                            color = if (isStartTarget) palette.ctaSaveBg else palette.divider,
                                            shape = RoundedCornerShape(999.dp)
                                        )
                                        .clickable {
                                            if (idx == 0) {
                                                onSelectStartNodeId(row.node.id)
                                            } else {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                                    onSelectStartNodeId(row.node.id)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${localizeCsat(row.node.groupLabel)} · ${localizeCsat(row.node.stageLabel)}",
                                        fontSize = 11.sp,
                                        fontWeight = if (isStartTarget) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = chipFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.dividerSoft)

                // 하단 액션 푸터
                val isKoFooter = isKoreanLocale()
                val totalMin = analysis.totalSec / 60
                val hrPart = totalMin / 60
                val minPart = totalMin % 60
                val durationStr = if (isKoFooter) {
                    if (analysis.totalSec in 1..59) {
                        "${analysis.totalSec}초"
                    } else if (hrPart > 0) {
                        "${hrPart}시간 ${minPart}분"
                    } else {
                        "${totalMin}분"
                    }
                } else {
                    if (analysis.totalSec in 1..59) {
                        "${analysis.totalSec}s"
                    } else if (hrPart > 0) {
                        "${hrPart}h ${minPart}m"
                    } else {
                        "${totalMin}m"
                    }
                }
                val summaryText = buildAnnotatedString {
                    append(if (isKoFooter) "선택된 타종: " else "Selected: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = palette.tollInk)) {
                        append(if (isKoFooter) "${analysis.rows.size}개" else "${analysis.rows.size}")
                    }
                    append(if (isKoFooter) " · 총 진행: " else " · Total: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = palette.tollInk)) {
                        append(durationStr)
                    }
                }

                val btnH = if (compactBuilder) 36.dp else 40.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (compactBuilder) 12.dp else 18.dp,
                            vertical = if (compactBuilder) 8.dp else 10.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (!compactBuilder) {
                        Text(
                            text = summaryText,
                            fontSize = 12.sp,
                            color = palette.tollInk2,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = if (compactBuilder) Modifier.fillMaxWidth() else Modifier
                    ) {
                        FooterControlPillButton(
                            label = tr("취소", "Cancel"),
                            palette = palette,
                            heightDp = btnH,
                            horizontalPadDp = if (compactBuilder) 13.dp else 16.dp,
                            onClick = onCancel
                        )
                        if (builderStep > 1) {
                            FooterControlPillButton(
                                label = tr("이전", "Back"),
                                palette = palette,
                                heightDp = btnH,
                                horizontalPadDp = if (compactBuilder) 13.dp else 16.dp,
                                onClick = { builderStep -= 1 }
                            )
                        }
                        if (builderStep < 3) {
                            BuilderPillCtaButton(
                                label = tr("다음", "Next"),
                                isSave = true,
                                showRightChevron = true,
                                enabled = true,
                                compact = compactBuilder,
                                palette = palette,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                        builderStep += 1
                                    }
                                }
                            )
                        } else {
                            BuilderPillCtaButton(
                                label = tr("예약 옵션 설정", "Schedule Options"),
                                isSave = true,
                                showRightChevron = true,
                                enabled = analysis.rows.isNotEmpty(),
                                compact = compactBuilder,
                                palette = palette,
                                onClick = {
                                    onProceedToOptions(draft, effectiveStartNodeId)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

