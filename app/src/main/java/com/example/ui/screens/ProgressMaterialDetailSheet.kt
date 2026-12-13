package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialType
import com.example.utils.isKoreanLocale
import com.example.utils.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressMaterialDetailDialog(
    material: LearningMaterialItem,
    allMaterials: List<LearningMaterialItem>,
    initialEditMode: Boolean = false,
    onDismiss: () -> Unit,
    onSelectMaterial: (LearningMaterialItem) -> Unit,
    onUpdateMaterial: (LearningMaterialItem) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    onIncrementProgress: (String, Int) -> Unit,
    onIncrementProblemProgress: (String, Int) -> Unit,
    onStartLinkedAddition: (LearningMaterialItem) -> Unit,
    onLinkExisting: (String, String) -> Unit,
    onUnlink: (String, String) -> Unit,
    onOpenAddLog: (LearningMaterialItem) -> Unit
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val colorScheme = MaterialTheme.colorScheme

    var isEditMode by remember(material.id, initialEditMode) { mutableStateOf(initialEditMode) }
    var showDeleteConfirm by remember(material.id) { mutableStateOf(false) }
    var showExistingLinkPicker by remember(material.id) { mutableStateOf(false) }

    val linkedItems = remember(material, allMaterials) {
        material.linkedMaterialIds.mapNotNull { id -> allMaterials.firstOrNull { it.id == id } }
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
    var editTotalCount by remember(material.id) { mutableStateOf(material.totalCount.toString()) }
    var editCompletedCount by remember(material.id) { mutableStateOf(material.completedCount.toString()) }
    var editProblemTotal by remember(material.id) {
        mutableStateOf(if (material.problemTotalCount > 0) material.problemTotalCount.toString() else "")
    }
    var editProblemCompleted by remember(material.id) {
        mutableStateOf(if (material.problemCompletedCount > 0) material.problemCompletedCount.toString() else "0")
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
            editTotalCount = material.totalCount.toString()
            editCompletedCount = material.completedCount.toString()
            editProblemTotal = if (material.problemTotalCount > 0) material.problemTotalCount.toString() else ""
            editProblemCompleted = if (material.problemCompletedCount > 0) material.problemCompletedCount.toString() else "0"
            editPresets = material.presetKinds
            editIsCustomKindSelected = material.customKind.isNotBlank()
            editCustomKind = material.customKind
            editAreas = material.selectedAreas
            editSubjects = material.selectedSubjectIds
            editChapters = material.selectedChapterIdsBySubject
        }
    }

    val typeLabel = if (isKo) material.materialType.titleKo else material.materialType.titleEn
    val unitLabel = if (isKo) material.materialType.unitKo else material.materialType.unitEn
    val oppositeLabel = if (isKo) material.materialType.opposite.titleKo else material.materialType.opposite.titleEn

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { isEditMode = !isEditMode },
                            shape = CircleShape,
                            modifier = Modifier.testTag("progress_detail_edit_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Filled.Close else Icons.Filled.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isEditMode) tr("편집 취소", "Cancel") else tr("수정", "Edit"))
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("닫기", "Close")
                            )
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!isEditMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

                        // 강의 / 페이지 진도
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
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

                        // 교재 + 기출문제/N제 선택 시 문제 수 진도
                        if (material.hasProblemProgress) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${material.safeProblemCompletedCount} / ${material.safeProblemTotalCount} ${tr("문항", "Q")}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${material.problemProgressPercent}%",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = colorScheme.primary
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { material.problemProgressPercent / 100f },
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
                                            onClick = { onIncrementProblemProgress(material.id, -1) },
                                            enabled = material.safeProblemCompletedCount > 0,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("progress_detail_problem_minus_btn")
                                        ) {
                                            Text(tr("-1 문항", "-1 Q"))
                                        }
                                        Button(
                                            onClick = { onIncrementProblemProgress(material.id, 1) },
                                            enabled = material.safeProblemCompletedCount < material.safeProblemTotalCount,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("progress_detail_problem_plus_btn")
                                        ) {
                                            Text(tr("+1 문항", "+1 Q"))
                                        }
                                    }
                                }
                            }
                        }

                        if (material.presetKinds.isNotEmpty() || material.customKind.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = tr("${typeLabel} 종류", "$typeLabel Kinds"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr("과목 및 학습 범위", "Curriculum Scope"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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
                                    color = colorScheme.surfaceVariant.copy(alpha = 0.35f),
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

                        // 연계 자료 관리
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("연계 $oppositeLabel", "Linked ${material.materialType.opposite.titleEn}"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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
                                        Text(tr("연계 $oppositeLabel 추가", "Add Linked"))
                                    }
                                }
                            }

                            if (linkedItems.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tr(
                                            "연결된 ${oppositeLabel}가 없습니다.",
                                            "No linked materials yet."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            } else {
                                linkedItems.forEach { linked ->
                                    val linkedUnit = if (isKo) linked.materialType.unitKo else linked.materialType.unitEn
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.surfaceVariant.copy(alpha = 0.44f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape)
                                            .clickable { onSelectMaterial(linked) }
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
                                                    text = "${linked.safeCompletedCount}/${linked.safeTotalCount} $linkedUnit · ${linked.progressPercent}%",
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

                        // 누적 학습 기록
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("누적 학습 기록 · ${material.studyLogs.size}", "Study Logs · ${material.studyLogs.size}"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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
                                        color = colorScheme.surfaceVariant.copy(alpha = 0.28f),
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

                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.error),
                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.4f)),
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("progress_detail_delete_btn")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("이 ${typeLabel} 삭제", "Delete $typeLabel"))
                        }
                    } else {
                        // EDIT MODE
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

                        val activeSyncedTitle = editTitleLinkSourceId?.let { srcId ->
                            allMaterials.firstOrNull { it.id == srcId }?.let {
                                LearningMaterialItem.buildSyncedTitle(it.title, material.materialType)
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
                                    tr("페이지 수", "Pages")
                                },
                                suffixLabel = unitLabel,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = tr("${typeLabel} 종류", "$typeLabel Kinds"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MaterialKindPreset.entries.forEach { preset ->
                                val selected = preset in editPresets
                                ClothPillChip(
                                    id = "progress_edit_kind_${preset.name}",
                                    text = if (isKo) preset.titleKo else preset.titleEn,
                                    selected = selected,
                                    onClick = {
                                        editPresets = if (selected) editPresets - preset else editPresets + preset
                                    }
                                )
                            }
                            ClothPillChip(
                                id = "progress_edit_kind_custom",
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

                        val showEditProblemFields = material.materialType == MaterialType.BOOK && (
                            MaterialKindPreset.PAST_QUESTIONS in editPresets ||
                                MaterialKindPreset.N_JE in editPresets
                            )
                        AnimatedVisibility(visible = showEditProblemFields) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ClothPillTextField(
                                    id = "progress_detail_edit_prob_completed",
                                    value = editProblemCompleted,
                                    onValueChange = { raw -> editProblemCompleted = raw.filter { it.isDigit() } },
                                    label = tr("풀이 문항", "Solved"),
                                    suffixLabel = tr("문항", "Q"),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                                ClothPillTextField(
                                    id = "progress_detail_edit_prob_total",
                                    value = editProblemTotal,
                                    onValueChange = { raw -> editProblemTotal = raw.filter { it.isDigit() } },
                                    label = tr("문제 수", "Problems"),
                                    suffixLabel = tr("문항", "Q"),
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text(
                            text = tr("과목 및 학습 범위", "Areas & Subjects"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExamAreaId.entries.forEach { area ->
                                val selected = area in editAreas
                                ClothPillChip(
                                    id = "progress_edit_area_${area.name}",
                                    text = if (isKo) area.shortTitleKo else area.titleEn,
                                    selected = selected,
                                    onClick = {
                                        val nextAreas = if (selected) editAreas - area else editAreas + area
                                        editAreas = nextAreas
                                        val allowed = CurriculumCatalog.subjectsForAreas(nextAreas).map { it.id }.toSet()
                                        editSubjects = editSubjects.filterTo(linkedSetOf()) { it in allowed }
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
                                CurriculumCatalog.subjectsForAreas(editAreas).forEach { subj ->
                                    val selected = subj.id in editSubjects
                                    ClothPillChip(
                                        id = "progress_edit_subj_${subj.id}",
                                        text = if (isKo) subj.titleKo else subj.titleEn,
                                        selected = selected,
                                        onClick = {
                                            val next = if (selected) editSubjects - subj.id else editSubjects + subj.id
                                            editSubjects = next
                                            editChapters = editChapters.filterKeys { it in next }
                                        }
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val nextTitle = (activeSyncedTitle ?: editTitle).trim()
                                val nextTotal = editTotalCount.toIntOrNull() ?: 0
                                val nextCompleted = (editCompletedCount.toIntOrNull() ?: 0).coerceIn(0, nextTotal.coerceAtLeast(1))
                                if (nextTitle.isBlank() || nextTotal <= 0 || editAreas.isEmpty() || editSubjects.isEmpty()) {
                                    Toast.makeText(
                                        context,
                                        context.tr("제목, 분량, 영역 및 과목을 확인해 주세요.", "Please check title, count, areas, and subjects."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val nextProbTotal = if (showEditProblemFields) {
                                    (editProblemTotal.toIntOrNull() ?: 0).coerceAtLeast(0)
                                } else 0
                                val nextProbCompleted = if (nextProbTotal > 0) {
                                    (editProblemCompleted.toIntOrNull() ?: 0).coerceIn(0, nextProbTotal)
                                } else 0

                                onUpdateMaterial(
                                    material.copy(
                                        title = nextTitle,
                                        titleLinkedSourceId = editTitleLinkSourceId,
                                        institution = editInstitution.trim(),
                                        instructor = if (editInstitution.isNotBlank() || editInstructor.isNotBlank()) editInstructor.trim() else "",
                                        totalCount = nextTotal,
                                        completedCount = nextCompleted,
                                        problemTotalCount = nextProbTotal,
                                        problemCompletedCount = nextProbCompleted,
                                        presetKinds = editPresets,
                                        customKind = if (editIsCustomKindSelected) editCustomKind.trim() else "",
                                        selectedAreas = editAreas,
                                        selectedSubjectIds = editSubjects,
                                        selectedChapterIdsBySubject = editChapters
                                    )
                                )
                                isEditMode = false
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("progress_detail_save_btn")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("변경 사항 저장", "Save Changes"))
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
                        "'${material.title}' 항목을 삭제할까요?",
                        "Delete '${material.title}'?"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteMaterial(material.id)
                    },
                    shape = CircleShape
                ) {
                    Text(tr("삭제", "Delete"), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    shape = CircleShape
                ) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showExistingLinkPicker) {
        AlertDialog(
            onDismissRequest = { showExistingLinkPicker = false },
            title = { Text(tr("기존 $oppositeLabel 연결", "Link Existing ${material.materialType.opposite.titleEn}")) },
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
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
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
                    onClick = { showExistingLinkPicker = false },
                    shape = CircleShape
                ) {
                    Text(tr("닫기", "Close"))
                }
            }
        )
    }
}
