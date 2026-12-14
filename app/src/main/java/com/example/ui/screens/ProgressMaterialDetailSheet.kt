package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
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
    onBack: () -> Unit,
    onSelectMaterial: (LearningMaterialItem) -> Unit,
    onUpdateMaterial: (LearningMaterialItem) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    onIncrementProgress: (String, Int) -> Unit,
    onIncrementProblemProgress: (String, Int) -> Unit,
    onIncrementSeriesProgress: (String, Int) -> Unit,
    onToggleSeriesUnit: (String, String, Int) -> Unit,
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
            editPresets = material.presetKinds
            editIsCustomKindSelected = material.customKind.isNotBlank()
            editCustomKind = material.customKind
            editAreas = material.selectedAreas
            editSubjects = material.selectedSubjectIds
            editChapters = material.selectedChapterIdsBySubject
        }
    }

    val activeSyncedTitle = editTitleLinkSourceId?.let { srcId ->
        allMaterials.firstOrNull { it.id == srcId }?.let {
            LearningMaterialItem.buildSyncedTitle(it.title, material.materialType)
        }
    }
    val initialTotalText = if (material.totalCount > 0) material.totalCount.toString() else ""
    val initialProbTotalText = if (material.problemTotalCount > 0) material.problemTotalCount.toString() else ""
    val initialSeriesNormalized = material.seriesConfig?.takeIf { it.enabled }
    val editedSeriesNormalized = editSeriesConfig.takeIf { it.enabled }
    val effectiveCustomKind = if (editIsCustomKindSelected) editCustomKind else ""
    val hasEditChanges = isEditMode && (
        (activeSyncedTitle ?: editTitle) != material.title ||
            editTitleLinkSourceId != material.titleLinkedSourceId ||
            editInstitution != material.institution ||
            editInstructor != material.instructor ||
            editTotalCount != initialTotalText ||
            editCompletedCount != material.completedCount.toString() ||
            editProblemTotal != initialProbTotalText ||
            editProblemCompleted != material.problemCompletedCount.toString() ||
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
        val finalTitle = (activeSyncedTitle ?: editTitle).trim()
        val parsedTotal = editTotalCount.toIntOrNull() ?: 0
        val parsedProbTotal = editProblemTotal.toIntOrNull() ?: 0
        val hasValidSeries = editSeriesConfig.enabled && editSeriesConfig.totalUnitsCount > 0
        if (finalTitle.isBlank()) {
            Toast.makeText(
                context,
                context.tr("제목을 입력해 주세요.", "Please enter a title."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (parsedTotal <= 0 && parsedProbTotal <= 0 && !hasValidSeries) {
            Toast.makeText(
                context,
                context.tr("전체 분량, 전체 문제 수 또는 호 수를 입력해 주세요.", "Enter a total count."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (editAreas.isEmpty() || editSubjects.isEmpty()) {
            Toast.makeText(
                context,
                context.tr("영역과 세부 과목을 1개 이상 선택해 주세요.", "Select an area and subject."),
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
                seriesConfig = if (editSeriesConfig.enabled) editSeriesConfig else null,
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
            clothShape = ClothLiftShape.RoundedRect(32.dp),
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
                            val epUnit = headerSeriesCfg.quickButtonUnitLabel(isKo)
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
                                        text = if (headerSeriesCfg.activeSeasons.size > 1) {
                                            tr(
                                                "시즌 ${headerSeriesCfg.activeSeasons.size} · ${headerSeriesCfg.totalUnitsCount}$epUnit",
                                                "${headerSeriesCfg.activeSeasons.size}S · ${headerSeriesCfg.totalUnitsCount}$epUnit"
                                            )
                                        } else {
                                            "${headerSeriesCfg.totalUnitsCount}$epUnit"
                                        },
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
                        if (titleSyncSource != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Link,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = titleSyncSource.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.primary
                                )
                            }
                        }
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
                    }
                }
            }
        }

        if (!isEditMode) {
            // 진도 현황 & 개별 빠른 +1 설정 카드
            SettingsClothCard(
                id = "progress_detail_progress_card",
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

                    val showProblemSection = material.materialType == MaterialType.BOOK &&
                        (material.hasProblemProgress || material.supportsProblemCount || material.safeProblemCompletedCount > 0)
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

                    // 개별 교재/강좌별 빠른 +1 버튼 커스터마이징
                    val canConfigureProblems = material.materialType == MaterialType.BOOK
                    val seriesUnitText = material.seriesConfig?.quickButtonUnitLabel(isKo) ?: tr("회차", "Unit")
                    if (material.hasMainCountProgress || canConfigureProblems || material.hasSeriesProgress) {
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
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

            // 시리즈 · 시즌 · 회차/호 진도 카드
            val seriesCfg = material.seriesConfig
            if (seriesCfg != null && seriesCfg.enabled && seriesCfg.totalUnitsCount > 0) {
                val epUnit = seriesCfg.quickButtonUnitLabel(isKo)
                SettingsClothCard(
                    id = "progress_detail_series_card",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = material.title.ifBlank { tr("시즌 · 호 진도", "Season & Issue Progress") },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "${seriesCfg.completedUnitsCount} / ${seriesCfg.totalUnitsCount}$epUnit",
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

                        LinearProgressIndicator(
                            progress = { seriesCfg.seriesProgressPercent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onIncrementSeriesProgress(material.id, -1) },
                                enabled = seriesCfg.completedUnitsCount > 0,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("progress_detail_episode_minus_btn")
                            ) {
                                Text("-1 $epUnit")
                            }
                            Button(
                                onClick = { onIncrementSeriesProgress(material.id, 1) },
                                enabled = seriesCfg.completedUnitsCount < seriesCfg.totalUnitsCount,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("progress_detail_episode_plus_btn")
                            ) {
                                Text("+1 $epUnit")
                            }
                        }

                        seriesCfg.activeSeasons.forEach { season ->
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
                                            text = season.name.ifBlank { tr("전체 목록", "Episodes") },
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${season.completedCount} / ${season.safeTotalUnits}$epUnit · ${season.progressPercent}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colorScheme.primary
                                        )
                                    }

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        for (unitIdx in 1..season.safeTotalUnits) {
                                            val isDone = unitIdx in season.safeCompletedIndices
                                            ClothPillChip(
                                                id = "series_unit_${season.id}_$unitIdx",
                                                text = seriesCfg.formatUnitLabel(unitIdx, isKo),
                                                selected = isDone,
                                                onClick = {
                                                    onToggleSeriesUnit(material.id, season.id, unitIdx)
                                                },
                                                modifier = Modifier.testTag("series_unit_chip_${season.id}_$unitIdx")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 같은 시리즈의 다른 자료
            if (sameSeriesItems.isNotEmpty()) {
                SettingsClothCard(
                    id = "progress_detail_same_series_card",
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

            // 자료 종류 & 과목 범위 카드
            SettingsClothCard(
                id = "progress_detail_scope_card",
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
                    if (material.presetKinds.isNotEmpty() || material.customKind.isNotBlank()) {
                        Text(
                            text = tr("${typeLabel} 종류", "$typeLabel Kinds"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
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
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }

                    Text(
                        text = tr("과목 및 학습 범위", "Curriculum Scope"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    material.selectedSubjectIds.forEach { subjectId ->
                        val subject = CurriculumCatalog.findSubject(subjectId) ?: return@forEach
                        val chapterIds = material.selectedChapterIdsBySubject[subjectId].orEmpty()
                        val chapterTitles = chapterIds.mapNotNull { chId ->
                            CurriculumCatalog.findChapter(subjectId, chId)?.let {
                                if (isKo) it.titleKo else it.titleEn
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${if (isKo) subject.area.shortTitleKo else subject.area.titleEn} · ${if (isKo) subject.titleKo else subject.titleEn}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.primary
                                )
                                Text(
                                    text = if (chapterTitles.isEmpty()) {
                                        tr("전체 단원", "All Chapters")
                                    } else {
                                        chapterTitles.joinToString(", ")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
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
                clothShape = ClothLiftShape.RoundedRect(32.dp),
                lift = 0.96f,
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
                clothShape = ClothLiftShape.RoundedRect(32.dp),
                lift = 0.96f,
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
                        material.studyLogs.reversed().forEach { log ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colorScheme.surface.copy(alpha = 0.72f),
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
                                        Text(
                                            text = buildString {
                                                if (log.amountStudied > 0) append("+${log.amountStudied}$unitLabel ")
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
                    val availableTitleSource = editTitleLinkSourceId?.let { srcId ->
                        allMaterials.firstOrNull { it.id == srcId }
                    } ?: linkedItems.firstOrNull()

                    if (availableTitleSource != null) {
                        val isLinkedTitle = editTitleLinkSourceId == availableTitleSource.id
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("원본 제목 연동", "Sync Source Title"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colorScheme.onSurface
                                )
                                Switch(
                                    checked = isLinkedTitle,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            editTitleLinkSourceId = availableTitleSource.id
                                            editTitle = LearningMaterialItem.buildSyncedTitle(
                                                availableTitleSource.title,
                                                material.materialType
                                            )
                                        } else {
                                            editTitleLinkSourceId = null
                                        }
                                    }
                                )
                            }
                        }
                    }

                    ClothPillTextField(
                        id = "progress_detail_edit_title",
                        value = activeSyncedTitle ?: editTitle,
                        onValueChange = { if (activeSyncedTitle == null) editTitle = it },
                        readOnly = activeSyncedTitle != null,
                        label = tr("${typeLabel} 제목", "$typeLabel Title"),
                        badgeLabel = if (activeSyncedTitle != null) tr("연동 중", "Synced") else null,
                        modifier = Modifier.testTag("progress_detail_edit_title_input")
                    )

                    ClothPillTextField(
                        id = "progress_detail_edit_institution",
                        value = editInstitution,
                        onValueChange = { editInstitution = it },
                        label = tr("입시 기관", "Institution")
                    )

                    AnimatedVisibility(visible = editInstitution.isNotBlank() || editInstructor.isNotBlank()) {
                        ClothPillTextField(
                            id = "progress_detail_edit_instructor",
                            value = editInstructor,
                            onValueChange = { editInstructor = it },
                            label = tr("강사", "Instructor")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ClothPillTextField(
                            id = "progress_detail_edit_completed",
                            value = editCompletedCount,
                            onValueChange = { raw -> editCompletedCount = raw.filter { it.isDigit() } },
                            label = tr("완료 수량", "Completed"),
                            suffixLabel = unitLabel,
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                        ClothPillTextField(
                            id = "progress_detail_edit_total",
                            value = editTotalCount,
                            onValueChange = { raw -> editTotalCount = raw.filter { it.isDigit() } },
                            label = if (material.materialType == MaterialType.COURSE) {
                                tr("강의 수", "Lectures")
                            } else {
                                tr("전체 페이지 수", "Total Pages")
                            },
                            suffixLabel = unitLabel,
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val showEditProblems = material.materialType == MaterialType.BOOK && (
                        MaterialKindPreset.PAST_QUESTIONS in editPresets ||
                            MaterialKindPreset.N_JE in editPresets ||
                            MaterialKindPreset.MOCK_EXAM in editPresets ||
                            QuickProgressTarget.PROBLEM in editQuickTargets ||
                            (editProblemTotal.toIntOrNull() ?: 0) > 0
                        )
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

                    val editHasMain = (editTotalCount.toIntOrNull() ?: 0) > 0
                    val editHasSeries = editSeriesConfig.enabled && editSeriesConfig.totalUnitsCount > 0
                    QuickProgressTargetsSelector(
                        materialType = material.materialType,
                        hasMainCount = editHasMain,
                        supportsProblems = material.materialType == MaterialType.BOOK,
                        hasSeries = editHasSeries,
                        seriesUnitLabel = editSeriesConfig.quickButtonUnitLabel(isKo),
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

            // 편집: 시즌 · 호 설정 카드
            ProgressSeriesEditorCard(
                idPrefix = "progress_detail_edit",
                seriesConfig = editSeriesConfig,
                onConfigChange = { updatedCfg ->
                    val prevEnabled = editSeriesConfig.enabled
                    editSeriesConfig = updatedCfg
                    if (!prevEnabled && updatedCfg.enabled) {
                        editQuickTargets = editQuickTargets + QuickProgressTarget.EPISODE
                    }
                },
                isKo = isKo,
                cardShape = cardShape
            )

            // 편집: 종류 및 과목 범위 카드
            SettingsClothCard(
                id = "progress_detail_edit_scope_card",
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
                        text = tr("${typeLabel} 종류", "$typeLabel Kinds"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
                                    editPresets = if (selected) editPresets - preset else editPresets + preset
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

                    Text(
                        text = tr("과목 및 학습 범위", "Curriculum Scope"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExamAreaId.entries.forEach { area ->
                            val selected = area in editAreas
                            ClothPillChip(
                                id = "detail_edit_area_${area.name}",
                                text = if (isKo) area.titleKo else area.titleEn,
                                selected = selected,
                                onClick = {
                                    val nextAreas = if (selected) editAreas - area else editAreas + area
                                    editAreas = nextAreas
                                    val allowedSubjs = CurriculumCatalog.subjectsForAreas(nextAreas).map { it.id }.toSet()
                                    editSubjects = editSubjects.filterTo(linkedSetOf()) { it in allowedSubjs }
                                    editChapters = editChapters.filterKeys { it in editSubjects }
                                }
                            )
                        }
                    }

                    if (editAreas.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CurriculumCatalog.subjectsForAreas(editAreas).forEach { subject ->
                                val selected = subject.id in editSubjects
                                ClothPillChip(
                                    id = "detail_edit_subj_${subject.id}",
                                    text = if (isKo) subject.titleKo else subject.titleEn,
                                    selected = selected,
                                    onClick = {
                                        val nextSubjs = if (selected) editSubjects - subject.id else editSubjects + subject.id
                                        editSubjects = nextSubjs
                                        editChapters = editChapters.filterKeys { it in nextSubjs }
                                    }
                                )
                            }
                        }
                    }

                    CurriculumCatalog.allSubjects
                        .filter { it.id in editSubjects }
                        .forEach { subject ->
                            val chosenIds = editChapters[subject.id].orEmpty()
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (isKo) subject.titleKo else subject.titleEn,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.primary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        subject.chapters.forEach { chapter ->
                                            val chSelected = chapter.id in chosenIds
                                            ClothPillChip(
                                                id = "detail_edit_ch_${chapter.id}",
                                                text = if (isKo) chapter.titleKo else chapter.titleEn,
                                                selected = chSelected,
                                                onClick = {
                                                    val cur = editChapters[subject.id].orEmpty()
                                                    val next = if (chSelected) cur - chapter.id else cur + chapter.id
                                                    val nextMap = editChapters.toMutableMap()
                                                    if (next.isEmpty()) nextMap.remove(subject.id) else nextMap[subject.id] = next
                                                    editChapters = nextMap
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
