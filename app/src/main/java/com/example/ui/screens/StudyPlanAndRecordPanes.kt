package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.ClothTier
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class StudyPlanFilterMode(val ko: String, val en: String) {
    ALL("전체", "All"),
    PENDING("진행 중", "Pending"),
    COMPLETED("완료", "Completed")
}

private fun formatStudyDurationSeconds(seconds: Long, isKo: Boolean): String {
    val totalMinutes = (seconds.coerceAtLeast(0L) / 60L).toInt()
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (isKo) {
        when {
            hours > 0 && mins > 0 -> "${hours}시간 ${mins}분"
            hours > 0 -> "${hours}시간"
            else -> "${mins}분"
        }
    } else {
        when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${mins}m"
        }
    }
}

private fun formatKstDateLabel(millis: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA)
    sdf.timeZone = TimeZone.getTimeZone("Asia/Seoul")
    return sdf.format(Date(millis))
}

internal enum class StudyPlanMode(val ko: String, val en: String) {
    LIST("목록", "List"),
    YEAR("연간", "Year"),
    WEEKLY("주간", "Weekly"),
    DAY("일일", "Daily")
}

/**
 * 학습 관리 > 학습 계획(STUDY_PLAN) 통합 진입 래퍼:
 * - 기본값은 LIST(기존 학습 계획 목록)로 기존 사용자 화면을 보존합니다.
 * - 상단 pill 세그먼트 스위처(ClothLift 미적용, 최소 48dp)로 목록 / 연간 플래너 / 주간 루틴을 전환합니다.
 * - 각 모드는 독립 Activity(`YearPlannerActivity`, `WeeklyRoutineActivity`)로도 열 수 있습니다.
 */
@Composable
internal fun StudyPlanPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null,
    onOpenStudyRecords: (() -> Unit)? = null,
    onOpenYearPlanner: (() -> Unit)? = null,
    onOpenWeeklyRoutine: (() -> Unit)? = null,
    onOpenDayPlanner: ((com.example.data.model.planner.PlannerDate) -> Unit)? = null
) {
    var modeName by rememberSaveable { mutableStateOf(StudyPlanMode.LIST.name) }
    val activeMode = remember(modeName) {
        StudyPlanMode.entries.firstOrNull { it.name == modeName } ?: StudyPlanMode.LIST
    }
    // 일일 플래너가 보여 줄 날짜(epochDay). 연간/주간에서 날짜를 탭하면 이 값을 바꾸고 일일 탭으로 전환합니다.
    var dayEpoch by rememberSaveable {
        mutableStateOf(com.example.data.model.planner.PlannerDate.today().epochDay)
    }
    val dayDate = remember(dayEpoch) {
        com.example.data.model.planner.PlannerDate.fromEpochDay(dayEpoch)
    }
    val openDayPlanner: (com.example.data.model.planner.PlannerDate) -> Unit = { date ->
        val external = onOpenDayPlanner
        if (external != null) {
            external(date)
        } else {
            dayEpoch = date.epochDay
            modeName = StudyPlanMode.DAY.name
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 상단 모드 전환 pill 세그먼트 (ClothLift 적용, 최소 48dp 터치 영역)
        SettingsClothCard(
            id = "study_plan_mode_switcher",
            shape = CircleShape,
            clothShape = ClothLiftShape.Pill,
            lift = ClothTier.LIFT_CARD,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentHorizontalPadding)
                .testTag("study_plan_mode_switcher")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StudyPlanMode.entries.forEach { mode ->
                    val isSelected = activeMode == mode
                    SettingsClothSubTile(
                        id = "study_plan_mode_tab_${mode.name}",
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = ClothTier.LIFT_ROW,
                        selectedLift = ClothTier.LIFT_ROW_SELECTED,
                        isSelected = isSelected,
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            Color.Transparent
                        },
                        onClick = { modeName = mode.name },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                            }
                            .testTag("study_plan_mode_${mode.name.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr(mode.ko, mode.en),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }

        when (activeMode) {
            StudyPlanMode.LIST -> StudyPlanListPane(
                cardShape = cardShape,
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onOpenProgressManagement = onOpenProgressManagement,
                onOpenStudyRecords = onOpenStudyRecords,
                onOpenDailyPlan = { openDayPlanner(com.example.data.model.planner.PlannerDate.today()) }
            )
            StudyPlanMode.YEAR -> YearPlannerPane(
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenDayPlanner = openDayPlanner,
                onOpenStandalone = onOpenYearPlanner
            )
            StudyPlanMode.WEEKLY -> WeeklyRoutinePane(
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenDayPlanner = openDayPlanner,
                onOpenStandalone = onOpenWeeklyRoutine
            )
            StudyPlanMode.DAY -> DayPlannerPane(
                date = dayDate,
                onDateChange = { dayEpoch = it.epochDay },
                contentHorizontalPadding = contentHorizontalPadding,
                onAddedToYear = { modeName = StudyPlanMode.YEAR.name },
                onAddedToWeekly = { modeName = StudyPlanMode.WEEKLY.name }
            )
        }
    }
}

/**
 * 학습 관리 > 학습 계획 목록(STUDY_PLAN LIST) 본문:
 * - Room study_plans 기반 CRUD
 * - 과목(UserSubjectEntity), 자료(LearningMaterialItem), 단원(SubjectChapterEntity)과 ID 기반 연동
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyPlanListPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null,
    onOpenStudyRecords: (() -> Unit)? = null,
    onOpenDailyPlan: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { SubjectManagementRepository.getInstance(context) }

    val plans by repository.allStudyPlans.collectAsState(initial = emptyList())
    val planItems by repository.allStudyPlanItems.collectAsState(initial = emptyList())
    val itemProgressMap by repository.studyPlanItemProgressMap.collectAsState(initial = emptyMap())
    val subjects by repository.allSubjects.collectAsState(initial = emptyList())
    val materials by repository.materials.collectAsState()
    val chapters by repository.allChapters.collectAsState(initial = emptyList())

    val itemsByPlanId = remember(planItems) { planItems.groupBy { it.planId } }
    val subjectById = remember(subjects) { subjects.associateBy { it.id } }
    val materialById = remember(materials) { materials.associateBy { it.id } }
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }

    var filterMode by remember { mutableStateOf(StudyPlanFilterMode.ALL) }
    var editingPlan by remember { mutableStateOf<StudyPlanEntity?>(null) }
    var showPlanEditor by remember { mutableStateOf(false) }

    val filteredPlans = remember(plans, filterMode) {
        when (filterMode) {
            StudyPlanFilterMode.ALL -> plans
            StudyPlanFilterMode.PENDING -> plans.filter { !it.isCompleted }
            StudyPlanFilterMode.COMPLETED -> plans.filter { it.isCompleted }
        }
    }
    val completedCount = remember(plans) { plans.count { it.isCompleted } }
    val totalPlannedMinutes = remember(plans) { plans.sumOf { it.plannedDurationMinutes.coerceAtLeast(0) } }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LearningDataReadinessBanner(cardShape = cardShape)
        // 1. 요약 및 계획 추가 카드
        SettingsClothCard(
            id = "study_plan_summary_card",
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("study_plan_summary_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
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
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .settingsClothPill(
                                    id = "study_plan_summary_icon",
                                    lift = 0.52f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(if (isDark) Color(0xFF181818) else Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditCalendar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("학습 계획 현황", "Study Plan Overview"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "전체 ${plans.size}건 · 완료 ${completedCount}건 · 예정 ${totalPlannedMinutes}분",
                                    "${plans.size} plans · $completedCount completed · ${totalPlannedMinutes}m planned"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (onOpenDailyPlan != null) {
                                onOpenDailyPlan()
                            } else {
                                editingPlan = null
                                showPlanEditor = true
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_plan_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("계획 추가", "Add Plan"), fontWeight = FontWeight.Bold)
                    }
                }

                // 연계 화면 이동 칩
                if (onOpenSubjectManagement != null || onOpenProgressManagement != null || onOpenStudyRecords != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        onOpenSubjectManagement?.let { openSubj ->
                            OutlinedButton(
                                onClick = { openSubj(null) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("study_plan_open_subjects_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("과목 관리", "Subjects"))
                            }
                        }
                        onOpenProgressManagement?.let { openProg ->
                            OutlinedButton(
                                onClick = openProg,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("study_plan_open_progress_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("진도 관리", "Progress"))
                            }
                        }
                        onOpenStudyRecords?.let { openRec ->
                            OutlinedButton(
                                onClick = openRec,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("study_plan_open_records_btn")
                            ) {
                                Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("학습 기록", "Records"))
                            }
                        }
                    }
                }

                // 필터 칩
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyPlanFilterMode.entries.forEach { mode ->
                        FilterChip(
                            selected = filterMode == mode,
                            onClick = { filterMode = mode },
                            label = { Text(tr(mode.ko, mode.en)) },
                            modifier = Modifier.testTag("study_plan_filter_${mode.name}")
                        )
                    }
                }
            }
        }

        // 2. 계획 목록
        if (filteredPlans.isEmpty()) {
            SettingsClothCard(
                id = "study_plan_empty_card",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.94f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_plan_empty_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = tr("등록된 학습 계획이 없습니다.", "No study plans found."),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "과목이나 강좌·교재를 연결한 오늘의 학습 계획을 추가해보세요.",
                            "Create a study plan linked to your subjects or learning materials."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            SettingsClothCard(
                id = "study_plan_list_card",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(40.dp),
                lift = 0.98f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_plan_list_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    filteredPlans.forEach { plan ->
                        val itemsForPlan = itemsByPlanId[plan.id].orEmpty()
                        val primaryItem = itemsForPlan.firstOrNull()
                        val linkedSubject = (primaryItem?.subjectId ?: plan.subjectId)?.let { subjectById[it] }
                        val linkedMaterial = (primaryItem?.materialId ?: plan.materialId)?.let { materialById[it] }
                        val linkedChapter = (primaryItem?.chapterId ?: plan.chapterId)?.let { chapterById[it] }
                        val completedSeconds = itemsForPlan.sumOf { itemProgressMap[it.id]?.completedSeconds ?: 0L }

                        SettingsClothSubTile(
                            id = "study_plan_item_${plan.id}",
                            onClick = {
                                scope.launch {
                                    repository.toggleStudyPlanCompleted(plan.id, !plan.isCompleted)
                                }
                            },
                            shape = RoundedCornerShape(24.dp),
                            clothShape = ClothLiftShape.RoundedRect(24.dp),
                            lift = 0.56f,
                            isSelected = plan.isCompleted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("study_plan_item_${plan.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (plan.isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = if (plan.isCompleted) tr("완료됨", "Completed") else tr("미완료", "Pending"),
                                    tint = if (plan.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = plan.title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            textDecoration = if (plan.isCompleted) TextDecoration.LineThrough else null
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val metaParts = buildList {
                                        linkedSubject?.let { add(it.effectiveName) }
                                        linkedChapter?.let { add(it.name) }
                                        linkedMaterial?.let { add(it.title) }
                                        if (plan.plannedDurationMinutes > 0) add(tr("${plan.plannedDurationMinutes}분", "${plan.plannedDurationMinutes}m"))
                                        if (completedSeconds > 0L) add(tr("누적 ${completedSeconds / 60L}분", "Logged ${completedSeconds / 60L}m"))
                                        if (plan.plannedAmount > 0) add(tr("${plan.plannedAmount}단위", "${plan.plannedAmount} units"))
                                        plan.targetDate?.let { add(formatKstDateLabel(it)) }
                                    }
                                    if (metaParts.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = metaParts.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!plan.memo.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = plan.memo,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        AllServicesActivityLauncher.launchStopwatchForPlanItem(
                                            context = context,
                                            planId = plan.id,
                                            planItemId = primaryItem?.id,
                                            subjectId = primaryItem?.subjectId ?: plan.subjectId,
                                            materialId = primaryItem?.materialId ?: plan.materialId,
                                            chapterId = primaryItem?.chapterId ?: plan.chapterId,
                                            label = plan.title
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("study_plan_stopwatch_${plan.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = tr("스톱워치 시작", "Start Stopwatch"),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingPlan = plan
                                        showPlanEditor = true
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("study_plan_edit_${plan.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = tr("계획 수정", "Edit Plan"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch { repository.deleteStudyPlan(plan.id) }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("study_plan_delete_${plan.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = tr("계획 삭제", "Delete Plan"),
                                        tint = MaterialTheme.colorScheme.error,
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

    if (showPlanEditor) {
        StudyPlanEditorDialog(
            initialPlan = editingPlan,
            subjects = subjects.filter { it.isActive },
            materials = materials,
            chapters = chapters.filter { it.isActive },
            onSave = { title, subjectId, materialId, chapterId, durationMin, amount, memo ->
                scope.launch {
                    val existing = editingPlan
                    if (existing == null) {
                        repository.addStudyPlan(
                            title = title,
                            subjectId = subjectId,
                            materialId = materialId,
                            chapterId = chapterId,
                            targetDate = System.currentTimeMillis(),
                            plannedDurationMinutes = durationMin,
                            plannedAmount = amount,
                            memo = memo
                        )
                    } else {
                        repository.updateStudyPlan(
                            existing.copy(
                                title = title,
                                subjectId = subjectId,
                                materialId = materialId,
                                chapterId = chapterId,
                                plannedDurationMinutes = durationMin,
                                plannedAmount = amount,
                                memo = memo
                            )
                        )
                    }
                    showPlanEditor = false
                    editingPlan = null
                }
            },
            onDismiss = {
                showPlanEditor = false
                editingPlan = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyPlanEditorDialog(
    initialPlan: StudyPlanEntity?,
    subjects: List<UserSubjectEntity>,
    materials: List<LearningMaterialItem>,
    chapters: List<SubjectChapterEntity>,
    onSave: (
        title: String,
        subjectId: String?,
        materialId: String?,
        chapterId: String?,
        durationMinutes: Int,
        amount: Int,
        memo: String?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initialPlan) { mutableStateOf(initialPlan?.title.orEmpty()) }
    var selectedSubjectId by remember(initialPlan) { mutableStateOf(initialPlan?.subjectId) }
    var selectedMaterialId by remember(initialPlan) { mutableStateOf(initialPlan?.materialId) }
    var selectedChapterId by remember(initialPlan) { mutableStateOf(initialPlan?.chapterId) }
    var durationText by remember(initialPlan) {
        mutableStateOf((initialPlan?.plannedDurationMinutes ?: 45).toString())
    }
    var amountText by remember(initialPlan) {
        mutableStateOf((initialPlan?.plannedAmount ?: 0).takeIf { it > 0 }?.toString().orEmpty())
    }
    var memo by remember(initialPlan) { mutableStateOf(initialPlan?.memo.orEmpty()) }

    val availableChapters = remember(selectedSubjectId, chapters) {
        if (selectedSubjectId == null) emptyList()
        else chapters.filter { it.subjectId == selectedSubjectId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialPlan == null) tr("새 학습 계획", "New Study Plan") else tr("학습 계획 수정", "Edit Study Plan"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr("계획 제목", "Plan Title")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("study_plan_title_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { durationText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(tr("목표 시간(분)", "Minutes")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(tr("목표 분량", "Target Units")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (subjects.isNotEmpty()) {
                    Text(
                        text = tr("과목 연결", "Link Subject"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedSubjectId == null,
                            onClick = {
                                selectedSubjectId = null
                                selectedChapterId = null
                            },
                            label = { Text(tr("미지정", "None")) }
                        )
                        subjects.forEach { subj ->
                            FilterChip(
                                selected = selectedSubjectId == subj.id,
                                onClick = {
                                    selectedSubjectId = subj.id
                                    selectedChapterId = null
                                },
                                label = { Text(subj.effectiveName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                if (availableChapters.isNotEmpty()) {
                    Text(
                        text = tr("단원 연결", "Link Chapter"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableChapters.take(6).forEach { ch ->
                            FilterChip(
                                selected = selectedChapterId == ch.id,
                                onClick = {
                                    selectedChapterId = if (selectedChapterId == ch.id) null else ch.id
                                },
                                label = { Text(ch.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                if (materials.isNotEmpty()) {
                    Text(
                        text = tr("강좌·교재 연결", "Link Material"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedMaterialId == null,
                            onClick = { selectedMaterialId = null },
                            label = { Text(tr("미지정", "None")) }
                        )
                        materials.take(6).forEach { mat ->
                            FilterChip(
                                selected = selectedMaterialId == mat.id,
                                onClick = { selectedMaterialId = mat.id },
                                label = { Text(mat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text(tr("메모 (선택)", "Memo (optional)")) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(
                            trimmed,
                            selectedSubjectId,
                            selectedMaterialId,
                            selectedChapterId,
                            durationText.toIntOrNull() ?: 0,
                            amountText.toIntOrNull() ?: 0,
                            memo.trim().takeIf { it.isNotEmpty() }
                        )
                    }
                },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("study_plan_save_confirm_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"))
            }
        },
        shape = RoundedCornerShape(32.dp)
    )
}

/**
 * 학습 관리 > 학습 기록(STUDY_RECORD) 화면:
 * - Room learning_records + record_subjects 기반 통합 타임라인
 * - 복수 과목 연결 기록도 record.id 기준으로 중복 합산 없이 총 시간·건수 집계
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyRecordPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { SubjectManagementRepository.getInstance(context) }

    val records by repository.allLearningRecords.collectAsState(initial = emptyList())
    val recordSubjects by repository.allRecordSubjects.collectAsState(initial = emptyList())
    val subjects by repository.allSubjects.collectAsState(initial = emptyList())
    val materials by repository.materials.collectAsState()
    val chapters by repository.allChapters.collectAsState(initial = emptyList())

    val subjectById = remember(subjects) { subjects.associateBy { it.id } }
    val materialById = remember(materials) { materials.associateBy { it.id } }
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }
    val subjectIdsByRecordId = remember(recordSubjects) {
        recordSubjects.groupBy({ it.recordId }, { it.subjectId })
    }

    var selectedSubjectFilter by remember { mutableStateOf<String?>(null) }
    var showAddDirectRecordDialog by remember { mutableStateOf(false) }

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
        filteredRecords.groupBy { rec ->
            rec.logDate.trim().ifEmpty { formatKstDateLabel(rec.createdAt) }
        }
    }
    val totalDurationSeconds = remember(filteredRecords) {
        filteredRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
    }
    val isKo = com.example.utils.isKoreanLocale()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LearningDataReadinessBanner(cardShape = cardShape)
        // 1. 요약 및 필터 카드
        SettingsClothCard(
            id = "study_record_summary_card",
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("study_record_summary_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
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
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .settingsClothPill(
                                    id = "study_record_summary_icon",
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
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("누적 학습 기록", "Study Activity History"),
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
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("기록 추가", "Log Study"), fontWeight = FontWeight.Bold)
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
                                Text(tr("과목 관리로 이동", "Open Subjects"))
                            }
                        }
                        onOpenProgressManagement?.let { openProg ->
                            OutlinedButton(
                                onClick = openProg,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(tr("진도 관리로 이동", "Open Progress"))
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
                            label = { Text(tr("전체 과목", "All Subjects")) }
                        )
                        subjects.filter { it.isActive }.forEach { subj ->
                            FilterChip(
                                selected = selectedSubjectFilter == subj.id,
                                onClick = { selectedSubjectFilter = subj.id },
                                label = { Text(subj.effectiveName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        }

        // 2. 날짜별 타임라인 카드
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
                            "진도 관리에서 학습 로그를 남기거나 과목별 직접 기록을 추가하면 이곳에 날짜순으로 모입니다.",
                            "Logs recorded in Progress Management or directly for a subject appear here."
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
                            val matTitle = rec.materialTitleSnapshot.ifBlank {
                                rec.materialId?.let { materialById[it]?.title }.orEmpty()
                            }
                            val chapterTitle = rec.chapterId?.let { chapterById[it]?.name }

                            SettingsClothSubTile(
                                id = "study_record_item_${rec.id}",
                                onClick = {},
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
                                        Text(
                                            text = matTitle.ifBlank {
                                                linkedSubjects.firstOrNull() ?: tr("자율 학습", "Self Study")
                                            },
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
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
                                        if (linkedSubjects.isNotEmpty()) add(linkedSubjects.joinToString(", "))
                                        if (!chapterTitle.isNullOrBlank()) add(chapterTitle)
                                        if (rec.amountStudied > 0) add(tr("${rec.amountStudied}단위", "${rec.amountStudied} units"))
                                        if (rec.planItemId != null || rec.planId != null) add(tr("계획 연동", "Plan Linked"))
                                        if (rec.sourceType == com.example.data.model.subject.LearningRecordSourceType.STOPWATCH.name) {
                                            add(tr("스톱워치", "Stopwatch"))
                                        }
                                        if (rec.isMultiSubjectRecord) add(tr("공유 기록", "Shared"))
                                    }
                                    if (subLineParts.isNotEmpty()) {
                                        Text(
                                            text = subLineParts.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (!rec.content.isNullOrBlank()) {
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

    if (showAddDirectRecordDialog) {
        val activeSubjects = remember(subjects) { subjects.filter { it.isActive } }
        var pickedSubjectId by remember(activeSubjects, selectedSubjectFilter) {
            mutableStateOf(selectedSubjectFilter ?: activeSubjects.firstOrNull()?.id.orEmpty())
        }
        var durationMinText by remember { mutableStateOf("30") }
        var amountText by remember { mutableStateOf("") }
        var contentText by remember { mutableStateOf("") }
        var memoText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDirectRecordDialog = false },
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
                                label = { Text(subj.effectiveName) }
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
                            scope.launch {
                                repository.addDirectSubjectStudyRecord(
                                    subjectId = pickedSubjectId,
                                    durationMinutes = durationMinText.toIntOrNull() ?: 0,
                                    content = contentText,
                                    memo = memoText.trim().takeIf { it.isNotEmpty() },
                                    amountStudied = amountText.toIntOrNull() ?: 0
                                )
                                Toast.makeText(
                                    context,
                                    context.tr("학습 기록을 저장했습니다.", "Study record saved."),
                                    Toast.LENGTH_SHORT
                                ).show()
                                showAddDirectRecordDialog = false
                            }
                        }
                    },
                    enabled = pickedSubjectId.isNotBlank(),
                    modifier = Modifier.testTag("study_record_save_confirm_btn")
                ) {
                    Text(tr("저장", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDirectRecordDialog = false }) {
                    Text(tr("취소", "Cancel"))
                }
            },
            shape = RoundedCornerShape(32.dp)
        )
    }
}
