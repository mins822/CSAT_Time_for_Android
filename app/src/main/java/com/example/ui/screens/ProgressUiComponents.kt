package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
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
@Composable
internal fun ClothPillTextField(
    id: String,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    suffixLabel: String? = null,
    badgeLabel: String? = null,
    helperText: String? = null,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (isFocused) colorScheme.primary else colorScheme.onSurface
            )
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
                .padding(horizontal = 18.dp, vertical = 12.dp),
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
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { isFocused = it.isFocused }
                )

                if (!suffixLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceVariant.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = suffixLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (value.isNotEmpty() && !readOnly) {
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = { onValueChange("") },
                        modifier = Modifier.size(28.dp)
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
            text = tr("카드 빠른 +1 버튼", "Card Quick +1 Buttons"),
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
 * 시리즈 · 시즌 · 회차/호 단위 구성 카드 (추가 폼과 상세 편집 모드 공용)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressSeriesEditorCard(
    idPrefix: String,
    seriesConfig: MaterialSeriesConfig,
    onConfigChange: (MaterialSeriesConfig) -> Unit,
    isKo: Boolean,
    cardShape: Shape,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    SettingsClothCard(
        id = "${idPrefix}_series_card",
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(32.dp),
        lift = 0.96f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("시즌 · 호 설정", "Seasons & Issues"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    if (seriesConfig.enabled && seriesConfig.totalUnitsCount > 0) {
                        Text(
                            text = tr(
                                "시즌 ${seriesConfig.activeSeasons.size}개 · 총 ${seriesConfig.totalUnitsCount}${seriesConfig.quickButtonUnitLabel(isKo)}",
                                "${seriesConfig.activeSeasons.size} seasons · ${seriesConfig.totalUnitsCount} total"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary
                        )
                    }
                }
                Switch(
                    checked = seriesConfig.enabled,
                    onCheckedChange = { checked ->
                        val nextSeasons = if (checked && seriesConfig.seasons.isEmpty()) {
                            listOf(
                                SeriesSeasonSpec(
                                    id = "season_1",
                                    name = if (isKo) "시즌 1" else "Season 1",
                                    totalUnits = 6
                                )
                            )
                        } else {
                            seriesConfig.seasons
                        }
                        onConfigChange(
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

            AnimatedVisibility(
                visible = seriesConfig.enabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                    // 1. 시즌 추가 및 각 시즌별 호 수 설정 (상단 배치)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("시즌 및 호 수", "Seasons & Issues"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                val nextIndex = seriesConfig.seasons.size + 1
                                val defaultTotal = seriesConfig.seasons.lastOrNull()?.safeTotalUnits ?: 6
                                val nextSeason = SeriesSeasonSpec(
                                    id = "season_${System.currentTimeMillis()}_$nextIndex",
                                    name = if (isKo) "시즌 $nextIndex" else "Season $nextIndex",
                                    totalUnits = defaultTotal
                                )
                                onConfigChange(
                                    seriesConfig.copy(seasons = seriesConfig.seasons + nextSeason)
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier.testTag("${idPrefix}_add_season_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("시즌 추가", "Add Season"))
                        }
                    }

                    val unitSuffix = seriesConfig.quickButtonUnitLabel(isKo)
                    seriesConfig.seasons.forEachIndexed { idx, season ->
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (season.name.isNotBlank()) {
                                            season.name
                                        } else {
                                            tr("구성 ${idx + 1}", "Group ${idx + 1}")
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.primary
                                    )
                                    if (seriesConfig.seasons.size > 1) {
                                        IconButton(
                                            onClick = {
                                                val remaining = seriesConfig.seasons.filterIndexed { i, _ -> i != idx }
                                                onConfigChange(seriesConfig.copy(seasons = remaining))
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = tr("시즌 삭제", "Remove season"),
                                                tint = colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_name_$idx",
                                        value = season.name,
                                        onValueChange = { newName ->
                                            val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                if (i == idx) s.copy(name = newName) else s
                                            }
                                            onConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = tr("시즌명", "Season"),
                                        modifier = Modifier.weight(1.1f)
                                    )
                                    ClothPillTextField(
                                        id = "${idPrefix}_season_count_$idx",
                                        value = if (season.totalUnits > 0) season.totalUnits.toString() else "",
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }
                                            val parsed = digits.toIntOrNull() ?: 0
                                            val updated = seriesConfig.seasons.mapIndexed { i, s ->
                                                if (i == idx) {
                                                    s.copy(
                                                        totalUnits = parsed,
                                                        completedUnitIndices = s.completedUnitIndices.filterTo(linkedSetOf()) {
                                                            it in 1..parsed.coerceAtLeast(1)
                                                        }
                                                    )
                                                } else {
                                                    s
                                                }
                                            }
                                            onConfigChange(seriesConfig.copy(seasons = updated))
                                        },
                                        label = tr("호 수", "Issues"),
                                        suffixLabel = unitSuffix,
                                        keyboardType = KeyboardType.Number,
                                        modifier = Modifier
                                            .weight(0.9f)
                                            .testTag("${idPrefix}_season_count_input_$idx")
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                    // 2. 호 설정 (시즌·호 수 아래 배치, 표현 미리보기 제거)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("호 설정", "Issue Format"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EpisodeUnitPreset.entries.forEach { preset ->
                                ClothPillChip(
                                    id = "${idPrefix}_unit_preset_${preset.name}",
                                    text = if (isKo) preset.labelKo else preset.labelEn,
                                    selected = seriesConfig.unitPreset == preset,
                                    onClick = {
                                        onConfigChange(seriesConfig.copy(unitPreset = preset))
                                    },
                                    modifier = Modifier.testTag("${idPrefix}_unit_preset_${preset.name.lowercase()}")
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = seriesConfig.unitPreset == EpisodeUnitPreset.CUSTOM) {
                        ClothPillTextField(
                            id = "${idPrefix}_series_custom_unit_field",
                            value = seriesConfig.customUnitLabel,
                            onValueChange = { onConfigChange(seriesConfig.copy(customUnitLabel = it)) },
                            label = tr("사용자 단위 명칭", "Custom Unit Label"),
                            modifier = Modifier.testTag("${idPrefix}_series_custom_unit_input")
                        )
                    }

                    ClothPillTextField(
                        id = "${idPrefix}_series_prefix_field",
                        value = seriesConfig.unitPrefix,
                        onValueChange = { onConfigChange(seriesConfig.copy(unitPrefix = it)) },
                        label = tr("번호 앞에 붙일 공통 단어", "Word Before Each Number"),
                        helperText = tr(
                            "비워 두면 번호와 단위만 표시되고, 입력하면 모든 호 번호 앞에 함께 붙어 표시됩니다.",
                            "Optional word shown in front of every number."
                        ),
                        modifier = Modifier.testTag("${idPrefix}_series_prefix_input")
                    )
                }
            }
        }
    }
}
