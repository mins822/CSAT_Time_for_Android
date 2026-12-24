package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.LinkedMaterialDraft
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.buildSideBySidePairedRows
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.components.ClothLiftShape
import com.example.ui.utils.ViscoelasticRippleIndication
import com.example.utils.isKoreanLocale
import com.example.utils.tr

/**
 * 학습 관리 > 진도 관리(PROGRESS_MANAGEMENT) 통합 화면:
 * - 탭 0: 학습 진도 현황 (전체 보기 모드 연동, 카드 길게 눌러 빠른 상세 옵션, +1 체크, 학습 기록)
 * - 탭 1: 강좌/교재 추가
 */
@Composable
internal fun ProgressManagementPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    progressAllDisplayMode: ProgressAllDisplayMode = ProgressAllDisplayMode.SIDE_BY_SIDE,
    progressPrimaryFirstType: MaterialType = MaterialType.COURSE,
    initialMaterialId: String? = null,
    onConsumedInitialMaterialId: () -> Unit = {},
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onRequestScrollToTop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val repository = remember { ProgressManagementRepository.getInstance(context) }
    val subjectRepository = remember { SubjectManagementRepository.getInstance(context) }
    val materials by repository.materials.collectAsState()
    val userSubjects by subjectRepository.allSubjects.collectAsState(initial = emptyList())
    val allChapters by subjectRepository.allChapters.collectAsState(initial = emptyList())
    val userSubjectsById = remember(userSubjects) { userSubjects.associateBy { it.id } }

    var activeTabMode by remember { mutableIntStateOf(0) }
    var typeFilter by remember { mutableStateOf<MaterialType?>(null) }
    var linkedDraft by remember { mutableStateOf<LinkedMaterialDraft?>(null) }

    var detailMaterialId by remember { mutableStateOf<String?>(null) }
    var detailStartInEditMode by remember { mutableStateOf(false) }
    var longPressActionTargetId by remember { mutableStateOf<String?>(null) }
    var linkPickerSourceId by remember { mutableStateOf<String?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<LearningMaterialItem?>(null) }
    var postSaveLinkedPromptSource by remember { mutableStateOf<LearningMaterialItem?>(null) }
    var logTargetMaterial by remember { mutableStateOf<LearningMaterialItem?>(null) }

    LaunchedEffect(initialMaterialId) {
        if (!initialMaterialId.isNullOrBlank()) {
            detailStartInEditMode = false
            detailMaterialId = initialMaterialId
            onConsumedInitialMaterialId()
        }
    }

    val detailMaterial = remember(materials, detailMaterialId) {
        detailMaterialId?.let { id -> materials.firstOrNull { it.id == id } }
    }
    val longPressTarget = remember(materials, longPressActionTargetId) {
        longPressActionTargetId?.let { id -> materials.firstOrNull { it.id == id } }
    }
    val linkPickerSource = remember(materials, linkPickerSourceId) {
        linkPickerSourceId?.let { id -> materials.firstOrNull { it.id == id } }
    }

    LaunchedEffect(detailMaterialId) {
        onRequestScrollToTop()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LearningDataReadinessBanner(
            cardShape = cardShape,
            modifier = Modifier.padding(horizontal = contentHorizontalPadding)
        )
        AnimatedContent(
            targetState = detailMaterial,
            transitionSpec = {
                (fadeIn(tween(180)) togetherWith fadeOut(tween(130)))
                    .using(SizeTransform(clip = false))
            },
            label = "progressDetailPaneTransition",
            modifier = Modifier.fillMaxWidth()
        ) { activeDetail ->
        if (activeDetail != null) {
            ProgressMaterialDetailPane(
                material = activeDetail,
                allMaterials = materials,
                cardShape = cardShape,
                initialEditMode = detailStartInEditMode,
                userSubjects = userSubjects,
                allChapters = allChapters,
                onOpenSubjectManagement = { onOpenSubjectManagement?.invoke(null) },
                onOpenSubjectDetail = { subjectId -> onOpenSubjectManagement?.invoke(subjectId) },
                onBack = {
                    detailMaterialId = null
                    detailStartInEditMode = false
                },
                onSelectMaterial = { nextItem ->
                    detailStartInEditMode = false
                    detailMaterialId = nextItem.id
                },
                onUpdateMaterial = { updated ->
                    repository.updateMaterial(updated)
                    Toast.makeText(
                        context,
                        context.tr("변경 사항이 저장되었습니다.", "Saved changes."),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onDeleteMaterial = { idToDelete ->
                    repository.deleteMaterial(idToDelete)
                    detailMaterialId = null
                    detailStartInEditMode = false
                    Toast.makeText(
                        context,
                        context.tr("자료가 삭제되었습니다.", "Deleted material."),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onIncrementProgress = { id, delta -> repository.incrementProgress(id, delta) },
                onIncrementProblemProgress = { id, delta -> repository.incrementProblemProgress(id, delta) },
                onIncrementSeasonProgress = { id, seasonId, delta -> repository.incrementSeasonProgress(id, seasonId, delta) },
                onUpdateQuickTargets = { id, targets -> repository.updateQuickActionTargets(id, targets) },
                onStartLinkedAddition = { source ->
                    detailMaterialId = null
                    detailStartInEditMode = false
                    linkedDraft = LinkedMaterialDraft(sourceItem = source)
                    activeTabMode = 1
                },
                onLinkExisting = { firstId, secondId ->
                    repository.linkMaterials(firstId, secondId)
                    Toast.makeText(
                        context,
                        context.tr("두 자료가 연결되었습니다.", "Materials linked."),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onUnlink = { firstId, secondId ->
                    repository.unlinkMaterials(firstId, secondId)
                    Toast.makeText(
                        context,
                        context.tr("연계가 해제되었습니다.", "Unlinked material."),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onOpenAddLog = { target -> logTargetMaterial = target },
                modifier = Modifier.padding(horizontal = contentHorizontalPadding)
            )
        } else {
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val selectedTabBg = if (isDark) {
                Color.White.copy(alpha = 0.10f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SettingsClothCard(
                    id = "progress_mgmt_tab_switcher_card",
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.98f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tab0Interaction = remember { MutableInteractionSource() }
                        val tab1Interaction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(if (activeTabMode == 0) selectedTabBg else Color.Transparent)
                                .clickable(
                                    interactionSource = tab0Interaction,
                                    indication = null,
                                    onClick = { activeTabMode = 0 }
                                )
                                .indication(tab0Interaction, ViscoelasticRippleIndication)
                                .testTag("progress_tab_items_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    tint = if (activeTabMode == 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("학습 진도 현황", "Progress Status"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (activeTabMode == 0) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (activeTabMode == 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(if (activeTabMode == 1) selectedTabBg else Color.Transparent)
                                .clickable(
                                    interactionSource = tab1Interaction,
                                    indication = null,
                                    onClick = { activeTabMode = 1 }
                                )
                                .indication(tab1Interaction, ViscoelasticRippleIndication)
                                .testTag("progress_tab_add_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddCircleOutline,
                                    contentDescription = null,
                                    tint = if (activeTabMode == 1) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("강좌/교재 추가", "Add Course/Book"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (activeTabMode == 1) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (activeTabMode == 1) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (activeTabMode == 0) {
                    ProgressStatusOverviewSection(
                        materials = materials,
                        userSubjectsById = userSubjectsById,
                        typeFilter = typeFilter,
                        allDisplayMode = progressAllDisplayMode,
                        primaryFirstType = progressPrimaryFirstType,
                        onSelectTypeFilter = { typeFilter = it },
                        onGoToAddCourse = {
                            linkedDraft = null
                            activeTabMode = 1
                        },
                        onOpenDetail = { item ->
                            detailStartInEditMode = false
                            detailMaterialId = item.id
                        },
                        onLongPressItem = { item ->
                            longPressActionTargetId = item.id
                        },
                        onQuickIncrement = { item ->
                            repository.incrementProgress(item.id, 1)
                        },
                        onQuickIncrementProblem = { item ->
                            repository.incrementProblemProgress(item.id, 1)
                        },
                        onQuickIncrementSeason = { item, seasonId ->
                            repository.incrementSeasonProgress(item.id, seasonId, 1)
                        },
                        onOpenAddLog = { item -> logTargetMaterial = item },
                        isKo = isKo,
                        cardShape = cardShape
                    )
                } else {
                    ProgressMaterialFormSection(
                        linkedDraft = linkedDraft,
                        allMaterials = materials,
                        onSelectExistingSource = { selectedSource ->
                            linkedDraft = LinkedMaterialDraft(sourceItem = selectedSource)
                        },
                        onCancelLinkedDraft = { linkedDraft = null },
                        onSubmit = { draftItem, sourceId ->
                            val saved = repository.registerMaterial(draftItem, linkToSourceId = sourceId)
                            if (sourceId == null) {
                                Toast.makeText(
                                    context,
                                    context.tr(
                                        "'${saved.title}'이 등록되었습니다.",
                                        "Registered '${saved.title}'."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (saved.materialType == MaterialType.SELF_STUDY) {
                                    activeTabMode = 0
                                } else {
                                    postSaveLinkedPromptSource = saved
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    context.tr(
                                        "연계 ${saved.materialType.titleKo}가 연결되어 등록되었습니다.",
                                        "Linked ${saved.materialType.titleEn} registered."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                linkedDraft = null
                                activeTabMode = 0
                            }
                        },
                        cardShape = cardShape,
                        userSubjects = userSubjects,
                        allChapters = allChapters,
                        onOpenSubjectManagement = { onOpenSubjectManagement?.invoke(null) }
                    )
                }
            }
        }
        }
    }

    // 꾹 누르기(Long Press) 상세 옵션 다이얼로그
    longPressTarget?.let { target ->
        val oppositeLabel = if (isKo) target.materialType.opposite.titleKo else target.materialType.opposite.titleEn
        val hasExistingUnlinked = materials.any {
            it.id != target.id &&
                it.materialType == target.materialType.opposite &&
                it.id !in target.linkedMaterialIds
        }
        MaterialLongPressOptionsDialog(
            material = target,
            oppositeLabel = oppositeLabel,
            hasExistingUnlinked = hasExistingUnlinked,
            onDismiss = { longPressActionTargetId = null },
            onEdit = {
                longPressActionTargetId = null
                detailStartInEditMode = true
                detailMaterialId = target.id
            },
            onOpenDetail = {
                longPressActionTargetId = null
                detailStartInEditMode = false
                detailMaterialId = target.id
            },
            onAddLinkedNew = {
                longPressActionTargetId = null
                linkedDraft = LinkedMaterialDraft(sourceItem = target)
                activeTabMode = 1
            },
            onLinkExisting = {
                longPressActionTargetId = null
                linkPickerSourceId = target.id
            },
            onAddLog = {
                longPressActionTargetId = null
                logTargetMaterial = target
            },
            onDelete = {
                longPressActionTargetId = null
                deleteConfirmTarget = target
            }
        )
    }

    // 길게 누르기 -> 기존 자료 연결 선택창
    linkPickerSource?.let { source ->
        val oppositeLabel = if (isKo) source.materialType.opposite.titleKo else source.materialType.opposite.titleEn
        val candidates = materials.filter {
            it.id != source.id &&
                it.materialType == source.materialType.opposite &&
                it.id !in source.linkedMaterialIds
        }
        AlertDialog(
            onDismissRequest = { linkPickerSourceId = null },
            title = { Text(tr("기존 $oppositeLabel 연결", "Link Existing $oppositeLabel")) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    candidates.forEach { candidate ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .clickable {
                                    repository.linkMaterials(source.id, candidate.id)
                                    linkPickerSourceId = null
                                    Toast.makeText(
                                        context,
                                        context.tr("연계가 연결되었습니다.", "Materials linked."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { linkPickerSourceId = null },
                    shape = CircleShape
                ) {
                    Text(tr("닫기", "Close"))
                }
            }
        )
    }

    // 길게 누르기 -> 삭제 확인 다이얼로그
    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text(tr("자료 삭제", "Delete Material")) },
            text = { Text(tr("'${target.title}' 항목을 삭제할까요?", "Delete '${target.title}'?")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        repository.deleteMaterial(target.id)
                        deleteConfirmTarget = null
                        Toast.makeText(
                            context,
                            context.tr("자료가 삭제되었습니다.", "Deleted."),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = CircleShape
                ) {
                    Text(tr("삭제", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmTarget = null },
                    shape = CircleShape
                ) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    postSaveLinkedPromptSource?.let { source ->
        val oppositeLabel = if (isKo) source.materialType.opposite.titleKo else source.materialType.opposite.titleEn
        AlertDialog(
            onDismissRequest = { postSaveLinkedPromptSource = null },
            title = { Text(tr("자료 등록 완료", "Registration Complete")) },
            text = {
                Text(
                    tr(
                        "'${source.title}' 등록을 완료했습니다.\n연계 ${oppositeLabel}도 바로 추가하시겠습니까?",
                        "Registered '${source.title}'.\nAdd a linked $oppositeLabel right away?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        linkedDraft = LinkedMaterialDraft(sourceItem = source)
                        postSaveLinkedPromptSource = null
                        activeTabMode = 1
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("progress_post_save_link_btn")
                ) {
                    Icon(Icons.Filled.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("연계 $oppositeLabel 추가", "Add Linked $oppositeLabel"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        postSaveLinkedPromptSource = null
                        activeTabMode = 0
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("progress_post_save_view_status_btn")
                ) {
                    Text(tr("진도 현황 보기", "View Progress"))
                }
            }
        )
    }

    logTargetMaterial?.let { target ->
        AddMaterialStudyLogDialog(
            material = target,
            isKo = isKo,
            onDismiss = { logTargetMaterial = null },
            onConfirm = { amount, minutes, content, memo, applyToProgress ->
                repository.addStudyLog(
                    materialId = target.id,
                    amountStudied = amount,
                    durationMinutes = minutes,
                    content = content,
                    memo = memo,
                    applyToProgress = applyToProgress
                )
                logTargetMaterial = null
                Toast.makeText(
                    context,
                    context.tr("학습 기록이 추가되었습니다.", "Study log added."),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

@Composable
private fun MaterialLongPressOptionsDialog(
    material: LearningMaterialItem,
    oppositeLabel: String,
    hasExistingUnlinked: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onOpenDetail: () -> Unit,
    onAddLinkedNew: () -> Unit,
    onLinkExisting: () -> Unit,
    onAddLog: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = material.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOf(material.institution, material.instructor)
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
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LongPressActionPill(
                    icon = Icons.Filled.Edit,
                    label = tr("편집", "Edit"),
                    onClick = onEdit,
                    modifier = Modifier.testTag("progress_long_press_edit_btn")
                )
                if (material.materialType != MaterialType.SELF_STUDY) {
                    LongPressActionPill(
                        icon = Icons.Filled.AddLink,
                        label = tr("연계 $oppositeLabel 추가", "Add Linked $oppositeLabel"),
                        onClick = onAddLinkedNew,
                        modifier = Modifier.testTag("progress_long_press_add_linked_btn")
                    )
                    if (hasExistingUnlinked) {
                        LongPressActionPill(
                            icon = Icons.Filled.Link,
                            label = tr("기존 $oppositeLabel 연결", "Link Existing $oppositeLabel"),
                            onClick = onLinkExisting
                        )
                    }
                }
                LongPressActionPill(
                    icon = Icons.Filled.History,
                    label = tr("학습 기록 추가", "Add Study Log"),
                    onClick = onAddLog
                )
                LongPressActionPill(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    label = tr("상세 보기", "View Details"),
                    onClick = onOpenDetail
                )
                LongPressActionPill(
                    icon = Icons.Filled.Delete,
                    label = tr("삭제", "Delete"),
                    isDestructive = true,
                    onClick = onDelete,
                    modifier = Modifier.testTag("progress_long_press_delete_btn")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shape = CircleShape) {
                Text(tr("닫기", "Close"))
            }
        }
    )
}

@Composable
private fun LongPressActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val tint = if (isDestructive) colorScheme.error else colorScheme.onSurface
    val containerColor = if (isDestructive) {
        colorScheme.errorContainer.copy(alpha = 0.4f)
    } else {
        colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tint
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressStatusOverviewSection(
    materials: List<LearningMaterialItem>,
    userSubjectsById: Map<String, UserSubjectEntity>,
    typeFilter: MaterialType?,
    allDisplayMode: ProgressAllDisplayMode,
    primaryFirstType: MaterialType,
    onSelectTypeFilter: (MaterialType?) -> Unit,
    onGoToAddCourse: () -> Unit,
    onOpenDetail: (LearningMaterialItem) -> Unit,
    onLongPressItem: (LearningMaterialItem) -> Unit,
    onQuickIncrement: (LearningMaterialItem) -> Unit,
    onQuickIncrementProblem: (LearningMaterialItem) -> Unit,
    onQuickIncrementSeason: (LearningMaterialItem, String) -> Unit,
    onOpenAddLog: (LearningMaterialItem) -> Unit,
    isKo: Boolean,
    cardShape: Shape
) {
    val colorScheme = MaterialTheme.colorScheme
    val filtered = remember(materials, typeFilter) {
        if (typeFilter == null) materials else materials.filter { it.materialType == typeFilter }
    }

    val totalCount = materials.size
    val avgPercent = if (materials.isEmpty()) 0 else materials.map { it.headlineProgressPercent }.average().toInt()
    val completedCount = materials.count { it.isCompleted }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsClothCard(
            id = "progress_summary_stats_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryMetricItem(label = tr("전체 자료", "Total"), value = "$totalCount")
                SummaryMetricItem(label = tr("평균 진도율", "Average"), value = "$avgPercent%")
                SummaryMetricItem(label = tr("완강·완독", "Completed"), value = "$completedCount")
            }
        }

        if (materials.isEmpty()) {
            SettingsClothCard(
                id = "progress_empty_state_card",
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("progress_empty_state_card"),
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.98f,
                verticalArrangement = Arrangement.Top
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.School,
                        contentDescription = null,
                        tint = colorScheme.primary.copy(alpha = 0.72f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = tr("등록된 강좌나 교재가 없습니다.", "No courses or textbooks registered yet."),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onGoToAddCourse,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("progress_empty_add_cta_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("강좌/교재 추가하기", "Add Course/Book"))
                    }
                }
            }
            return
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClothPillChip(
                id = "progress_filter_all",
                text = tr("전체 · ${materials.size}", "All · ${materials.size}"),
                selected = typeFilter == null,
                onClick = { onSelectTypeFilter(null) },
                showCheckIcon = false,
                modifier = Modifier.testTag("progress_filter_all")
            )
            MaterialType.entries.forEach { type ->
                val count = materials.count { it.materialType == type }
                if (type != MaterialType.SELF_STUDY || count > 0) {
                    ClothPillChip(
                        id = "progress_filter_${type.name}",
                        text = "${if (isKo) type.titleKo else type.titleEn} · $count",
                        selected = typeFilter == type,
                        onClick = { onSelectTypeFilter(if (typeFilter == type) null else type) },
                        showCheckIcon = false,
                        modifier = Modifier.testTag("progress_filter_${type.name.lowercase()}")
                    )
                }
            }
        }

        if (typeFilter == null && allDisplayMode != ProgressAllDisplayMode.COMBINED) {
            val firstType = if (primaryFirstType == MaterialType.SELF_STUDY) MaterialType.COURSE else primaryFirstType
            val secondType = firstType.opposite
            val firstItems = remember(materials, firstType) { materials.filter { it.materialType == firstType } }
            val secondItems = remember(materials, secondType) { materials.filter { it.materialType == secondType } }
            val selfStudyItems = remember(materials) { materials.filter { it.materialType == MaterialType.SELF_STUDY } }

            if (allDisplayMode == ProgressAllDisplayMode.VERTICAL_SPLIT) {
                SplitGroupSection(
                    type = firstType,
                    items = firstItems,
                    userSubjectsById = userSubjectsById,
                    isKo = isKo,
                    cardShape = cardShape,
                    onOpenDetail = onOpenDetail,
                    onLongPressItem = onLongPressItem,
                    onQuickIncrement = onQuickIncrement,
                    onQuickIncrementProblem = onQuickIncrementProblem,
                    onQuickIncrementSeason = onQuickIncrementSeason,
                    onOpenAddLog = onOpenAddLog
                )
                SplitGroupSection(
                    type = secondType,
                    items = secondItems,
                    userSubjectsById = userSubjectsById,
                    isKo = isKo,
                    cardShape = cardShape,
                    onOpenDetail = onOpenDetail,
                    onLongPressItem = onLongPressItem,
                    onQuickIncrement = onQuickIncrement,
                    onQuickIncrementProblem = onQuickIncrementProblem,
                    onQuickIncrementSeason = onQuickIncrementSeason,
                    onOpenAddLog = onOpenAddLog
                )
            } else {
                // SIDE_BY_SIDE: 좌우 병렬 배치 (연계된 강좌와 교재는 동일 행 양 옆에 정렬)
                val pairedRows = remember(materials, firstType) {
                    buildSideBySidePairedRows(materials, firstType)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress_side_by_side_row"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SectionTitlePill(
                                type = firstType,
                                count = firstItems.size,
                                isKo = isKo
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SectionTitlePill(
                                type = secondType,
                                count = secondItems.size,
                                isKo = isKo
                            )
                        }
                    }

                    if (firstItems.isEmpty() || secondItems.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (firstItems.isEmpty()) {
                                    EmptyColumnPlaceholder(type = firstType, isKo = isKo)
                                } else {
                                    firstItems.forEach { item ->
                                        LearningMaterialCard(
                                            item = item,
                                            userSubjectsById = userSubjectsById,
                                            isKo = isKo,
                                            cardShape = cardShape,
                                            isCompact = true,
                                            onClick = { onOpenDetail(item) },
                                            onLongClick = { onLongPressItem(item) },
                                            onQuickIncrement = { onQuickIncrement(item) },
                                            onQuickIncrementProblem = { onQuickIncrementProblem(item) },
                                            onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(item, seasonId) },
                                            onOpenAddLog = { onOpenAddLog(item) }
                                        )
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (secondItems.isEmpty()) {
                                    EmptyColumnPlaceholder(type = secondType, isKo = isKo)
                                } else {
                                    secondItems.forEach { item ->
                                        LearningMaterialCard(
                                            item = item,
                                            userSubjectsById = userSubjectsById,
                                            isKo = isKo,
                                            cardShape = cardShape,
                                            isCompact = true,
                                            onClick = { onOpenDetail(item) },
                                            onLongClick = { onLongPressItem(item) },
                                            onQuickIncrement = { onQuickIncrement(item) },
                                            onQuickIncrementProblem = { onQuickIncrementProblem(item) },
                                            onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(item, seasonId) },
                                            onOpenAddLog = { onOpenAddLog(item) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        pairedRows.forEachIndexed { rowIdx, pairRow ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("progress_side_by_side_pair_$rowIdx"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                val leftItem = pairRow.left
                                val rightItem = pairRow.right
                                if (leftItem != null) {
                                    LearningMaterialCard(
                                        item = leftItem,
                                        userSubjectsById = userSubjectsById,
                                        isKo = isKo,
                                        cardShape = cardShape,
                                        isCompact = true,
                                        onClick = { onOpenDetail(leftItem) },
                                        onLongClick = { onLongPressItem(leftItem) },
                                        onQuickIncrement = { onQuickIncrement(leftItem) },
                                        onQuickIncrementProblem = { onQuickIncrementProblem(leftItem) },
                                        onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(leftItem, seasonId) },
                                        onOpenAddLog = { onOpenAddLog(leftItem) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }

                                if (rightItem != null) {
                                    LearningMaterialCard(
                                        item = rightItem,
                                        userSubjectsById = userSubjectsById,
                                        isKo = isKo,
                                        cardShape = cardShape,
                                        isCompact = true,
                                        onClick = { onOpenDetail(rightItem) },
                                        onLongClick = { onLongPressItem(rightItem) },
                                        onQuickIncrement = { onQuickIncrement(rightItem) },
                                        onQuickIncrementProblem = { onQuickIncrementProblem(rightItem) },
                                        onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(rightItem, seasonId) },
                                        onOpenAddLog = { onOpenAddLog(rightItem) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            if (selfStudyItems.isNotEmpty()) {
                SplitGroupSection(
                    type = MaterialType.SELF_STUDY,
                    items = selfStudyItems,
                    userSubjectsById = userSubjectsById,
                    isKo = isKo,
                    cardShape = cardShape,
                    onOpenDetail = onOpenDetail,
                    onLongPressItem = onLongPressItem,
                    onQuickIncrement = onQuickIncrement,
                    onQuickIncrementProblem = onQuickIncrementProblem,
                    onQuickIncrementSeason = onQuickIncrementSeason,
                    onOpenAddLog = onOpenAddLog
                )
            }
        } else if (filtered.isEmpty()) {
            SettingsClothCard(
                id = "progress_filtered_empty_card",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.98f,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("해당 유형의 자료가 없습니다.", "No items match this filter."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            filtered.forEach { item ->
                LearningMaterialCard(
                    item = item,
                    userSubjectsById = userSubjectsById,
                    isKo = isKo,
                    cardShape = cardShape,
                    isCompact = false,
                    onClick = { onOpenDetail(item) },
                    onLongClick = { onLongPressItem(item) },
                    onQuickIncrement = { onQuickIncrement(item) },
                    onQuickIncrementProblem = { onQuickIncrementProblem(item) },
                    onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(item, seasonId) },
                    onOpenAddLog = { onOpenAddLog(item) }
                )
            }
        }
    }
}

@Composable
private fun SplitGroupSection(
    type: MaterialType,
    items: List<LearningMaterialItem>,
    userSubjectsById: Map<String, UserSubjectEntity>,
    isKo: Boolean,
    cardShape: Shape,
    onOpenDetail: (LearningMaterialItem) -> Unit,
    onLongPressItem: (LearningMaterialItem) -> Unit,
    onQuickIncrement: (LearningMaterialItem) -> Unit,
    onQuickIncrementProblem: (LearningMaterialItem) -> Unit,
    onQuickIncrementSeason: (LearningMaterialItem, String) -> Unit,
    onOpenAddLog: (LearningMaterialItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitlePill(type = type, count = items.size, isKo = isKo)
        if (items.isEmpty()) {
            EmptyColumnPlaceholder(type = type, isKo = isKo)
        } else {
            items.forEach { item ->
                LearningMaterialCard(
                    item = item,
                    userSubjectsById = userSubjectsById,
                    isKo = isKo,
                    cardShape = cardShape,
                    isCompact = false,
                    onClick = { onOpenDetail(item) },
                    onLongClick = { onLongPressItem(item) },
                    onQuickIncrement = { onQuickIncrement(item) },
                    onQuickIncrementProblem = { onQuickIncrementProblem(item) },
                    onQuickIncrementSeason = { seasonId -> onQuickIncrementSeason(item, seasonId) },
                    onOpenAddLog = { onOpenAddLog(item) }
                )
            }
        }
    }
}

@Composable
private fun SectionTitlePill(
    type: MaterialType,
    count: Int,
    isKo: Boolean
) {
    val label = if (isKo) type.titleKo else type.titleEn
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = CircleShape,
        color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = when (type) {
                    MaterialType.COURSE -> Icons.Filled.PlayCircleOutline
                    MaterialType.BOOK -> Icons.AutoMirrored.Filled.MenuBook
                    MaterialType.SELF_STUDY -> Icons.Filled.EditNote
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "$label · $count",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyColumnPlaceholder(
    type: MaterialType,
    isKo: Boolean
) {
    val label = if (isKo) type.titleKo else type.titleEn
    SettingsClothCard(
        id = "progress_empty_col_${type.name}",
        shape = RoundedCornerShape(28.dp),
        clothShape = ClothLiftShape.RoundedRect(28.dp),
        lift = 0.98f,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 22.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("등록된 ${label}가 없습니다.", "No $label yet."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SummaryMetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningMaterialCard(
    item: LearningMaterialItem,
    userSubjectsById: Map<String, UserSubjectEntity>,
    isKo: Boolean,
    cardShape: Shape,
    isCompact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickIncrement: () -> Unit,
    onQuickIncrementProblem: () -> Unit,
    onQuickIncrementSeason: (String) -> Unit,
    onOpenAddLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val typeLabel = if (isKo) item.materialType.titleKo else item.materialType.titleEn
    val unitLabel = if (isKo) item.materialType.unitKo else item.materialType.unitEn
    val metaText = listOf(item.institution, item.instructor).filter { it.isNotBlank() }.joinToString(" · ")
    val subjectSummary = remember(item, userSubjectsById, isKo) {
        item.selectedSubjectIds.map { subjId ->
            val info = resolveSubjectDisplayInfo(subjId, userSubjectsById, isKo)
            val chCount = item.selectedChapterIdsBySubject[subjId]?.size ?: 0
            val suffix = if (chCount > 0) {
                if (isKo) " ${chCount}단원" else " $chCount"
            } else {
                ""
            }
            "${info.title}$suffix"
        }.joinToString(", ")
    }
    val seriesCfg = item.seriesConfig
    val seriesUnitLabel = seriesCfg?.quickButtonUnitLabel(isKo, item.materialType)
        ?: if (item.materialType == MaterialType.COURSE) tr("강", "Lec") else tr("회차", "Unit")
    val quickTargets = item.effectiveQuickActionTargets
    val progressVisibility = item.resolveCardProgressVisibility()

    SettingsClothCard(
        id = "progress_material_card_${item.id}",
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("progress_item_card_${item.id}"),
        shape = if (isCompact) RoundedCornerShape(28.dp) else cardShape,
        clothShape = ClothLiftShape.RoundedRect(if (isCompact) 28.dp else 40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (isCompact) 14.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when (item.materialType) {
                                    MaterialType.COURSE -> Icons.Filled.PlayCircleOutline
                                    MaterialType.BOOK -> Icons.AutoMirrored.Filled.MenuBook
                                    MaterialType.SELF_STUDY -> Icons.Filled.EditNote
                                },
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.primary
                            )
                        }
                    }

                    if (item.hasSeriesConfigured && seriesCfg != null) {
                        val activeSeasonName = seriesCfg.currentActiveSeason()?.name?.trim().orEmpty()
                        val totalText = if (seriesCfg.totalUnitsCount > 0) {
                            seriesCfg.formatTotalCountText(
                                isKo = isKo,
                                materialType = item.materialType
                            )
                        } else {
                            ""
                        }
                        val seriesBadge = buildList {
                            if (seriesCfg.activeSeasons.size > 1) {
                                add(
                                    if (activeSeasonName.isNotEmpty()) {
                                        tr(
                                            "시즌 ${seriesCfg.activeSeasons.size} ($activeSeasonName)",
                                            "${seriesCfg.activeSeasons.size}S ($activeSeasonName)"
                                        )
                                    } else {
                                        tr(
                                            "시즌 ${seriesCfg.activeSeasons.size}",
                                            "${seriesCfg.activeSeasons.size}S"
                                        )
                                    }
                                )
                            } else if (activeSeasonName.isNotEmpty()) {
                                add(activeSeasonName)
                            }
                            if (totalText.isNotEmpty()) {
                                add(totalText)
                            }
                        }.joinToString(" · ")
                        if (seriesBadge.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Layers,
                                        contentDescription = null,
                                        tint = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = seriesBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onTertiaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (item.linkedMaterialIds.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (isCompact) 7.dp else 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Link,
                                    contentDescription = if (isCompact) tr("연계 자료", "Linked") else null,
                                    tint = colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(12.dp)
                                )
                                if (!isCompact) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = tr("연계 ${item.linkedMaterialIds.size}", "Linked ${item.linkedMaterialIds.size}"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }

                    if (item.isCompleted) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = tr("완료", "Completed"),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${progressVisibility.headlinePercent}%",
                    style = (if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium)
                        .copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.primary
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = (if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium)
                        .copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaText.isNotBlank()) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (subjectSummary.isNotBlank()) {
                    Text(
                        text = subjectSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.primary,
                        maxLines = if (isCompact) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isCompact && (item.presetKinds.isNotEmpty() || item.customKind.isNotBlank())) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val isDarkCard = colorScheme.background.luminance() < 0.5f
                    item.presetKinds.forEach { preset ->
                        Surface(
                            shape = CircleShape,
                            color = if (isDarkCard) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f)
                        ) {
                            Text(
                                text = preset.localizedTitle(item.materialType, isKo),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (item.customKind.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = item.customKind,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            val activeSeasons = seriesCfg?.activeSeasons.orEmpty()
            val isProblemUnitSeries = item.isProblemTrackingHandledBySeasons || (
                item.materialType == MaterialType.BOOK &&
                    progressVisibility.showSeries &&
                    seriesCfg != null && (
                        com.example.data.model.progress.MaterialKindPreset.N_JE in item.presetKinds ||
                            seriesCfg.unitPreset == EpisodeUnitPreset.PROBLEM ||
                            seriesCfg.resolvedUnitSuffix(isKo = true, materialType = item.materialType) == "문제"
                        )
                )
            val showGeneralProblem = progressVisibility.showProblem && !isProblemUnitSeries
            val showSeasonSection = progressVisibility.showSeries && seriesCfg != null && activeSeasons.isNotEmpty()
            val bottomQuickTargets = quickTargets.filter { target ->
                when (target) {
                    QuickProgressTarget.EPISODE -> false
                    QuickProgressTarget.PROBLEM -> !item.isBookSeasonOnlyProgress && !isProblemUnitSeries
                    QuickProgressTarget.MAIN -> !item.isBookSeasonOnlyProgress
                }
            }

            if (progressVisibility.showMain || showGeneralProblem || showSeasonSection) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (progressVisibility.showMain) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { item.progressPercent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isCompact) 6.dp else 7.dp)
                                    .clip(CircleShape)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${item.safeCompletedCount} / ${item.safeTotalCount} $unitLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${item.progressPercent}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.primary
                                )
                            }
                        }
                    }

                    if (showGeneralProblem) {
                        if (item.hasProblemProgress) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = { item.problemProgressPercent / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isCompact) 6.dp else 7.dp)
                                        .clip(CircleShape)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${tr("문제", "Q")} ${item.safeProblemCompletedCount} / ${item.safeProblemTotalCount}${tr("문제", "Q")}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${item.problemProgressPercent}%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        } else if (item.safeProblemCompletedCount > 0) {
                            Text(
                                text = "${tr("완료 문제", "Solved")} ${item.safeProblemCompletedCount}${tr("문제", "Q")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.primary
                            )
                        }
                    }

                    if (showSeasonSection && seriesCfg != null) {
                        val isDarkCard = colorScheme.background.luminance() < 0.5f
                        val seasonBlockColor = if (isDarkCard) {
                            Color.White.copy(alpha = 0.05f)
                        } else {
                            Color.Black.copy(alpha = 0.035f)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp)) {
                            activeSeasons.forEach { season ->
                                val seasonName = season.name
                                val seasonRatio = if (season.hasTotalUnits) {
                                    seriesCfg.formatProgressRatio(
                                        completed = season.completedCount,
                                        total = season.safeTotalUnits,
                                        isKo = isKo,
                                        materialType = item.materialType
                                    )
                                } else {
                                    ""
                                }
                                Surface(
                                    shape = RoundedCornerShape(if (isCompact) 16.dp else 20.dp),
                                    color = seasonBlockColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("progress_card_season_block_${item.id}_${season.id}")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                horizontal = if (isCompact) 10.dp else 12.dp,
                                                vertical = if (isCompact) 8.dp else 10.dp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = seasonName,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (season.hasTotalUnits) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "${season.progressPercent}%",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colorScheme.primary
                                                )
                                            }
                                        }
                                        if (season.hasTotalUnits) {
                                            LinearProgressIndicator(
                                                progress = { season.progressPercent / 100f },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(if (isCompact) 6.dp else 7.dp)
                                                    .clip(CircleShape)
                                                    .testTag("progress_card_season_bar_${item.id}_${season.id}")
                                            )
                                            if (isCompact) {
                                                Text(
                                                    text = seasonRatio,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (QuickProgressTarget.EPISODE in quickTargets) {
                                                    Button(
                                                        onClick = { onQuickIncrementSeason(season.id) },
                                                        enabled = season.completedCount < season.safeTotalUnits,
                                                        shape = CircleShape,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 48.dp)
                                                            .testTag("progress_card_plus_season_${item.id}_${season.id}")
                                                    ) {
                                                        Text("+1 $seriesUnitLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = seasonRatio,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                    if (QuickProgressTarget.EPISODE in quickTargets) {
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Button(
                                                            onClick = { onQuickIncrementSeason(season.id) },
                                                            enabled = season.completedCount < season.safeTotalUnits,
                                                            shape = CircleShape,
                                                            modifier = Modifier
                                                                .heightIn(min = 48.dp)
                                                                .testTag("progress_card_plus_season_${item.id}_${season.id}")
                                                        ) {
                                                            Text("+1 $seriesUnitLabel", maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isCompact) {
                if (bottomQuickTargets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bottomQuickTargets.forEach { target ->
                            when (target) {
                                QuickProgressTarget.MAIN -> Button(
                                    onClick = onQuickIncrement,
                                    enabled = item.safeCompletedCount < item.safeTotalCount,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("progress_card_plus_btn_${item.id}")
                                ) {
                                    Text("+1 $unitLabel", maxLines = 1)
                                }
                                QuickProgressTarget.PROBLEM -> Button(
                                    onClick = onQuickIncrementProblem,
                                    enabled = !item.hasProblemProgress ||
                                        item.safeProblemCompletedCount < item.safeProblemTotalCount,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("progress_card_plus_problem_btn_${item.id}")
                                ) {
                                    Text(tr("+1 문제", "+1 Q"), maxLines = 1)
                                }
                                QuickProgressTarget.EPISODE -> Unit
                            }
                        }
                    }
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenAddLog,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("progress_card_log_btn_${item.id}")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("기록 추가", "Add Log"), maxLines = 1)
                    }

                    bottomQuickTargets.forEach { target ->
                        when (target) {
                            QuickProgressTarget.MAIN -> Button(
                                onClick = onQuickIncrement,
                                enabled = item.safeCompletedCount < item.safeTotalCount,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("progress_card_plus_btn_${item.id}")
                            ) {
                                Text("+1 $unitLabel", maxLines = 1)
                            }
                            QuickProgressTarget.PROBLEM -> Button(
                                onClick = onQuickIncrementProblem,
                                enabled = !item.hasProblemProgress ||
                                    item.safeProblemCompletedCount < item.safeProblemTotalCount,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("progress_card_plus_problem_btn_${item.id}")
                            ) {
                                Text(tr("+1 문제", "+1 Q"), maxLines = 1)
                            }
                            QuickProgressTarget.EPISODE -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMaterialStudyLogDialog(
    material: LearningMaterialItem,
    isKo: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (amount: Int, durationMinutes: Int, content: String, memo: String, applyToProgress: Boolean) -> Unit
) {
    val unitLabel = if (material.isBookSeasonOnlyProgress || (!material.hasMainCountProgress && material.hasSeriesProgress)) {
        material.seriesConfig?.quickButtonUnitLabel(isKo, material.materialType)
            ?: if (material.materialType == MaterialType.COURSE) {
                if (isKo) "강" else "Lec"
            } else {
                if (isKo) "회차" else "Unit"
            }
    } else {
        if (isKo) material.materialType.unitKo else material.materialType.unitEn
    }
    var amountInput by remember { mutableStateOf("1") }
    var durationInput by remember { mutableStateOf("50") }
    var contentInput by remember { mutableStateOf("") }
    var memoInput by remember { mutableStateOf("") }
    var applyToProgress by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("학습 기록 추가", "Add Study Log")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = material.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClothPillTextField(
                        id = "progress_log_amount_field",
                        value = amountInput,
                        onValueChange = { raw -> amountInput = raw.filter { it.isDigit() } },
                        label = tr("학습 분량", "Amount"),
                        suffixLabel = unitLabel,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                    ClothPillTextField(
                        id = "progress_log_duration_field",
                        value = durationInput,
                        onValueChange = { raw -> durationInput = raw.filter { it.isDigit() } },
                        label = tr("학습 시간", "Time"),
                        suffixLabel = tr("분", "m"),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                }
                ClothPillTextField(
                    id = "progress_log_content_field",
                    value = contentInput,
                    onValueChange = { contentInput = it },
                    label = tr("학습 내용", "Study Content")
                )
                ClothPillTextField(
                    id = "progress_log_memo_field",
                    value = memoInput,
                    onValueChange = { memoInput = it },
                    label = tr("메모", "Memo")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("현재 진도에 반영", "Apply to progress"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = applyToProgress,
                        onCheckedChange = { applyToProgress = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountInput.toIntOrNull() ?: 0
                    val minutes = durationInput.toIntOrNull() ?: 0
                    onConfirm(amount, minutes, contentInput, memoInput, applyToProgress)
                },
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
