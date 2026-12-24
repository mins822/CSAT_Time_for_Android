package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.SeriesSeasonSpec
import com.example.ui.components.ClothLiftShape
import com.example.utils.tr

/**
 * 앱 전반의 ClothLift 모노크롬 기조에 맞춘 완전 알약형(Pill) 텍스트 입력창.
 * - 각진 OutlinedTextField 테두리나 불필요한 예시 placeholder 텍스트를 제거하고
 *   부드러운 ClothLift 음영과 깔끔한 내부 입력 필드로 구성됩니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClothPillTextField(
    id: String,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    suffixLabel: String? = null,
    onSuffixClick: (() -> Unit)? = null,
    badgeLabel: String? = null,
    helperText: String? = null,
    placeholder: String? = null,
    suggestions: List<String> = emptyList(),
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }

    val fieldSurfaceColor by animateColorAsState(
        targetValue = when {
            readOnly -> if (isDark) colorScheme.surfaceVariant.copy(alpha = 0.52f) else colorScheme.surfaceVariant.copy(alpha = 0.58f)
            isFocused -> if (isDark) colorScheme.surface else colorScheme.surfaceContainerLowest
            else -> if (isDark) colorScheme.surfaceVariant.copy(alpha = 0.72f) else colorScheme.surface.copy(alpha = 0.88f)
        },
        animationSpec = tween(160),
        label = "clothFieldBg"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label.isNotBlank() || !badgeLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (label.isNotBlank()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isFocused) colorScheme.primary else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Spacer(modifier = Modifier.width(0.dp))
                }
                if (!badgeLabel.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        if (!helperText.isNullOrBlank()) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .settingsClothPill(
                    id = id,
                    lift = if (isFocused) 0.72f else 0.48f,
                    shape = ClothLiftShape.Pill
                )
                .clip(CircleShape)
                .background(fieldSurfaceColor)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = { if (!readOnly) onValueChange(it) },
                    readOnly = readOnly,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                                Text(
                                    text = placeholder,
                                    style = TextStyle(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { isFocused = it.isFocused }
                )

                // 강좌 제공처, 강사 등 추천 목록을 텍스트 입력창 내부, 'x' 버튼 옆에 배치
                if (!readOnly && suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        suggestions.take(3).forEachIndexed { idx, candidate ->
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onValueChange(candidate) }
                                    .testTag("${id}_suggestion_$idx")
                            ) {
                                Text(
                                    text = candidate,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (!suffixLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = if (onSuffixClick != null) colorScheme.primary.copy(alpha = 0.15f) else colorScheme.surfaceVariant.copy(alpha = 0.78f),
                        modifier = if (onSuffixClick != null) {
                            Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onSuffixClick)
                        } else Modifier
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = suffixLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (onSuffixClick != null) colorScheme.primary else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (value.isNotEmpty() && !readOnly) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { onValueChange("") },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = tr("지우기", "Clear"),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 완전 알약형(CircleShape) 선택 칩 — 짙은 테두리 없이 ClothLift 깊이감과 깔끔한 톤으로 상태를 표현합니다.
 */
@Composable
internal fun ClothPillChip(
    id: String,
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCheckIcon: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f

    val bgColor by animateColorAsState(
        targetValue = when {
            selected && isDark -> colorScheme.primary.copy(alpha = 0.22f)
            selected -> colorScheme.surfaceContainerLowest
            isDark -> colorScheme.surfaceVariant.copy(alpha = 0.65f)
            else -> colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        animationSpec = tween(150),
        label = "clothPillChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
        animationSpec = tween(150),
        label = "clothPillChipContent"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .settingsClothPill(
                id = id,
                lift = if (selected) 0.68f else 0.42f,
                shape = ClothLiftShape.Pill
            )
            .clip(CircleShape)
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (selected && showCheckIcon) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 개별 자료의 카드 빠른 +1 버튼 대상 선택 칩 그룹
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickProgressTargetsSelector(
    materialType: MaterialType,
    hasMainCount: Boolean,
    supportsProblems: Boolean,
    hasSeries: Boolean,
    seriesUnitLabel: String,
    selectedTargets: Set<QuickProgressTarget>,
    onToggleTarget: (QuickProgressTarget) -> Unit,
    isKo: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val unitLabel = if (isKo) materialType.unitKo else materialType.unitEn

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = tr("빠른 관리", "Quick Controls"),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasMainCount) {
                ClothPillChip(
                    id = "quick_target_main",
                    text = "+1 $unitLabel",
                    selected = QuickProgressTarget.MAIN in selectedTargets,
                    onClick = { onToggleTarget(QuickProgressTarget.MAIN) },
                    modifier = Modifier.testTag("quick_target_chip_main")
                )
            }
            if (materialType == MaterialType.BOOK && supportsProblems) {
                ClothPillChip(
                    id = "quick_target_problem",
                    text = tr("+1 문제", "+1 Q"),
                    selected = QuickProgressTarget.PROBLEM in selectedTargets,
                    onClick = { onToggleTarget(QuickProgressTarget.PROBLEM) },
                    modifier = Modifier.testTag("quick_target_chip_problem")
                )
            }
            if (hasSeries) {
                ClothPillChip(
                    id = "quick_target_episode",
                    text = "+1 $seriesUnitLabel",
                    selected = QuickProgressTarget.EPISODE in selectedTargets,
                    onClick = { onToggleTarget(QuickProgressTarget.EPISODE) },
                    modifier = Modifier.testTag("quick_target_chip_episode")
                )
            }
        }
    }
}

/**
 * 강의 수 / 회차 수 입력창과 시즌 설정을 통합 관리하는 컴포넌트.
 * - 시즌 설정 스위치("시즌 설정" / "시즌 · 호 설정")는 항상 맨 아래에 고정됩니다.
 * - 스위치를 켜면 기존 강의 수 / 회차 수 입력창은 높이와 세로 위치를 그대로 유지한 채
 *   너비가 가로로 부드럽게 줄어들고, 옆에 시즌명 입력창이 가로로 슬라이드되며 나타납니다.
 * - 추가 시즌 및(교재인 경우) 호 설정은 첫 시즌 행 아래, 하단 스위치 위에 부드럽게 펼쳐집니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressCountAndSeriesSection(
    idPrefix: String,
    materialType: MaterialType,
    showSingleCountField: Boolean,
    singleCountValue: String,
    onSingleCountChange: (String) -> Unit,
    singleCountTestTag: String,
    seriesConfig: MaterialSeriesConfig,
    onSeriesConfigChange: (MaterialSeriesConfig) -> Unit,
    isKo: Boolean,
    completedCountValue: String? = null,
    onCompletedCountChange: ((String) -> Unit)? = null,
    selectedPresets: Set<MaterialKindPreset> = emptySet(),
    showProblemCountField: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isCourse = materialType == MaterialType.COURSE
    val unitIsProblem = seriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM
    val countLabel = seriesConfig.resolveCountFieldLabel(isKo = isKo, materialType = materialType)
    val unitSuffix = if (isCourse) {
        tr("강", "Lec")
    } else {
        seriesConfig.resolvedUnitSuffix(isKo, materialType).ifBlank {
            if (unitIsProblem) tr("문제", "Q") else tr("회차", "Ep")
        }
    }
    val availableUnitPresets = remember(materialType, selectedPresets, seriesConfig.unitPreset) {
        EpisodeUnitPreset.optionsFor(
            materialType = materialType,
            selectedKinds = selectedPresets,
            currentPreset = seriesConfig.unitPreset
        )
    }
    var unitChangeNotice by remember(idPrefix) { mutableStateOf<String?>(null) }

    fun applyUnitPresetChange(nextPreset: EpisodeUnitPreset) {
        val prevPreset = seriesConfig.unitPreset
        if (prevPreset == nextPreset) return
        val hasExistingSeasonValues = seriesConfig.seasons.any {
            it.hasTotalUnits || it.problemCount > 0
        }
        val crossingProblemBoundary =
            (prevPreset == EpisodeUnitPreset.PROBLEM) != (nextPreset == EpisodeUnitPreset.PROBLEM)
        unitChangeNotice = if (hasExistingSeasonValues && crossingProblemBoundary) {
            if (isKo) {
                "단위를 '${prevPreset.labelKo}'에서 '${nextPreset.labelKo}'(으)로 변경했습니다. 기존 입력값은 그대로 유지되니 각 시즌의 수치와 문제 수가 의도와 맞는지 확인해 주세요."
            } else {
                "Unit changed from ${prevPreset.labelEn} to ${nextPreset.labelEn}. Existing values were kept—please verify season counts and problem counts."
            }
        } else {
            null
        }
        onSeriesConfigChange(seriesConfig.copy(unitPreset = nextPreset))
    }

    val toggleUnitClick: (() -> Unit)? = if (!isCourse && EpisodeUnitPreset.PROBLEM in availableUnitPresets) {
        {
            val nextPreset = if (seriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM) {
                EpisodeUnitPreset.ROUND_STEP
            } else {
                EpisodeUnitPreset.PROBLEM
            }
            applyUnitPresetChange(nextPreset)
        }
    } else null

    val firstSeason = seriesConfig.seasons.firstOrNull() ?: SeriesSeasonSpec(
        id = "season_1",
        name = "",
        totalUnits = null
    )

    val showPrimaryRow = showSingleCountField || seriesConfig.enabled
    val expandFraction by animateFloatAsState(
        targetValue = if (seriesConfig.enabled) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "seriesHorizontalMorph"
    )
    val hasMultiSeasonDelete = seriesConfig.enabled && seriesConfig.seasons.size > 1
    val deleteFraction by animateFloatAsState(
        targetValue = if (hasMultiSeasonDelete) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "seriesDeleteSlot"
    )

    val hasEditCompletedSlot = completedCountValue != null && onCompletedCountChange != null

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 첫 번째 분량 / 시즌 1 행 (높이 고정, 너비 축소 + 옆칸 등장 가로 모션)
        AnimatedVisibility(
            visible = showPrimaryRow,
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = fadeOut(tween(140)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val gap = 10.dp
                val deleteBtnWidth = 48.dp
                val currentDeleteWidth = deleteBtnWidth * deleteFraction
                val currentDeleteGap = 4.dp * deleteFraction
                val fieldsAreaWidth = (maxWidth - currentDeleteWidth - currentDeleteGap).coerceAtLeast(0.dp)
                val targetLeftWidth = ((fieldsAreaWidth - gap) * 0.54f).coerceAtLeast(0.dp)
                val currentLeftWidth = targetLeftWidth * expandFraction
                val currentGap = gap * expandFraction
                val currentRightWidth = (fieldsAreaWidth - currentLeftWidth - currentGap).coerceAtLeast(0.dp)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (hasEditCompletedSlot) {
                            val leftRatio = 0.50f + 0.04f * expandFraction
                            val leftWidth = ((fieldsAreaWidth - gap) * leftRatio).coerceAtLeast(0.dp)
                            val rightWidth = (fieldsAreaWidth - leftWidth - gap).coerceAtLeast(0.dp)

                            AnimatedContent(
                                targetState = seriesConfig.enabled,
                                transitionSpec = {
                                    val enter = fadeIn(tween(180)) + slideInHorizontally(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    ) { width -> if (targetState) -width / 3 else width / 3 }
                                    val exit = fadeOut(tween(130)) + slideOutHorizontally(
                                        animationSpec = tween(160)
                                    ) { width -> if (targetState) width / 3 else -width / 3 }
                                    enter togetherWith exit
                                },
                                label = "editCourseLeftFieldMorph",
                                modifier = Modifier.width(leftWidth)
                            ) { seasonMode ->
                                if (seasonMode) {
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_name_0",
                                        value = firstSeason.name,
                                        onValueChange = { newName ->
                                            val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                            val updated = base.mapIndexed { i, s ->
                                                if (i == 0) s.copy(name = newName) else s
                                            }
                                            onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = tr("시즌명", "Season"),
                                        placeholder = tr("시즌 1", "Season 1"),
                                        modifier = Modifier.testTag("${idPrefix}_season_name_input_0")
                                    )
                                } else {
                                    ClothPillTextField(
                                        id = "${idPrefix}_completed",
                                        value = completedCountValue.orEmpty(),
                                        onValueChange = { raw ->
                                            onCompletedCountChange?.invoke(raw.filter { it.isDigit() })
                                        },
                                        label = tr("완료 강의", "Completed"),
                                        suffixLabel = unitSuffix,
                                        keyboardType = KeyboardType.Number
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(gap))

                            ClothPillTextField(
                                id = "${idPrefix}_primary_count_field",
                                value = if (seriesConfig.enabled) {
                                    firstSeason.totalUnits?.takeIf { it > 0 }?.toString().orEmpty()
                                } else {
                                    singleCountValue
                                },
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }
                                    if (seriesConfig.enabled) {
                                        val parsed: Int? = digits.toIntOrNull()?.takeIf { it > 0 }
                                        val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                        val updated = base.mapIndexed { i, s ->
                                            if (i == 0) {
                                                s.copy(
                                                    totalUnits = parsed,
                                                    completedUnitIndices = if (parsed != null) {
                                                        s.completedUnitIndices.filterTo(linkedSetOf()) { it in 1..parsed }
                                                    } else {
                                                        emptySet()
                                                    }
                                                )
                                            } else {
                                                s
                                            }
                                        }
                                        onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        if (updated.size == 1) {
                                            onSingleCountChange(digits)
                                        }
                                    } else {
                                        onSingleCountChange(digits)
                                    }
                                },
                                label = countLabel,
                                suffixLabel = unitSuffix,
                                onSuffixClick = toggleUnitClick,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier
                                    .width(rightWidth)
                                    .testTag(if (seriesConfig.enabled) "${idPrefix}_season_count_input_0" else singleCountTestTag)
                            )
                        } else {
                            if (expandFraction > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .width(currentLeftWidth)
                                        .then(if (expandFraction < 0.995f) Modifier.clipToBounds() else Modifier)
                                        .graphicsLayer {
                                            alpha = ((expandFraction - 0.08f) / 0.92f).coerceIn(0f, 1f)
                                            translationX = -(1f - expandFraction) * 14.dp.toPx()
                                        },
                                    contentAlignment = Alignment.BottomStart
                                ) {
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_name_0",
                                        value = firstSeason.name,
                                        onValueChange = { newName ->
                                            val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                            val updated = base.mapIndexed { i, s ->
                                                if (i == 0) s.copy(name = newName) else s
                                            }
                                            onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = tr("시즌명", "Season"),
                                        placeholder = tr("시즌 1", "Season 1"),
                                        modifier = Modifier
                                            .requiredWidth(targetLeftWidth)
                                            .testTag("${idPrefix}_season_name_input_0")
                                    )
                                }
                            }

                            if (currentGap > 0.dp) {
                                Spacer(modifier = Modifier.width(currentGap))
                            }

                            ClothPillTextField(
                                id = "${idPrefix}_primary_count_field",
                                value = if (seriesConfig.enabled) {
                                    firstSeason.totalUnits?.takeIf { it > 0 }?.toString().orEmpty()
                                } else {
                                    singleCountValue
                                },
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }
                                    if (seriesConfig.enabled) {
                                        val parsed: Int? = digits.toIntOrNull()?.takeIf { it > 0 }
                                        val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                        val updated = base.mapIndexed { i, s ->
                                            if (i == 0) {
                                                s.copy(
                                                    totalUnits = parsed,
                                                    completedUnitIndices = if (parsed != null) {
                                                        s.completedUnitIndices.filterTo(linkedSetOf()) { it in 1..parsed }
                                                    } else {
                                                        emptySet()
                                                    }
                                                )
                                            } else {
                                                s
                                            }
                                        }
                                        onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        if (updated.size == 1) {
                                            onSingleCountChange(digits)
                                        }
                                    } else {
                                        onSingleCountChange(digits)
                                    }
                                },
                                label = countLabel,
                                suffixLabel = unitSuffix,
                                onSuffixClick = toggleUnitClick,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier
                                    .width(currentRightWidth)
                                    .testTag(if (seriesConfig.enabled) "${idPrefix}_season_count_input_0" else singleCountTestTag)
                            )
                        }

                        if (deleteFraction > 0.01f) {
                            Spacer(modifier = Modifier.width(currentDeleteGap))
                            Box(
                                modifier = Modifier
                                    .width(currentDeleteWidth)
                                    .height(52.dp)
                                    .then(if (deleteFraction < 0.995f) Modifier.clipToBounds() else Modifier)
                                    .graphicsLayer { alpha = deleteFraction },
                                contentAlignment = Alignment.Center
                            ) {
                                IconButton(
                                    onClick = {
                                        if (seriesConfig.seasons.size > 1) {
                                            val remaining = seriesConfig.seasons.drop(1)
                                            onSeriesConfigChange(seriesConfig.copy(seasons = remaining))
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = tr("시즌 삭제", "Remove season"),
                                        tint = colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 교재: 시즌 1의 문제 수(왼쪽) 및 페이지 수(오른쪽 — 항상 '회차 수' 바로 아래 배치)
                    if (materialType == MaterialType.BOOK && seriesConfig.enabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showProblemCountField && !unitIsProblem) {
                                ClothPillTextField(
                                    id = "${idPrefix}_season_problem_0",
                                    value = if (firstSeason.problemCount > 0) firstSeason.problemCount.toString() else "",
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }
                                        val parsed = digits.toIntOrNull() ?: 0
                                        val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                        val updated = base.mapIndexed { i, s ->
                                            if (i == 0) s.copy(problemCount = parsed) else s
                                        }
                                        onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                    },
                                    label = tr("문제 수", "Problems"),
                                    suffixLabel = tr("문제", "Q"),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier
                                        .width(currentLeftWidth)
                                        .testTag("${idPrefix}_season_problem_input_0")
                                )
                            } else {
                                Spacer(modifier = Modifier.width(currentLeftWidth))
                            }

                            if (currentGap > 0.dp) {
                                Spacer(modifier = Modifier.width(currentGap))
                            }

                            ClothPillTextField(
                                id = "${idPrefix}_season_page_0",
                                value = if (firstSeason.pageCount > 0) firstSeason.pageCount.toString() else "",
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }
                                    val parsed = digits.toIntOrNull() ?: 0
                                    val base = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                                    val updated = base.mapIndexed { i, s ->
                                        if (i == 0) s.copy(pageCount = parsed) else s
                                    }
                                    onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                },
                                label = tr("페이지 수", "Pages"),
                                suffixLabel = if (isKo) "쪽" else "p",
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier
                                    .width(currentRightWidth)
                                    .testTag("${idPrefix}_season_page_input_0")
                            )

                            if (deleteFraction > 0.01f) {
                                Spacer(modifier = Modifier.width(currentDeleteGap + currentDeleteWidth))
                            }
                        }
                    }
                }
            }
        }

        // 2. 추가 시즌 목록, 시즌 추가 버튼, 그리고 교재 전용 호 설정 (하단 스위치 위에 부드럽게 전개)
        AnimatedVisibility(
            visible = seriesConfig.enabled,
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = fadeOut(tween(140)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (seriesConfig.seasons.size > 1) {
                    seriesConfig.seasons.drop(1).forEachIndexed { offsetIdx, season ->
                        val idx = offsetIdx + 1
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val gap = 10.dp
                            val deleteBtnWidth = 48.dp
                            val deleteGap = 4.dp
                            val fieldsAreaWidth = (maxWidth - deleteBtnWidth - deleteGap).coerceAtLeast(0.dp)
                            val leftWidth = ((fieldsAreaWidth - gap) * 0.54f).coerceAtLeast(0.dp)
                            val rightWidth = (fieldsAreaWidth - leftWidth - gap).coerceAtLeast(0.dp)

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_name_$idx",
                                        value = season.name,
                                        onValueChange = { newName ->
                                            val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                if (i == idx) s.copy(name = newName) else s
                                            }
                                            onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = "",
                                        placeholder = tr("시즌 ${idx + 1}", "Season ${idx + 1}"),
                                        modifier = Modifier
                                            .width(leftWidth)
                                            .testTag("${idPrefix}_season_name_input_$idx")
                                    )
                                    Spacer(modifier = Modifier.width(gap))
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_count_$idx",
                                        value = season.totalUnits?.takeIf { it > 0 }?.toString().orEmpty(),
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }
                                            val parsed: Int? = digits.toIntOrNull()?.takeIf { it > 0 }
                                            val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                if (i == idx) {
                                                    s.copy(
                                                        totalUnits = parsed,
                                                        completedUnitIndices = if (parsed != null) {
                                                            s.completedUnitIndices.filterTo(linkedSetOf()) { it in 1..parsed }
                                                        } else {
                                                            emptySet()
                                                        }
                                                    )
                                                } else {
                                                    s
                                                }
                                            }
                                            onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = "",
                                        suffixLabel = unitSuffix,
                                        onSuffixClick = toggleUnitClick,
                                        keyboardType = KeyboardType.Number,
                                        modifier = Modifier
                                            .width(rightWidth)
                                            .testTag("${idPrefix}_season_count_input_$idx")
                                    )
                                    Spacer(modifier = Modifier.width(deleteGap))
                                    Box(
                                        modifier = Modifier
                                            .width(deleteBtnWidth)
                                            .height(52.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val remaining = seriesConfig.seasons.filterIndexed { i, _ -> i != idx }
                                                onSeriesConfigChange(seriesConfig.copy(seasons = remaining))
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = tr("시즌 삭제", "Remove season"),
                                                tint = colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                // 교재: 각 추가 시즌별 문제 수(왼쪽) 및 페이지 수(오른쪽 — 항상 '회차 수' 바로 아래 배치)
                                if (materialType == MaterialType.BOOK) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (showProblemCountField && !unitIsProblem) {
                                            ClothPillTextField(
                                                id = "${idPrefix}_season_problem_$idx",
                                                value = if (season.problemCount > 0) season.problemCount.toString() else "",
                                                onValueChange = { raw ->
                                                    val digits = raw.filter { it.isDigit() }
                                                    val parsed = digits.toIntOrNull() ?: 0
                                                    val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                        if (i == idx) s.copy(problemCount = parsed) else s
                                                    }
                                                    onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                                },
                                                label = tr("문제 수", "Problems"),
                                                suffixLabel = tr("문제", "Q"),
                                                keyboardType = KeyboardType.Number,
                                                modifier = Modifier
                                                    .width(leftWidth)
                                                    .testTag("${idPrefix}_season_problem_input_$idx")
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.width(leftWidth))
                                        }

                                        Spacer(modifier = Modifier.width(gap))

                                        ClothPillTextField(
                                            id = "${idPrefix}_season_page_$idx",
                                            value = if (season.pageCount > 0) season.pageCount.toString() else "",
                                            onValueChange = { raw ->
                                                val digits = raw.filter { it.isDigit() }
                                                val parsed = digits.toIntOrNull() ?: 0
                                                val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                    if (i == idx) s.copy(pageCount = parsed) else s
                                                }
                                                onSeriesConfigChange(seriesConfig.copy(seasons = updated))
                                            },
                                            label = tr("페이지 수", "Pages"),
                                            suffixLabel = if (isKo) "쪽" else "p",
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier
                                                .width(rightWidth)
                                                .testTag("${idPrefix}_season_page_input_$idx")
                                        )

                                        Spacer(modifier = Modifier.width(deleteGap + deleteBtnWidth))
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val baseSeasons = seriesConfig.seasons.ifEmpty { listOf(firstSeason) }
                            val nextIndex = baseSeasons.size + 1
                            // 새 시즌 추가 시 직전 시즌 값을 복사하지 않고 빈 시즌으로 생성
                            val nextSeason = SeriesSeasonSpec(
                                id = "season_${System.currentTimeMillis()}_$nextIndex",
                                name = "",
                                totalUnits = null,
                                pageCount = 0,
                                problemCount = 0
                            )
                            onSeriesConfigChange(
                                seriesConfig.copy(seasons = baseSeasons + nextSeason)
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${idPrefix}_add_season_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("시즌 추가", "Add Season"))
                    }
                }

                if (!isCourse) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("회차·단위 설정", "Unit Format"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableUnitPresets.forEach { preset ->
                                ClothPillChip(
                                    id = "${idPrefix}_unit_preset_${preset.name}",
                                    text = if (isKo) preset.labelKo else preset.labelEn,
                                    selected = seriesConfig.unitPreset == preset,
                                    onClick = { applyUnitPresetChange(preset) },
                                    modifier = Modifier.testTag("${idPrefix}_unit_preset_${preset.name.lowercase()}")
                                )
                            }
                        }

                        unitChangeNotice?.let { notice ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("${idPrefix}_unit_change_notice")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { unitChangeNotice = null },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(tr("확인", "OK"))
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = seriesConfig.unitPreset == EpisodeUnitPreset.CUSTOM) {
                        ClothPillTextField(
                            id = "${idPrefix}_series_custom_unit_field",
                            value = seriesConfig.customUnitLabel,
                            onValueChange = { onSeriesConfigChange(seriesConfig.copy(customUnitLabel = it)) },
                            label = tr("사용자 단위 명칭", "Custom Unit Label"),
                            modifier = Modifier.testTag("${idPrefix}_series_custom_unit_input")
                        )
                    }

                    ClothPillTextField(
                        id = "${idPrefix}_series_prefix_field",
                        value = seriesConfig.unitPrefix,
                        onValueChange = { onSeriesConfigChange(seriesConfig.copy(unitPrefix = it)) },
                        label = tr("번호 앞에 붙일 공통 단어", "Word Before Each Number"),
                        helperText = tr(
                            "비워 두면 번호와 단위만 표시되고, 입력하면 모든 회차 번호 앞에 함께 붙어 표시됩니다.",
                            "Optional word shown in front of every number."
                        ),
                        modifier = Modifier.testTag("${idPrefix}_series_prefix_input")
                    )
                }
            }
        }

        // 3. 시즌 설정 활성화 트리거는 항상 카드 맨 아래에 위치
        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("시즌 설정", "Season Settings"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )
                if (seriesConfig.enabled && seriesConfig.activeSeasons.isNotEmpty()) {
                    val activeSeasons = seriesConfig.activeSeasons
                    val parts = mutableListOf<String>()
                    if (seriesConfig.totalUnitsCount > 0) {
                        parts.add(
                            seriesConfig.formatTotalCountText(
                                isKo = isKo,
                                materialType = materialType
                            )
                        )
                    }
                    if (materialType == MaterialType.BOOK) {
                        if (seriesConfig.totalPagesCount > 0) {
                            parts.add(if (isKo) "총 ${seriesConfig.totalPagesCount}쪽" else "${seriesConfig.totalPagesCount} pages")
                        }
                        if (seriesConfig.totalProblemsCount > 0 && !unitIsProblem) {
                            parts.add(if (isKo) "총 ${seriesConfig.totalProblemsCount}문제" else "${seriesConfig.totalProblemsCount} Qs")
                        }
                    }
                    val combinedTotals = parts.joinToString(" · ")
                    val summaryText = when {
                        activeSeasons.size > 1 && combinedTotals.isNotEmpty() -> tr(
                            "시즌 ${activeSeasons.size}개 · $combinedTotals",
                            "${activeSeasons.size} seasons · $combinedTotals"
                        )
                        activeSeasons.size > 1 -> tr(
                            "시즌 ${activeSeasons.size}개",
                            "${activeSeasons.size} seasons"
                        )
                        else -> {
                            val singleSeasonName = activeSeasons.firstOrNull()?.name?.trim().orEmpty()
                            when {
                                singleSeasonName.isNotEmpty() && combinedTotals.isNotEmpty() -> "$singleSeasonName · $combinedTotals"
                                combinedTotals.isNotEmpty() -> combinedTotals
                                singleSeasonName.isNotEmpty() -> singleSeasonName
                                else -> ""
                            }
                        }
                    }
                    if (summaryText.isNotEmpty()) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary
                        )
                    }
                }
            }
            Switch(
                checked = seriesConfig.enabled,
                onCheckedChange = { checked ->
                    val nextSeasons = if (checked) {
                        if (seriesConfig.seasons.isEmpty()) {
                            // 시즌 설정을 켜면 빈 시즌 1개 생성 (이름/회차/페이지/문제 수 모두 빈 상태)
                            listOf(
                                SeriesSeasonSpec(
                                    id = "season_1",
                                    name = "",
                                    totalUnits = null,
                                    pageCount = 0,
                                    problemCount = 0
                                )
                            )
                        } else {
                            seriesConfig.seasons
                        }
                    } else {
                        unitChangeNotice = null
                        seriesConfig.seasons
                    }
                    onSeriesConfigChange(
                        seriesConfig.copy(
                            enabled = checked,
                            seriesName = "",
                            seasons = nextSeasons
                        )
                    )
                },
                modifier = Modifier.testTag("${idPrefix}_series_toggle")
            )
        }
    }
}

/**
 * 하위 호환용 독립 시즌 설정 섹션 래퍼
 */
@Composable
internal fun ProgressSeriesEditorSection(
    idPrefix: String,
    seriesConfig: MaterialSeriesConfig,
    onConfigChange: (MaterialSeriesConfig) -> Unit,
    isKo: Boolean,
    materialType: MaterialType = MaterialType.BOOK,
    modifier: Modifier = Modifier
) {
    ProgressCountAndSeriesSection(
        idPrefix = idPrefix,
        materialType = materialType,
        showSingleCountField = false,
        singleCountValue = "",
        onSingleCountChange = {},
        singleCountTestTag = "${idPrefix}_single_count_input",
        seriesConfig = seriesConfig,
        onSeriesConfigChange = onConfigChange,
        isKo = isKo,
        modifier = modifier
    )
}

/**
 * 하위 호환 및 독립 카드 형태가 필요한 경우를 위한 ProgressSeriesEditorCard 래퍼
 */
@Composable
internal fun ProgressSeriesEditorCard(
    idPrefix: String,
    seriesConfig: MaterialSeriesConfig,
    onConfigChange: (MaterialSeriesConfig) -> Unit,
    isKo: Boolean,
    cardShape: Shape,
    materialType: MaterialType = MaterialType.BOOK,
    modifier: Modifier = Modifier
) {
    SettingsClothCard(
        id = "${idPrefix}_series_card",
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            ProgressSeriesEditorSection(
                idPrefix = idPrefix,
                seriesConfig = seriesConfig,
                onConfigChange = onConfigChange,
                isKo = isKo,
                materialType = materialType
            )
        }
    }
}
