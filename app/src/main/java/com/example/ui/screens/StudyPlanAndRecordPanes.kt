package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.CsatLiveUpdateBuilder
import com.example.alarm.TimerWakeLockService
import com.example.data.local.AppContainer
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.GoalEditPlanResult
import com.example.data.model.planner.GoalOverlapAction
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.planner.evaluateGoalEdit
import com.example.data.model.planner.kstMinutesToGridCell
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.SubjectManagementRepository
import com.example.domain.alarm.MockExamArea
import com.example.domain.alarm.StudySessionStatus
import com.example.domain.alarm.TimerCoordinator
import com.example.domain.alarm.detectMockExamAreaFromBlock
import com.example.domain.alarm.isMockExamStudyBlock
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.ClothTier
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class StudyPlanFilterMode(val ko: String, val en: String) {
    ALL("전체", "All"),
    PENDING("진행 중", "Pending"),
    COMPLETED("완료", "Completed")
}

internal fun formatStudyDurationSeconds(seconds: Long, isKo: Boolean): String {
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

internal fun formatKstDateLabel(millis: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA)
    sdf.timeZone = TimeZone.getTimeZone("Asia/Seoul")
    return sdf.format(Date(millis))
}

internal enum class StudyPlanMode(val ko: String, val en: String) {
    DAY("일일", "Daily"),
    WEEKLY("주간", "Weekly"),
    YEAR("연간", "Year")
}

/**
 * 학습 관리 > 학습 계획(STUDY_PLAN) 통합 진입 래퍼:
 * - 일일 / 주간 / 연간 3탭으로 구성되며 기본 활성 탭은 일일(DAY)입니다.
 * - 상단 공통 영역에서 과목 관리 · 진도 관리 · 학습 기록 바로가기를 모든 탭에서 즉시 열 수 있습니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyPlanPane(
    @Suppress("UNUSED_PARAMETER") cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null,
    onOpenStudyRecords: (() -> Unit)? = null,
    onOpenYearPlanner: (() -> Unit)? = null,
    onOpenWeeklyRoutine: (() -> Unit)? = null,
    onOpenDayPlanner: ((com.example.data.model.planner.PlannerDate) -> Unit)? = null
) {
    var modeName by rememberSaveable { mutableStateOf(StudyPlanMode.DAY.name) }
    val activeMode = remember(modeName) {
        StudyPlanMode.entries.firstOrNull { it.name == modeName } ?: StudyPlanMode.DAY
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 상단 3탭(일일 | 주간 | 연간) 모드 전환 pill 세그먼트 (ClothLift 적용, 최소 48dp 터치 영역)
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

        // 3개 탭 공통 상단 바로가기 (과목 관리 · 진도 관리 · 학습 기록)
        if (onOpenSubjectManagement != null || onOpenProgressManagement != null || onOpenStudyRecords != null) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentHorizontalPadding)
                    .testTag("study_plan_shared_shortcuts"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onOpenSubjectManagement != null) {
                    OutlinedButton(
                        onClick = { onOpenSubjectManagement(null) },
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_plan_shortcut_subjects")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("과목 관리", "Subjects"), maxLines = 1)
                    }
                }
                if (onOpenProgressManagement != null) {
                    OutlinedButton(
                        onClick = onOpenProgressManagement,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_plan_shortcut_progress")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("진도 관리", "Progress"), maxLines = 1)
                    }
                }
                if (onOpenStudyRecords != null) {
                    OutlinedButton(
                        onClick = onOpenStudyRecords,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_plan_shortcut_records")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("학습 기록", "Study Records"), maxLines = 1)
                    }
                }
            }
        }

        when (activeMode) {
            StudyPlanMode.DAY -> DayPlannerPane(
                date = dayDate,
                onDateChange = { dayEpoch = it.epochDay },
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenStudyRecords = onOpenStudyRecords
            )
            StudyPlanMode.WEEKLY -> WeeklyRoutinePane(
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenDayPlanner = openDayPlanner,
                onOpenStandalone = onOpenWeeklyRoutine
            )
            StudyPlanMode.YEAR -> YearPlannerPane(
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenDayPlanner = openDayPlanner,
                onOpenStandalone = onOpenYearPlanner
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

private data class PendingGoalOverlapState(
    val block: StudyBlock,
    val requestedMinutes: Int,
    val eval: GoalEditPlanResult
)

/**
 * 학습 관리 > 학습 기록(STUDY_RECORD) 개편 화면:
 * - 초기 진입: 오늘의 시간표 블록(플랜) 목록 + 일일 학습 현황 카드 표시 (플랜 자동 선택 없음)
 * - 일일 현황 카드 탭 -> 전체 학습 타임라인 상세 뷰 전환
 * - 플랜 선택 후 [준비] -> 준비 영역(목표 시간 편집[U8], 누적 시간, [앱 열기] 또는 [모의고사 타종으로 시작])
 * - Live Update(PREPARED/RUNNING/PAUSED) -> 결과 화면(ENDED_PENDING) -> 저장/취소
 */
@Composable
internal fun StudyRecordPane(
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    onOpenSubjectManagement: ((subjectId: String?) -> Unit)? = null,
    onOpenProgressManagement: (() -> Unit)? = null,
    onAfterSave: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val scope = rememberCoroutineScope()
    val isKo = isKoreanLocale()
    val container = remember(context) { AppContainer.get(context) }

    LaunchedEffect(Unit) {
        container.ensureAsync(AppContainer.Need.LEARNING, AppContainer.Need.TIMER_SESSION)
    }

    val repository = container.subjectRepository
    val dailyPlanRepository = container.dailyPlanRepository
    val studyAppRepository = container.studyAppRepository
    val studySessionController = container.studySessionController
    val timerRuntimeController = container.timerRuntimeController
    val mockExamTracker = container.mockExamBellSessionTracker

    val records by repository.allLearningRecords.collectAsState(initial = emptyList())
    val recordSubjects by repository.allRecordSubjects.collectAsState(initial = emptyList())
    val subjects by repository.allSubjects.collectAsState(initial = emptyList())
    val materials by repository.materials.collectAsState()
    val chapters by repository.allChapters.collectAsState(initial = emptyList())

    val sessionState by studySessionController.state.collectAsStateWithLifecycle()
    val registeredApps by studyAppRepository.registeredApps.collectAsStateWithLifecycle()
    val runtimeTimerState by timerRuntimeController.state.collectAsStateWithLifecycle()
    val csatTimerActive by TimerCoordinator.isCsatTimerActive.collectAsStateWithLifecycle()
    val mockExamLogRange by container.appSettingsRepository.mockExamLogRange.collectAsStateWithLifecycle()

    val subjectById = remember(subjects) { subjects.associateBy { it.id } }
    val materialById = remember(materials) { materials.associateBy { it.id } }

    val todayDate = remember { PlannerDate.todayKst() }
    var selectedDate by remember { mutableStateOf(todayDate) }
    var dayPlan by remember { mutableStateOf(DayPlan.blank(todayDate)) }
    var planRefreshTrigger by remember { mutableIntStateOf(0) }

    var selectedBlockId by remember { mutableStateOf<String?>(null) }
    var preparedUiBlockId by remember { mutableStateOf<String?>(null) }
    var showTimeline by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }

    var appPickerBlock by remember { mutableStateOf<StudyBlock?>(null) }
    var showConnectedAppsSideSheet by remember { mutableStateOf(false) }
    var areaPickerBlock by remember { mutableStateOf<StudyBlock?>(null) }
    var pendingGoalOverlap by remember { mutableStateOf<PendingGoalOverlapState?>(null) }
    var forwardConflictAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var appLaunchErrorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedDate, sessionState.lastSavedRecordId, sessionState.status, planRefreshTrigger) {
        dayPlan = dailyPlanRepository.load(selectedDate)
        studyAppRepository.reloadRegisteredApps()
    }

    val isToday = selectedDate == todayDate
    val distinctRecords = remember(records) { records.distinctBy { it.id } }
    val selectedDateIso = remember(selectedDate) { selectedDate.toIsoString() }

    val selectedDateRecords = remember(distinctRecords, selectedDateIso) {
        distinctRecords.filter { rec ->
            rec.logDate.trim().ifEmpty { formatKstDateLabel(rec.createdAt) } == selectedDateIso
        }
    }
    val blockAccumulatedSecondsMap = remember(selectedDateRecords) {
        selectedDateRecords
            .filter { !it.planItemId.isNullOrBlank() }
            .groupBy { it.planItemId!! }
            .mapValues { (_, list) -> list.sumOf { it.durationSeconds.coerceAtLeast(0L) } }
    }
    val dailyTotalSeconds = remember(selectedDateRecords) {
        selectedDateRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
    }
    val dailyTotalCount = selectedDateRecords.size
    val sortedBlocks = remember(dayPlan.blocks) { dayPlan.blocks.sortedBy { it.startCell } }
    val completedBlocksCount = remember(sortedBlocks) { sortedBlocks.count { it.done } }
    val plannedTargetSeconds = remember(sortedBlocks) { sortedBlocks.sumOf { it.targetSeconds } }

    fun resolveSubjectIdsForBlock(block: StudyBlock): List<String> {
        val matIds = block.entry?.allMaterialIds.orEmpty()
        return buildSet {
            matIds.forEach { mid ->
                materialById[mid]?.selectedSubjectIds?.forEach { sid ->
                    sid.trim().takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
            val cat = block.categoryName.trim()
            if (cat.isNotEmpty()) {
                subjects.firstOrNull {
                    it.effectiveName.equals(cat, ignoreCase = true) || it.name.equals(cat, ignoreCase = true)
                }?.id?.let(::add)
            }
        }.toList()
    }

    fun runWithForwardConflictCheck(onProceed: () -> Unit) {
        val hasOtherActive = csatTimerActive ||
            runtimeTimerState.isStopwatchActive ||
            runtimeTimerState.countdownRunning
        if (hasOtherActive) {
            forwardConflictAction = onProceed
        } else {
            onProceed()
        }
    }

    fun handleGoalMinutesEdit(block: StudyBlock, requestedMinutes: Int) {
        scope.launch {
            val safeMinutes = requestedMinutes.coerceIn(10, 720)
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"))
            val curCell = kstMinutesToGridCell(
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE)
            )
            val tomorrowDate = PlannerDate.fromEpochDay(todayDate.epochDay + 1)
            val tomorrowPlan = dailyPlanRepository.load(tomorrowDate)
            val eval = dayPlan.evaluateGoalEdit(
                blockId = block.id,
                newTargetMinutes = safeMinutes,
                tomorrowPlan = tomorrowPlan,
                currentGridCell = curCell
            )
            if (eval.appliedImmediately) {
                dailyPlanRepository.save(eval.updatedTodayPlan)
                dayPlan = eval.updatedTodayPlan
                val updatedBlock = eval.updatedTodayPlan.blocks.firstOrNull { it.id == block.id }
                if (updatedBlock != null &&
                    sessionState.blockId == block.id &&
                    sessionState.status == StudySessionStatus.PREPARED
                ) {
                    studySessionController.updateTargetSeconds(updatedBlock.targetSeconds)
                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                }
                planRefreshTrigger++
            } else if (eval.hasConflict) {
                pendingGoalOverlap = PendingGoalOverlapState(
                    block = block,
                    requestedMinutes = safeMinutes,
                    eval = eval
                )
            }
        }
    }

    fun launchMockExamBellForBlock(block: StudyBlock, area: MockExamArea) {
        val matIds = block.entry?.allMaterialIds.orEmpty()
        val subjIds = resolveSubjectIdsForBlock(block)
        val baselineSec = blockAccumulatedSecondsMap[block.id] ?: 0L
        mockExamTracker.beginContext(
            block = block,
            date = todayDate,
            subjectIds = subjIds,
            materialIds = matIds,
            baselineSeconds = baselineSec,
            area = area,
            logRange = mockExamLogRange
        )
        AllServicesActivityLauncher.launchBell(context, startNodeId = area.startNodeId)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LearningDataReadinessBanner(cardShape = cardShape)

        when {
            // 1. 결과 저장/취소 대기 상태
            sessionState.status == StudySessionStatus.ENDED_PENDING -> {
                StudyRecordResultView(
                    cardShape = cardShape,
                    sessionState = sessionState,
                    onSave = { memo ->
                        scope.launch {
                            val saved = studySessionController.savePendingResult(memo)
                            TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                            planRefreshTrigger++
                            if (saved != null) {
                                Toast.makeText(
                                    context,
                                    context.tr("학습 기록을 저장했습니다.", "Study record saved."),
                                    Toast.LENGTH_SHORT
                                ).show()
                                onAfterSave?.invoke()
                            }
                        }
                    },
                    onDiscard = {
                        scope.launch {
                            studySessionController.discardPendingResult()
                            TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                            Toast.makeText(
                                context,
                                context.tr("학습 기록 저장을 취소했습니다.", "Discarded study record."),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }

            // 2. 전체 누적 타임라인 뷰
            showTimeline -> {
                StudyRecordTimelineView(
                    cardShape = cardShape,
                    records = records,
                    recordSubjects = recordSubjects,
                    subjects = subjects,
                    materials = materials,
                    chapters = chapters,
                    repository = repository,
                    onBack = { showTimeline = false },
                    onOpenSubjectManagement = onOpenSubjectManagement,
                    onOpenProgressManagement = onOpenProgressManagement
                )
            }

            // 3. 기본 화면: 날짜 네비게이션 + 일일 현황 카드 + 오늘의 플랜(시간표 블록) 목록
            else -> {
                // 날짜 선택 카드
                SettingsClothCard(
                    id = "study_record_date_header_card",
                    shape = cardShape,
                    clothShape = ClothLiftShape.RoundedRect(32.dp),
                    lift = 0.85f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = {
                                    selectedDate = PlannerDate.fromEpochDay(selectedDate.epochDay - 1)
                                    selectedBlockId = null
                                    preparedUiBlockId = null
                                },
                                modifier = Modifier.testTag("study_record_prev_date_btn")
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = tr("이전 날짜", "Previous date"))
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%04d.%02d.%02d (%s)",
                                        selectedDate.year,
                                        selectedDate.month,
                                        selectedDate.day,
                                        PlannerDate.isoDayLabel(selectedDate.dayOfWeekIso, isKo)
                                    ),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (isToday) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Text(
                                        text = if (isToday) tr("오늘", "Today") else tr("조회 전용", "Read-only"),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isToday) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!isToday) {
                                    IconButton(
                                        onClick = {
                                            selectedDate = todayDate
                                            selectedBlockId = null
                                            preparedUiBlockId = null
                                        },
                                        modifier = Modifier.testTag("study_record_today_btn")
                                    ) {
                                        Icon(Icons.Default.Today, contentDescription = tr("오늘로 이동", "Go to today"))
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        selectedDate = PlannerDate.fromEpochDay(selectedDate.epochDay + 1)
                                        selectedBlockId = null
                                        preparedUiBlockId = null
                                    },
                                    modifier = Modifier.testTag("study_record_next_date_btn")
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = tr("다음 날짜", "Next date"))
                                }
                            }
                        }

                        if (!isToday && sortedBlocks.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showImportDialog = true },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("study_record_import_blocks_btn")
                            ) {
                                Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("오늘로 가져오기 (이관 / 복사)", "Import to Today (Move / Copy)"))
                            }
                        }
                    }
                }

                // 일일 학습 현황 요약 카드 (탭 시 전체 타임라인 상세로 이동)
                SettingsClothCard(
                    id = "study_record_summary_card",
                    onClick = { showTimeline = true },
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
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                        .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (isToday) tr("오늘의 학습 현황", "Today's Study Status") else tr("일일 학습 현황", "Daily Study Status"),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr(
                                            "${dailyTotalCount}회 기록 · ${formatStudyDurationSeconds(dailyTotalSeconds, isKo)}",
                                            "$dailyTotalCount sessions · ${formatStudyDurationSeconds(dailyTotalSeconds, isKo)}"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = tr("타임라인 >", "Timeline >"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (sortedBlocks.isNotEmpty()) {
                            val ratio = if (plannedTargetSeconds > 0L) {
                                (dailyTotalSeconds.toFloat() / plannedTargetSeconds.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tr(
                                            "플랜 완료 $completedBlocksCount / ${sortedBlocks.size}",
                                            "Plans $completedBlocksCount / ${sortedBlocks.size}"
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = tr(
                                            "목표 ${formatStudyDurationSeconds(plannedTargetSeconds, isKo)}",
                                            "Goal ${formatStudyDurationSeconds(plannedTargetSeconds, isKo)}"
                                        ),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }

                // 현재 실행/대기 중인 Live Update 세션 제어 바
                if (sessionState.isLiveUpdateVisible) {
                    SettingsClothCard(
                        id = "study_record_active_session_card",
                        shape = cardShape,
                        clothShape = ClothLiftShape.RoundedRect(32.dp),
                        lift = 0.96f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("study_record_active_session_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("진행 중인 학습 · ${sessionState.label}", "Active · ${sessionState.label}"),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = CsatLiveUpdateBuilder.buildStudyLiveTexts(
                                            label = sessionState.label,
                                            status = sessionState.status,
                                            totalElapsedSeconds = sessionState.totalElapsedSeconds,
                                            targetSeconds = sessionState.targetSeconds,
                                            isKorean = isKo
                                        ).contentText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = CsatLiveUpdateBuilder.formatStudyClock(sessionState.totalElapsedSeconds),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                when (sessionState.status) {
                                    StudySessionStatus.PREPARED -> {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.startPreparedSession()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("시작", "Start"), fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.cancelPreparedSession()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(tr("종료", "Cancel"))
                                        }
                                    }
                                    StudySessionStatus.RUNNING -> {
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.pauseSession()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("일시 정지", "Pause"))
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.finishSessionToPendingResult()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("종료", "Finish"), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    StudySessionStatus.PAUSED -> {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.resumeSession()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("계속", "Resume"), fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    studySessionController.finishSessionToPendingResult()
                                                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("종료", "Finish"))
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }

                // 시간표 플랜 목록 카드
                SettingsClothCard(
                    id = "study_record_plan_list_card",
                    shape = cardShape,
                    clothShape = ClothLiftShape.RoundedRect(40.dp),
                    lift = 0.96f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("study_record_plan_list_card")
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
                            Text(
                                text = if (isToday) tr("오늘의 학습 플랜", "Today's Study Plans") else tr("해당 날짜의 학습 플랜", "Day's Study Plans"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = { AllServicesActivityLauncher.launchDayPlanner(context, selectedDate.epochDay) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("study_record_open_planner_btn")
                            ) {
                                Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("시간표 편집", "Edit Timetable"))
                            }
                        }

                        if (sortedBlocks.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = tr("시간표에 배정된 플랜이 없습니다.", "No study blocks scheduled on timetable."),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "일일 플래너 타임 테이블에서 칩을 선택해 시간표를 채우면 학습 준비를 시작할 수 있습니다.",
                                        "Paint blocks in the Daily Planner timetable to start tracking study sessions."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { AllServicesActivityLauncher.launchDayPlanner(context, selectedDate.epochDay) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("study_record_fill_planner_btn")
                                ) {
                                    Text(tr("일일 플래너에서 시간표 채우기", "Open Daily Planner"))
                                }
                            }
                        } else {
                            sortedBlocks.forEach { block ->
                                val blockSec = blockAccumulatedSecondsMap[block.id] ?: 0L
                                val isPrepared = preparedUiBlockId == block.id && isToday
                                val linkedMaterials = remember(block.entry, materialById) {
                                    block.entry?.allMaterialIds.orEmpty().mapNotNull { materialById[it] }
                                }
                                val isMockExam = remember(block, materialById) {
                                    isMockExamStudyBlock(block, materialById)
                                }

                                DayBlockPlanCard(
                                    block = block,
                                    blockAccumulatedSeconds = blockSec,
                                    isToday = isToday,
                                    isSelected = selectedBlockId == block.id,
                                    isPrepared = isPrepared,
                                    sessionState = sessionState,
                                    onToggleSelect = {
                                        selectedBlockId = if (selectedBlockId == block.id) null else block.id
                                    },
                                    onPressPrepare = {
                                        if (isPrepared) {
                                            preparedUiBlockId = null
                                        } else {
                                            runWithForwardConflictCheck {
                                                selectedBlockId = block.id
                                                preparedUiBlockId = block.id
                                            }
                                        }
                                    },
                                    cardShape = RoundedCornerShape(24.dp)
                                )

                                if (isPrepared) {
                                    StudyPreparePanel(
                                        block = block,
                                        blockAccumulatedSeconds = blockSec,
                                        todayTotalSeconds = dailyTotalSeconds,
                                        linkedMaterials = linkedMaterials,
                                        isMockExam = isMockExam,
                                        sessionState = sessionState,
                                        studyAppRepository = studyAppRepository,
                                        onRequestGoalMinutesChange = { newMinutes ->
                                            handleGoalMinutesEdit(block, newMinutes)
                                        },
                                        onOpenAppPicker = {
                                            appPickerBlock = block
                                        },
                                        onStartMockExam = {
                                            runWithForwardConflictCheck {
                                                val autoArea = detectMockExamAreaFromBlock(block, materialById, subjectById)
                                                if (autoArea != null) {
                                                    launchMockExamBellForBlock(block, autoArea)
                                                } else {
                                                    areaPickerBlock = block
                                                }
                                            }
                                        },
                                        onStartPrepared = {
                                            scope.launch {
                                                studySessionController.startPreparedSession()
                                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                            }
                                        },
                                        onPauseSession = {
                                            scope.launch {
                                                studySessionController.pauseSession()
                                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                            }
                                        },
                                        onResumeSession = {
                                            scope.launch {
                                                studySessionController.resumeSession()
                                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                            }
                                        },
                                        onCancelPrepared = {
                                            scope.launch {
                                                studySessionController.cancelPreparedSession()
                                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                            }
                                        },
                                        onFinishSession = {
                                            scope.launch {
                                                studySessionController.finishSessionToPendingResult()
                                                TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                                            }
                                        },
                                        cardShape = RoundedCornerShape(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // U6: 다른 날짜 -> 오늘로 이관/복사
    if (showImportDialog && !isToday) {
        CrossDateBlockImportDialog(
            sourcePlan = dayPlan,
            targetDate = todayDate,
            onExecuteTransfer = { selectedIds, isMove, placement, conflict ->
                dailyPlanRepository.executeImportBlocks(
                    sourceDate = selectedDate,
                    targetDate = todayDate,
                    selectedBlockIds = selectedIds,
                    isMove = isMove,
                    placementMode = placement,
                    conflictResolution = conflict
                )
            },
            onCompleted = {
                selectedDate = todayDate
                selectedBlockId = null
                preparedUiBlockId = null
                planRefreshTrigger++
            },
            onDismiss = { showImportDialog = false }
        )
    }

    // 앱 선택 팝업
    val pickerTargetBlock = appPickerBlock
    if (pickerTargetBlock != null) {
        val linkedMats = pickerTargetBlock.entry?.allMaterialIds.orEmpty().mapNotNull { materialById[it] }
        val isBookOnly = linkedMats.isNotEmpty() && linkedMats.all { it.materialType == MaterialType.BOOK }
        StudyAppPickerDialog(
            repository = studyAppRepository,
            registeredApps = registeredApps,
            isBookOnlyDefault = isBookOnly,
            onSelectApp = { app ->
                val displayName = studyAppRepository.resolveAppLabel(app.packageName, app.labelSnapshot)
                if (!studyAppRepository.isPackageLaunchable(app.packageName)) {
                    appPickerBlock = null
                    appLaunchErrorMessage = if (isKo) {
                        "\"$displayName\" 앱이 기기에서 삭제되었거나 실행할 수 없습니다."
                    } else {
                        "\"$displayName\" is not installed or cannot be launched."
                    }
                } else {
                    scope.launch {
                        val baseline = blockAccumulatedSecondsMap[pickerTargetBlock.id] ?: 0L
                        val matIds = pickerTargetBlock.entry?.allMaterialIds.orEmpty()
                        val subjIds = resolveSubjectIdsForBlock(pickerTargetBlock)
                        studySessionController.prepareStudySession(
                            block = pickerTargetBlock,
                            date = todayDate,
                            subjectIds = subjIds,
                            materialIds = matIds,
                            baselineSeconds = baseline,
                            targetSeconds = pickerTargetBlock.targetSeconds,
                            launchPackage = app.packageName
                        )
                        TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                        appPickerBlock = null
                        studyAppRepository.launchApp(app.packageName).onFailure {
                            appLaunchErrorMessage = if (isKo) {
                                "\"$displayName\" 앱을 실행하지 못했습니다."
                            } else {
                                "Failed to launch \"$displayName\"."
                            }
                        }
                    }
                }
            },
            onSelectStayInApp = {
                scope.launch {
                    val baseline = blockAccumulatedSecondsMap[pickerTargetBlock.id] ?: 0L
                    val matIds = pickerTargetBlock.entry?.allMaterialIds.orEmpty()
                    val subjIds = resolveSubjectIdsForBlock(pickerTargetBlock)
                    studySessionController.prepareStudySession(
                        block = pickerTargetBlock,
                        date = todayDate,
                        subjectIds = subjIds,
                        materialIds = matIds,
                        baselineSeconds = baseline,
                        targetSeconds = pickerTargetBlock.targetSeconds,
                        launchPackage = null
                    )
                    TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                    appPickerBlock = null
                }
            },
            onOpenConnectedAppsSettings = {
                appPickerBlock = null
                if (isTablet) {
                    showConnectedAppsSideSheet = true
                } else {
                    AllServicesActivityLauncher.launchStudyApps(context)
                }
            },
            onDismiss = { appPickerBlock = null }
        )
    }

    if (showConnectedAppsSideSheet) {
        val closeSideSheet = {
            showConnectedAppsSideSheet = false
            scope.launch {
                studyAppRepository.reloadRegisteredApps()
            }
            Unit
        }
        BackHandler(enabled = true) {
            closeSideSheet()
        }
        Dialog(
            onDismissRequest = closeSideSheet,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = closeSideSheet
                        )
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth(0.5f)
                        .widthIn(min = 340.dp, max = 560.dp)
                        .fillMaxHeight()
                        .testTag("study_apps_tablet_side_sheet"),
                    shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = tr("학습 앱 연결 관리", "Manage Study Apps"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = closeSideSheet,
                                modifier = Modifier.testTag("study_apps_tablet_side_sheet_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = tr("닫기", "Close")
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            StudyAppsSettingsDetailPane(cardShape = RoundedCornerShape(32.dp))
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    // U5-2: 모의고사 영역 선택 팝업
    val areaTargetBlock = areaPickerBlock
    if (areaTargetBlock != null) {
        MockExamAreaPickerDialog(
            onSelectArea = { chosenArea ->
                areaPickerBlock = null
                launchMockExamBellForBlock(areaTargetBlock, chosenArea)
            },
            onDismiss = { areaPickerBlock = null }
        )
    }

    // U8: 목표 시간 연장 겹침 처리 다이얼로그
    val overlapState = pendingGoalOverlap
    if (overlapState != null) {
        GoalOverlapResolutionDialog(
            evalResult = overlapState.eval,
            onChooseAction = { action ->
                scope.launch {
                    val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"))
                    val curCell = kstMinutesToGridCell(
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE)
                    )
                    val updatedPlan = dailyPlanRepository.executeGoalExtension(
                        todayDate = todayDate,
                        blockId = overlapState.block.id,
                        newTargetMinutes = overlapState.requestedMinutes,
                        action = action,
                        currentGridCell = curCell
                    )
                    dayPlan = updatedPlan
                    val updatedBlock = updatedPlan.blocks.firstOrNull { it.id == overlapState.block.id }
                    if (updatedBlock != null &&
                        sessionState.blockId == overlapState.block.id &&
                        sessionState.status == StudySessionStatus.PREPARED
                    ) {
                        studySessionController.updateTargetSeconds(updatedBlock.targetSeconds)
                        TimerWakeLockService.syncStudySessionLiveState(context, studySessionController.state.value)
                    }
                    pendingGoalOverlap = null
                    planRefreshTrigger++
                }
            },
            onDismiss = { pendingGoalOverlap = null }
        )
    }

    // U7: 정방향 타이머(타종/스톱워치/카운트다운) 충돌 확인 다이얼로그
    val pendingConflict = forwardConflictAction
    if (pendingConflict != null) {
        AlertDialog(
            onDismissRequest = { forwardConflictAction = null },
            title = { Text(tr("진행 중인 타이머 종료", "Stop Active Timer"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "현재 진행 중인 타종 또는 스톱워치 세션이 있습니다. 계속하면 진행 중인 세션은 저장되지 않고 종료됩니다.",
                        "An active timer or stopwatch session is running. Continuing will cancel it without saving."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        TimerCoordinator.dispatchCsatTimerCommand(context, "CANCEL")
                        timerRuntimeController.launchCancelStopwatch()
                        timerRuntimeController.resetCountdown()
                        TimerWakeLockService.release(context, force = true)
                        forwardConflictAction = null
                        pendingConflict()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("study_forward_conflict_confirm_btn")
                ) {
                    Text(tr("종료하고 계속", "Stop & Continue"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { forwardConflictAction = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            },
            shape = RoundedCornerShape(28.dp)
        )
    }

    if (appLaunchErrorMessage != null) {
        AlertDialog(
            onDismissRequest = { appLaunchErrorMessage = null },
            title = { Text(tr("앱 실행 불가", "Cannot Launch App"), fontWeight = FontWeight.Bold) },
            text = { Text(appLaunchErrorMessage ?: "") },
            confirmButton = {
                TextButton(
                    onClick = { appLaunchErrorMessage = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("확인", "OK"))
                }
            }
        )
    }
}

