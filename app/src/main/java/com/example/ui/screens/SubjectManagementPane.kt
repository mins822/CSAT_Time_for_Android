package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.subject.CurriculumVersionId
import com.example.data.model.subject.ExtendedCurriculumCatalog
import com.example.data.model.subject.ImportableProgressSubjectCandidate
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectManagementSummary
import com.example.data.model.subject.SubjectStatistics
import com.example.data.model.subject.SubjectStudyStatus
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.computeOverallSubjectSummary
import com.example.data.model.subject.computeSubjectStatisticsFor
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.ClothTier
import com.example.ui.theme.GlassTokens
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticRippleIndication
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SubjectAddMode(val titleKo: String, val titleEn: String) {
    CURRICULUM("교육과정 선택", "Curriculum"),
    IMPORT_PROGRESS("진도 관리에서 가져오기", "Import from Progress"),
    CUSTOM("직접 추가", "Custom Subject")
}

/**
 * 학습 관리 > 과목 관리(SUBJECT_MANAGEMENT) 메인 화면:
 * - 탭 0: 과목 현황 (전체 과목 요약, 진도 관리 과목 가져오기 배너, 과목 목록 및 순서 관리)
 * - 탭 1: 과목 추가 (2015/2022 개정 교육과정 선택, 진도 관리 과목 가져오기, 사용자 정의 과목 직접 추가)
 * - 과목 클릭 시 인라인 SubjectDetailPane으로 전환
 */
@Composable
internal fun SubjectManagementPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    initialSubjectId: String? = null,
    onConsumedInitialSubjectId: () -> Unit = {},
    onOpenProgressMaterial: (materialId: String) -> Unit,
    onOpenProgressManagement: () -> Unit,
    onRequestScrollToTop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val scope = rememberCoroutineScope()
    val repository = remember { SubjectManagementRepository.getInstance(context) }

    val allSubjects by repository.allSubjects.collectAsState(initial = emptyList())
    val allChapters by repository.allChapters.collectAsState(initial = emptyList())
    val allGoals by repository.allGoals.collectAsState(initial = emptyList())
    val allRelations by repository.allRelations.collectAsState(initial = emptyList())
    val allChapterProgress by repository.allChapterProgress.collectAsState(initial = emptyList())
    val allLearningRecords by repository.allLearningRecords.collectAsState(initial = emptyList())
    val materials by repository.materials.collectAsState()

    var activeTabMode by rememberSaveable { mutableIntStateOf(0) }
    var addMode by rememberSaveable { mutableStateOf(SubjectAddMode.CURRICULUM) }
    var showInactiveSubjects by rememberSaveable { mutableStateOf(false) }
    var detailSubjectId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        repository.ensureDefault2015CsatSubjects()
    }

    LaunchedEffect(initialSubjectId) {
        if (!initialSubjectId.isNullOrBlank()) {
            detailSubjectId = initialSubjectId
            onConsumedInitialSubjectId()
        }
    }

    LaunchedEffect(detailSubjectId) {
        onRequestScrollToTop()
    }

    val materialsById = remember(materials) { materials.associateBy { it.id } }
    val detailSubject = remember(allSubjects, detailSubjectId) {
        detailSubjectId?.let { id -> allSubjects.firstOrNull { it.id == id } }
    }
    val importableCandidates = remember(allSubjects, materials) {
        SubjectManagementRepository.findImportableSubjectsFromProgress(allSubjects, materials)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LearningDataReadinessBanner(
            cardShape = cardShape,
            modifier = Modifier.padding(horizontal = contentHorizontalPadding)
        )
        AnimatedContent(
            targetState = detailSubject,
            transitionSpec = {
                (fadeIn(tween(180)) togetherWith fadeOut(tween(130)))
                    .using(SizeTransform(clip = false))
            },
            label = "subjectDetailPaneTransition",
            modifier = Modifier.fillMaxWidth()
        ) { activeSubject ->
        if (activeSubject != null) {
            SubjectDetailPane(
                subject = activeSubject,
                allChapters = allChapters,
                allGoals = allGoals,
                allRelations = allRelations,
                allChapterProgress = allChapterProgress,
                allLearningRecords = allLearningRecords,
                materialsById = materialsById,
                repository = repository,
                cardShape = cardShape,
                onBack = { detailSubjectId = null },
                onDeletedPermanently = { detailSubjectId = null },
                onOpenProgressMaterial = onOpenProgressMaterial,
                onOpenProgressManagement = onOpenProgressManagement,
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
                    id = "subject_mgmt_tab_switcher_card",
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.98f
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp)
                    ) {
                        val tabGap = 6.dp
                        val tabWidth = ((maxWidth - tabGap).coerceAtLeast(80.dp)) / 2f
                        val indicatorOffset by animateDpAsState(
                            targetValue = if (activeTabMode == 0) 0.dp else tabWidth + tabGap,
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "subjectTabIndicatorOffset"
                        )
                        val tab0Tint by animateColorAsState(
                            targetValue = if (activeTabMode == 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "subjectTab0Tint"
                        )
                        val tab1Tint by animateColorAsState(
                            targetValue = if (activeTabMode == 1) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "subjectTab1Tint"
                        )

                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffset)
                                .width(tabWidth)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(selectedTabBg)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(tabGap)
                        ) {
                            val tab0Interaction = remember { MutableInteractionSource() }
                            val tab1Interaction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = tab0Interaction,
                                        indication = null,
                                        onClick = { activeTabMode = 0 }
                                    )
                                    .indication(tab0Interaction, ViscoelasticRippleIndication)
                                    .testTag("subject_tab_overview_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.LibraryBooks,
                                        contentDescription = null,
                                        tint = tab0Tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tr("과목 현황", "Subjects"),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (activeTabMode == 0) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = tab0Tint,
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
                                    .clickable(
                                        interactionSource = tab1Interaction,
                                        indication = null,
                                        onClick = { activeTabMode = 1 }
                                    )
                                    .indication(tab1Interaction, ViscoelasticRippleIndication)
                                    .testTag("subject_tab_add_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddCircleOutline,
                                        contentDescription = null,
                                        tint = tab1Tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tr("과목 추가", "Add Subject"),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (activeTabMode == 1) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = tab1Tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = activeTabMode,
                    transitionSpec = {
                        val movingForward = targetState > initialState
                        val enter = slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            initialOffsetX = { fullWidth -> if (movingForward) fullWidth / 10 else -fullWidth / 10 }
                        ) + fadeIn(tween(180))
                        val exit = slideOutHorizontally(
                            animationSpec = tween(140),
                            targetOffsetX = { fullWidth -> if (movingForward) -fullWidth / 10 else fullWidth / 10 }
                        ) + fadeOut(tween(130))
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "subjectTabContentTransition",
                    modifier = Modifier.fillMaxWidth()
                ) { tabMode ->
                if (tabMode == 0) {
                    SubjectOverviewSection(
                        allSubjects = allSubjects,
                        allChapters = allChapters,
                        allChapterProgress = allChapterProgress,
                        allRelations = allRelations,
                        allLearningRecords = allLearningRecords,
                        materialsById = materialsById,
                        importableCandidates = importableCandidates,
                        showInactive = showInactiveSubjects,
                        onToggleShowInactive = { showInactiveSubjects = it },
                        onOpenSubjectDetail = { detailSubjectId = it.id },
                        onMoveSubject = { subjectId, moveUp ->
                            scope.launch {
                                repository.moveSubjectOrder(subjectId, moveUp)
                            }
                        },
                        onGoToAddTab = { mode ->
                            addMode = mode
                            activeTabMode = 1
                        },
                        onQuickImportAll = {
                            scope.launch {
                                val imported = repository.importSubjectsFromProgress(
                                    importableCandidates.map { it.subjectId }
                                )
                                Toast.makeText(
                                    context,
                                    context.tr(
                                        "진도 관리에서 과목 ${imported.size}개를 가져왔습니다.",
                                        "Imported ${imported.size} subjects from Progress."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        isKo = isKo,
                        cardShape = cardShape
                    )
                } else {
                    SubjectAddSection(
                        addMode = addMode,
                        onSelectAddMode = { addMode = it },
                        existingSubjects = allSubjects,
                        importableCandidates = importableCandidates,
                        onAddFromCurriculum = { version, subjectId ->
                            scope.launch {
                                val added = repository.addSubjectFromCurriculum(version, subjectId)
                                if (added != null) {
                                    Toast.makeText(
                                        context,
                                        context.tr(
                                            "'${added.effectiveName}' 과목이 추가되었습니다.",
                                            "Added subject '${added.effectiveName}'."
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        onImportSelected = { ids ->
                            scope.launch {
                                val imported = repository.importSubjectsFromProgress(ids)
                                Toast.makeText(
                                    context,
                                    context.tr(
                                        "과목 ${imported.size}개를 가져왔습니다.",
                                        "Imported ${imported.size} subjects."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (imported.isNotEmpty()) {
                                    activeTabMode = 0
                                }
                            }
                        },
                        onAddCustomSubject = { area, name, alias, chapters ->
                            scope.launch {
                                val added = repository.addCustomSubject(
                                    area = area,
                                    name = name,
                                    displayName = alias,
                                    initialChapterNames = chapters
                                )
                                Toast.makeText(
                                    context,
                                    context.tr(
                                        "'${added.effectiveName}' 과목이 등록되었습니다.",
                                        "Registered '${added.effectiveName}'."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                activeTabMode = 0
                            }
                        },
                        onOpenProgressManagement = onOpenProgressManagement,
                        isKo = isKo,
                        cardShape = cardShape
                    )
                }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectOverviewSection(
    allSubjects: List<UserSubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    allChapterProgress: List<SubjectChapterProgressEntity>,
    allRelations: List<LearningMaterialRelationEntity>,
    allLearningRecords: List<LearningRecordEntity>,
    materialsById: Map<String, LearningMaterialItem>,
    importableCandidates: List<ImportableProgressSubjectCandidate>,
    showInactive: Boolean,
    onToggleShowInactive: (Boolean) -> Unit,
    onOpenSubjectDetail: (UserSubjectEntity) -> Unit,
    onMoveSubject: (subjectId: String, moveUp: Boolean) -> Unit,
    onGoToAddTab: (SubjectAddMode) -> Unit,
    onQuickImportAll: () -> Unit,
    isKo: Boolean,
    cardShape: Shape
) {
    val colorScheme = MaterialTheme.colorScheme
    val summary = remember(allSubjects, allRelations, materialsById, allLearningRecords) {
        computeOverallSubjectSummary(
            subjects = allSubjects,
            relations = allRelations,
            materialsById = materialsById,
            records = allLearningRecords
        )
    }
    val studiedSubjectCount = remember(materialsById, allRelations) {
        val fromMaterials = materialsById.values
            .flatMap { it.selectedSubjectIds }
            .filter { it.isNotBlank() }
        val fromRelations = allRelations
            .asSequence()
            .filter { it.materialId in materialsById && it.subjectId.isNotBlank() }
            .map { it.subjectId }
        (fromMaterials + fromRelations).toSet().size
    }
    val visibleSubjects = remember(allSubjects, showInactive) {
        if (showInactive) allSubjects else allSubjects.filter { it.isActive }
    }
    val inactiveCount = remember(allSubjects) { allSubjects.count { !it.isActive } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. 전체 과목 요약 카드 (학습 과목 / 누적 시간 2분할)
        SubjectOverallSummaryCard(
            summary = summary,
            studiedSubjectCount = studiedSubjectCount,
            materialsById = materialsById,
            isKo = isKo,
            cardShape = cardShape
        )

        // 2. 진도 관리 연동 과목 가져오기 배너 (가져올 후보가 있을 때)
        if (importableCandidates.isNotEmpty()) {
            SettingsClothCard(
                id = "subject_import_banner_card",
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subject_import_banner_card"),
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.98f,
                verticalArrangement = Arrangement.Top
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = tr(
                                "진도 관리에 연결된 과목 ${importableCandidates.size}개를 가져올 수 있습니다.",
                                "${importableCandidates.size} subjects from Progress Management can be imported."
                            ),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                    }
                    val previewNames = importableCandidates.take(4).joinToString(", ") {
                        if (isKo) it.titleKo else it.titleEn
                    }
                    Text(
                        text = previewNames + if (importableCandidates.size > 4) " ..." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onQuickImportAll,
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("subject_quick_import_all_btn")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("전체 가져오기", "Import All"))
                        }
                        OutlinedButton(
                            onClick = { onGoToAddTab(SubjectAddMode.IMPORT_PROGRESS) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("subject_choose_import_btn")
                        ) {
                            Text(tr("선택해서 가져오기", "Choose to Import"))
                        }
                    }
                }
            }
        }

        // 3. 등록된 과목이 없을 때 Empty State
        if (allSubjects.isEmpty()) {
            SettingsClothCard(
                id = "subject_empty_state_card",
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subject_empty_state_card"),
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
                        imageVector = Icons.AutoMirrored.Filled.LibraryBooks,
                        contentDescription = null,
                        tint = colorScheme.primary.copy(alpha = 0.72f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = tr("등록된 과목이 없습니다.", "No subjects registered yet."),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = tr(
                            "교육과정에서 과목을 선택하거나 직접 추가하고, 진도 관리와 연결해 학습 현황을 한눈에 관리할 수 있습니다.",
                            "Select from the curriculum, create custom subjects, or import from Progress Management."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { onGoToAddTab(SubjectAddMode.CURRICULUM) },
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subject_empty_add_cta_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("과목 추가하기", "Add Subject"))
                    }
                }
            }
            return
        }

        // 4. 활성/비활성 필터 칩
        if (inactiveCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClothPillChip(
                    id = "subject_filter_active",
                    text = tr("활성 과목 · ${allSubjects.size - inactiveCount}", "Active · ${allSubjects.size - inactiveCount}"),
                    selected = !showInactive,
                    onClick = { onToggleShowInactive(false) },
                    showCheckIcon = false,
                    modifier = Modifier.testTag("subject_filter_active")
                )
                ClothPillChip(
                    id = "subject_filter_all",
                    text = tr("전체(비활성 포함) · ${allSubjects.size}", "All · ${allSubjects.size}"),
                    selected = showInactive,
                    onClick = { onToggleShowInactive(true) },
                    showCheckIcon = false,
                    modifier = Modifier.testTag("subject_filter_all")
                )
            }
        }

        // 5. 과목 목록
        if (visibleSubjects.isEmpty()) {
            SettingsClothCard(
                id = "subject_empty_active_card",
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
                        text = tr("활성화된 과목이 없습니다.", "No active subjects."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // 5. 전체 서비스 스타일 영역 범주 카드 (국어4 → 수학5 → 영어단일 → 한국사단일 → 과탐8 → 사탐9)
            val subjectsByArea = remember(visibleSubjects) {
                visibleSubjects.groupBy { it.examArea ?: ExamAreaId.KOREAN }
            }
            val orderedAreas = remember(subjectsByArea) {
                SubjectDisplayAreaOrder.filter { subjectsByArea[it].orEmpty().isNotEmpty() }
            }
            val statsBySubjectId = remember(
                visibleSubjects,
                allChapters,
                allChapterProgress,
                allRelations,
                materialsById,
                allLearningRecords
            ) {
                visibleSubjects.associate { subj ->
                    subj.id to computeSubjectStatisticsFor(
                        subjectId = subj.id,
                        chapters = allChapters,
                        chapterProgressList = allChapterProgress,
                        relations = allRelations,
                        materialsById = materialsById,
                        records = allLearningRecords
                    )
                }
            }
            val linkedCountByArea = remember(subjectsByArea, allRelations, materialsById) {
                subjectsByArea.mapValues { (_, areaSubjects) ->
                    val subjectIds = areaSubjects.mapTo(hashSetOf()) { it.id }
                    val fromRelations = allRelations
                        .asSequence()
                        .filter { it.subjectId in subjectIds && it.materialId in materialsById }
                        .map { it.materialId }
                    val fromMaterials = materialsById.values
                        .asSequence()
                        .filter { mat -> mat.selectedSubjectIds.any { it in subjectIds } }
                        .map { it.id }
                    (fromRelations + fromMaterials).toSet().size
                }
            }
            var expandedAreas by rememberSaveable {
                mutableStateOf(
                    SubjectDisplayAreaOrder.map { it.name }.toSet()
                )
            }

            orderedAreas.forEach { area ->
                val areaSubjects = subjectsByArea[area].orEmpty()
                val areaLinkedCount = linkedCountByArea[area] ?: 0
                val isSingleCardArea =
                    (area == ExamAreaId.ENGLISH || area == ExamAreaId.KOREAN_HISTORY) && areaSubjects.size == 1

                if (isSingleCardArea) {
                    val singleSubject = areaSubjects.first()
                    val singleStats = statsBySubjectId[singleSubject.id] ?: computeSubjectStatisticsFor(
                        subjectId = singleSubject.id,
                        chapters = allChapters,
                        chapterProgressList = allChapterProgress,
                        relations = allRelations,
                        materialsById = materialsById,
                        records = allLearningRecords
                    )
                    SubjectSingleAreaCard(
                        area = area,
                        subject = singleSubject,
                        stats = singleStats,
                        linkedMaterialCount = areaLinkedCount,
                        isKo = isKo,
                        cardShape = cardShape,
                        onClick = { onOpenSubjectDetail(singleSubject) }
                    )
                } else {
                    val isExpanded = area.name in expandedAreas
                    SubjectAreaGroupCard(
                        area = area,
                        subjects = areaSubjects,
                        statsBySubjectId = statsBySubjectId,
                        linkedMaterialCount = areaLinkedCount,
                        isExpanded = isExpanded,
                        isKo = isKo,
                        cardShape = cardShape,
                        onToggleExpand = {
                            expandedAreas = if (isExpanded) {
                                expandedAreas - area.name
                            } else {
                                expandedAreas + area.name
                            }
                        },
                        onClickSubject = onOpenSubjectDetail
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectOverallSummaryCard(
    summary: SubjectManagementSummary,
    studiedSubjectCount: Int,
    materialsById: Map<String, LearningMaterialItem>,
    isKo: Boolean,
    cardShape: Shape
) {
    val colorScheme = MaterialTheme.colorScheme
    SettingsClothCard(
        id = "subject_overall_summary_card",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_overall_summary_card"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubjectMetricColumn(
                    label = tr("학습 과목", "Studied Subjects"),
                    value = "$studiedSubjectCount",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(36.dp)
                        .background(colorScheme.outlineVariant.copy(alpha = 0.45f))
                )
                SubjectMetricColumn(
                    label = tr("누적 시간", "Study Time"),
                    value = formatSubjectDuration(summary.totalStudyDurationSeconds, isKo),
                    modifier = Modifier.weight(1f)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallMetaPill(
                    icon = Icons.Filled.PlayCircleOutline,
                    text = tr("강좌 ${summary.linkedCourseCount}", "Courses ${summary.linkedCourseCount}")
                )
                SmallMetaPill(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    text = tr("교재 ${summary.linkedBookCount}", "Books ${summary.linkedBookCount}")
                )
                SmallMetaPill(
                    icon = Icons.Filled.EditNote,
                    text = tr("자율 학습 ${summary.linkedSelfStudyCount}", "Self Study ${summary.linkedSelfStudyCount}")
                )
            }

            summary.latestRecord?.let { latest ->
                val liveTitle = latest.materialId?.let { materialsById[it]?.title }
                    ?: latest.materialTitleSnapshot.takeIf { it.isNotBlank() }
                    ?: latest.content.orEmpty().ifBlank { tr("학습 활동", "Study Activity") }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = tr(
                            "최근 활동: $liveTitle · ${formatShortDateTime(latest.createdAt)}",
                            "Latest: $liveTitle · ${formatShortDateTime(latest.createdAt)}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectMetricColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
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

private val SubjectDisplayAreaOrder: List<ExamAreaId> = listOf(
    ExamAreaId.KOREAN,
    ExamAreaId.MATH,
    ExamAreaId.ENGLISH,
    ExamAreaId.KOREAN_HISTORY,
    ExamAreaId.SCIENCE_INQUIRY,
    ExamAreaId.SOCIAL_INQUIRY,
    ExamAreaId.VOCATIONAL_INQUIRY
)

private fun examAreaIcon(area: ExamAreaId): androidx.compose.ui.graphics.vector.ImageVector =
    when (area) {
        ExamAreaId.KOREAN -> Icons.AutoMirrored.Filled.MenuBook
        ExamAreaId.MATH -> Icons.Filled.Calculate
        ExamAreaId.ENGLISH -> Icons.Filled.Translate
        ExamAreaId.KOREAN_HISTORY -> Icons.Filled.AccountBalance
        ExamAreaId.SCIENCE_INQUIRY -> Icons.Filled.Science
        ExamAreaId.SOCIAL_INQUIRY -> Icons.Filled.Public
        ExamAreaId.VOCATIONAL_INQUIRY -> Icons.Filled.Work
    }

@Composable
private fun LinkedMaterialCountBadge(count: Int, isKo: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (count > 0) {
            colorScheme.primary.copy(alpha = 0.14f)
        } else {
            colorScheme.surfaceVariant.copy(alpha = 0.55f)
        }
    ) {
        Text(
            text = if (isKo) "${count}개" else "$count",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (count > 0) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (count > 0) colorScheme.primary else colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SubjectAreaGroupCard(
    area: ExamAreaId,
    subjects: List<UserSubjectEntity>,
    statsBySubjectId: Map<String, SubjectStatistics>,
    linkedMaterialCount: Int,
    isExpanded: Boolean,
    isKo: Boolean,
    cardShape: Shape,
    onToggleExpand: () -> Unit,
    onClickSubject: (UserSubjectEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val iconCircleBg = GlassTokens.subTile(isDark, isSelected = true)

    SettingsClothCard(
        id = "subject_area_section_${area.name}",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_area_section_${area.name}"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = ClothTier.LIFT_CARD,
        verticalSplitStretch = true,
        verticalArrangement = Arrangement.Top
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onToggleExpand)
                    .padding(vertical = 4.dp)
                    .testTag("subject_area_header_${area.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(iconCircleBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = examAreaIcon(area),
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = if (isKo) area.titleKo else area.titleEn,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr("${subjects.size}개 과목", "${subjects.size} subjects"),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinkedMaterialCountBadge(count = linkedMaterialCount, isKo = isKo)
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }

            ViscoelasticAnimatedVisibility(
                visible = isExpanded,
                expandHeight = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    subjects.forEach { subject ->
                        val stats = statsBySubjectId[subject.id]
                        SubjectAreaChildTile(
                            subject = subject,
                            stats = stats,
                            isKo = isKo,
                            onClick = { onClickSubject(subject) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectAreaChildTile(
    subject: UserSubjectEntity,
    stats: SubjectStatistics?,
    isKo: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val linkedCount = stats?.totalMaterialCount ?: 0
    val subtitleText = buildString {
        if (stats != null && linkedCount > 0) {
            append(
                tr(
                    "강좌 ${stats.courseCount} · 교재 ${stats.bookCount} · 자율 ${stats.selfStudyCount}",
                    "Courses ${stats.courseCount} · Books ${stats.bookCount} · Self ${stats.selfStudyCount}"
                )
            )
        } else {
            append(tr("연결된 교재/강의 없음", "No linked materials"))
        }
        if (stats != null && stats.totalDurationSeconds > 0L) {
            append(" · ")
            append(formatSubjectDuration(stats.totalDurationSeconds, isKo))
        }
        if (!subject.isActive) {
            append(" · ")
            append(tr("비활성", "Inactive"))
        }
    }

    SettingsClothSubTile(
        id = "subject_subtile_${subject.id}",
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        clothShape = ClothLiftShape.RoundedRect(24.dp),
        lift = ClothTier.LIFT_ROW_RESTING,
        selectedLift = ClothTier.LIFT_ROW_SELECTED,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("subject_item_card_${subject.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = subject.effectiveName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (subject.isActive) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LinkedMaterialCountBadge(count = linkedCount, isKo = isKo)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = tr("과목 상세 열기", "Open Subject Detail"),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SubjectSingleAreaCard(
    area: ExamAreaId,
    subject: UserSubjectEntity,
    stats: SubjectStatistics,
    linkedMaterialCount: Int,
    isKo: Boolean,
    cardShape: Shape,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val iconCircleBg = GlassTokens.subTile(isDark, isSelected = true)
    val subtitleText = buildString {
        if (linkedMaterialCount > 0) {
            append(
                tr(
                    "강좌 ${stats.courseCount} · 교재 ${stats.bookCount} · 자율 ${stats.selfStudyCount}",
                    "Courses ${stats.courseCount} · Books ${stats.bookCount} · Self ${stats.selfStudyCount}"
                )
            )
        } else {
            append(tr("연결된 교재/강의 없음", "No linked materials"))
        }
        if (stats.totalDurationSeconds > 0L) {
            append(" · ")
            append(formatSubjectDuration(stats.totalDurationSeconds, isKo))
        }
    }

    SettingsClothCard(
        id = "subject_single_card_${subject.id}",
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_item_card_${subject.id}"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = ClothTier.LIFT_CARD,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(iconCircleBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = examAreaIcon(area),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = subject.effectiveName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (subject.isActive) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinkedMaterialCountBadge(count = linkedMaterialCount, isKo = isKo)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = tr("과목 상세 열기", "Open Subject Detail"),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun SmallMetaPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    Surface(
        shape = CircleShape,
        color = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectListCard(
    subject: UserSubjectEntity,
    stats: SubjectStatistics,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    isKo: Boolean,
    cardShape: Shape
) {
    val colorScheme = MaterialTheme.colorScheme
    val areaLabel = subject.examArea?.let { if (isKo) it.titleKo else it.titleEn } ?: subject.areaId
    val curriculumLabel = CurriculumVersionId.fromId(subject.curriculumId)?.let {
        if (isKo) it.titleKo.removeSuffix(" 교육과정") else it.titleEn
    } ?: tr("사용자 정의", "Custom")
    val statusLabel = if (isKo) stats.studyStatus.titleKo else stats.studyStatus.titleEn
    val statusContainerColor = when (stats.studyStatus) {
        SubjectStudyStatus.COMPLETED -> colorScheme.primaryContainer
        SubjectStudyStatus.IN_PROGRESS -> colorScheme.secondaryContainer
        SubjectStudyStatus.UNSTUDIED -> colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val statusContentColor = when (stats.studyStatus) {
        SubjectStudyStatus.COMPLETED -> colorScheme.onPrimaryContainer
        SubjectStudyStatus.IN_PROGRESS -> colorScheme.onSecondaryContainer
        SubjectStudyStatus.UNSTUDIED -> colorScheme.onSurfaceVariant
    }

    SettingsClothCard(
        id = "subject_card_${subject.id}",
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_item_card_${subject.id}"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = areaLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = curriculumLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = statusContainerColor
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusContentColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    if (!subject.isActive) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.errorContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = tr("비활성", "Inactive"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canMoveUp) {
                        IconButton(
                            onClick = onMoveUp,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = tr("위로 이동", "Move Up"),
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (canMoveDown) {
                        IconButton(
                            onClick = onMoveDown,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = tr("아래로 이동", "Move Down"),
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = tr("과목 상세 열기", "Open Subject Detail"),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = subject.effectiveName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (subject.isActive) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subject.displayName.isNullOrBlank() && subject.displayName != subject.name) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tr(
                        "강좌 ${stats.courseCount} · 교재 ${stats.bookCount} · 자율 ${stats.selfStudyCount}",
                        "Courses ${stats.courseCount} · Books ${stats.bookCount} · Self ${stats.selfStudyCount}"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                if (stats.totalActiveChapterCount > 0) {
                    Text(
                        text = tr(
                            "단원 ${stats.completedChapterCount}/${stats.totalActiveChapterCount} 완료",
                            "Units ${stats.completedChapterCount}/${stats.totalActiveChapterCount}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.primary
                    )
                }
                if (stats.totalDurationSeconds > 0L) {
                    Text(
                        text = formatSubjectDuration(stats.totalDurationSeconds, isKo),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectAddSection(
    addMode: SubjectAddMode,
    onSelectAddMode: (SubjectAddMode) -> Unit,
    existingSubjects: List<UserSubjectEntity>,
    importableCandidates: List<ImportableProgressSubjectCandidate>,
    onAddFromCurriculum: (CurriculumVersionId, String) -> Unit,
    onImportSelected: (Set<String>) -> Unit,
    onAddCustomSubject: (ExamAreaId, String, String?, List<String>) -> Unit,
    onOpenProgressManagement: () -> Unit,
    isKo: Boolean,
    cardShape: Shape
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeSubjectIds = remember(existingSubjects) {
        existingSubjects
            .filter { it.isActive }
            .flatMap { listOfNotNull(it.id, it.curriculumSubjectId) }
            .toSet()
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 추가 방식 3가지 선택 칩
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubjectAddMode.entries.forEach { mode ->
                val badge = if (mode == SubjectAddMode.IMPORT_PROGRESS && importableCandidates.isNotEmpty()) {
                    " · ${importableCandidates.size}"
                } else {
                    ""
                }
                ClothPillChip(
                    id = "subject_add_mode_${mode.name}",
                    text = "${if (isKo) mode.titleKo else mode.titleEn}$badge",
                    selected = addMode == mode,
                    onClick = { onSelectAddMode(mode) },
                    showCheckIcon = false,
                    modifier = Modifier.testTag("subject_add_mode_${mode.name.lowercase()}")
                )
            }
        }

        when (addMode) {
            SubjectAddMode.CURRICULUM -> {
                var selectedVersion by rememberSaveable { mutableStateOf(CurriculumVersionId.KR_2015) }
                var selectedArea by rememberSaveable { mutableStateOf<ExamAreaId?>(null) }

                SettingsClothCard(
                    id = "subject_add_curriculum_card",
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
                            text = tr("교육과정 선택", "Curriculum Selection"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CurriculumVersionId.entries.forEach { ver ->
                                ClothPillChip(
                                    id = "curriculum_ver_${ver.id}",
                                    text = if (isKo) ver.titleKo else ver.titleEn,
                                    selected = selectedVersion == ver,
                                    onClick = { selectedVersion = ver },
                                    modifier = Modifier.testTag("curriculum_ver_${ver.id}")
                                )
                            }
                        }

                        Text(
                            text = tr("영역 선택", "Exam Area"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ClothPillChip(
                                id = "curriculum_area_all",
                                text = tr("전체", "All"),
                                selected = selectedArea == null,
                                onClick = { selectedArea = null },
                                showCheckIcon = false
                            )
                            ExamAreaId.entries.forEach { area ->
                                ClothPillChip(
                                    id = "curriculum_area_${area.name}",
                                    text = if (isKo) area.titleKo else area.titleEn,
                                    selected = selectedArea == area,
                                    onClick = { selectedArea = if (selectedArea == area) null else area },
                                    showCheckIcon = false
                                )
                            }
                        }

                        val templates = remember(selectedVersion, selectedArea) {
                            ExtendedCurriculumCatalog.subjectsForVersion(selectedVersion).filter {
                                selectedArea == null || it.area == selectedArea
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            templates.forEach { template ->
                                val alreadyAdded = template.subjectId in activeSubjectIds
                                val label = if (isKo) template.titleKo else template.titleEn
                                val areaText = if (isKo) template.area.titleKo else template.area.titleEn
                                SettingsClothSubTile(
                                    id = "subject_curriculum_template_${template.subjectId}",
                                    shape = RoundedCornerShape(22.dp),
                                    clothShape = ClothLiftShape.RoundedRect(22.dp),
                                    lift = if (alreadyAdded) 0.62f else 0.52f,
                                    isSelected = alreadyAdded,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                color = colorScheme.onSurface
                                            )
                                            Text(
                                                text = "$areaText · ${tr("단원 ${template.chapters.size}개", "${template.chapters.size} units")}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        if (alreadyAdded) {
                                            Surface(
                                                shape = CircleShape,
                                                color = colorScheme.primary.copy(alpha = 0.14f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Check,
                                                        contentDescription = null,
                                                        tint = colorScheme.primary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Text(
                                                        text = tr("등록됨", "Added"),
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = colorScheme.primary
                                                    )
                                                }
                                            }
                                        } else {
                                            Button(
                                                onClick = { onAddFromCurriculum(selectedVersion, template.subjectId) },
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("subject_add_curriculum_${template.subjectId}")
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(tr("추가", "Add"))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SubjectAddMode.IMPORT_PROGRESS -> {
                var selectedIds by remember(importableCandidates) {
                    mutableStateOf(importableCandidates.map { it.subjectId }.toSet())
                }

                SettingsClothCard(
                    id = "subject_import_progress_card",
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
                            text = tr("진도 관리에 등록된 과목 가져오기", "Import Subjects from Progress"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        if (importableCandidates.isEmpty()) {
                            Text(
                                text = tr(
                                    "진도 관리에 등록된 강좌·교재에서 추가로 가져올 새 과목이 없습니다.",
                                    "No new subjects found in Progress Management to import."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onOpenProgressManagement,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("진도 관리로 이동", "Open Progress Management"))
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr(
                                        "가져올 과목 ${selectedIds.size} / ${importableCandidates.size} 선택됨",
                                        "${selectedIds.size} / ${importableCandidates.size} selected"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                                ClothPillChip(
                                    id = "subject_import_select_all",
                                    text = if (selectedIds.size == importableCandidates.size) {
                                        tr("전체 해제", "Clear All")
                                    } else {
                                        tr("전체 선택", "Select All")
                                    },
                                    selected = selectedIds.size == importableCandidates.size,
                                    onClick = {
                                        selectedIds = if (selectedIds.size == importableCandidates.size) {
                                            emptySet()
                                        } else {
                                            importableCandidates.map { it.subjectId }.toSet()
                                        }
                                    },
                                    showCheckIcon = false
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                importableCandidates.forEach { candidate ->
                                    val isSelected = candidate.subjectId in selectedIds
                                    val title = if (isKo) candidate.titleKo else candidate.titleEn
                                    val areaLabel = if (isKo) candidate.area.titleKo else candidate.area.titleEn
                                    SettingsClothSubTile(
                                        id = "subject_import_item_${candidate.subjectId}",
                                        onClick = {
                                            selectedIds = if (isSelected) {
                                                selectedIds - candidate.subjectId
                                            } else {
                                                selectedIds + candidate.subjectId
                                            }
                                        },
                                        isSelected = isSelected,
                                        shape = RoundedCornerShape(22.dp),
                                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                                        lift = if (isSelected) 0.65f else 0.45f,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("subject_import_item_${candidate.subjectId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = "$title · $areaLabel",
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = colorScheme.onSurface
                                                )
                                                val samples = candidate.sampleMaterialTitles.joinToString(", ")
                                                Text(
                                                    text = tr(
                                                        "연결 자료 ${candidate.linkedMaterialCount}개 ($samples)",
                                                        "${candidate.linkedMaterialCount} linked ($samples)"
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = tr("선택됨", "Selected"),
                                                    tint = colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = { onImportSelected(selectedIds) },
                                enabled = selectedIds.isNotEmpty(),
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("subject_import_confirm_btn")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    tr(
                                        "선택한 과목 ${selectedIds.size}개 가져오기",
                                        "Import ${selectedIds.size} Selected"
                                    )
                                )
                            }
                        }
                    }
                }
            }

            SubjectAddMode.CUSTOM -> {
                var selectedArea by rememberSaveable { mutableStateOf(ExamAreaId.MATH) }
                var subjectName by rememberSaveable { mutableStateOf("") }
                var displayName by rememberSaveable { mutableStateOf("") }
                var chapterInput by rememberSaveable { mutableStateOf("") }
                var customChapters by remember { mutableStateOf<List<String>>(emptyList()) }
                var errorMessage by remember { mutableStateOf<String?>(null) }

                SettingsClothCard(
                    id = "subject_add_custom_card",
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
                            text = tr("사용자 정의 과목 추가", "Create Custom Subject"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = tr("영역 선택", "Exam Area"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExamAreaId.entries.forEach { area ->
                                ClothPillChip(
                                    id = "custom_subject_area_${area.name}",
                                    text = if (isKo) area.titleKo else area.titleEn,
                                    selected = selectedArea == area,
                                    onClick = { selectedArea = area },
                                    showCheckIcon = false
                                )
                            }
                        }

                        ClothPillTextField(
                            id = "custom_subject_name_input",
                            value = subjectName,
                            onValueChange = {
                                subjectName = it
                                errorMessage = null
                            },
                            label = tr("과목명", "Subject Name"),
                            modifier = Modifier.testTag("custom_subject_name_input")
                        )

                        ClothPillTextField(
                            id = "custom_subject_alias_input",
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = tr("표시 이름 / 별칭 (선택)", "Display Alias (Optional)")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ClothPillTextField(
                                id = "custom_subject_chapter_input",
                                value = chapterInput,
                                onValueChange = { chapterInput = it },
                                label = tr("초기 대단원 추가 (선택)", "Add Initial Unit (Optional)"),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val cleaned = chapterInput.trim()
                                    if (cleaned.isNotEmpty() && cleaned !in customChapters) {
                                        customChapters = customChapters + cleaned
                                        chapterInput = ""
                                    }
                                },
                                enabled = chapterInput.isNotBlank(),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(tr("추가", "Add"))
                            }
                        }

                        if (customChapters.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                customChapters.forEach { chName ->
                                    ClothPillChip(
                                        id = "custom_ch_chip_$chName",
                                        text = "$chName ×",
                                        selected = true,
                                        onClick = { customChapters = customChapters - chName },
                                        showCheckIcon = false
                                    )
                                }
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.error
                            )
                        }

                        Button(
                            onClick = {
                                val cleanedName = subjectName.trim()
                                if (cleanedName.isEmpty()) {
                                    errorMessage = if (isKo) "과목명을 입력해 주세요." else "Please enter a subject name."
                                    return@Button
                                }
                                val finalChapters = if (chapterInput.isNotBlank()) {
                                    (customChapters + chapterInput.trim()).distinct()
                                } else {
                                    customChapters
                                }
                                onAddCustomSubject(
                                    selectedArea,
                                    cleanedName,
                                    displayName.trim().takeIf { it.isNotEmpty() },
                                    finalChapters
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("custom_subject_submit_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("과목 등록", "Register Subject"))
                        }
                    }
                }
            }
        }
    }
}

internal fun formatSubjectDuration(durationSeconds: Long, isKo: Boolean): String {
    val totalMinutes = (durationSeconds / 60L).coerceAtLeast(0L)
    if (totalMinutes == 0L) return if (isKo) "0분" else "0m"
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L && mins > 0L -> if (isKo) "${hours}시간 ${mins}분" else "${hours}h ${mins}m"
        hours > 0L -> if (isKo) "${hours}시간" else "${hours}h"
        else -> if (isKo) "${mins}분" else "${mins}m"
    }
}

internal fun formatShortDateTime(timestampMs: Long): String {
    val formatter = SimpleDateFormat("MM.dd HH:mm", Locale.getDefault())
    return formatter.format(Date(timestampMs))
}
