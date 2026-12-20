package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun formatKstHm(epochMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.KOREA)
    sdf.timeZone = TimeZone.getTimeZone("Asia/Seoul")
    return sdf.format(Date(epochMs))
}

private fun sourceTypeBadgeLabel(sourceType: String, isKo: Boolean): String = when (sourceType) {
    LearningRecordSourceType.STUDY_PLAN.name -> if (isKo) "학습 플랜" else "Study Plan"
    LearningRecordSourceType.BELL_PRACTICE.name -> if (isKo) "모의고사 타종" else "Mock Exam Bell"
    LearningRecordSourceType.STOPWATCH.name -> if (isKo) "스톱워치" else "Stopwatch"
    else -> if (isKo) "직접 기록" else "Direct Log"
}

/**
 * 전체 누적 학습 타임라인 상세 뷰:
 * - 오늘의 플랜 목록에서 현황 카드 탭 시 전환
 * - U2 다중 과목 연결 기록도 record.id 기준으로 중복 없이 단 1회만 집계/표시
 * - 기록 탭 시 상세 수정(시간·내용·메모) 및 삭제 모달 제공
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyRecordTimelineView(
    cardShape: Shape,
    records: List<LearningRecordEntity>,
    recordSubjects: List<LearningRecordSubjectEntity>,
    subjects: List<UserSubjectEntity>,
    materials: List<LearningMaterialItem>,
    chapters: List<SubjectChapterEntity>,
    repository: SubjectManagementRepository,
    onBack: () -> Unit,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isKo = isKoreanLocale()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val subjectById = remember(subjects) { subjects.associateBy { it.id } }
    val materialById = remember(materials) { materials.associateBy { it.id } }
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }
    val subjectIdsByRecordId = remember(recordSubjects) {
        recordSubjects.groupBy({ it.recordId }, { it.subjectId })
    }

    var selectedSubjectFilter by remember { mutableStateOf<String?>(null) }
    var showAddDirectRecordDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<LearningRecordEntity?>(null) }

    val distinctRecords = remember(records) { records.distinctBy { it.id } }
    val filteredRecords = remember(distinctRecords, selectedSubjectFilter, subjectIdsByRecordId) {
        if (selectedSubjectFilter == null) {
            distinctRecords
        } else {
            distinctRecords.filter { rec ->
                val linkedFromCrossTable = subjectIdsByRecordId[rec.id].orEmpty()
                selectedSubjectFilter in rec.allSubjectIds || selectedSubjectFilter in linkedFromCrossTable
            }
        }
    }

    val groupedByDate = remember(filteredRecords) {
        filteredRecords
            .sortedByDescending { it.createdAt }
            .groupBy { rec ->
                rec.logDate.trim().ifEmpty { formatKstDateLabel(rec.createdAt) }
            }
    }
    val totalDurationSeconds = remember(filteredRecords) {
        filteredRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsClothCard(
            id = "study_record_timeline_header_card",
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("study_record_timeline_header_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("study_timeline_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = tr("뒤로 가기", "Back")
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .settingsClothPill(
                                    id = "study_timeline_icon",
                                    lift = 0.52f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(if (isDark) Color(0xFF181818) else Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = tr("학습 타임라인", "Study Timeline"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "총 ${filteredRecords.size}회 · 누적 ${formatStudyDurationSeconds(totalDurationSeconds, isKo)}",
                                    "${filteredRecords.size} sessions · Total ${formatStudyDurationSeconds(totalDurationSeconds, isKo)}"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { showAddDirectRecordDialog = true },
                        shape = CircleShape,
                        enabled = subjects.any { it.isActive },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_record_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("기록 추가", "Add"), fontWeight = FontWeight.Bold)
                    }
                }

                if (onOpenSubjectManagement != null || onOpenProgressManagement != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        onOpenSubjectManagement?.let { openSubj ->
                            OutlinedButton(
                                onClick = { openSubj(selectedSubjectFilter) },
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(tr("과목 관리", "Subjects"))
                            }
                        }
                        onOpenProgressManagement?.let { openProg ->
                            OutlinedButton(
                                onClick = openProg,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(tr("진도 관리", "Progress"))
                            }
                        }
                    }
                }

                if (subjects.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedSubjectFilter == null,
                            onClick = { selectedSubjectFilter = null },
                            label = { Text(tr("전체 과목", "All Subjects")) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        subjects.filter { it.isActive }.forEach { subj ->
                            FilterChip(
                                selected = selectedSubjectFilter == subj.id,
                                onClick = { selectedSubjectFilter = subj.id },
                                label = { Text(subj.effectiveName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }

        if (filteredRecords.isEmpty()) {
            SettingsClothCard(
                id = "study_record_empty_card",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.94f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_record_empty_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("표시할 학습 기록이 없습니다.", "No study records yet."),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "학습 플랜으로 측정하거나 직접 기록을 추가하면 날짜별로 이곳에 모입니다.",
                            "Completed study plans or direct records will appear here by date."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            groupedByDate.forEach { (dateKey, dateRecords) ->
                val daySeconds = dateRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
                SettingsClothCard(
                    id = "study_record_day_$dateKey",
                    shape = cardShape,
                    clothShape = ClothLiftShape.RoundedRect(40.dp),
                    lift = 0.98f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dateKey,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "${dateRecords.size}건 · ${formatStudyDurationSeconds(daySeconds, isKo)}",
                                    "${dateRecords.size} logs · ${formatStudyDurationSeconds(daySeconds, isKo)}"
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        dateRecords.forEach { rec ->
                            val linkedSubjects = (rec.allSubjectIds + subjectIdsByRecordId[rec.id].orEmpty())
                                .distinct()
                                .mapNotNull { subjectById[it]?.effectiveName }
                            val linkedMaterialNames = rec.allMaterialIds
                                .mapNotNull { materialById[it]?.title }
                            val matTitle = rec.materialTitleSnapshot.ifBlank {
                                linkedMaterialNames.joinToString(" · ")
                            }
                            val chapterTitle = rec.chapterId?.let { chapterById[it]?.name }
                            val sourceBadge = sourceTypeBadgeLabel(rec.sourceType, isKo)
                            val timeWindow = if (rec.startedAt != null && rec.completedAt != null && rec.startedAt > 0L) {
                                "${formatKstHm(rec.startedAt)} ~ ${formatKstHm(rec.completedAt)}"
                            } else {
                                null
                            }

                            SettingsClothSubTile(
                                id = "study_record_item_${rec.id}",
                                onClick = { editingRecord = rec },
                                shape = RoundedCornerShape(22.dp),
                                clothShape = ClothLiftShape.RoundedRect(22.dp),
                                lift = 0.56f,
                                isSelected = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("study_record_item_${rec.id}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = matTitle.ifBlank {
                                                    linkedSubjects.firstOrNull() ?: tr("자율 학습", "Self Study")
                                                },
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                            ) {
                                                Text(
                                                    text = sourceBadge,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.Schedule,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = formatStudyDurationSeconds(rec.durationSeconds, isKo),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    val subLineParts = buildList {
                                        if (timeWindow != null) add(timeWindow)
                                        if (linkedSubjects.isNotEmpty()) add(linkedSubjects.joinToString(", "))
                                        if (!chapterTitle.isNullOrBlank()) add(chapterTitle)
                                        if (linkedMaterialNames.size > 1) add(linkedMaterialNames.joinToString(" · "))
                                        if (rec.amountStudied > 0) add(tr("${rec.amountStudied}단위", "${rec.amountStudied} units"))
                                    }
                                    if (subLineParts.isNotEmpty()) {
                                        Text(
                                            text = subLineParts.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (!rec.content.isNullOrBlank() && rec.content != matTitle) {
                                        Text(
                                            text = rec.content,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (!rec.memo.isNullOrBlank() && rec.memo != rec.content) {
                                        Text(
                                            text = tr("메모: ${rec.memo}", "Memo: ${rec.memo}"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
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

    val recordToEdit = editingRecord
    if (recordToEdit != null) {
        EditLearningRecordDialog(
            record = recordToEdit,
            onSave = { newDurationSec, newContent, newMemo ->
                scope.launch {
                    repository.updateLearningRecordDetails(
                        record = recordToEdit,
                        durationSeconds = newDurationSec,
                        content = newContent,
                        memo = newMemo
                    )
                    Toast.makeText(
                        context,
                        context.tr("학습 기록을 수정했습니다.", "Study record updated."),
                        Toast.LENGTH_SHORT
                    ).show()
                    editingRecord = null
                }
            },
            onDelete = {
                scope.launch {
                    repository.deleteLearningRecord(recordToEdit.id)
                    Toast.makeText(
                        context,
                        context.tr("학습 기록을 삭제했습니다.", "Study record deleted."),
                        Toast.LENGTH_SHORT
                    ).show()
                    editingRecord = null
                }
            },
            onDismiss = { editingRecord = null }
        )
    }

    if (showAddDirectRecordDialog) {
        AddDirectStudyRecordDialog(
            subjects = subjects,
            initialSubjectId = selectedSubjectFilter,
            onConfirm = { pickedSubjectId, minutes, amount, contentText, memoText ->
                scope.launch {
                    repository.addDirectSubjectStudyRecord(
                        subjectId = pickedSubjectId,
                        durationMinutes = minutes,
                        content = contentText,
                        memo = memoText.trim().takeIf { it.isNotEmpty() },
                        amountStudied = amount
                    )
                    Toast.makeText(
                        context,
                        context.tr("학습 기록을 저장했습니다.", "Study record saved."),
                        Toast.LENGTH_SHORT
                    ).show()
                    showAddDirectRecordDialog = false
                }
            },
            onDismiss = { showAddDirectRecordDialog = false }
        )
    }
}

@Composable
private fun EditLearningRecordDialog(
    record: LearningRecordEntity,
    onSave: (durationSeconds: Long, content: String, memo: String?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val initMin = (record.durationSeconds / 60L).toInt()
    val initSec = (record.durationSeconds % 60L).toInt()
    var minutesText by remember(record.id) { mutableStateOf(initMin.toString()) }
    var secondsText by remember(record.id) { mutableStateOf(initSec.toString()) }
    var contentText by remember(record.id) { mutableStateOf(record.content.orEmpty()) }
    var memoText by remember(record.id) { mutableStateOf(record.memo.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("학습 기록 상세 수정", "Edit Study Record"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${record.logDate} · ${sourceTypeBadgeLabel(record.sourceType, isKoreanLocale())}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minutesText,
                        onValueChange = { minutesText = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text(tr("분", "Min")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = secondsText,
                        onValueChange = { secondsText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text(tr("초", "Sec")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = contentText,
                    onValueChange = { contentText = it },
                    label = { Text(tr("학습 내용", "Study Content")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = memoText,
                    onValueChange = { memoText = it },
                    label = { Text(tr("메모 (선택)", "Memo (optional)")) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("study_timeline_delete_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("이 기록 삭제", "Delete Record"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val m = (minutesText.toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    val s = (secondsText.toLongOrNull() ?: 0L).coerceIn(0L, 59L)
                    onSave(m * 60L + s, contentText, memoText.trim().takeIf { it.isNotEmpty() })
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("study_timeline_edit_save_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("취소", "Cancel"))
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDirectStudyRecordDialog(
    subjects: List<UserSubjectEntity>,
    initialSubjectId: String?,
    onConfirm: (subjectId: String, minutes: Int, amount: Int, content: String, memo: String) -> Unit,
    onDismiss: () -> Unit
) {
    val activeSubjects = remember(subjects) { subjects.filter { it.isActive } }
    var pickedSubjectId by remember(activeSubjects, initialSubjectId) {
        mutableStateOf(initialSubjectId ?: activeSubjects.firstOrNull()?.id.orEmpty())
    }
    var durationMinText by remember { mutableStateOf("30") }
    var amountText by remember { mutableStateOf("") }
    var contentText by remember { mutableStateOf("") }
    var memoText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("직접 학습 기록 추가", "Add Direct Study Record"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeSubjects.forEach { subj ->
                        FilterChip(
                            selected = pickedSubjectId == subj.id,
                            onClick = { pickedSubjectId = subj.id },
                            label = { Text(subj.effectiveName) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = durationMinText,
                        onValueChange = { durationMinText = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text(tr("학습 시간(분)", "Minutes")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text(tr("분량", "Amount")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = contentText,
                    onValueChange = { contentText = it },
                    label = { Text(tr("학습 내용", "Study Content")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = memoText,
                    onValueChange = { memoText = it },
                    label = { Text(tr("메모 (선택)", "Memo (optional)")) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pickedSubjectId.isNotBlank()) {
                        onConfirm(
                            pickedSubjectId,
                            durationMinText.toIntOrNull() ?: 0,
                            amountText.toIntOrNull() ?: 0,
                            contentText,
                            memoText
                        )
                    }
                },
                enabled = pickedSubjectId.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("study_record_save_confirm_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("취소", "Cancel"))
            }
        },
        shape = RoundedCornerShape(32.dp)
    )
}
