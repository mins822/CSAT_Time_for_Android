package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.LinkedMaterialDraft
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressMaterialFormSection(
    linkedDraft: LinkedMaterialDraft?,
    allMaterials: List<LearningMaterialItem>,
    onSelectExistingSource: (LearningMaterialItem) -> Unit,
    onCancelLinkedDraft: () -> Unit,
    onSubmit: (LearningMaterialItem, linkToSourceId: String?) -> Unit,
    cardShape: Shape,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val colorScheme = MaterialTheme.colorScheme

    var materialType by rememberSaveable { mutableStateOf(MaterialType.COURSE) }
    var syncTitleWithSource by rememberSaveable { mutableStateOf(false) }
    var titleInput by rememberSaveable { mutableStateOf("") }
    var institutionInput by rememberSaveable { mutableStateOf("") }
    var instructorInput by rememberSaveable { mutableStateOf("") }
    var totalCountInput by rememberSaveable { mutableStateOf("") }
    var problemTotalCountInput by rememberSaveable { mutableStateOf("") }
    var episodeCountInput by rememberSaveable { mutableStateOf("") }
    var seriesConfig by remember { mutableStateOf(MaterialSeriesConfig()) }
    var quickActionTargets by remember { mutableStateOf(setOf(QuickProgressTarget.MAIN)) }
    var selectedPresets by remember { mutableStateOf<Set<MaterialKindPreset>>(emptySet()) }
    var isCustomKindSelected by rememberSaveable { mutableStateOf(false) }
    var customKindInput by rememberSaveable { mutableStateOf("") }
    var selectedAreas by remember { mutableStateOf<Set<ExamAreaId>>(emptySet()) }
    var selectedSubjectIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedChaptersBySubject by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    var showExistingSourcePicker by remember { mutableStateOf(false) }

    fun resetStandaloneForm() {
        materialType = MaterialType.COURSE
        titleInput = ""
        institutionInput = ""
        instructorInput = ""
        totalCountInput = ""
        problemTotalCountInput = ""
        episodeCountInput = ""
        seriesConfig = MaterialSeriesConfig()
        quickActionTargets = setOf(QuickProgressTarget.MAIN)
        selectedPresets = emptySet()
        isCustomKindSelected = false
        customKindInput = ""
        selectedAreas = emptySet()
        selectedSubjectIds = emptySet()
        selectedChaptersBySubject = emptyMap()
        validationMessage = null
    }

    LaunchedEffect(linkedDraft?.sourceItem?.id, linkedDraft?.targetType) {
        if (linkedDraft != null) {
            val src = linkedDraft.sourceItem
            materialType = linkedDraft.targetType
            titleInput = LearningMaterialItem.buildSyncedTitle(src.title, linkedDraft.targetType)
            institutionInput = src.institution
            instructorInput = src.instructor
            totalCountInput = ""
            problemTotalCountInput = ""

            // 연계 시 원본의 종류(기본 프리셋 및 사용자 설정 종류)가 즉시 자동으로 선택되어 반영됨
            val autoPresets = linkedDraft.suggestedKinds.ifEmpty { src.presetKinds }
            selectedPresets = autoPresets
            isCustomKindSelected = src.customKind.isNotBlank()
            customKindInput = src.customKind

            val copiedSeries = src.seriesConfig?.copy(
                seasons = src.seriesConfig.seasons.map { it.copy(completedUnitIndices = emptySet()) }
            ) ?: MaterialSeriesConfig()

            seriesConfig = copiedSeries
            episodeCountInput = if (copiedSeries.enabled && copiedSeries.totalUnitsCount > 0) {
                copiedSeries.totalUnitsCount.toString()
            } else {
                ""
            }

            quickActionTargets = buildSet {
                if (linkedDraft.targetType == MaterialType.BOOK) {
                    add(QuickProgressTarget.MAIN)
                    if (MaterialKindPreset.PAST_QUESTIONS in autoPresets || MaterialKindPreset.N_JE in autoPresets) {
                        add(QuickProgressTarget.PROBLEM)
                    }
                    if (copiedSeries.enabled) {
                        add(QuickProgressTarget.EPISODE)
                    }
                } else {
                    if (copiedSeries.enabled) {
                        add(QuickProgressTarget.EPISODE)
                    } else {
                        add(QuickProgressTarget.MAIN)
                    }
                }
            }

            selectedAreas = src.selectedAreas
            selectedSubjectIds = src.selectedSubjectIds
            selectedChaptersBySubject = src.selectedChapterIdsBySubject
            validationMessage = null
        }
    }

    val showInstructorField = institutionInput.isNotBlank() || (linkedDraft != null && instructorInput.isNotBlank())
    val showProblemCountField = materialType == MaterialType.BOOK && (
        MaterialKindPreset.PAST_QUESTIONS in selectedPresets ||
            MaterialKindPreset.N_JE in selectedPresets ||
            QuickProgressTarget.PROBLEM in quickActionTargets
        )
    val showEpisodeCountField = materialType == MaterialType.BOOK &&
        MaterialKindPreset.MOCK_EXAM in selectedPresets
    val existingOppositeCandidates = remember(allMaterials, materialType, linkedDraft) {
        if (linkedDraft != null) emptyList()
        else allMaterials.filter { it.materialType == materialType.opposite }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (linkedDraft != null) {
            LinkedDraftBannerCard(
                linkedDraft = linkedDraft,
                isKo = isKo,
                cardShape = cardShape,
                onCancel = {
                    onCancelLinkedDraft()
                    resetStandaloneForm()
                }
            )
        } else if (existingOppositeCandidates.isNotEmpty()) {
            val oppositeLabel = if (isKo) materialType.opposite.titleKo else materialType.opposite.titleEn
            SettingsClothCard(
                id = "progress_form_existing_link_card",
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                clothShape = ClothLiftShape.Pill,
                lift = 0.90f,
                onClick = { showExistingSourcePicker = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.AddLink,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = tr("기존 ${oppositeLabel}에 연계하여 추가", "Link to existing $oppositeLabel"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurface
                        )
                    }
                    Text(
                        text = tr("선택", "Select"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.primary
                    )
                }
            }
        }

        // 자료 유형 선택 (검은색 테두리 제거, 알약형 ClothLift 적용)
        SettingsClothCard(
            id = "progress_form_step1_card",
            modifier = Modifier.fillMaxWidth(),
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
                Text(
                    text = tr("자료 유형", "Material Type"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MaterialType.entries.forEach { typeOption ->
                        val isSelected = materialType == typeOption
                        val isLockedOut = linkedDraft != null && linkedDraft.targetType != typeOption
                        SettingsClothSubTile(
                            id = "progress_type_tile_${typeOption.name}",
                            onClick = if (isLockedOut) null else {
                                {
                                    materialType = typeOption
                                    if (typeOption != MaterialType.BOOK) {
                                        problemTotalCountInput = ""
                                        quickActionTargets = quickActionTargets - QuickProgressTarget.PROBLEM
                                        if (seriesConfig.enabled && QuickProgressTarget.MAIN in quickActionTargets) {
                                            quickActionTargets = (quickActionTargets - QuickProgressTarget.MAIN) + QuickProgressTarget.EPISODE
                                        }
                                    } else if (QuickProgressTarget.MAIN !in quickActionTargets) {
                                        quickActionTargets = quickActionTargets + QuickProgressTarget.MAIN
                                    }
                                    validationMessage = null
                                }
                            },
                            isSelected = isSelected,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = if (isSelected) 0.72f else 0.44f,
                            border = null,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("progress_type_${typeOption.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (typeOption == MaterialType.COURSE) {
                                        Icons.Filled.PlayCircleOutline
                                    } else {
                                        Icons.AutoMirrored.Filled.MenuBook
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        isLockedOut -> colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        isSelected -> colorScheme.primary
                                        else -> colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isKo) typeOption.titleKo else typeOption.titleEn,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = when {
                                        isLockedOut -> colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        isSelected -> colorScheme.primary
                                        else -> colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 기본 정보 입력
        SettingsClothCard(
            id = "progress_form_step2_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(32.dp),
            lift = 0.96f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (materialType == MaterialType.COURSE) {
                        tr("강좌 정보", "Course Details")
                    } else {
                        tr("교재 정보", "Textbook Details")
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )

                val titleLabel = if (materialType == MaterialType.COURSE) {
                    tr("강좌 제목", "Course Title")
                } else {
                    tr("교재 제목", "Textbook Title")
                }
                ClothPillTextField(
                    id = "progress_form_title_field",
                    value = titleInput,
                    onValueChange = {
                        titleInput = it
                        validationMessage = null
                    },
                    readOnly = false,
                    label = titleLabel,
                    modifier = Modifier.testTag("progress_form_title_input")
                )

                ClothPillTextField(
                    id = "progress_form_institution_field",
                    value = institutionInput,
                    onValueChange = { institutionInput = it },
                    label = tr("입시 기관", "Institution"),
                    modifier = Modifier.testTag("progress_form_institution_input")
                )

                AnimatedVisibility(
                    visible = showInstructorField,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    ClothPillTextField(
                        id = "progress_form_instructor_field",
                        value = instructorInput,
                        onValueChange = { instructorInput = it },
                        label = tr("강사", "Instructor"),
                        modifier = Modifier.testTag("progress_form_instructor_input")
                    )
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                // 입시 기관 아래에 강좌 / 교재 종류 통합
                Text(
                    text = if (materialType == MaterialType.COURSE) {
                        tr("강좌 종류", "Course Kinds")
                    } else {
                        tr("교재 종류", "Textbook Kinds")
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MaterialKindPreset.entries.forEach { preset ->
                        val selected = preset in selectedPresets
                        ClothPillChip(
                            id = "progress_kind_pill_${preset.name}",
                            text = if (isKo) preset.titleKo else preset.titleEn,
                            selected = selected,
                            onClick = {
                                val nextPresets = if (selected) selectedPresets - preset else selectedPresets + preset
                                selectedPresets = nextPresets
                                if (materialType == MaterialType.BOOK) {
                                    val supportsProb = MaterialKindPreset.PAST_QUESTIONS in nextPresets ||
                                        MaterialKindPreset.N_JE in nextPresets
                                    if (supportsProb) {
                                        quickActionTargets = quickActionTargets + QuickProgressTarget.PROBLEM
                                    } else if (problemTotalCountInput.isBlank()) {
                                        quickActionTargets = quickActionTargets - QuickProgressTarget.PROBLEM
                                    }

                                    if (preset == MaterialKindPreset.MOCK_EXAM && !selected) {
                                        if (episodeCountInput.isNotBlank()) {
                                            quickActionTargets = quickActionTargets + QuickProgressTarget.EPISODE
                                        }
                                    }
                                }
                                validationMessage = null
                            },
                            modifier = Modifier.testTag("progress_kind_chip_${preset.name.lowercase()}")
                        )
                    }

                    ClothPillChip(
                        id = "progress_kind_pill_custom",
                        text = tr("사용자 설정", "Custom"),
                        selected = isCustomKindSelected,
                        onClick = {
                            isCustomKindSelected = !isCustomKindSelected
                            if (!isCustomKindSelected) {
                                customKindInput = ""
                            }
                        },
                        modifier = Modifier.testTag("progress_kind_chip_custom")
                    )
                }

                AnimatedVisibility(
                    visible = isCustomKindSelected,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    ClothPillTextField(
                        id = "progress_form_custom_kind_field",
                        value = customKindInput,
                        onValueChange = { customKindInput = it },
                        label = tr("사용자 설정", "Custom"),
                        modifier = Modifier.testTag("progress_form_custom_kind_input")
                    )
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                if (materialType == MaterialType.BOOK) {
                    // 교재: 전체 페이지 수
                    ClothPillTextField(
                        id = "progress_form_total_count_field",
                        value = totalCountInput,
                        onValueChange = { raw ->
                            totalCountInput = raw.filter { ch -> ch.isDigit() }
                            validationMessage = null
                        },
                        label = tr("전체 페이지 수", "Total Pages"),
                        suffixLabel = if (isKo) materialType.unitKo else materialType.unitEn,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.testTag("progress_form_total_count_input")
                    )

                    // 교재: 기출문제 / N제 -> 전체 문제 수
                    AnimatedVisibility(
                        visible = showProblemCountField,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        ClothPillTextField(
                            id = "progress_form_problem_count_field",
                            value = problemTotalCountInput,
                            onValueChange = { raw ->
                                problemTotalCountInput = raw.filter { ch -> ch.isDigit() }
                                validationMessage = null
                            },
                            label = tr("전체 문제 수", "Total Problems"),
                            suffixLabel = tr("문제", "Q"),
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.testTag("progress_form_problem_count_input")
                        )
                    }
                }

                // 강의 수 / 회차 수 + 시즌 설정 (가로 너비 전환 모션, 스위치는 항상 맨 아래 고정)
                ProgressCountAndSeriesSection(
                    idPrefix = "progress_form",
                    materialType = materialType,
                    showSingleCountField = if (materialType == MaterialType.COURSE) true else showEpisodeCountField,
                    singleCountValue = if (materialType == MaterialType.COURSE) totalCountInput else episodeCountInput,
                    onSingleCountChange = { digits ->
                        if (materialType == MaterialType.COURSE) {
                            totalCountInput = digits
                        } else {
                            episodeCountInput = digits
                            if (digits.isNotBlank()) {
                                quickActionTargets = quickActionTargets + QuickProgressTarget.EPISODE
                            }
                        }
                        validationMessage = null
                    },
                    singleCountTestTag = if (materialType == MaterialType.COURSE) {
                        "progress_form_total_count_input"
                    } else {
                        "progress_form_episode_count_input"
                    },
                    seriesConfig = seriesConfig,
                    onSeriesConfigChange = { nextCfg ->
                        val wasEnabled = seriesConfig.enabled
                        seriesConfig = nextCfg
                        if (!wasEnabled && nextCfg.enabled) {
                            quickActionTargets = if (materialType == MaterialType.COURSE) {
                                if (QuickProgressTarget.MAIN in quickActionTargets) {
                                    (quickActionTargets - QuickProgressTarget.MAIN) + QuickProgressTarget.EPISODE
                                } else {
                                    quickActionTargets
                                }
                            } else {
                                quickActionTargets + QuickProgressTarget.EPISODE
                            }
                        } else if (wasEnabled && !nextCfg.enabled) {
                            if (materialType == MaterialType.COURSE) {
                                if (nextCfg.totalUnitsCount > 0) {
                                    totalCountInput = nextCfg.totalUnitsCount.toString()
                                }
                                if (QuickProgressTarget.EPISODE in quickActionTargets) {
                                    quickActionTargets = (quickActionTargets - QuickProgressTarget.EPISODE) + QuickProgressTarget.MAIN
                                }
                            } else {
                                if (showEpisodeCountField) {
                                    if (nextCfg.totalUnitsCount > 0) {
                                        episodeCountInput = nextCfg.totalUnitsCount.toString()
                                    }
                                    if (episodeCountInput.isBlank() || episodeCountInput.toIntOrNull() == 0) {
                                        quickActionTargets = quickActionTargets - QuickProgressTarget.EPISODE
                                    }
                                } else {
                                    episodeCountInput = ""
                                    quickActionTargets = quickActionTargets - QuickProgressTarget.EPISODE
                                }
                            }
                        }
                        validationMessage = null
                    },
                    isKo = isKo
                )
            }
        }

        // 개별 자료별 카드 빠른 +1 버튼 설정
        val formHasMainCount = if (materialType == MaterialType.COURSE && seriesConfig.enabled) {
            false
        } else {
            (totalCountInput.toIntOrNull() ?: 0) > 0 || !seriesConfig.enabled
        }
        val formHasSeries = seriesConfig.enabled && seriesConfig.totalUnitsCount > 0
        SettingsClothCard(
            id = "progress_form_quick_targets_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(32.dp),
            lift = 0.96f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickProgressTargetsSelector(
                    materialType = materialType,
                    hasMainCount = formHasMainCount,
                    supportsProblems = materialType == MaterialType.BOOK,
                    hasSeries = formHasSeries,
                    seriesUnitLabel = seriesConfig.quickButtonUnitLabel(isKo, materialType),
                    selectedTargets = quickActionTargets,
                    onToggleTarget = { target ->
                        quickActionTargets = if (target in quickActionTargets) {
                            quickActionTargets - target
                        } else {
                            quickActionTargets + target
                        }
                    },
                    isKo = isKo
                )
                if (materialType == MaterialType.BOOK &&
                    QuickProgressTarget.PROBLEM in quickActionTargets &&
                    problemTotalCountInput.isBlank()
                ) {
                    Text(
                        text = tr(
                            "교재 정보에서 전체 문제 수를 입력하면 문제 진도율(%)도 함께 계산됩니다.",
                            "Enter Total Problems above to track percentage."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 과목 및 학습 범위 선택
        SettingsClothCard(
            id = "progress_form_step4_card",
            modifier = Modifier.fillMaxWidth(),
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
                Text(
                    text = tr("과목 및 학습 범위", "Curriculum Scope"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )

                Text(
                    text = tr("영역", "Areas"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurfaceVariant
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExamAreaId.entries.forEach { area ->
                        val selected = area in selectedAreas
                        ClothPillChip(
                            id = "progress_area_pill_${area.name}",
                            text = if (isKo) area.titleKo else area.titleEn,
                            selected = selected,
                            onClick = {
                                val nextAreas = if (selected) selectedAreas - area else selectedAreas + area
                                selectedAreas = nextAreas
                                val allowedSubjectIds = CurriculumCatalog.subjectsForAreas(nextAreas).map { it.id }.toSet()
                                selectedSubjectIds = selectedSubjectIds.filterTo(linkedSetOf()) { it in allowedSubjectIds }
                                selectedChaptersBySubject = selectedChaptersBySubject.filterKeys { it in selectedSubjectIds }
                                validationMessage = null
                            },
                            modifier = Modifier.testTag("progress_area_chip_${area.name.lowercase()}")
                        )
                    }
                }

                AnimatedVisibility(
                    visible = selectedAreas.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Text(
                            text = tr("과목", "Subjects"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )

                        ExamAreaId.entries
                            .filter { it in selectedAreas }
                            .forEach { area ->
                                val areaSubjects = CurriculumCatalog.subjectsForAreas(setOf(area))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isKo) area.titleKo else area.titleEn,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.primary
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        areaSubjects.forEach { subject ->
                                            val isSubjSelected = subject.id in selectedSubjectIds
                                            ClothPillChip(
                                                id = "progress_subj_pill_${subject.id}",
                                                text = if (isKo) subject.titleKo else subject.titleEn,
                                                selected = isSubjSelected,
                                                onClick = {
                                                    val nextSubjs = if (isSubjSelected) {
                                                        selectedSubjectIds - subject.id
                                                    } else {
                                                        selectedSubjectIds + subject.id
                                                    }
                                                    selectedSubjectIds = nextSubjs
                                                    selectedChaptersBySubject = selectedChaptersBySubject.filterKeys {
                                                        it in nextSubjs
                                                    }
                                                    validationMessage = null
                                                },
                                                modifier = Modifier.testTag("progress_subject_chip_${subject.id}")
                                            )
                                        }
                                    }
                                }
                            }
                    }
                }

                AnimatedVisibility(
                    visible = selectedAreas.isNotEmpty() && selectedSubjectIds.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Text(
                            text = tr("단원", "Chapters"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )

                        CurriculumCatalog.allSubjects
                            .filter { it.id in selectedSubjectIds }
                            .forEach { subject ->
                                val chosenChapterIds = selectedChaptersBySubject[subject.id].orEmpty()
                                val allSelected = chosenChapterIds.size == subject.chapters.size

                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = colorScheme.surface.copy(alpha = 0.72f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isKo) subject.titleKo else subject.titleEn,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = colorScheme.onSurface
                                                )
                                                Text(
                                                    text = if (chosenChapterIds.isEmpty()) {
                                                        tr(
                                                            "전체 ${subject.chapters.size}단원 자동 적용",
                                                            "All ${subject.chapters.size} chapters"
                                                        )
                                                    } else {
                                                        tr(
                                                            "${chosenChapterIds.size} / ${subject.chapters.size}단원 선택",
                                                            "${chosenChapterIds.size} / ${subject.chapters.size} chapters"
                                                        )
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (chosenChapterIds.isEmpty()) colorScheme.primary else colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    val nextMap = selectedChaptersBySubject.toMutableMap()
                                                    if (allSelected) {
                                                        nextMap.remove(subject.id)
                                                    } else {
                                                        nextMap[subject.id] = subject.chapters.map { it.id }
                                                    }
                                                    selectedChaptersBySubject = nextMap
                                                },
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    if (allSelected) tr("전체 해제", "Clear") else tr("전체 선택", "Select All")
                                                )
                                            }
                                        }

                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            subject.chapters.forEach { chapter ->
                                                val chSelected = chapter.id in chosenChapterIds
                                                ClothPillChip(
                                                    id = "progress_ch_pill_${chapter.id}",
                                                    text = if (isKo) chapter.titleKo else chapter.titleEn,
                                                    selected = chSelected,
                                                    onClick = {
                                                        val currentList = selectedChaptersBySubject[subject.id].orEmpty()
                                                        val nextList = if (chSelected) {
                                                            currentList - chapter.id
                                                        } else {
                                                            currentList + chapter.id
                                                        }
                                                        val nextMap = selectedChaptersBySubject.toMutableMap()
                                                        if (nextList.isEmpty()) {
                                                            nextMap.remove(subject.id)
                                                        } else {
                                                            nextMap[subject.id] = nextList
                                                        }
                                                        selectedChaptersBySubject = nextMap
                                                    }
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

        validationMessage?.let { msg ->
            Surface(
                shape = CircleShape,
                color = colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }

        Button(
            onClick = {
                val parsedCount = totalCountInput.toIntOrNull() ?: 0
                val parsedProblems = if (showProblemCountField) {
                    (problemTotalCountInput.toIntOrNull() ?: 0).coerceAtLeast(0)
                } else {
                    0
                }
                val parsedEpisodes = if (showEpisodeCountField) {
                    (episodeCountInput.toIntOrNull() ?: 0).coerceAtLeast(0)
                } else {
                    0
                }
                val hasValidSeries = seriesConfig.enabled && seriesConfig.totalUnitsCount > 0
                val finalSeries = when {
                    hasValidSeries -> seriesConfig
                    !seriesConfig.enabled && parsedEpisodes > 0 -> {
                        MaterialSeriesConfig(enabled = true).withSingleSeasonTotal(
                            parsedEpisodes,
                            if (isKo) "시즌 1" else "Season 1"
                        )
                    }
                    else -> null
                }
                val finalTotalCount = if (materialType == MaterialType.COURSE && finalSeries != null) {
                    0
                } else {
                    parsedCount
                }
                val hasAnyValidCount = finalTotalCount > 0 || parsedProblems > 0 || finalSeries != null
                val missingMsg = when {
                    titleInput.isBlank() -> context.tr(
                        "${materialType.titleKo} 제목을 입력해 주세요.",
                        "Please enter a title."
                    )
                    !hasAnyValidCount -> context.tr(
                        if (materialType == MaterialType.COURSE) "강의 수 또는 시즌별 강의 수를 1 이상 입력해 주세요." else "전체 페이지 수, 전체 문제 수 또는 회차 수를 입력해 주세요.",
                        "Please enter a count of 1 or more."
                    )
                    selectedAreas.isEmpty() -> context.tr(
                        "학습 영역을 1개 이상 선택해 주세요.",
                        "Please select at least one exam area."
                    )
                    selectedSubjectIds.isEmpty() -> context.tr(
                        "세부 과목을 1개 이상 선택해 주세요.",
                        "Please select at least one subject."
                    )
                    else -> null
                }

                if (missingMsg != null) {
                    validationMessage = missingMsg
                    Toast.makeText(context, missingMsg, Toast.LENGTH_SHORT).show()
                    return@Button
                }

                val newItem = LearningMaterialItem(
                    id = "",
                    materialType = materialType,
                    title = titleInput.trim(),
                    titleLinkedSourceId = linkedDraft?.sourceItem?.id,
                    institution = institutionInput.trim(),
                    instructor = if (showInstructorField) instructorInput.trim() else "",
                    totalCount = finalTotalCount,
                    completedCount = 0,
                    problemTotalCount = parsedProblems,
                    problemCompletedCount = 0,
                    quickActionTargets = quickActionTargets,
                    seriesConfig = finalSeries,
                    presetKinds = selectedPresets,
                    customKind = if (isCustomKindSelected) customKindInput.trim() else "",
                    selectedAreas = selectedAreas,
                    selectedSubjectIds = selectedSubjectIds,
                    selectedChapterIdsBySubject = selectedChaptersBySubject
                )

                val sourceId = linkedDraft?.sourceItem?.id
                resetStandaloneForm()
                onSubmit(newItem, sourceId)
            },
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("progress_form_submit_btn")
        ) {
            Icon(
                imageVector = if (linkedDraft != null) Icons.Filled.AddLink else Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = tr("${materialType.titleKo} 등록하기", "Register ${materialType.titleEn}"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
    }

    if (showExistingSourcePicker) {
        val oppositeLabel = if (isKo) materialType.opposite.titleKo else materialType.opposite.titleEn
        AlertDialog(
            onDismissRequest = { showExistingSourcePicker = false },
            title = { Text(tr("연계할 ${oppositeLabel} 선택", "Select $oppositeLabel")) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    existingOppositeCandidates.forEach { candidate ->
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.surfaceVariant.copy(alpha = 0.52f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .clickable {
                                    showExistingSourcePicker = false
                                    onSelectExistingSource(candidate)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface
                                )
                                val meta = listOf(candidate.institution, candidate.instructor)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showExistingSourcePicker = false },
                    shape = CircleShape
                ) {
                    Text(tr("닫기", "Close"))
                }
            }
        )
    }
}

@Composable
private fun LinkedDraftBannerCard(
    linkedDraft: LinkedMaterialDraft,
    isKo: Boolean,
    cardShape: Shape,
    onCancel: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetLabel = if (isKo) linkedDraft.targetType.titleKo else linkedDraft.targetType.titleEn
    SettingsClothCard(
        id = "progress_linked_draft_banner",
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(28.dp),
        lift = 0.90f,
        verticalArrangement = Arrangement.Top
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Link,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = tr("연계 $targetLabel 추가", "Add Linked $targetLabel"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.primary
                    )
                    Text(
                        text = linkedDraft.sourceItem.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(
                onClick = onCancel,
                shape = CircleShape,
                modifier = Modifier.testTag("progress_cancel_linked_draft_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = tr("연계 취소", "Cancel"),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(tr("취소", "Cancel"))
            }
        }
    }
}
