package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppContainer
import com.example.data.model.planner.AnnualPlanLevel
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.planner.buildAnnualCalendarDateMarkers
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.fadingHorizontalScrollEdges
import com.example.ui.features.planner.YearPlannerViewModel
import com.example.ui.theme.ClothTier
import com.example.ui.theme.FadeEdgeTokens
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

private data class AnnualPlanEditorRequest(
    val planLevel: String,
    val initialMonth: Int?,
    val existingPlan: AnnualStudyPlanEntity?
)

/**
 * 연간 플래너(Year Planner) 통합 패널.
 * - A. 연간 목표 (상단) + B. 월별 학습 계획 + C. 12개월 주요 일정 캘린더 + D. 일일·주간 연결
 * - `StudyPlanPane` 내부 YEAR 모드 및 독립 `YearPlannerActivity` 양쪽에서 재사용됩니다.
 * - 12개 월 카드를 모두 ClothLift로 렌더링하며 현재 월은 강한 상승, 나머지 월은 1/4 상승을 적용합니다.
 */
@Composable
internal fun YearPlannerPane(
    contentHorizontalPadding: Dp = 0.dp,
    onOpenDayPlanner: ((PlannerDate) -> Unit)? = null,
    onOpenStandalone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContainer = remember(context) { AppContainer.get(context) }
    val viewModel: YearPlannerViewModel = viewModel(
        key = "year_planner",
        factory = YearPlannerViewModel.Factory(
            repository = appContainer.plannerRepository,
            annualStudyPlanRepository = appContainer.annualStudyPlanRepository,
            weeklyRoutineRepository = appContainer.weeklyRoutineRepository
        )
    )

    val isKo = isKoreanLocale()
    val selectedYear by viewModel.selectedYear.collectAsStateWithLifecycle()
    val plannerItems by viewModel.plannerItems.collectAsStateWithLifecycle()
    val annualPlans by viewModel.annualPlans.collectAsStateWithLifecycle()
    val annualMilestones by viewModel.annualMilestones.collectAsStateWithLifecycle()
    val weeklyRoutines by viewModel.weeklyRoutines.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val allSubjects by appContainer.subjectRepository.allSubjects.collectAsStateWithLifecycle(initialValue = emptyList())
    val allMaterials by appContainer.progressRepository.materials.collectAsStateWithLifecycle()
    val allLearningRecords by appContainer.subjectRepository.allLearningRecords.collectAsStateWithLifecycle(initialValue = emptyList())

    val subjectChoices = remember(allSubjects) {
        allSubjects
            .filter { it.isActive && it.effectiveName.isNotBlank() }
            .map { AnnualPlanSubjectChoice(id = it.id, name = it.effectiveName.trim()) }
    }
    val materialChoices = remember(allMaterials) {
        allMaterials
            .filter { it.title.isNotBlank() }
            .map {
                AnnualPlanMaterialChoice(
                    id = it.id,
                    title = it.title.trim(),
                    subjectIds = it.selectedSubjectIds.toList()
                )
            }
    }

    val coroutineScope = rememberCoroutineScope()
    val today by rememberCurrentPlannerDate()
    val initialTargetIndex = remember { yearPlannerTargetIndex(selectedYear, today) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialTargetIndex)
    BindScrollToClothTracker(listState.isScrollInProgress)

    var todayScrollTrigger by remember { mutableIntStateOf(0) }
    var selectedMonthlyTab by rememberSaveable(selectedYear) {
        mutableIntStateOf(if (selectedYear == today.year) today.month else 1)
    }

    var editingDate by remember { mutableStateOf<PlannerDate?>(null) }
    var editingItem by remember { mutableStateOf<PlannerItem?>(null) }
    var annualEditorRequest by remember { mutableStateOf<AnnualPlanEditorRequest?>(null) }
    var linkingRoutinePlan by remember { mutableStateOf<AnnualStudyPlanEntity?>(null) }

    val plansByMonth = remember(plannerItems) {
        plannerItems.groupBy { it.month }
            .mapValues { (_, items) -> items.associateBy { it.day } }
    }
    val annualGoals = remember(annualPlans) {
        annualPlans.filter { it.isAnnualGoal }
    }
    val annualGoalsById = remember(annualGoals) {
        annualGoals.associateBy { it.id }
    }
    val monthlyPlans = remember(annualPlans) {
        annualPlans.filter { it.isMonthlyPlan }
    }
    val monthlyPlansByMonth = remember(monthlyPlans) {
        monthlyPlans.groupBy { (it.targetMonth ?: 1).coerceIn(1, 12) }
    }
    val monthlyPlansByParentId = remember(monthlyPlans) {
        monthlyPlans.filter { !it.parentPlanId.isNullOrBlank() }.groupBy { it.parentPlanId!! }
    }
    val milestonesByPlanId = remember(annualMilestones) {
        annualMilestones.groupBy { it.planId }
    }
    val routinesByAnnualPlanId = remember(weeklyRoutines) {
        weeklyRoutines.filter { !it.linkedAnnualPlanId.isNullOrBlank() }.groupBy { it.linkedAnnualPlanId!! }
    }
    val annualDateMarkers = remember(selectedYear, annualPlans, annualMilestones, isKo) {
        buildAnnualCalendarDateMarkers(
            year = selectedYear,
            plans = annualPlans,
            milestones = annualMilestones,
            isKo = isKo
        )
    }

    val months = remember { (1..12).toList() }

    val autoScrollKey = Triple(selectedYear, today.year, today.month)
    var lastAutoScrollKey by remember { mutableStateOf(autoScrollKey) }
    LaunchedEffect(autoScrollKey) {
        val (prevYear, prevTodayYear, prevTodayMonth) = lastAutoScrollKey
        if (autoScrollKey != lastAutoScrollKey) {
            lastAutoScrollKey = autoScrollKey
            val targetIndex = yearPlannerTargetIndex(selectedYear, today)
            if (selectedYear != prevYear) {
                listState.scrollToItem(targetIndex)
            } else if (
                selectedYear == today.year &&
                (today.year != prevTodayYear || today.month != prevTodayMonth)
            ) {
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp
    val viewportHeight = remember(screenHeightDp) {
        (screenHeightDp.dp - 98.dp - 250.dp).coerceIn(420.dp, 760.dp)
    }

    val routineLinkedToast = tr("주간 루틴에 연결되었습니다.", "Linked to Weekly Routine.")

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 컨트롤 카드 (ClothLift 적용, 외곽 테두리 없음)
        SettingsClothCard(
            id = "year_planner_control_card",
            shape = AppDesignDimensions.MediumCardShape,
            clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
            lift = ClothTier.LIFT_CARD,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentHorizontalPadding)
                .testTag("year_planner_control_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingsClothSubTile(
                        id = "year_planner_year_pill",
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = ClothTier.LIFT_ROW_RESTING,
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 4.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.previousYear() },
                                modifier = Modifier.testTag("year_planner_prev_year_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = tr("이전 연도", "Previous year"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "$selectedYear",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp)
                                    .testTag("year_planner_year_label")
                            )
                            IconButton(
                                onClick = { viewModel.nextYear() },
                                modifier = Modifier.testTag("year_planner_next_year_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = tr("다음 연도", "Next year"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = tr(
                            "목표 ${annualGoals.size} · 일정 ${plannerItems.size}",
                            "${annualGoals.size} goals · ${plannerItems.size} events"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            val targetDate = if (today.year == selectedYear) {
                                today
                            } else {
                                PlannerDate(selectedYear, 1, 1)
                            }
                            if (onOpenDayPlanner != null) {
                                onOpenDayPlanner(targetDate)
                            } else {
                                viewModel.clearError()
                                editingDate = targetDate
                                editingItem = plansByMonth[targetDate.month]?.get(targetDate.day)
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("year_planner_new_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("새 일정", "New Plan"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val targetDate = if (today.year == selectedYear) {
                                today
                            } else {
                                PlannerDate(selectedYear, 1, 1)
                            }
                            val existing = plansByMonth[targetDate.month]?.get(targetDate.day)
                            viewModel.clearError()
                            editingDate = targetDate
                            editingItem = existing?.copy(isHighlighted = true) ?: PlannerItem(
                                year = targetDate.year,
                                month = targetDate.month,
                                day = targetDate.day,
                                content = "",
                                isHighlighted = true
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("year_planner_highlight_new_btn")
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("중요 일정", "Key Event"), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val now = PlannerDate.today()
                            selectedMonthlyTab = now.month
                            todayScrollTrigger++
                            if (now.year == selectedYear) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(yearPlannerTargetIndex(selectedYear, now))
                                }
                            } else {
                                viewModel.changeYear(now.year)
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("year_planner_today_btn")
                    ) {
                        Icon(Icons.Default.Today, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("오늘", "Today"), maxLines = 1)
                    }

                    if (onOpenStandalone != null) {
                        OutlinedButton(
                            onClick = onOpenStandalone,
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("year_planner_open_standalone_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("전체 화면", "Full Screen"), maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. A. 연간 목표 섹션 (상단 배치)
        AnnualGoalsSection(
            year = selectedYear,
            annualGoals = annualGoals,
            monthlyPlansByParentId = monthlyPlansByParentId,
            milestonesByPlanId = milestonesByPlanId,
            learningRecords = allLearningRecords,
            contentHorizontalPadding = contentHorizontalPadding,
            onAddGoal = {
                annualEditorRequest = AnnualPlanEditorRequest(
                    planLevel = AnnualPlanLevel.ANNUAL_GOAL,
                    initialMonth = null,
                    existingPlan = null
                )
            },
            onEditGoal = { goal ->
                annualEditorRequest = AnnualPlanEditorRequest(
                    planLevel = AnnualPlanLevel.ANNUAL_GOAL,
                    initialMonth = null,
                    existingPlan = goal
                )
            },
            onToggleMilestone = viewModel::toggleMilestoneCompleted,
            onOpenDayPlanner = onOpenDayPlanner
        )

        // 3. B. 월별 학습 계획 섹션
        MonthlyPlansSection(
            year = selectedYear,
            selectedMonth = selectedMonthlyTab,
            onSelectMonth = { m ->
                selectedMonthlyTab = m
                coroutineScope.launch {
                    listState.animateScrollToItem((m - 1).coerceIn(0, 11))
                }
            },
            monthlyPlansByMonth = monthlyPlansByMonth,
            annualGoalsById = annualGoalsById,
            milestonesByPlanId = milestonesByPlanId,
            learningRecords = allLearningRecords,
            routinesByAnnualPlanId = routinesByAnnualPlanId,
            monthPlannerItems = plansByMonth[selectedMonthlyTab].orEmpty(),
            contentHorizontalPadding = contentHorizontalPadding,
            onAddMonthlyPlan = { m ->
                annualEditorRequest = AnnualPlanEditorRequest(
                    planLevel = AnnualPlanLevel.MONTHLY_PLAN,
                    initialMonth = m,
                    existingPlan = null
                )
            },
            onEditMonthlyPlan = { plan ->
                annualEditorRequest = AnnualPlanEditorRequest(
                    planLevel = AnnualPlanLevel.MONTHLY_PLAN,
                    initialMonth = plan.targetMonth,
                    existingPlan = plan
                )
            },
            onToggleMilestone = viewModel::toggleMilestoneCompleted,
            onLinkRoutine = { plan -> linkingRoutinePlan = plan },
            onOpenDayPlanner = onOpenDayPlanner
        )

        // 4. C. 주요 일정 (12개월 가로 달력 영역)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentHorizontalPadding.coerceAtLeast(16.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("주요 일정 · 연간 달력", "Key Events · Yearly Calendar"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = tr("길게 눌러 일정 편집", "Long-press to edit"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(viewportHeight)
        ) {
            val paneWidth = maxWidth
            val visibleColumns = remember(paneWidth) {
                when {
                    paneWidth < 540.dp -> 1
                    paneWidth < 800.dp -> 2
                    paneWidth < 1100.dp -> 3
                    paneWidth < 1400.dp -> 4
                    else -> 5
                }
            }
            val spacing = 14.dp
            val sidePadding = contentHorizontalPadding.coerceAtLeast(16.dp)
            val columnWidth = remember(paneWidth, visibleColumns, sidePadding) {
                if (visibleColumns == 1) {
                    (paneWidth - sidePadding * 2).coerceAtLeast(260.dp)
                } else {
                    ((paneWidth - sidePadding * 2 - spacing * (visibleColumns - 1)) / visibleColumns)
                        .coerceAtLeast(260.dp)
                }
            }

            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .fadingHorizontalScrollEdges(
                        listState = listState,
                        // 폰(1열)에서는 80dp 페이드가 카드 폭의 상당 부분을 지우므로 좌우 여백(sidePadding)만큼만 적용
                        fadeLength = if (visibleColumns == 1) sidePadding else FadeEdgeTokens.HorizontalFadeDp,
                        deadZone = if (visibleColumns == 1) 0f else FadeEdgeTokens.HORIZONTAL_DEAD_ZONE
                    )
                    .testTag("year_planner_row"),
                // ClothLift 현재 달 외곽 에이프런이 잘리지 않도록 상하 충분한 콘텐츠 패딩 확보
                contentPadding = PaddingValues(horizontal = sidePadding, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                items(items = months, key = { it }) { month ->
                    val isCurrentMonth = selectedYear == today.year && month == today.month
                    YearPlannerMonthColumn(
                        year = selectedYear,
                        month = month,
                        plans = plansByMonth[month] ?: emptyMap(),
                        columnWidth = columnWidth,
                        isCurrentMonth = isCurrentMonth,
                        today = today,
                        todayScrollTrigger = todayScrollTrigger,
                        annualDateMarkers = annualDateMarkers[month].orEmpty(),
                        onDateTap = { date, existing ->
                            if (onOpenDayPlanner != null) {
                                onOpenDayPlanner(date)
                            } else {
                                viewModel.clearError()
                                editingDate = date
                                editingItem = existing
                            }
                        },
                        onDateLongPress = { date, existing ->
                            viewModel.clearError()
                            editingDate = date
                            editingItem = existing
                        }
                    )
                }
            }
        }
    }

    val targetDate = editingDate
    if (targetDate != null) {
        YearPlannerEditDialog(
            date = targetDate,
            initialItem = editingItem,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onClearError = viewModel::clearError,
            onDismiss = {
                viewModel.clearError()
                editingDate = null
                editingItem = null
            },
            onSave = { content, isHighlighted ->
                viewModel.savePlan(
                    year = targetDate.year,
                    month = targetDate.month,
                    day = targetDate.day,
                    content = content,
                    isHighlighted = isHighlighted,
                    colorHex = editingItem?.colorHex ?: "",
                    id = editingItem?.id ?: 0L,
                    onSuccess = {
                        editingDate = null
                        editingItem = null
                    }
                )
            },
            onDelete = {
                val itemToDelete = editingItem ?: return@YearPlannerEditDialog
                viewModel.deletePlan(itemToDelete) {
                    editingDate = null
                    editingItem = null
                }
            }
        )
    }

    val editorReq = annualEditorRequest
    if (editorReq != null) {
        val existingMilestones = editorReq.existingPlan?.id?.let { milestonesByPlanId[it] }.orEmpty()
        AnnualPlanEditorDialog(
            year = selectedYear,
            planLevel = editorReq.planLevel,
            initialMonth = editorReq.initialMonth,
            initialPlan = editorReq.existingPlan,
            initialMilestones = existingMilestones,
            annualGoals = annualGoals,
            subjects = subjectChoices,
            materials = materialChoices,
            isSaving = isSaving,
            onDismiss = { annualEditorRequest = null },
            onSave = { planEntity, milestones ->
                viewModel.saveAnnualPlanWithMilestones(planEntity, milestones) {
                    annualEditorRequest = null
                }
            },
            onDelete = editorReq.existingPlan?.let { existing ->
                {
                    viewModel.deleteAnnualPlan(existing.id) {
                        annualEditorRequest = null
                    }
                }
            }
        )
    }

    val routineLinkTarget = linkingRoutinePlan
    if (routineLinkTarget != null) {
        LinkMonthlyPlanToRoutineDialog(
            plan = routineLinkTarget,
            routines = weeklyRoutines,
            onToggleLink = { routine ->
                viewModel.toggleRoutineLinkToAnnualPlan(routine, routineLinkTarget.id)
            },
            onCreateLinkedRoutine = { content, dow, sh, sm, eh, em ->
                viewModel.createLinkedWeeklyRoutine(
                    annualPlanId = routineLinkTarget.id,
                    content = content,
                    dayOfWeek = dow,
                    startHour = sh,
                    startMinute = sm,
                    endHour = eh,
                    endMinute = em,
                    onSuccess = {
                        Toast.makeText(context, routineLinkedToast, Toast.LENGTH_SHORT).show()
                    }
                )
            },
            onDismiss = { linkingRoutinePlan = null }
        )
    }
}
