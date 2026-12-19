package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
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

/**
 * 강좌·교재 상세 및 편집 하위 창 (ClothLift 적용).
 * - 태블릿에서는 우측 진도 관리 영역을 대체하는 하위 탭 역할로 표시
 * - 폰에서는 별도 팝업 없이 독립 하위 화면으로 전환 표시
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressMaterialDetailPane(
    material: LearningMaterialItem,
    allMaterials: List<LearningMaterialItem>,
    cardShape: Shape,
    initialEditMode: Boolean = false,
    userSubjects: List<UserSubjectEntity> = emptyList(),
    allChapters: List<SubjectChapterEntity> = emptyList(),
    onOpenSubjectManagement: (() -> Unit)? = null,
    onOpenSubjectDetail: ((String) -> Unit)? = null,
    onBack: () -> Unit,
    onSelectMaterial: (LearningMaterialItem) -> Unit,
    onUpdateMaterial: (LearningMaterialItem) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    onIncrementProgress: (String, Int) -> Unit,
    onIncrementProblemProgress: (String, Int) -> Unit,
    onIncrementSeasonProgress: (String, String, Int) -> Unit,
    onUpdateQuickTargets: (String, Set<QuickProgressTarget>) -> Unit,
    onStartLinkedAddition: (LearningMaterialItem) -> Unit,
    onLinkExisting: (String, String) -> Unit,
    onUnlink: (String, String) -> Unit,
    onOpenAddLog: (LearningMaterialItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val colorScheme = MaterialTheme.colorScheme
    val userSubjectsById = remember(userSubjects) { userSubjects.associateBy { it.id } }
    val chaptersById = remember(allChapters) { allChapters.associateBy { it.id } }

    var isEditMode by remember(material.id, initialEditMode) { mutableStateOf(initialEditMode) }
    var showDeleteConfirm by remember(material.id) { mutableStateOf(false) }
    var showExistingLinkPicker by remember(material.id) { mutableStateOf(false) }

    BackHandler {
        if (isEditMode) {
            isEditMode = false
        } else {
            onBack()
        }
    }

    val linkedItems = remember(material, allMaterials) {
        material.linkedMaterialIds.mapNotNull { id -> allMaterials.firstOrNull { it.id == id } }
    }
    val sameSeriesItems = remember(material, allMaterials) {
        val sName = material.seriesDisplayName
        if (sName.isBlank()) emptyList()
        else allMaterials.filter { it.id != material.id && it.seriesDisplayName.equals(sName, ignoreCase = true) }
    }
    val unlinkedOppositeItems = remember(material, allMaterials) {
        allMaterials.filter {
            it.id != material.id &&
                it.materialType == material.materialType.opposite &&
                it.id !in material.linkedMaterialIds
        }
    }
    val titleSyncSource = remember(material, allMaterials) {
        material.titleLinkedSourceId?.let { srcId -> allMaterials.firstOrNull { it.id == srcId } }
    }

    var editTitle by remember(material.id) { mutableStateOf(material.title) }
    var editTitleLinkSourceId by remember(material.id) { mutableStateOf(material.titleLinkedSourceId) }
    var editInstitution by remember(material.id) { mutableStateOf(material.institution) }
    var editInstructor by remember(material.id) { mutableStateOf(material.instructor) }
    var editTotalCount by remember(material.id) {
        mutableStateOf(if (material.totalCount > 0) material.totalCount.toString() else "")
    }
    var editCompletedCount by remember(material.id) { mutableStateOf(material.completedCount.toString()) }
    var editProblemTotal by remember(material.id) {
        mutableStateOf(if (material.problemTotalCount > 0) material.problemTotalCount.toString() else "")
    }
    var editProblemCompleted by remember(material.id) {
        mutableStateOf(material.problemCompletedCount.toString())
    }
    var editQuickTargets by remember(material.id) { mutableStateOf(material.quickActionTargets) }
    var editSeriesConfig by remember(material.id) {
        mutableStateOf(material.seriesConfig ?: MaterialSeriesConfig())
    }
    var editEpisodeCount by remember(material.id) {
        val initial = material.seriesConfig?.takeIf { it.enabled && it.totalUnitsCount > 0 }?.totalUnitsCount
        mutableStateOf(initial?.toString().orEmpty())
    }
    var editPresets by remember(material.id) { mutableStateOf(material.presetKinds) }
    var editIsCustomKindSelected by remember(material.id) { mutableStateOf(material.customKind.isNotBlank()) }
    var editCustomKind by remember(material.id) { mutableStateOf(material.customKind) }
    var editAreas by remember(material.id) { mutableStateOf(material.selectedAreas) }
    var editSubjects by remember(material.id) { mutableStateOf(material.selectedSubjectIds) }
    var editChapters by remember(material.id) { mutableStateOf(material.selectedChapterIdsBySubject) }

    LaunchedEffect(material, isEditMode) {
        if (!isEditMode) {
            editTitle = material.title
            editTitleLinkSourceId = material.titleLinkedSourceId
            editInstitution = material.institution
            editInstructor = material.instructor
            editTotalCount = if (material.totalCount > 0) material.totalCount.toString() else ""
            editCompletedCount = material.completedCount.toString()
            editProblemTotal = if (material.problemTotalCount > 0) material.problemTotalCount.toString() else ""
            editProblemCompleted = material.problemCompletedCount.toString()
            editQuickTargets = material.quickActionTargets
            editSeriesConfig = material.seriesConfig ?: MaterialSeriesConfig()
            editEpisodeCount = material.seriesConfig
                ?.takeIf { it.enabled && it.totalUnitsCount > 0 }
                ?.totalUnitsCount
                ?.toString()
                .orEmpty()
            editPresets = material.presetKinds
            editIsCustomKindSelected = material.customKind.isNotBlank()
            editCustomKind = material.customKind
            editAreas = material.selectedAreas
            editSubjects = material.selectedSubjectIds
            editChapters = material.selectedChapterIdsBySubject
        }
    }

    val initialTotalText = if (material.totalCount > 0) material.totalCount.toString() else ""
    val initialProbTotalText = if (material.problemTotalCount > 0) material.problemTotalCount.toString() else ""
    val initialEpisodeCountText = material.seriesConfig
        ?.takeIf { it.enabled && it.totalUnitsCount > 0 }
        ?.totalUnitsCount
        ?.toString()
        .orEmpty()
    val initialSeriesNormalized = material.seriesConfig?.takeIf { it.enabled }
    val editedSeriesNormalized = editSeriesConfig.takeIf { it.enabled }
    val effectiveCustomKind = if (editIsCustomKindSelected) editCustomKind else ""
    val hasEditChanges = isEditMode && (
        editTitle != material.title ||
            editTitleLinkSourceId != material.titleLinkedSourceId ||
            editInstitution != material.institution ||
            editInstructor != material.instructor ||
            editTotalCount != initialTotalText ||
            editCompletedCount != material.completedCount.toString() ||
            editProblemTotal != initialProbTotalText ||
            editProblemCompleted != material.problemCompletedCount.toString() ||
            editEpisodeCount != initialEpisodeCountText ||
            editQuickTargets != material.quickActionTargets ||
            editedSeriesNormalized != initialSeriesNormalized ||
            editPresets != material.presetKinds ||
            editIsCustomKindSelected != material.customKind.isNotBlank() ||
            effectiveCustomKind != material.customKind ||
            editAreas != material.selectedAreas ||
            editSubjects != material.selectedSubjectIds ||
            editChapters != material.selectedChapterIdsBySubject
        )

    fun saveEditedMaterial() {
        val finalTitle = editTitle.trim()
        val parsedEpisodes = if (material.materialType == MaterialType.BOOK && MaterialKindPreset.MOCK_EXAM in editPresets) {
            editEpisodeCount.toIntOrNull() ?: 0
        } else {
            0
        }
        val hasValidSeries = editSeriesConfig.enabled && editSeriesConfig.totalUnitsCount > 0
        val finalSeries = when {
            hasValidSeries -> editSeriesConfig
            !editSeriesConfig.enabled && parsedEpisodes > 0 -> {
                MaterialSeriesConfig(enabled = true).withSingleSeasonTotal(
                    parsedEpisodes,
                    if (isKo) "시즌 1" else "Season 1"
                )
            }
            else -> null
        }
        val rawTotal = editTotalCount.toIntOrNull() ?: 0
        val parsedTotal = if (material.materialType == MaterialType.COURSE && finalSeries != null) {
            0
        } else if (material.materialType == MaterialType.BOOK && finalSeries != null && finalSeries.totalPagesCount > 0) {
            finalSeries.totalPagesCount
        } else {
            rawTotal
        }
        val parsedProbTotal = if (material.materialType == MaterialType.BOOK && finalSeries != null && finalSeries.totalProblemsCount > 0) {
            finalSeries.totalProblemsCount
        } else {
            editProblemTotal.toIntOrNull() ?: 0
        }
        if (finalTitle.isBlank()) {
            Toast.makeText(
                context,
                context.tr("제목을 입력해 주세요.", "Please enter a title."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (parsedTotal <= 0 && parsedProbTotal <= 0 && finalSeries == null) {
            Toast.makeText(
                context,
                when (material.materialType) {
                    MaterialType.COURSE -> context.tr("강의 수 또는 시즌별 강의 수를 1 이상 입력해 주세요.", "Enter at least 1 lecture.")
                    MaterialType.BOOK -> context.tr("전체 분량, 전체 문제 수 또는 회차 수를 입력해 주세요.", "Enter a total count.")
                    MaterialType.SELF_STUDY -> context.tr("전체 학습 항목 수를 1 이상 입력해 주세요.", "Enter at least 1 item.")
                },
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val parsedCompleted = (editCompletedCount.toIntOrNull() ?: 0).coerceIn(0, parsedTotal.coerceAtLeast(0))
        val parsedProbCompleted = (editProblemCompleted.toIntOrNull() ?: 0).coerceAtLeast(0)
        onUpdateMaterial(
            material.copy(
                title = finalTitle,
                titleLinkedSourceId = editTitleLinkSourceId,
                institution = editInstitution.trim(),
                instructor = editInstructor.trim(),
                totalCount = parsedTotal,
                completedCount = parsedCompleted,
                problemTotalCount = parsedProbTotal,
                problemCompletedCount = parsedProbCompleted,
                quickActionTargets = editQuickTargets,
                seriesConfig = finalSeries,
                presetKinds = editPresets,
                customKind = if (editIsCustomKindSelected) editCustomKind.trim() else "",
                selectedAreas = editAreas,
                selectedSubjectIds = editSubjects,
                selectedChapterIdsBySubject = editChapters
            )
        )
        isEditMode = false
    }

    val typeLabel = if (isKo) material.materialType.titleKo else material.materialType.titleEn
    val unitLabel = if (isKo) material.materialType.unitKo else material.materialType.unitEn
    val oppositeLabel = if (isKo) material.materialType.opposite.titleKo else material.materialType.opposite.titleEn

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("progress_detail_pane"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 상단 하위 탭 내비게이션 & 자료 헤더 카드
        SettingsClothCard(
            id = "progress_detail_header_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsClothSubTile(
                        id = "progress_detail_back_pill",
                        onClick = {
                            if (isEditMode) isEditMode = false else onBack()
                        },
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.56f,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("progress_detail_back_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = tr("진도 관리로 돌아가기", "Back to progress"),
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isEditMode) tr("편집 취소", "Cancel Edit") else tr("진도 관리", "Progress"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurface
                            )
                        }
                    }

                    SettingsClothSubTile(
                        id = "progress_detail_edit_pill",
                        onClick = {
                            when {
                                !isEditMode -> isEditMode = true
                                hasEditChanges -> saveEditedMaterial()
                                else -> isEditMode = false
                            }
                        },
                        isSelected = isEditMode,
                        containerColor = if (isEditMode && hasEditChanges) colorScheme.primary else null,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = when {
                            isEditMode && hasEditChanges -> 0.76f
                            isEditMode -> 0.72f
                            else -> 0.56f
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(if (isEditMode && hasEditChanges) "progress_detail_save_btn" else "progress_detail_edit_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    !isEditMode -> Icons.Filled.Edit
                                    hasEditChanges -> Icons.Filled.Check
                                    else -> Icons.Filled.Close
                                },
                                contentDescription = null,
                                tint = when {
                                    isEditMode && hasEditChanges -> colorScheme.onPrimary
                                    isEditMode -> colorScheme.primary
                                    else -> colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    !isEditMode -> tr("수정", "Edit")
                                    hasEditChanges -> tr("저장", "Save")
                                    else -> tr("보기 모드", "Done")
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isEditMode && hasEditChanges) FontWeight.Bold else FontWeight.SemiBold
                                ),
                                color = when {
                                    isEditMode && hasEditChanges -> colorScheme.onPrimary
                                    isEditMode -> colorScheme.primary
                                    else -> colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                if (!isEditMode) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        val headerSeriesCfg = material.seriesConfig
                        if (material.hasSeriesProgress && headerSeriesCfg != null) {
                            val totalFormatted = headerSeriesCfg.formatTotalCountText(
                                isKo = isKo,
                                materialType = material.materialType
                            )
                            val activeSeasonName = headerSeriesCfg.currentActiveSeason()?.name?.trim().orEmpty()
                            val headerSeriesBadge = when {
                                headerSeriesCfg.activeSeasons.size > 1 && activeSeasonName.isNotEmpty() ->
                                    tr(
                                        "시즌 ${headerSeriesCfg.activeSeasons.size} ($activeSeasonName) · $totalFormatted",
                                        "${headerSeriesCfg.activeSeasons.size}S ($activeSeasonName) · $totalFormatted"
                                    )
                                headerSeriesCfg.activeSeasons.size > 1 ->
                                    tr(
                                        "시즌 ${headerSeriesCfg.activeSeasons.size} · $totalFormatted",
                                        "${headerSeriesCfg.activeSeasons.size}S · $totalFormatted"
                                    )
                                activeSeasonName.isNotEmpty() -> "$activeSeasonName · $totalFormatted"
                                else -> totalFormatted
                            }
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Layers,
                                        contentDescription = null,
                                        tint = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = headerSeriesBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                        if (linkedItems.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = tr("연계 ${linkedItems.size}", "Linked ${linkedItems.size}"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = material.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        val metaText = listOf(material.institution, material.instructor)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        if (metaText.isNotBlank()) {
                            Text(
                                text = metaText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        if (material.presetKinds.isNotEmpty() || material.customKind.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                material.presetKinds.forEach { preset ->
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    ) {
                                        Text(
                                            text = if (isKo) preset.titleKo else preset.titleEn,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                if (material.customKind.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = material.customKind,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isEditMode) {
            val seriesCfg = material.seriesConfig
            val hasActiveSeries = seriesCfg != null && seriesCfg.enabled && seriesCfg.totalUnitsCount > 0
            val isProblemUnitSeries = material.isProblemTrackingHandledBySeasons || (
                material.materialType == MaterialType.BOOK &&
                    hasActiveSeries && (
                        MaterialKindPreset.N_JE in material.presetKinds ||
                            seriesCfg?.unitPreset == EpisodeUnitPreset.PROBLEM ||
                            seriesCfg?.resolvedUnitSuffix(isKo = true, materialType = material.materialType) == "문제"
                        )
                )
            val showProblemSection = material.materialType == MaterialType.BOOK &&
                (material.hasProblemProgress || material.supportsProblemCount || material.safeProblemCompletedCount > 0) &&
                !isProblemUnitSeries

            // 1. 일반 분량 및 문제 진도 카드 (추가/편집 화면의 분량 입력 순서와 일치)
            if (material.hasMainCountProgress || showProblemSection) {
                SettingsClothCard(
                    id = "progress_detail_progress_card",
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
                            text = tr("진도 체크", "Progress"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )

                        if (material.hasMainCountProgress) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = tr("${typeLabel} 분량 진도", "$typeLabel Progress"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${material.safeCompletedCount} / ${material.safeTotalCount} $unitLabel",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${material.progressPercent}%",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { material.progressPercent / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .testTag("progress_detail_main_progress_bar")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onIncrementProgress(material.id, -1) },
                                        enabled = material.safeCompletedCount > 0,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("progress_detail_minus_btn")
                                    ) {
                                        Text("-1 $unitLabel")
                                    }
                                    Button(
                                        onClick = { onIncrementProgress(material.id, 1) },
                                        enabled = material.safeCompletedCount < material.safeTotalCount,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("progress_detail_plus_btn")
                                    ) {
                                        Text("+1 $unitLabel")
                                    }
                                }
                            }
                        }

                        if (showProblemSection) {
                            if (material.hasMainCountProgress) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = tr("문제 수 진도", "Problem Progress"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (material.hasProblemProgress) {
                                            "${material.safeProblemCompletedCount} / ${material.safeProblemTotalCount} ${tr("문제", "Q")}"
                                        } else {
                                            "${material.safeProblemCompletedCount} ${tr("문제 완료", "Q Done")}"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (material.hasProblemProgress) {
                                            "${material.problemProgressPercent}%"
                                        } else {
                                            tr("전체 문제 수 미설정", "Total not set")
                                        },
                                        style = if (material.hasProblemProgress) {
                                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        } else {
                                            MaterialTheme.typography.labelMedium
                                        },
                                        color = if (material.hasProblemProgress) colorScheme.primary else colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = {
                                        if (material.hasProblemProgress) material.problemProgressPercent / 100f else 0f
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .testTag("progress_detail_problem_progress_bar")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onIncrementProblemProgress(material.id, -1) },
                                        enabled = material.safeProblemCompletedCount > 0,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("progress_detail_problem_minus_btn")
                                    ) {
                                        Text(tr("-1 문제", "-1 Q"))
                                    }
                                    Button(
                                        onClick = { onIncrementProblemProgress(material.id, 1) },
                                        enabled = !material.hasProblemProgress ||
                                            material.safeProblemCompletedCount < material.safeProblemTotalCount,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("progress_detail_problem_plus_btn")
                                    ) {
                                        Text(tr("+1 문제", "+1 Q"))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. 시즌별 진도 카드 (개별 칩 및 공통 -1/+1 버튼 제거, 시즌별 독립 프로그래스 바 및 -1/+1 통일)
            if (hasActiveSeries && seriesCfg != null) {
                val epUnit = seriesCfg.quickButtonUnitLabel(isKo, material.materialType)
                SettingsClothCard(
                    id = "progress_detail_series_card",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (material.materialType == MaterialType.COURSE) {
                                        tr("시즌별 진도", "Season Progress")
                                    } else {
                                        tr("시즌 · 호 진도", "Season & Issue Progress")
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface
                                )
                                val overallRatio = seriesCfg.formatProgressRatio(
                                    completed = seriesCfg.completedUnitsCount,
                                    total = seriesCfg.totalUnitsCount,
                                    isKo = isKo,
                                    materialType = material.materialType
                                )
                                Text(
                                    text = overallRatio,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${seriesCfg.seriesProgressPercent}%",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.primary
                            )
                        }

                        val isDarkDetail = colorScheme.background.luminance() < 0.5f
                        seriesCfg.activeSeasons.forEachIndexed { index, season ->
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (isDarkDetail) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("progress_detail_season_block_${season.id}")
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
                                            text = season.name.ifBlank {
                                                tr("시즌 ${index + 1}", "Season ${index + 1}")
                                            },
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${seriesCfg.formatProgressRatio(season.completedCount, season.safeTotalUnits, isKo, material.materialType)} · ${season.progressPercent}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colorScheme.primary
                                        )
                                    }

                                    LinearProgressIndicator(
                                        progress = { season.progressPercent / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .testTag("progress_detail_season_bar_${season.id}")
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onIncrementSeasonProgress(material.id, season.id, -1) },
                                            enabled = season.completedCount > 0,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("progress_detail_season_minus_${season.id}")
                                        ) {
                                            Text("-1 $epUnit")
                                        }
                                        Button(
                                            onClick = { onIncrementSeasonProgress(material.id, season.id, 1) },
                                            enabled = season.completedCount < season.safeTotalUnits,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("progress_detail_season_plus_${season.id}")
                                        ) {
                                            Text("+1 $epUnit")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. 빠른 진도 설정 카드 (추가/편집 화면과 동일한 위치)
            val canConfigureProblems = material.materialType == MaterialType.BOOK
            val seriesUnitText = material.seriesConfig?.quickButtonUnitLabel(isKo, material.materialType)
                ?: if (material.materialType == MaterialType.COURSE) tr("강", "Lec") else tr("회차", "Unit")
            if (material.hasMainCountProgress || canConfigureProblems || material.hasSeriesProgress) {
                SettingsClothCard(
                    id = "progress_detail_quick_targets_card",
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
                        QuickProgressTargetsSelector(
                            materialType = material.materialType,
                            hasMainCount = material.hasMainCountProgress,
                            supportsProblems = canConfigureProblems,
                            hasSeries = material.hasSeriesProgress,
                            seriesUnitLabel = seriesUnitText,
                            selectedTargets = material.quickActionTargets,
                            onToggleTarget = { target ->
                                val nextTargets = if (target in material.quickActionTargets) {
                                    material.quickActionTargets - target
                                } else {
                                    material.quickActionTargets + target
                                }
                                onUpdateQuickTargets(material.id, nextTargets)
                            },
                            isKo = isKo
                        )
                    }
                }
            }

            // 4. 과목 및 학습 범위 카드 (추가/편집 화면과 동일한 위치)
            SettingsClothCard(
                id = "progress_detail_scope_card",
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
                        text = tr("과목 및 학습 범위", "Curriculum Scope"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    if (material.selectedSubjectIds.isEmpty()) {
                        Text(
                            text = tr("연결된 과목이 없습니다. 편집에서 과목을 연결할 수 있습니다.", "No linked subjects yet."),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        material.selectedSubjectIds.forEach { subjectId ->
                            val resolvedSubject = resolveSubjectDisplayInfo(subjectId, userSubjectsById, isKo)
                            val chapterIds = material.selectedChapterIdsBySubject[subjectId].orEmpty()
                            val chapterInfos = chapterIds.map { chId ->
                                resolveChapterDisplayInfo(subjectId, chId, chaptersById, isKo)
                            }
                            val hasMissingChapter = chapterInfos.any { it.second }
                            val clickableSubject = resolvedSubject.isRegisteredInSubjectMgmt && onOpenSubjectDetail != null
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .then(
                                        if (clickableSubject) {
                                            Modifier.clickable { onOpenSubjectDetail?.invoke(subjectId) }
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val titleText = buildString {
                                            if (resolvedSubject.areaLabel.isNotBlank()) {
                                                append(resolvedSubject.areaLabel)
                                                append(" · ")
                                            }
                                            append(resolvedSubject.title)
                                        }
                                        Text(
                                            text = titleText,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (resolvedSubject.isActive) colorScheme.primary else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!resolvedSubject.isActive) {
                                            Surface(
                                                shape = CircleShape,
                                                color = colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = tr("비활성", "Inactive"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        } else if (clickableSubject) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = tr("과목 상세 열기", "Open subject detail"),
                                                tint = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (chapterInfos.isEmpty()) {
                                            tr("과목 전체 연결", "Whole Subject")
                                        } else {
                                            chapterInfos.joinToString(", ") { it.first }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (hasMissingChapter) colorScheme.error else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. 같은 시리즈의 다른 자료
            if (sameSeriesItems.isNotEmpty()) {
                SettingsClothCard(
                    id = "progress_detail_same_series_card",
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("같은 시리즈 자료 · ${sameSeriesItems.size}", "Same Series · ${sameSeriesItems.size}"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        sameSeriesItems.forEach { sibling ->
                            SettingsClothSubTile(
                                id = "progress_sibling_${sibling.id}",
                                onClick = { onSelectMaterial(sibling) },
                                shape = CircleShape,
                                clothShape = ClothLiftShape.Pill,
                                lift = 0.50f,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sibling.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${sibling.headlineProgressPercent}%",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 연계 자료 카드
            SettingsClothCard(
                id = "progress_detail_linked_card",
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("연계 $oppositeLabel", "Linked ${material.materialType.opposite.titleEn}"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (unlinkedOppositeItems.isNotEmpty()) {
                                TextButton(
                                    onClick = { showExistingLinkPicker = true },
                                    shape = CircleShape
                                ) {
                                    Text(tr("기존 연결", "Link Existing"))
                                }
                            }
                            TextButton(
                                onClick = { onStartLinkedAddition(material) },
                                shape = CircleShape,
                                modifier = Modifier.testTag("progress_detail_add_linked_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddLink,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("연계 추가", "Add Linked"))
                            }
                        }
                    }

                    if (linkedItems.isEmpty()) {
                        Text(
                            text = tr("연결된 ${oppositeLabel}가 없습니다.", "No linked materials yet."),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        linkedItems.forEach { linked ->
                            val linkedUnit = if (isKo) linked.materialType.unitKo else linked.materialType.unitEn
                            SettingsClothSubTile(
                                id = "progress_linked_tile_${linked.id}",
                                onClick = { onSelectMaterial(linked) },
                                shape = CircleShape,
                                clothShape = ClothLiftShape.Pill,
                                lift = 0.52f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("progress_linked_card_${linked.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = linked.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = null,
                                                tint = colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = if (linked.hasMainCountProgress) {
                                                "${linked.safeCompletedCount}/${linked.safeTotalCount} $linkedUnit · ${linked.headlineProgressPercent}%"
                                            } else {
                                                "${linked.headlineProgressPercent}%"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onUnlink(material.id, linked.id) },
                                        modifier = Modifier.testTag("progress_unlink_btn_${linked.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LinkOff,
                                            contentDescription = tr("연계 해제", "Unlink"),
                                            tint = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 누적 학습 기록 카드
            SettingsClothCard(
                id = "progress_detail_logs_card",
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("누적 학습 기록 · ${material.studyLogs.size}", "Study Logs · ${material.studyLogs.size}"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        TextButton(
                            onClick = { onOpenAddLog(material) },
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("기록 추가", "Add Log"))
                        }
                    }

                    if (material.studyLogs.isEmpty()) {
                        Text(
                            text = tr("등록된 학습 기록이 없습니다.", "No study logs yet."),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        val isDarkLog = colorScheme.background.luminance() < 0.5f
                        material.studyLogs.reversed().forEach { log ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isDarkLog) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = log.date,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = colorScheme.primary
                                        )
                                        val logUnitLabel = if (!material.hasMainCountProgress && material.hasSeriesProgress) {
                                            material.seriesConfig?.quickButtonUnitLabel(isKo, material.materialType) ?: unitLabel
                                        } else {
                                            unitLabel
                                        }
                                        Text(
                                            text = buildString {
                                                if (log.amountStudied > 0) append("+${log.amountStudied}$logUnitLabel ")
                                                if (log.studyDurationMinutes > 0) append("${log.studyDurationMinutes}분")
                                            }.trim(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (log.studyContent.isNotBlank()) {
                                        Text(
                                            text = log.studyContent,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurface
                                        )
                                    }
                                    if (log.memo.isNotBlank()) {
                                        Text(
                                            text = log.memo,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.error),
                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.45f)),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("progress_detail_delete_btn")
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("이 ${typeLabel} 삭제", "Delete $typeLabel"))
            }
        } else {
            // EDIT MODE — ClothLift 카드 기반 편집
            SettingsClothCard(
                id = "progress_detail_edit_basic_card",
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
                    ClothPillTextField(
                        id = "progress_detail_edit_title",
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        readOnly = false,
                        label = tr("${typeLabel} 제목", "$typeLabel Title"),
                        modifier = Modifier.testTag("progress_detail_edit_title_input")
                    )

                    val editInstitutionSuggestions = remember(editInstitution, allMaterials) {
                        filterAutocompleteSuggestions(
                            query = editInstitution,
                            candidates = allMaterials.map { it.institution }
                        )
                    }
                    val editInstructorSuggestions = remember(editInstructor, editInstitution, allMaterials) {
                        val currentInst = editInstitution.trim()
                        val candidates = if (currentInst.isNotEmpty()) {
                            allMaterials.filter { it.institution.trim().equals(currentInst, ignoreCase = true) }
                                .map { it.instructor } + allMaterials.map { it.instructor }
                        } else {
                            allMaterials.map { it.instructor }
                        }
                        filterAutocompleteSuggestions(
                            query = editInstructor,
                            candidates = candidates
                        )
                    }

                    if (material.materialType != MaterialType.SELF_STUDY) {
                        ClothPillTextField(
                            id = "progress_detail_edit_institution",
                            value = editInstitution,
                            onValueChange = { editInstitution = it },
                            label = tr("입시 기관", "Institution"),
                            suggestions = editInstitutionSuggestions
                        )

                        AnimatedVisibility(visible = editInstitution.isNotBlank() || editInstructor.isNotBlank()) {
                            ClothPillTextField(
                                id = "progress_detail_edit_instructor",
                                value = editInstructor,
                                onValueChange = { editInstructor = it },
                                label = tr("강사", "Instructor"),
                                suggestions = editInstructorSuggestions
                            )
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))

                    // 입시 기관 아래에 강좌 / 교재 종류 통합
                    Text(
                        text = tr("${typeLabel} 종류", "$typeLabel Kinds"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MaterialKindPreset.entries.forEach { preset ->
                            val selected = preset in editPresets
                            ClothPillChip(
                                id = "detail_edit_kind_${preset.name}",
                                text = if (isKo) preset.titleKo else preset.titleEn,
                                selected = selected,
                                onClick = {
                                    val nextPresets = if (selected) editPresets - preset else editPresets + preset
                                    editPresets = nextPresets
                                    if (material.materialType == MaterialType.BOOK) {
                                        val supportsProb = MaterialKindPreset.PAST_QUESTIONS in nextPresets ||
                                            MaterialKindPreset.N_JE in nextPresets
                                        if (supportsProb) {
                                            editQuickTargets = editQuickTargets + QuickProgressTarget.PROBLEM
                                            if (MaterialKindPreset.MOCK_EXAM !in nextPresets && editSeriesConfig.unitPreset == EpisodeUnitPreset.ROUND_STEP) {
                                                editSeriesConfig = editSeriesConfig.copy(unitPreset = EpisodeUnitPreset.PROBLEM)
                                            }
                                        } else if (editProblemTotal.isBlank() && (editProblemCompleted.toIntOrNull() ?: 0) == 0) {
                                            editQuickTargets = editQuickTargets - QuickProgressTarget.PROBLEM
                                            if (editSeriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM) {
                                                editSeriesConfig = editSeriesConfig.copy(unitPreset = EpisodeUnitPreset.ROUND_STEP)
                                            }
                                        }

                                        if (preset == MaterialKindPreset.MOCK_EXAM && !selected) {
                                            editSeriesConfig = editSeriesConfig.copy(unitPreset = EpisodeUnitPreset.ROUND_STEP)
                                            if (editEpisodeCount.isNotBlank()) {
                                                editQuickTargets = editQuickTargets + QuickProgressTarget.EPISODE
                                            }
                                        }
                                    }
                                }
                            )
                        }
                        ClothPillChip(
                            id = "detail_edit_kind_custom",
                            text = tr("사용자 설정", "Custom"),
                            selected = editIsCustomKindSelected,
                            onClick = {
                                editIsCustomKindSelected = !editIsCustomKindSelected
                                if (!editIsCustomKindSelected) editCustomKind = ""
                            }
                        )
                    }

                    AnimatedVisibility(visible = editIsCustomKindSelected) {
                        ClothPillTextField(
                            id = "progress_detail_edit_custom_kind",
                            value = editCustomKind,
                            onValueChange = { editCustomKind = it },
                            label = tr("사용자 설정", "Custom")
                        )
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))

                    if (material.materialType == MaterialType.BOOK && !editSeriesConfig.enabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ClothPillTextField(
                                id = "progress_detail_edit_completed",
                                value = editCompletedCount,
                                onValueChange = { raw -> editCompletedCount = raw.filter { it.isDigit() } },
                                label = tr("완료 페이지", "Completed"),
                                suffixLabel = unitLabel,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f)
                            )
                            ClothPillTextField(
                                id = "progress_detail_edit_total",
                                value = editTotalCount,
                                onValueChange = { raw -> editTotalCount = raw.filter { it.isDigit() } },
                                label = tr("전체 페이지 수", "Total Pages"),
                                suffixLabel = unitLabel,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val showEditProblems = MaterialKindPreset.PAST_QUESTIONS in editPresets ||
                            MaterialKindPreset.N_JE in editPresets ||
                            QuickProgressTarget.PROBLEM in editQuickTargets ||
                            (editProblemTotal.toIntOrNull() ?: 0) > 0
                        AnimatedVisibility(visible = showEditProblems) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ClothPillTextField(
                                    id = "progress_detail_edit_prob_completed",
                                    value = editProblemCompleted,
                                    onValueChange = { raw -> editProblemCompleted = raw.filter { it.isDigit() } },
                                    label = tr("완료 문제", "Solved"),
                                    suffixLabel = tr("문제", "Q"),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                                ClothPillTextField(
                                    id = "progress_detail_edit_prob_total",
                                    value = editProblemTotal,
                                    onValueChange = { raw -> editProblemTotal = raw.filter { it.isDigit() } },
                                    label = tr("전체 문제 수", "Total Problems"),
                                    suffixLabel = tr("문제", "Q"),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    val showEditEpisodes = material.materialType == MaterialType.BOOK &&
                        MaterialKindPreset.MOCK_EXAM in editPresets
                    val showEditProblemsCount = MaterialKindPreset.PAST_QUESTIONS in editPresets ||
                        MaterialKindPreset.N_JE in editPresets ||
                        QuickProgressTarget.PROBLEM in editQuickTargets ||
                        (editProblemTotal.toIntOrNull() ?: 0) > 0

                    // 강의 수 / 회차 수 + 시즌 설정 (가로 너비 전환 모션, 스위치는 항상 카드 맨 아래 고정)
                    ProgressCountAndSeriesSection(
                        idPrefix = "progress_detail_edit",
                        materialType = material.materialType,
                        showSingleCountField = if (material.materialType == MaterialType.COURSE) true else showEditEpisodes,
                        singleCountValue = if (material.materialType == MaterialType.COURSE) editTotalCount else editEpisodeCount,
                        onSingleCountChange = { digits ->
                            if (material.materialType == MaterialType.COURSE) {
                                editTotalCount = digits
                            } else {
                                editEpisodeCount = digits
                                if (digits.isNotBlank()) {
                                    editQuickTargets = editQuickTargets + QuickProgressTarget.EPISODE
                                }
                            }
                        },
                        singleCountTestTag = if (material.materialType == MaterialType.COURSE) {
                            "progress_detail_edit_total_input"
                        } else {
                            "progress_detail_edit_episode_input"
                        },
                        seriesConfig = editSeriesConfig,
                        onSeriesConfigChange = { nextCfg ->
                            val wasEnabled = editSeriesConfig.enabled
                            val updatedCfg = if (!wasEnabled && nextCfg.enabled) {
                                val seededPages = editTotalCount.toIntOrNull() ?: 0
                                val seededProblems = editProblemTotal.toIntOrNull() ?: 0
                                val updatedSeasons = nextCfg.seasons.mapIndexed { idx, s ->
                                    if (idx == 0) {
                                        s.copy(
                                            pageCount = if (s.pageCount > 0) s.pageCount else seededPages,
                                            problemCount = if (s.problemCount > 0) s.problemCount else seededProblems
                                        )
                                    } else s
                                }
                                nextCfg.copy(seasons = updatedSeasons)
                            } else {
                                nextCfg
                            }
                            editSeriesConfig = updatedCfg
                            if (!wasEnabled && updatedCfg.enabled) {
                                val handlesProblemsViaSeason = material.materialType == MaterialType.BOOK && (
                                    MaterialKindPreset.N_JE in editPresets ||
                                        updatedCfg.unitPreset == EpisodeUnitPreset.PROBLEM ||
                                        updatedCfg.resolvedUnitSuffix(isKo = true, materialType = material.materialType) == "문제"
                                    )
                                editQuickTargets = when {
                                    material.materialType == MaterialType.COURSE -> {
                                        if (QuickProgressTarget.MAIN in editQuickTargets) {
                                            (editQuickTargets - QuickProgressTarget.MAIN) + QuickProgressTarget.EPISODE
                                        } else {
                                            editQuickTargets
                                        }
                                    }
                                    handlesProblemsViaSeason -> {
                                        (editQuickTargets - QuickProgressTarget.PROBLEM) + QuickProgressTarget.EPISODE
                                    }
                                    else -> {
                                        editQuickTargets + QuickProgressTarget.EPISODE
                                    }
                                }
                            } else if (wasEnabled && !updatedCfg.enabled) {
                                if (material.materialType == MaterialType.COURSE) {
                                    if (updatedCfg.totalUnitsCount > 0) {
                                        editTotalCount = updatedCfg.totalUnitsCount.toString()
                                    }
                                    if ((editCompletedCount.toIntOrNull() ?: 0) == 0 && updatedCfg.completedUnitsCount > 0) {
                                        editCompletedCount = updatedCfg.completedUnitsCount.toString()
                                    }
                                    if (QuickProgressTarget.EPISODE in editQuickTargets) {
                                        editQuickTargets = (editQuickTargets - QuickProgressTarget.EPISODE) + QuickProgressTarget.MAIN
                                    }
                                } else {
                                    if (showEditEpisodes) {
                                        if (updatedCfg.totalUnitsCount > 0) {
                                            editEpisodeCount = updatedCfg.totalUnitsCount.toString()
                                        }
                                        if (editEpisodeCount.isBlank() || editEpisodeCount.toIntOrNull() == 0) {
                                            editQuickTargets = editQuickTargets - QuickProgressTarget.EPISODE
                                        }
                                    } else {
                                        editEpisodeCount = ""
                                        editQuickTargets = editQuickTargets - QuickProgressTarget.EPISODE
                                    }
                                    if (MaterialKindPreset.N_JE in editPresets || MaterialKindPreset.PAST_QUESTIONS in editPresets) {
                                        editQuickTargets = editQuickTargets + QuickProgressTarget.PROBLEM
                                    }
                                }
                            }
                        },
                        selectedPresets = editPresets,
                        showProblemCountField = showEditProblemsCount,
                        isKo = isKo,
                        completedCountValue = if (material.materialType == MaterialType.COURSE) editCompletedCount else null,
                        onCompletedCountChange = if (material.materialType == MaterialType.COURSE) {
                            { editCompletedCount = it }
                        } else {
                            null
                        }
                    )
                }
            }

            // 편집: 카드 빠른 +1 버튼 설정 (기본 정보 카드 하단 스위치 아래 별도 카드)
            val editHasMain = if (material.materialType == MaterialType.COURSE && editSeriesConfig.enabled) {
                false
            } else {
                (editTotalCount.toIntOrNull() ?: 0) > 0 || !editSeriesConfig.enabled
            }
            val editHasSeries = editSeriesConfig.enabled && editSeriesConfig.totalUnitsCount > 0
            val editIsSeasonProblemBook = material.materialType == MaterialType.BOOK &&
                editSeriesConfig.enabled && (
                    MaterialKindPreset.N_JE in editPresets ||
                        editSeriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM ||
                        editSeriesConfig.resolvedUnitSuffix(isKo = true, materialType = material.materialType) == "문제"
                    )
            SettingsClothCard(
                id = "progress_detail_edit_quick_targets_card",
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
                        materialType = material.materialType,
                        hasMainCount = editHasMain,
                        supportsProblems = material.materialType == MaterialType.BOOK && !editIsSeasonProblemBook,
                        hasSeries = editHasSeries,
                        seriesUnitLabel = editSeriesConfig.quickButtonUnitLabel(isKo, material.materialType),
                        selectedTargets = editQuickTargets,
                        onToggleTarget = { target ->
                            editQuickTargets = if (target in editQuickTargets) {
                                editQuickTargets - target
                            } else {
                                editQuickTargets + target
                            }
                        },
                        isKo = isKo
                    )
                }
            }

            // 편집: 과목 범위 카드 (과목 관리 연동 + 계층형 단원 지원)
            SettingsClothCard(
                id = "progress_detail_edit_scope_card",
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
                        idPrefix = "progress_detail_edit",
                        userSubjects = userSubjects,
                        allChapters = allChapters,
                        selectedAreas = editAreas,
                        selectedSubjectIds = editSubjects,
                        selectedChaptersBySubject = editChapters,
                        onSelectionChange = { nextAreas, nextSubjs, nextChapters ->
                            editAreas = nextAreas
                            editSubjects = nextSubjs
                            editChapters = nextChapters
                        },
                        onOpenSubjectManagement = onOpenSubjectManagement,
                        isKo = isKo
                    )
                }
            }

        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(tr("자료 삭제", "Delete Material")) },
            text = {
                Text(
                    tr(
                        "'${material.title}' 항목과 학습 기록을 삭제하시겠습니까?",
                        "Delete '${material.title}' and its study logs?"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteMaterial(material.id)
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("progress_detail_confirm_delete_btn")
                ) {
                    Text(tr("삭제", "Delete"), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showExistingLinkPicker) {
        AlertDialog(
            onDismissRequest = { showExistingLinkPicker = false },
            title = { Text(tr("기존 ${oppositeLabel}와 연결", "Link Existing $oppositeLabel")) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    unlinkedOppositeItems.forEach { candidate ->
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .clickable {
                                    onLinkExisting(material.id, candidate.id)
                                    showExistingLinkPicker = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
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
                TextButton(onClick = { showExistingLinkPicker = false }, shape = CircleShape) {
                    Text(tr("닫기", "Close"))
                }
            }
        )
    }
}
