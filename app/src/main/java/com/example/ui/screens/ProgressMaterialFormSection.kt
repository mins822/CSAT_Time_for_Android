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
import androidx.compose.material.icons.filled.EditNote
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
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.LinkedMaterialDraft
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.filterAutocompleteSuggestions
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.UserSubjectEntity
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
    userSubjects: List<UserSubjectEntity> = emptyList(),
    allChapters: List<SubjectChapterEntity> = emptyList(),
    onOpenSubjectManagement: (() -> Unit)? = null,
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
            syncTitleWithSource = false
            titleInput = LearningMaterialItem.buildSyncedTitle(src.title, linkedDraft.targetType)
            institutionInput = src.institution
            // 연계 자료 추가 정책: 강사, 자료 종류, 사용자 설정, 시즌 설정, 학습 범위는 기본 비움
            instructorInput = ""
            totalCountInput = ""
            problemTotalCountInput = ""
            episodeCountInput = ""
            selectedPresets = emptySet()
            isCustomKindSelected = false
            customKindInput = ""
            seriesConfig = MaterialSeriesConfig(enabled = false)
            quickActionTargets = setOf(QuickProgressTarget.MAIN)
            selectedAreas = emptySet()
            selectedSubjectIds = emptySet()
            selectedChaptersBySubject = emptyMap()
            validationMessage = null
        }
    }

    val showInstructorField = institutionInput.isNotBlank() || instructorInput.isNotBlank()
    val showProblemCountField = materialType == MaterialType.BOOK && (
        MaterialKindPreset.PAST_QUESTIONS in selectedPresets ||
            MaterialKindPreset.N_JE in selectedPresets ||
            QuickProgressTarget.PROBLEM in quickActionTargets
        )
    val showEpisodeCountField = materialType == MaterialType.BOOK &&
        MaterialKindPreset.MOCK_EXAM in selectedPresets
    val existingOppositeCandidates = remember(allMaterials, materialType, linkedDraft) {
        if (linkedDraft != null || materialType == MaterialType.SELF_STUDY) emptyList()
        else allMaterials.filter { it.materialType == materialType.opposite }
    }

    val institutionSuggestions = remember(institutionInput, allMaterials) {
        filterAutocompleteSuggestions(
            query = institutionInput,
            candidates = allMaterials.map { it.institution }
        )
    }
    val instructorSuggestions = remember(instructorInput, institutionInput, allMaterials) {
        val currentInst = institutionInput.trim()
        val sameInstitutionFirst = if (currentInst.isNotEmpty()) {
            allMaterials.filter { it.institution.trim().equals(currentInst, ignoreCase = true) }
                .map { it.instructor } + allMaterials.map { it.instructor }
        } else {
            allMaterials.map { it.instructor }
        }
        filterAutocompleteSuggestions(
            query = instructorInput,
            candidates = sameInstitutionFirst
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (linkedDraft != null) {
            val src = linkedDraft.sourceItem
            LinkedDraftBannerCard(
                linkedDraft = linkedDraft,
                isKo = isKo,
                cardShape = cardShape,
                syncTitleWithSource = syncTitleWithSource,
                onToggleSyncTitle = { enabled ->
                    syncTitleWithSource = enabled
                    if (enabled && titleInput.isBlank()) {
                        titleInput = LearningMaterialItem.buildSyncedTitle(src.title, linkedDraft.targetType)
                    }
                },
                canImportInstructor = src.instructor.isNotBlank() && instructorInput.trim() != src.instructor.trim(),
                onImportInstructor = {
                    instructorInput = src.instructor
                },
                canImportScope = (src.selectedAreas.isNotEmpty() || src.selectedSubjectIds.isNotEmpty()) &&
                    (selectedAreas != src.selectedAreas ||
                        selectedSubjectIds != src.selectedSubjectIds ||
                        selectedChaptersBySubject != src.selectedChapterIdsBySubject),
                onImportScope = {
                    selectedAreas = src.selectedAreas
                    selectedSubjectIds = src.selectedSubjectIds
                    selectedChaptersBySubject = src.selectedChapterIdsBySubject
                },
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
                lift = 0.98f,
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
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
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
                                    imageVector = when (typeOption) {
                                        MaterialType.COURSE -> Icons.Filled.PlayCircleOutline
                                        MaterialType.BOOK -> Icons.AutoMirrored.Filled.MenuBook
                                        MaterialType.SELF_STUDY -> Icons.Filled.EditNote
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        isLockedOut -> colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        isSelected -> colorScheme.primary
                                        else -> colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isKo) typeOption.titleKo else typeOption.titleEn,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = when {
                                        isLockedOut -> colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        isSelected -> colorScheme.primary
                                        else -> colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = when (materialType) {
                        MaterialType.COURSE -> tr("강좌 정보", "Course Details")
                        MaterialType.BOOK -> tr("교재 정보", "Textbook Details")
                        MaterialType.SELF_STUDY -> tr("자율 학습 정보", "Self Study Details")
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )

                val titleLabel = when (materialType) {
                    MaterialType.COURSE -> tr("강좌 제목", "Course Title")
                    MaterialType.BOOK -> tr("교재 제목", "Textbook Title")
                    MaterialType.SELF_STUDY -> tr("학습 항목명", "Study Item Title")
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

                if (materialType != MaterialType.SELF_STUDY) {
                    ClothPillTextField(
                        id = "progress_form_institution_field",
                        value = institutionInput,
                        onValueChange = { institutionInput = it },
                        label = tr("강좌 제공처", "Course Provider"),
                        placeholder = tr("예: 메가스터디, 대성마이맥, 시대인재, EBS", "e.g. Megastudy, Daesung, EBS"),
                        suggestions = institutionSuggestions,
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
                            suggestions = instructorSuggestions,
                            modifier = Modifier.testTag("progress_form_instructor_input")
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                // 강좌 제공처 아래에 자료 종류 통합
                Text(
                    text = when (materialType) {
                        MaterialType.COURSE -> tr("강좌 종류", "Course Kinds")
                        MaterialType.BOOK -> tr("교재 종류", "Textbook Kinds")
                        MaterialType.SELF_STUDY -> tr("학습 종류", "Study Kinds")
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface
                )

                val recommendedLinkedKinds = remember(linkedDraft, selectedPresets) {
                    linkedDraft?.suggestedKinds.orEmpty().filter { it !in selectedPresets }
                }
                if (linkedDraft != null && recommendedLinkedKinds.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr("원본 기준 추천 종류 (눌러서 선택)", "Suggested from source (tap to apply)"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            recommendedLinkedKinds.forEach { preset ->
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            selectedPresets = selectedPresets + preset
                                            validationMessage = null
                                        }
                                        .testTag("progress_linked_suggested_kind_${preset.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "+ ${preset.localizedTitle(materialType, isKo)}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MaterialKindPreset.optionsFor(materialType).forEach { preset ->
                        val selected = preset in selectedPresets
                        ClothPillChip(
                            id = "progress_kind_pill_${preset.name}",
                            text = preset.localizedTitle(materialType, isKo),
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
                                    if (preset == MaterialKindPreset.MOCK_EXAM && !selected && episodeCountInput.isNotBlank()) {
                                        quickActionTargets = quickActionTargets + QuickProgressTarget.EPISODE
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

                if (materialType == MaterialType.SELF_STUDY) {
                    ClothPillTextField(
                        id = "progress_form_total_count_field",
                        value = totalCountInput,
                        onValueChange = { raw ->
                            totalCountInput = raw.filter { ch -> ch.isDigit() }
                            validationMessage = null
                        },
                        label = tr("전체 학습 항목 수", "Total Items"),
                        suffixLabel = if (isKo) materialType.unitKo else materialType.unitEn,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.testTag("progress_form_total_count_input")
                    )
                } else {
                    if (materialType == MaterialType.BOOK && !seriesConfig.enabled) {
                        // 교재: 전체 페이지 수 (시즌 설정이 꺼져 있을 때만 단일칸 노출)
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

                        // 교재: 기출문제 / N제 -> 전체 문제 수 (시즌 설정이 꺼져 있을 때만 단일칸 노출)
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
                            val updatedCfg = nextCfg
                            seriesConfig = updatedCfg
                            if (!wasEnabled && updatedCfg.enabled) {
                                val handlesProblemsViaSeason = materialType == MaterialType.BOOK && (
                                    MaterialKindPreset.N_JE in selectedPresets ||
                                        updatedCfg.unitPreset == EpisodeUnitPreset.PROBLEM ||
                                        updatedCfg.resolvedUnitSuffix(isKo = true, materialType = materialType) == "문제"
                                    )
                                quickActionTargets = when {
                                    materialType == MaterialType.COURSE -> {
                                        if (QuickProgressTarget.MAIN in quickActionTargets) {
                                            (quickActionTargets - QuickProgressTarget.MAIN) + QuickProgressTarget.EPISODE
                                        } else {
                                            quickActionTargets
                                        }
                                    }
                                    handlesProblemsViaSeason -> {
                                        (quickActionTargets - QuickProgressTarget.PROBLEM) + QuickProgressTarget.EPISODE
                                    }
                                    else -> {
                                        quickActionTargets + QuickProgressTarget.EPISODE
                                    }
                                }
                            } else if (wasEnabled && !updatedCfg.enabled) {
                                if (materialType == MaterialType.COURSE) {
                                    if (updatedCfg.totalUnitsCount > 0) {
                                        totalCountInput = updatedCfg.totalUnitsCount.toString()
                                    }
                                    if (QuickProgressTarget.EPISODE in quickActionTargets) {
                                        quickActionTargets = (quickActionTargets - QuickProgressTarget.EPISODE) + QuickProgressTarget.MAIN
                                    }
                                } else {
                                    if (showEpisodeCountField) {
                                        if (updatedCfg.totalUnitsCount > 0) {
                                            episodeCountInput = updatedCfg.totalUnitsCount.toString()
                                        }
                                        if (episodeCountInput.isBlank() || episodeCountInput.toIntOrNull() == 0) {
                                            quickActionTargets = quickActionTargets - QuickProgressTarget.EPISODE
                                        }
                                    } else {
                                        episodeCountInput = ""
                                        quickActionTargets = quickActionTargets - QuickProgressTarget.EPISODE
                                    }
                                    if (MaterialKindPreset.N_JE in selectedPresets || MaterialKindPreset.PAST_QUESTIONS in selectedPresets) {
                                        quickActionTargets = quickActionTargets + QuickProgressTarget.PROBLEM
                                    }
                                }
                            }
                            validationMessage = null
                        },
                        selectedPresets = selectedPresets,
                        showProblemCountField = showProblemCountField,
                        isKo = isKo
                    )
                }
            }
        }

        // 개별 자료별 카드 빠른 +1 버튼 설정
        val formHasMainCount = if (materialType == MaterialType.COURSE && seriesConfig.enabled) {
            false
        } else {
            (totalCountInput.toIntOrNull() ?: 0) > 0 || !seriesConfig.enabled
        }
        val formHasSeries = seriesConfig.enabled && seriesConfig.totalUnitsCount > 0
        val formIsSeasonProblemBook = materialType == MaterialType.BOOK &&
            seriesConfig.enabled && (
                MaterialKindPreset.N_JE in selectedPresets ||
                    seriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM ||
                    seriesConfig.resolvedUnitSuffix(isKo = true, materialType = materialType) == "문제"
                )
        SettingsClothCard(
            id = "progress_form_quick_targets_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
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
                    supportsProblems = materialType == MaterialType.BOOK && !formIsSeasonProblemBook,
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
                    !formIsSeasonProblemBook &&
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

        // 과목 및 학습 범위 선택 (과목 관리 연동 + 계층형 단원 지원)
        SettingsClothCard(
            id = "progress_form_step4_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                ProgressSubjectScopeSelector(
                    idPrefix = "progress_form",
                    userSubjects = userSubjects,
                    allChapters = allChapters,
                    selectedAreas = selectedAreas,
                    selectedSubjectIds = selectedSubjectIds,
                    selectedChaptersBySubject = selectedChaptersBySubject,
                    onSelectionChange = { nextAreas, nextSubjs, nextChapters ->
                        selectedAreas = nextAreas
                        selectedSubjectIds = nextSubjs
                        selectedChaptersBySubject = nextChapters
                        validationMessage = null
                    },
                    onOpenSubjectManagement = onOpenSubjectManagement,
                    isKo = isKo
                )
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
                val parsedCount = if (materialType == MaterialType.BOOK && seriesConfig.enabled && seriesConfig.totalPagesCount > 0) {
                    seriesConfig.totalPagesCount
                } else {
                    totalCountInput.toIntOrNull() ?: 0
                }
                val parsedProblems = if (materialType == MaterialType.BOOK && seriesConfig.enabled && seriesConfig.totalProblemsCount > 0) {
                    seriesConfig.totalProblemsCount
                } else if (showProblemCountField) {
                    (problemTotalCountInput.toIntOrNull() ?: 0).coerceAtLeast(0)
                } else {
                    0
                }
                val parsedEpisodes = if (showEpisodeCountField) {
                    (episodeCountInput.toIntOrNull() ?: 0).coerceAtLeast(0)
                } else {
                    0
                }
                val hasConfiguredSeries = seriesConfig.enabled && seriesConfig.activeSeasons.isNotEmpty()
                val finalSeries = when {
                    hasConfiguredSeries -> seriesConfig
                    !seriesConfig.enabled && parsedEpisodes > 0 -> {
                        MaterialSeriesConfig(enabled = true).withSingleSeasonTotal(
                            parsedEpisodes,
                            ""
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
                        when (materialType) {
                            MaterialType.COURSE -> "강의 수 또는 시즌별 강의 수를 1 이상 입력해 주세요."
                            MaterialType.BOOK -> "전체 페이지 수, 전체 문제 수 또는 회차 수를 입력해 주세요."
                            MaterialType.SELF_STUDY -> "전체 학습 항목 수를 1 이상 입력해 주세요."
                        },
                        "Please enter a count of 1 or more."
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
                    titleLinkedSourceId = if (syncTitleWithSource) linkedDraft?.sourceItem?.id else null,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedDraftBannerCard(
    linkedDraft: LinkedMaterialDraft,
    isKo: Boolean,
    cardShape: Shape,
    syncTitleWithSource: Boolean,
    onToggleSyncTitle: (Boolean) -> Unit,
    canImportInstructor: Boolean,
    onImportInstructor: () -> Unit,
    canImportScope: Boolean,
    onImportScope: () -> Unit,
    onCancel: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetLabel = if (isKo) linkedDraft.targetType.titleKo else linkedDraft.targetType.titleEn
    SettingsClothCard(
        id = "progress_linked_draft_banner",
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("progress_cancel_linked_draft_btn")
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("원본 제목과 자동 연동", "Sync title with source"),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                Switch(
                    checked = syncTitleWithSource,
                    onCheckedChange = onToggleSyncTitle,
                    modifier = Modifier.testTag("progress_linked_title_sync_switch")
                )
            }

            if (canImportInstructor || canImportScope) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canImportInstructor) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onImportInstructor)
                                .testTag("progress_linked_import_instructor_btn")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "원본 강사 가져오기 (${linkedDraft.sourceItem.instructor})",
                                        "Import instructor (${linkedDraft.sourceItem.instructor})"
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (canImportScope) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onImportScope)
                                .testTag("progress_linked_import_scope_btn")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = tr("원본 학습 범위 가져오기", "Import study scope"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
