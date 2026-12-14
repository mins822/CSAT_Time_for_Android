package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.subject.ChapterStudyStatus
import com.example.data.model.subject.CurriculumVersionId
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectChapterTreeNode
import com.example.data.model.subject.SubjectDeleteImpact
import com.example.data.model.subject.SubjectDeleteResult
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.buildChapterTree
import com.example.data.model.subject.computeSubjectStatisticsFor
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

/**
 * 과목 상세 화면 (개요, 학습 현황, 계층형 단원별 현황, 연결된 강좌/교재/자율 학습, 학습 기록, 학습 목표, 안전 삭제)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubjectDetailPane(
    subject: UserSubjectEntity,
    allChapters: List<SubjectChapterEntity>,
    allGoals: List<SubjectGoalEntity>,
    allRelations: List<LearningMaterialRelationEntity>,
    allChapterProgress: List<SubjectChapterProgressEntity>,
    allLearningRecords: List<LearningRecordEntity>,
    materialsById: Map<String, LearningMaterialItem>,
    repository: SubjectManagementRepository,
    cardShape: Shape,
    onBack: () -> Unit,
    onDeletedPermanently: () -> Unit,
    onOpenProgressMaterial: (materialId: String) -> Unit,
    onOpenProgressManagement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    BackHandler { onBack() }

    val subjectChapters = remember(allChapters, subject.id) {
        allChapters.filter { it.subjectId == subject.id }
    }
    val chaptersById = remember(subjectChapters) { subjectChapters.associateBy { it.id } }
    val subjectProgressByChapterId = remember(allChapterProgress, subject.id) {
        allChapterProgress.filter { it.subjectId == subject.id }.associateBy { it.chapterId }
    }
    val subjectRelations = remember(allRelations, subject.id) {
        allRelations.filter { it.subjectId == subject.id }
    }
    val materialCountByChapterId = remember(subjectRelations) {
        subjectRelations
            .filter { !it.chapterId.isNullOrBlank() }
            .groupBy { it.chapterId!! }
            .mapValues { (_, list) -> list.map { it.materialId }.distinct().size }
    }
    val chapterTree = remember(subjectChapters, subjectProgressByChapterId, materialCountByChapterId) {
        buildChapterTree(
            chapters = subjectChapters,
            progressByChapterId = subjectProgressByChapterId,
            materialCountByChapterId = materialCountByChapterId,
            includeInactive = false
        )
    }
    val subjectGoals = remember(allGoals, subject.id) {
        allGoals.filter { it.subjectId == subject.id }
    }
    val subjectRecords = remember(allLearningRecords, subject.id) {
        allLearningRecords
            .filter { subject.id in it.allSubjectIds }
            .sortedByDescending { it.createdAt }
    }
    val linkedMaterials = remember(subjectRelations, materialsById) {
        subjectRelations
            .map { it.materialId }
            .distinct()
            .mapNotNull { materialsById[it] }
    }
    val stats = remember(
        subject.id,
        allChapters,
        allChapterProgress,
        allRelations,
        materialsById,
        allLearningRecords
    ) {
        computeSubjectStatisticsFor(
            subjectId = subject.id,
            chapters = allChapters,
            chapterProgressList = allChapterProgress,
            relations = allRelations,
            materialsById = materialsById,
            records = allLearningRecords
        )
    }

    var showEditSubjectDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteImpact by remember { mutableStateOf<SubjectDeleteImpact?>(null) }
    var addChapterParent by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var showAddChapterDialog by remember { mutableStateOf(false) }
    var renameChapterTarget by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var statusChapterTarget by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var unlinkTargetMaterial by remember { mutableStateOf<LearningMaterialItem?>(null) }
    var showAddRecordDialog by remember { mutableStateOf(false) }
    var showAddGoalDialog by remember { mutableStateOf(false) }

    LaunchedEffect(showDeleteDialog, subject.id) {
        if (showDeleteDialog) {
            deleteImpact = repository.getDeleteImpact(subject.id)
        }
    }

    val areaLabel = subject.examArea?.let { if (isKo) it.titleKo else it.titleEn } ?: subject.areaId
    val curriculumLabel = CurriculumVersionId.fromId(subject.curriculumId)?.let {
        if (isKo) it.titleKo else it.titleEn
    } ?: tr("사용자 정의 과목", "Custom Subject")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("subject_detail_pane"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 과목 개요 헤더 카드
        SettingsClothCard(
            id = "subject_detail_header_${subject.id}",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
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
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("subject_detail_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = tr("목록으로", "Back")
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = subject.effectiveName,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$areaLabel · $curriculumLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showEditSubjectDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("subject_detail_edit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = tr("과목 수정", "Edit Subject")
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("subject_detail_delete_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = tr("과목 삭제", "Delete Subject"),
                                tint = colorScheme.error
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (subject.isActive) {
                            tr("활성 과목 (진도 관리 선택 가능)", "Active (selectable in Progress)")
                        } else {
                            tr("비활성 과목 (기존 연결·기록 보존)", "Inactive (links & records preserved)")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (subject.isActive) colorScheme.primary else colorScheme.error
                    )
                    Switch(
                        checked = subject.isActive,
                        onCheckedChange = { active ->
                            scope.launch {
                                repository.setSubjectActive(subject.id, active)
                            }
                        },
                        modifier = Modifier.testTag("subject_detail_active_switch")
                    )
                }
            }
        }

        // 2. 과목 학습 현황 카드
        SettingsClothCard(
            id = "subject_detail_stats_${subject.id}",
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
                    text = tr("학습 현황", "Study Overview"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DetailMetric("강좌", "Courses", "${stats.courseCount}", isKo)
                    DetailMetric("교재", "Books", "${stats.bookCount}", isKo)
                    DetailMetric("자율", "Self", "${stats.selfStudyCount}", isKo)
                    DetailMetric(
                        "누적 시간",
                        "Time",
                        formatSubjectDuration(stats.totalDurationSeconds, isKo),
                        isKo
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = tr(
                                "진행 중 ${stats.inProgressMaterialCount} · 완료 ${stats.completedMaterialCount}",
                                "In Progress ${stats.inProgressMaterialCount} · Done ${stats.completedMaterialCount}"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = tr(
                                "단원 완료 ${stats.completedChapterCount} / ${stats.totalActiveChapterCount}",
                                "Units ${stats.completedChapterCount} / ${stats.totalActiveChapterCount}"
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    if (stats.hasSharedMultiSubjectRecords) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = tr("복수 과목 공유 기록 포함", "Includes multi-subject records"),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. 단원별 학습 현황 & 계층 구조 관리
        SettingsClothCard(
            id = "subject_detail_chapters_${subject.id}",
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
                        text = tr("단원별 학습 현황", "Curriculum & Units"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = {
                            addChapterParent = null
                            showAddChapterDialog = true
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subject_detail_add_root_chapter_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("단원 추가", "Add Unit"))
                    }
                }

                if (chapterTree.isEmpty()) {
                    Text(
                        text = tr(
                            "등록된 단원이 없습니다. 대단원을 추가해 학습 범위를 구성할 수 있습니다.",
                            "No units yet. Add a top-level unit to organize your scope."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RenderChapterTreeRows(
                            nodes = chapterTree,
                            isKo = isKo,
                            onChangeStatus = { statusChapterTarget = it },
                            onAddSubChapter = { parent ->
                                addChapterParent = parent
                                showAddChapterDialog = true
                            },
                            onRenameChapter = { renameChapterTarget = it },
                            onMoveChapter = { ch, moveUp ->
                                scope.launch { repository.moveChapterOrder(subject.id, ch.id, moveUp) }
                            },
                            onDeleteChapter = { ch ->
                                scope.launch {
                                    repository.deleteChapterSafely(ch.id)
                                    Toast.makeText(
                                        context,
                                        context.tr("단원이 정리되었습니다.", "Unit updated."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }
        }

        // 4. 연결된 학습 자료 (강좌 / 교재 / 자율 학습 구분, 자료 클릭 시 진도 관리 상세로 이동)
        SettingsClothCard(
            id = "subject_detail_materials_${subject.id}",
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
                    Text(
                        text = tr("연결된 학습 자료 · ${linkedMaterials.size}", "Linked Materials · ${linkedMaterials.size}"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    TextButton(
                        onClick = onOpenProgressManagement,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("진도 관리", "Progress"))
                    }
                }

                if (linkedMaterials.isEmpty()) {
                    Text(
                        text = tr(
                            "아직 이 과목에 연결된 강좌·교재·자율 학습 자료가 없습니다. 진도 관리에서 자료를 등록하고 이 과목을 연결해 보세요.",
                            "No materials linked yet. Register a material in Progress Management and link this subject."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    val grouped = listOf(MaterialType.COURSE, MaterialType.BOOK, MaterialType.SELF_STUDY)
                        .map { type -> type to linkedMaterials.filter { it.materialType == type } }
                        .filter { it.second.isNotEmpty() }

                    grouped.forEach { (type, items) ->
                        val typeTitle = if (isKo) type.titleKo else type.titleEn
                        val typeIcon = when (type) {
                            MaterialType.COURSE -> Icons.Filled.PlayCircleOutline
                            MaterialType.BOOK -> Icons.AutoMirrored.Filled.MenuBook
                            MaterialType.SELF_STUDY -> Icons.Filled.EditNote
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = typeIcon,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "$typeTitle (${items.size})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.primary
                                )
                            }

                            items.forEach { mat ->
                                val linkedChapterNames = subjectRelations
                                    .filter { it.materialId == mat.id && !it.chapterId.isNullOrBlank() }
                                    .mapNotNull { rel ->
                                        rel.chapterId?.let { chId ->
                                            chaptersById[chId]?.name
                                                ?: resolveChapterDisplayInfo(subject.id, chId, chaptersById, isKo).first
                                        }
                                    }
                                    .distinct()

                                SettingsClothSubTile(
                                    id = "subject_linked_mat_${mat.id}",
                                    onClick = { onOpenProgressMaterial(mat.id) },
                                    shape = RoundedCornerShape(22.dp),
                                    clothShape = ClothLiftShape.RoundedRect(22.dp),
                                    lift = 0.56f,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("subject_linked_material_${mat.id}")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = mat.title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val meta = listOf(mat.institution, mat.instructor)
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
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "${mat.headlineProgressPercent}%",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = colorScheme.primary
                                                )
                                                IconButton(
                                                    onClick = { unlinkTargetMaterial = mat },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.LinkOff,
                                                        contentDescription = tr("연결 해제", "Unlink"),
                                                        tint = colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = tr("진도 상세 열기", "Open Material"),
                                                    tint = colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { mat.headlineProgressPercent / 100f },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(CircleShape)
                                        )
                                        if (linkedChapterNames.isNotEmpty()) {
                                            Text(
                                                text = linkedChapterNames.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 2,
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
        }

        // 5. 학습 기록 카드
        SettingsClothCard(
            id = "subject_detail_records_${subject.id}",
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
                        text = tr("학습 기록 · ${subjectRecords.size}", "Study Records · ${subjectRecords.size}"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = { showAddRecordDialog = true },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subject_detail_add_record_btn")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("기록 추가", "Add Record"))
                    }
                }

                if (subjectRecords.isEmpty()) {
                    Text(
                        text = tr("아직 기록된 학습 활동이 없습니다.", "No study records yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    subjectRecords.take(20).forEach { record ->
                        val liveMaterial = record.materialId?.let { materialsById[it] }
                        val sourceLabel = when {
                            liveMaterial != null -> liveMaterial.title
                            !record.materialId.isNullOrBlank() -> {
                                val snap = record.materialTitleSnapshot.ifBlank { tr("학습 자료", "Material") }
                                "$snap (${tr("삭제된 자료", "Deleted")})"
                            }
                            else -> tr("과목 직접 학습", "Direct Subject Study")
                        }
                        val chLabel = record.chapterId?.let { chaptersById[it]?.name }

                        val isDark = colorScheme.background.luminance() < 0.5f
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sourceLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatShortDateTime(record.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (record.durationSeconds > 0L) {
                                        Text(
                                            text = formatSubjectDuration(record.durationSeconds, isKo),
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = colorScheme.primary
                                        )
                                    }
                                    if (record.amountStudied > 0) {
                                        Text(
                                            text = tr("분량 ${record.amountStudied}", "Amount ${record.amountStudied}"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!chLabel.isNullOrBlank()) {
                                        Text(
                                            text = chLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (record.isMultiSubjectRecord) {
                                        Text(
                                            text = tr("복수 과목 공유", "Shared"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.tertiary
                                        )
                                    }
                                }
                                if (!record.content.isNullOrBlank()) {
                                    Text(
                                        text = record.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. 학습 목표 카드
        SettingsClothCard(
            id = "subject_detail_goals_${subject.id}",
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
                        text = tr("학습 목표 · ${subjectGoals.size}", "Study Goals · ${subjectGoals.size}"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = { showAddGoalDialog = true },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subject_detail_add_goal_btn")
                    ) {
                        Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("목표 추가", "Add Goal"))
                    }
                }

                if (subjectGoals.isEmpty()) {
                    Text(
                        text = tr("등록된 과목 학습 목표가 없습니다.", "No study goals set yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    subjectGoals.forEach { goal ->
                        val isDark = colorScheme.background.luminance() < 0.5f
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            repository.toggleGoalCompleted(goal.id, !goal.isCompleted)
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (goal.isCompleted) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.RadioButtonUnchecked
                                        },
                                        contentDescription = tr("목표 완료 전환", "Toggle Goal"),
                                        tint = if (goal.isCompleted) colorScheme.primary else colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = goal.targetDescription.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (goal.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (goal.isCompleted) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        scope.launch { repository.deleteGoal(goal.id) }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = tr("목표 삭제", "Delete Goal"),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- 다이얼로그 영역 ---

    if (showEditSubjectDialog) {
        EditSubjectDialog(
            subject = subject,
            isKo = isKo,
            onDismiss = { showEditSubjectDialog = false },
            onSave = { name, alias, area ->
                scope.launch {
                    repository.updateSubject(
                        subjectId = subject.id,
                        newName = name,
                        newDisplayName = alias,
                        newAreaId = area.name
                    )
                    showEditSubjectDialog = false
                    Toast.makeText(
                        context,
                        context.tr("과목 정보가 수정되었습니다.", "Subject updated."),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showDeleteDialog) {
        val impact = deleteImpact
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(tr("과목 삭제 / 비활성화", "Delete / Deactivate Subject")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(
                            "'${subject.effectiveName}' 과목의 연결 영향 범위:",
                            "Dependency impact for '${subject.effectiveName}':"
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    if (impact != null) {
                        Text(
                            text = tr(
                                "• 연결 강좌 ${impact.linkedCourseCount}개 · 교재 ${impact.linkedBookCount}개 · 자율 학습 ${impact.linkedSelfStudyCount}개\n• 연결 학습 기록 ${impact.linkedRecordCount}건",
                                "• Linked Courses ${impact.linkedCourseCount} · Books ${impact.linkedBookCount} · Self Study ${impact.linkedSelfStudyCount}\n• Linked Study Records ${impact.linkedRecordCount}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                        if (impact.hasDependencies) {
                            Text(
                                text = tr(
                                    "연결된 학습 자료나 기록을 보호하기 위해 영구 삭제 대신 비활성화(숨김) 처리됩니다.",
                                    "To protect linked materials and study records, this subject will be deactivated instead of permanently deleted."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.primary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val result = repository.deleteSubjectSafely(
                                subjectId = subject.id,
                                preferDeactivateWhenLinked = true
                            )
                            showDeleteDialog = false
                            when (result) {
                                SubjectDeleteResult.DEACTIVATED_WITH_DEPENDENCIES -> {
                                    Toast.makeText(
                                        context,
                                        context.tr("연결 데이터를 보존하며 비활성화했습니다.", "Deactivated while preserving linked data."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                SubjectDeleteResult.DELETED_PERMANENTLY -> {
                                    Toast.makeText(
                                        context,
                                        context.tr("과목이 삭제되었습니다.", "Subject deleted."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onDeletedPermanently()
                                }
                            }
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("subject_delete_confirm_btn")
                ) {
                    Text(
                        if (impact?.hasDependencies == true) {
                            tr("비활성화", "Deactivate")
                        } else {
                            tr("삭제", "Delete")
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showAddChapterDialog) {
        var chName by remember { mutableStateOf("") }
        val parentLabel = addChapterParent?.name
        AlertDialog(
            onDismissRequest = { showAddChapterDialog = false },
            title = {
                Text(
                    if (parentLabel != null) {
                        tr("'$parentLabel' 하위 단원 추가", "Add Sub-Unit under '$parentLabel'")
                    } else {
                        tr("대단원 추가", "Add Top-Level Unit")
                    }
                )
            },
            text = {
                ClothPillTextField(
                    id = "subject_add_chapter_name_input",
                    value = chName,
                    onValueChange = { chName = it },
                    label = tr("단원명", "Unit Name")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = chName.trim()
                        if (cleaned.isNotEmpty()) {
                            scope.launch {
                                repository.addChapter(
                                    subjectId = subject.id,
                                    parentId = addChapterParent?.id,
                                    name = cleaned
                                )
                                showAddChapterDialog = false
                            }
                        }
                    },
                    enabled = chName.isNotBlank(),
                    shape = CircleShape
                ) {
                    Text(tr("추가", "Add"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddChapterDialog = false }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    renameChapterTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameChapterTarget = null },
            title = { Text(tr("단원 이름 수정", "Rename Unit")) },
            text = {
                ClothPillTextField(
                    id = "subject_rename_chapter_input",
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = tr("단원명", "Unit Name")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = editedName.trim()
                        if (cleaned.isNotEmpty()) {
                            scope.launch {
                                repository.renameChapter(target.id, cleaned)
                                renameChapterTarget = null
                            }
                        }
                    },
                    enabled = editedName.isNotBlank(),
                    shape = CircleShape
                ) {
                    Text(tr("저장", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameChapterTarget = null }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    statusChapterTarget?.let { target ->
        val currentProgress = subjectProgressByChapterId[target.id]
        var chosenStatus by remember(target.id) {
            mutableStateOf(currentProgress?.studyStatus ?: ChapterStudyStatus.NOT_STARTED)
        }
        var memoInput by remember(target.id) {
            mutableStateOf(currentProgress?.memo.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { statusChapterTarget = null },
            title = { Text(target.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChapterStudyStatus.entries.forEach { st ->
                            ClothPillChip(
                                id = "chapter_status_${st.name}",
                                text = if (isKo) st.titleKo else st.titleEn,
                                selected = chosenStatus == st,
                                onClick = { chosenStatus = st }
                            )
                        }
                    }
                    ClothPillTextField(
                        id = "chapter_status_memo_input",
                        value = memoInput,
                        onValueChange = { memoInput = it },
                        label = tr("단원 메모 (선택)", "Unit Memo (Optional)")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.setChapterStudyStatus(
                                subjectId = subject.id,
                                chapterId = target.id,
                                status = chosenStatus,
                                memo = memoInput
                            )
                            statusChapterTarget = null
                        }
                    },
                    shape = CircleShape
                ) {
                    Text(tr("저장", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { statusChapterTarget = null }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    unlinkTargetMaterial?.let { target ->
        AlertDialog(
            onDismissRequest = { unlinkTargetMaterial = null },
            title = { Text(tr("과목 연결 해제", "Unlink Material")) },
            text = {
                Text(
                    tr(
                        "'${target.title}' 자료를 '${subject.effectiveName}' 과목에서 연결 해제할까요?\n원본 학습 자료와 기존 학습 기록은 삭제되지 않고 유지됩니다.",
                        "Unlink '${target.title}' from '${subject.effectiveName}'?\nThe material itself and existing study records will be preserved."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.unlinkMaterialFromSubject(target.id, subject.id)
                            unlinkTargetMaterial = null
                            Toast.makeText(
                                context,
                                context.tr("연결이 해제되었습니다.", "Material unlinked."),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = CircleShape
                ) {
                    Text(tr("연결 해제", "Unlink"))
                }
            },
            dismissButton = {
                TextButton(onClick = { unlinkTargetMaterial = null }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showAddRecordDialog) {
        var minutesInput by remember { mutableStateOf("50") }
        var contentInput by remember { mutableStateOf("") }
        var selectedChapterId by remember { mutableStateOf<String?>(null) }
        val activeChapters = remember(subjectChapters) { subjectChapters.filter { it.isActive } }

        AlertDialog(
            onDismissRequest = { showAddRecordDialog = false },
            title = { Text(tr("과목 학습 기록 추가", "Add Subject Study Record")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClothPillTextField(
                        id = "subject_record_minutes_input",
                        value = minutesInput,
                        onValueChange = { raw -> minutesInput = raw.filter { it.isDigit() } },
                        label = tr("학습 시간", "Duration"),
                        suffixLabel = tr("분", "m"),
                        keyboardType = KeyboardType.Number
                    )
                    ClothPillTextField(
                        id = "subject_record_content_input",
                        value = contentInput,
                        onValueChange = { contentInput = it },
                        label = tr("학습 내용", "Study Content")
                    )
                    if (activeChapters.isNotEmpty()) {
                        Text(
                            text = tr("관련 단원 (선택)", "Related Unit (Optional)"),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeChapters.take(8).forEach { ch ->
                                ClothPillChip(
                                    id = "rec_ch_${ch.id}",
                                    text = ch.name,
                                    selected = selectedChapterId == ch.id,
                                    onClick = {
                                        selectedChapterId = if (selectedChapterId == ch.id) null else ch.id
                                    },
                                    showCheckIcon = false
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val minutes = minutesInput.toIntOrNull() ?: 0
                        scope.launch {
                            repository.addDirectSubjectStudyRecord(
                                subjectId = subject.id,
                                chapterId = selectedChapterId,
                                durationMinutes = minutes,
                                content = contentInput
                            )
                            showAddRecordDialog = false
                            Toast.makeText(
                                context,
                                context.tr("학습 기록이 추가되었습니다.", "Study record added."),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = CircleShape
                ) {
                    Text(tr("저장", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRecordDialog = false }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showAddGoalDialog) {
        var goalInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddGoalDialog = false },
            title = { Text(tr("과목 학습 목표 추가", "Add Study Goal")) },
            text = {
                ClothPillTextField(
                    id = "subject_goal_desc_input",
                    value = goalInput,
                    onValueChange = { goalInput = it },
                    label = tr("목표 내용 (예: 6모 전 수1 기출 2회독)", "Goal description")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = goalInput.trim()
                        if (cleaned.isNotEmpty()) {
                            scope.launch {
                                repository.addGoal(
                                    subjectId = subject.id,
                                    targetDescription = cleaned
                                )
                                showAddGoalDialog = false
                            }
                        }
                    },
                    enabled = goalInput.isNotBlank(),
                    shape = CircleShape
                ) {
                    Text(tr("추가", "Add"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddGoalDialog = false }, shape = CircleShape) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun DetailMetric(labelKo: String, labelEn: String, value: String, isKo: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = if (isKo) labelKo else labelEn,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderChapterTreeRows(
    nodes: List<SubjectChapterTreeNode>,
    isKo: Boolean,
    onChangeStatus: (SubjectChapterEntity) -> Unit,
    onAddSubChapter: (SubjectChapterEntity) -> Unit,
    onRenameChapter: (SubjectChapterEntity) -> Unit,
    onMoveChapter: (SubjectChapterEntity, moveUp: Boolean) -> Unit,
    onDeleteChapter: (SubjectChapterEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    nodes.forEachIndexed { idx, node ->
        val chapter = node.chapter
        val status = node.progress?.studyStatus ?: ChapterStudyStatus.NOT_STARTED
        val indent = ((chapter.level - 1).coerceAtLeast(0) * 14).dp
        val statusContainer = when (status) {
            ChapterStudyStatus.COMPLETED -> colorScheme.primaryContainer
            ChapterStudyStatus.IN_PROGRESS -> colorScheme.secondaryContainer
            ChapterStudyStatus.NEEDS_REVIEW -> colorScheme.errorContainer.copy(alpha = 0.7f)
            ChapterStudyStatus.PLANNED -> colorScheme.tertiaryContainer.copy(alpha = 0.7f)
            ChapterStudyStatus.NOT_STARTED -> colorScheme.surfaceVariant.copy(alpha = 0.7f)
        }
        val statusTextColor = when (status) {
            ChapterStudyStatus.COMPLETED -> colorScheme.onPrimaryContainer
            ChapterStudyStatus.IN_PROGRESS -> colorScheme.onSecondaryContainer
            ChapterStudyStatus.NEEDS_REVIEW -> colorScheme.onErrorContainer
            ChapterStudyStatus.PLANNED -> colorScheme.onTertiaryContainer
            ChapterStudyStatus.NOT_STARTED -> colorScheme.onSurfaceVariant
        }

        val isDark = colorScheme.background.luminance() < 0.5f
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (isDark) {
                Color.White.copy(alpha = if (chapter.level == 1) 0.06f else 0.035f)
            } else {
                Color.Black.copy(alpha = if (chapter.level == 1) 0.045f else 0.025f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = indent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chapter.name,
                            style = if (chapter.level == 1) {
                                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            } else {
                                MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                            },
                            color = colorScheme.onSurface
                        )
                        if (!node.progress?.memo.isNullOrBlank()) {
                            Text(
                                text = node.progress!!.memo!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = CircleShape,
                        color = statusContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onChangeStatus(chapter) }
                            .testTag("chapter_status_btn_${chapter.id}")
                    ) {
                        Text(
                            text = if (isKo) status.titleKo else status.titleEn,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = statusTextColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (node.linkedMaterialCount > 0) {
                            tr("연결 자료 ${node.linkedMaterialCount}개", "${node.linkedMaterialCount} linked")
                        } else {
                            tr("연결 자료 없음", "No linked material")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (node.linkedMaterialCount > 0) colorScheme.primary else colorScheme.onSurfaceVariant
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onAddSubChapter(chapter) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = tr("하위 단원 추가", "Add Sub-Unit"),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { onRenameChapter(chapter) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = tr("단원명 수정", "Rename Unit"),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        if (idx > 0) {
                            IconButton(
                                onClick = { onMoveChapter(chapter, true) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowUpward,
                                    contentDescription = tr("위로 이동", "Move Up"),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        if (idx < nodes.lastIndex) {
                            IconButton(
                                onClick = { onMoveChapter(chapter, false) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDownward,
                                    contentDescription = tr("아래로 이동", "Move Down"),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onDeleteChapter(chapter) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = tr("단원 삭제", "Delete Unit"),
                                tint = colorScheme.error.copy(alpha = 0.8f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        if (node.children.isNotEmpty()) {
            RenderChapterTreeRows(
                nodes = node.children,
                isKo = isKo,
                onChangeStatus = onChangeStatus,
                onAddSubChapter = onAddSubChapter,
                onRenameChapter = onRenameChapter,
                onMoveChapter = onMoveChapter,
                onDeleteChapter = onDeleteChapter
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSubjectDialog(
    subject: UserSubjectEntity,
    isKo: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, alias: String?, area: ExamAreaId) -> Unit
) {
    var nameInput by remember(subject.id) { mutableStateOf(subject.name) }
    var aliasInput by remember(subject.id) { mutableStateOf(subject.displayName.orEmpty()) }
    var selectedArea by remember(subject.id) { mutableStateOf(subject.examArea ?: ExamAreaId.MATH) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("과목 정보 수정", "Edit Subject")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClothPillTextField(
                    id = "edit_subject_name_input",
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = tr("과목명", "Subject Name")
                )
                ClothPillTextField(
                    id = "edit_subject_alias_input",
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    label = tr("표시 이름 / 별칭 (선택)", "Display Alias (Optional)")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExamAreaId.entries.forEach { area ->
                        ClothPillChip(
                            id = "edit_subj_area_${area.name}",
                            text = if (isKo) area.titleKo else area.titleEn,
                            selected = selectedArea == area,
                            onClick = { selectedArea = area },
                            showCheckIcon = false
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        nameInput.trim().ifEmpty { subject.name },
                        aliasInput.trim().takeIf { it.isNotEmpty() },
                        selectedArea
                    )
                },
                enabled = nameInput.isNotBlank(),
                shape = CircleShape
            ) {
                Text(tr("저장", "Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = CircleShape) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}
