package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppContainer
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.fadingHorizontalScrollEdges
import com.example.ui.features.routine.WeeklyRoutineViewModel
import com.example.ui.theme.ClothTier
import com.example.ui.theme.FadeEdgeTokens
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

private data class PendingWeeklyApplyConflict(
    val targetDate: PlannerDate,
    val routines: List<WeeklyRoutineItem>,
    val conflictingLabels: List<String>
)

/**
 * 주간 루틴(Weekly Routine) 통합 패널.
 * - 7개 요일 카드 및 모든 루틴 할 일 카드에서 외곽 테두리를 제거하고 ClothLift로 통일합니다.
 * - 모든 요일 루틴 카드에 동일한 ClothLift 기준(미완료 0.4f / 완료 0.1f)을 적용합니다.
 * - 완료 체크는 이번 주 해당 요일의 날짜별 완료 테이블에 저장되어 다음 주에 자동 리셋됩니다.
 * - '날짜에 적용' 액션으로 원하는 날짜의 일일 계획에 병합/대체 적용할 수 있습니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeeklyRoutinePane(
    contentHorizontalPadding: Dp = 0.dp,
    onOpenDayPlanner: ((PlannerDate) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenStandalone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val container = remember(context) { AppContainer.get(context) }
    val viewModel: WeeklyRoutineViewModel = viewModel(
        key = "weekly_routine",
        factory = WeeklyRoutineViewModel.Factory(
            repository = container.weeklyRoutineRepository,
            dailyPlanRepository = container.dailyPlanRepository,
            annualStudyPlanRepository = container.annualStudyPlanRepository
        )
    )

    val isKo = isKoreanLocale()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val monthlyPlans by viewModel.monthlyPlans.collectAsStateWithLifecycle()
    val completedKeys by viewModel.completedRoutineKeys.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val monthlyPlanById = remember(monthlyPlans) {
        monthlyPlans.associateBy { it.id }
    }
    val routinesByDay = remember(routines) {
        routines.groupBy { it.dayOfWeek }
    }
    val days = remember { (1..7).toList() }

    val coroutineScope = rememberCoroutineScope()
    val today by rememberCurrentPlannerDate()
    LaunchedEffect(today) {
        viewModel.updateWeekReferenceDate(today)
    }

    val initialDayIndex = remember { weeklyRoutineTargetIndex(today) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialDayIndex)
    BindScrollToClothTracker(listState.isScrollInProgress)

    var lastAlignedDayIso by remember { mutableIntStateOf(today.dayOfWeekIso) }
    LaunchedEffect(today.dayOfWeekIso) {
        if (today.dayOfWeekIso != lastAlignedDayIso) {
            lastAlignedDayIso = today.dayOfWeekIso
            listState.animateScrollToItem(weeklyRoutineTargetIndex(today))
        }
    }

    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<WeeklyRoutineItem?>(null) }
    var defaultDayOfWeek by rememberSaveable { mutableIntStateOf(today.dayOfWeekIso) }
    var showTodayRoutinePicker by remember { mutableStateOf(false) }

    val todayRoutines = remember(routinesByDay, today.dayOfWeekIso) {
        routinesByDay[today.dayOfWeekIso].orEmpty()
    }
    val hasTodayRoutine = todayRoutines.isNotEmpty()

    var showApplyDateDialog by remember { mutableStateOf(false) }
    var applySourceDayOfWeek by rememberSaveable { mutableIntStateOf(today.dayOfWeekIso) }
    var pendingConflict by remember { mutableStateOf<PendingWeeklyApplyConflict?>(null) }

    val appliedToastFmt = tr("%s에 루틴 %d건이 적용되었습니다.", "Applied %2\$d routines to %1\$s.")
    val noRoutineToast = tr("적용할 루틴이 없습니다.", "No routines to apply.")

    fun executeApplyToDate(
        targetDate: PlannerDate,
        sourceRoutines: List<WeeklyRoutineItem>,
        conflictMode: WeeklyApplyConflictMode?
    ) {
        if (sourceRoutines.isEmpty()) {
            Toast.makeText(context, noRoutineToast, Toast.LENGTH_SHORT).show()
            return
        }
        coroutineScope.launch {
            val result = viewModel.applyRoutinesToDate(
                targetDate = targetDate,
                routines = sourceRoutines,
                conflictMode = conflictMode
            )
            if (result.needsConflictChoice) {
                pendingConflict = PendingWeeklyApplyConflict(
                    targetDate = targetDate,
                    routines = sourceRoutines,
                    conflictingLabels = result.conflictingLabels
                )
            } else {
                pendingConflict = null
                showApplyDateDialog = false
                val dateLabel = "${targetDate.month}/${targetDate.day}"
                val msg = if (isKo) {
                    "${dateLabel}에 루틴 ${result.appliedCount}건이 적용되었습니다."
                } else {
                    "Applied ${result.appliedCount} routines to $dateLabel."
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val configuration = LocalConfiguration.current
    val viewportHeight = remember(configuration.screenHeightDp) {
        (configuration.screenHeightDp.dp - 98.dp - 250.dp).coerceIn(420.dp, 760.dp)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 컨트롤 카드 (외곽 테두리 없음)
        SettingsClothCard(
            id = "weekly_routine_control_card",
            shape = AppDesignDimensions.MediumCardShape,
            clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
            lift = ClothTier.LIFT_CARD,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentHorizontalPadding)
                .testTag("weekly_routine_control_card")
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
                        id = "weekly_routine_week_pill",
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
                                onClick = {
                                    coroutineScope.launch {
                                        val prev = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                        listState.animateScrollToItem(prev)
                                    }
                                },
                                modifier = Modifier.testTag("weekly_routine_prev_day_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = tr("이전 요일", "Previous day"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = tr("월 ~ 일", "Mon – Sun"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp)
                                    .testTag("weekly_routine_week_label")
                            )
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        val next = (listState.firstVisibleItemIndex + 1).coerceAtMost(days.lastIndex)
                                        listState.animateScrollToItem(next)
                                    }
                                },
                                modifier = Modifier.testTag("weekly_routine_next_day_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = tr("다음 요일", "Next day"),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    FilledIconButton(
                        onClick = {
                            viewModel.clearError()
                            defaultDayOfWeek = today.dayOfWeekIso
                            when {
                                todayRoutines.isEmpty() -> {
                                    editingItem = null
                                    showEditor = true
                                }
                                todayRoutines.size == 1 -> {
                                    editingItem = todayRoutines.first()
                                    showEditor = true
                                }
                                else -> {
                                    showTodayRoutinePicker = true
                                }
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (hasTodayRoutine) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            contentColor = if (hasTodayRoutine) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            }
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(
                                if (hasTodayRoutine) {
                                    "weekly_routine_today_edit_btn"
                                } else {
                                    "weekly_routine_today_add_btn"
                                }
                            )
                    ) {
                        Icon(
                            imageVector = if (hasTodayRoutine) Icons.Default.Edit else Icons.Default.Add,
                            contentDescription = if (hasTodayRoutine) {
                                tr("오늘 루틴 수정", "Edit today's routine")
                            } else {
                                tr("오늘 일일 계획 추가", "Add today's routine")
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            applySourceDayOfWeek = today.dayOfWeekIso
                            showApplyDateDialog = true
                        },
                        enabled = routines.isNotEmpty(),
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("weekly_routine_apply_date_btn")
                    ) {
                        Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("날짜에 적용", "Apply to Date"), maxLines = 1)
                    }
                }
            }
        }

        // 2. 요일 열(월~일) 가로 스크롤 영역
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
            val spacing = 12.dp
            val sidePadding = contentHorizontalPadding.coerceAtLeast(16.dp)
            val columnWidth = remember(paneWidth, visibleColumns, sidePadding) {
                if (visibleColumns == 1) {
                    (paneWidth - sidePadding * 2).coerceAtLeast(240.dp)
                } else {
                    ((paneWidth - sidePadding * 2 - spacing * (visibleColumns - 1)) / visibleColumns)
                        .coerceAtLeast(220.dp)
                }
            }
            val todayIso = today.dayOfWeekIso

            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .fadingHorizontalScrollEdges(
                        listState = listState,
                        fadeLength = if (visibleColumns == 1) sidePadding else FadeEdgeTokens.HorizontalFadeDp,
                        deadZone = if (visibleColumns == 1) 0f else FadeEdgeTokens.HORIZONTAL_DEAD_ZONE
                    )
                    .testTag("weekly_routine_row"),
                contentPadding = PaddingValues(horizontal = sidePadding, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                items(items = days, key = { it }) { dayOfWeek ->
                    val dayItems = routinesByDay[dayOfWeek].orEmpty()
                    val isTodayDay = dayOfWeek == todayIso
                    val dayDate = remember(dayOfWeek, today) {
                        PlannerDate.currentWeekDateForIsoDay(dayOfWeek, today)
                    }
                    val dayDateKey = remember(dayDate) { dayDate.toIsoString() }
                    val dayLabel = PlannerDate.isoDayLabel(dayOfWeek, isKo)
                    val cardShape = AppDesignDimensions.MediumCardShape

                    SettingsClothCard(
                        id = "weekly_routine_day_${dayOfWeek}",
                        shape = cardShape,
                        clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
                        lift = if (isTodayDay) ClothTier.LIFT_CARD else ClothTier.LIFT_CARD_RESTING,
                        verticalArrangement = Arrangement.Top,
                        modifier = Modifier
                            .width(columnWidth)
                            .fillMaxHeight()
                            .testTag("weekly_routine_day_card_$dayOfWeek")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(cardShape)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = onOpenDayPlanner != null) {
                                        onOpenDayPlanner?.invoke(dayDate)
                                    }
                                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                                    .testTag("weekly_routine_day_header_$dayOfWeek"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isKo) "${dayLabel}요일" else dayLabel,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (isTodayDay) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = "${dayDate.month}/${dayDate.day} · ${dayItems.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (dayItems.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            applySourceDayOfWeek = dayOfWeek
                                            showApplyDateDialog = true
                                        },
                                        modifier = Modifier.testTag("weekly_routine_day_apply_btn_$dayOfWeek")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DriveFileMove,
                                            contentDescription = tr("이 요일 루틴 날짜에 적용", "Apply day routines to date"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                thickness = 1.dp
                            )

                            val colScroll = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(colScroll)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (dayItems.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                viewModel.clearError()
                                                editingItem = null
                                                defaultDayOfWeek = dayOfWeek
                                                showEditor = true
                                            }
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tr("등록된 루틴 없음 · 눌러서 추가", "No routines · Tap to add"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    dayItems.forEach { item ->
                                        val isCompleted = WeeklyRoutineViewModel.completionKey(item.id, dayDateKey) in completedKeys
                                        val accentColor = remember(item.colorHex) {
                                            parseHexColorOrNull(item.colorHex)
                                        } ?: MaterialTheme.colorScheme.primary
                                        val itemLift = if (isCompleted) 0.1f else 0.4f

                                        // 모든 요일 할 일 카드: 테두리 없음 + ClothLift 통일(미완료 0.4f / 완료 0.1f)
                                        SettingsClothSubTile(
                                            id = "weekly_routine_item_${dayOfWeek}_${item.id}",
                                            shape = RoundedCornerShape(16.dp),
                                            clothShape = ClothLiftShape.RoundedRect(16.dp),
                                            lift = itemLift,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            onClick = {
                                                viewModel.clearError()
                                                editingItem = item
                                                defaultDayOfWeek = item.dayOfWeek
                                                showEditor = true
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("weekly_routine_item_${item.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(4.dp)
                                                        .height(32.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(
                                                            if (isCompleted) accentColor.copy(alpha = 0.4f) else accentColor
                                                        )
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = formatRoutineTimeRange(item),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = if (isCompleted) accentColor.copy(alpha = 0.55f) else accentColor
                                                    )
                                                    Text(
                                                        text = item.content,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            textDecoration = if (isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                                        ),
                                                        color = if (isCompleted) {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val linkedPlan = item.linkedAnnualPlanId?.let { monthlyPlanById[it] }
                                                    if (linkedPlan != null) {
                                                        val monthPrefix = if (isKo) "${linkedPlan.targetMonth ?: 1}월" else "M${linkedPlan.targetMonth ?: 1}"
                                                        Surface(
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                                        ) {
                                                            Text(
                                                                text = "$monthPrefix · ${linkedPlan.title}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                IconButton(
                                                    onClick = {
                                                        viewModel.toggleCompletion(
                                                            routineId = item.id,
                                                            dateKey = dayDateKey,
                                                            completed = !isCompleted
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("weekly_routine_check_${item.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isCompleted) {
                                                            Icons.Default.CheckCircle
                                                        } else {
                                                            Icons.Default.RadioButtonUnchecked
                                                        },
                                                        contentDescription = if (isCompleted) {
                                                            tr("루틴 완료 해제", "Mark routine incomplete")
                                                        } else {
                                                            tr("루틴 완료 표시", "Mark routine complete")
                                                        },
                                                        tint = if (isCompleted) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.size(22.dp)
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
            }
        }
    }

    if (showApplyDateDialog) {
        WeeklyRoutineApplyDateDialog(
            today = today,
            initialSourceDayOfWeek = applySourceDayOfWeek,
            routinesByDay = routinesByDay,
            onDismiss = { showApplyDateDialog = false },
            onConfirm = { sourceDow, targetDate ->
                val list = routinesByDay[sourceDow].orEmpty()
                executeApplyToDate(targetDate = targetDate, sourceRoutines = list, conflictMode = null)
            }
        )
    }

    val conflict = pendingConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            modifier = Modifier.testTag("weekly_routine_apply_conflict_dialog"),
            title = {
                Text(
                    text = tr("시간표가 겹칩니다", "Time Slot Conflict"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(
                            "선택한 날짜(${conflict.targetDate.month}/${conflict.targetDate.day})에 이미 등록된 시간표 블록이 있습니다. 적용 방식을 선택해 주세요.",
                            "The selected date (${conflict.targetDate.month}/${conflict.targetDate.day}) already has overlapping blocks. Choose how to apply."
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (conflict.conflictingLabels.isNotEmpty()) {
                        Text(
                            text = conflict.conflictingLabels.take(4).joinToString("\n• ", prefix = "• "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingConflict = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            executeApplyToDate(
                                targetDate = conflict.targetDate,
                                sourceRoutines = conflict.routines,
                                conflictMode = WeeklyApplyConflictMode.MERGE
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("weekly_routine_conflict_merge_btn")
                    ) {
                        Text(tr("병합", "Merge"))
                    }
                    Button(
                        onClick = {
                            executeApplyToDate(
                                targetDate = conflict.targetDate,
                                sourceRoutines = conflict.routines,
                                conflictMode = WeeklyApplyConflictMode.REPLACE
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("weekly_routine_conflict_replace_btn")
                    ) {
                        Text(tr("대체", "Replace"))
                    }
                }
            }
        )
    }

    if (showTodayRoutinePicker) {
        val currentTodayRoutines = routinesByDay[today.dayOfWeekIso].orEmpty()
        AlertDialog(
            onDismissRequest = { showTodayRoutinePicker = false },
            modifier = Modifier.testTag("weekly_routine_today_picker_dialog"),
            title = {
                Text(
                    text = tr("오늘 루틴 수정", "Edit Today's Routine"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("수정할 오늘 루틴을 선택하세요.", "Select a routine for today to edit."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    currentTodayRoutines.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showTodayRoutinePicker = false
                                    viewModel.clearError()
                                    editingItem = item
                                    defaultDayOfWeek = item.dayOfWeek
                                    showEditor = true
                                }
                                .testTag("weekly_routine_today_picker_item_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = formatRoutineTimeRange(item),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = item.content,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTodayRoutinePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        showTodayRoutinePicker = false
                        viewModel.clearError()
                        editingItem = null
                        defaultDayOfWeek = today.dayOfWeekIso
                        showEditor = true
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("weekly_routine_today_picker_add_new_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("새 루틴 추가", "Add New"))
                }
            }
        )
    }

    if (showEditor) {
        WeeklyRoutineEditDialog(
            initialItem = editingItem,
            initialDayOfWeek = defaultDayOfWeek,
            monthlyPlans = monthlyPlans,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onClearError = viewModel::clearError,
            onDismiss = {
                viewModel.clearError()
                showEditor = false
                editingItem = null
            },
            onSave = { content, dow, sh, sm, eh, em, linkedAnnualPlanId ->
                viewModel.saveRoutine(
                    id = editingItem?.id ?: 0L,
                    content = content,
                    dayOfWeek = dow,
                    startHour = sh,
                    startMinute = sm,
                    endHour = eh,
                    endMinute = em,
                    colorHex = editingItem?.colorHex ?: "",
                    linkedAnnualPlanId = linkedAnnualPlanId,
                    onSuccess = {
                        showEditor = false
                        editingItem = null
                    }
                )
            },
            onDelete = {
                val target = editingItem ?: return@WeeklyRoutineEditDialog
                viewModel.deleteRoutine(target) {
                    showEditor = false
                    editingItem = null
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyRoutineApplyDateDialog(
    today: PlannerDate,
    initialSourceDayOfWeek: Int,
    routinesByDay: Map<Int, List<WeeklyRoutineItem>>,
    onDismiss: () -> Unit,
    onConfirm: (sourceDayOfWeek: Int, targetDate: PlannerDate) -> Unit
) {
    val isKo = isKoreanLocale()
    var sourceDow by rememberSaveable(initialSourceDayOfWeek) { mutableIntStateOf(initialSourceDayOfWeek.coerceIn(1, 7)) }
    var targetEpochDay by rememberSaveable(today.epochDay) { mutableLongStateOf(today.epochDay) }
    val targetDate = remember(targetEpochDay) { PlannerDate.fromEpochDay(targetEpochDay) }
    val sourceCount = routinesByDay[sourceDow]?.size ?: 0
    val thisWeekSameDow = remember(sourceDow, today) {
        PlannerDate.currentWeekDateForIsoDay(sourceDow, today)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("weekly_routine_apply_date_dialog"),
        title = {
            Text(
                text = tr("주간 루틴을 날짜에 적용", "Apply Routine to Date"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr("적용할 요일 루틴 선택", "Source Weekday"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { dow ->
                        val count = routinesByDay[dow]?.size ?: 0
                        FilterChip(
                            selected = sourceDow == dow,
                            onClick = { sourceDow = dow },
                            label = { Text("${PlannerDate.isoDayLabel(dow, isKo)} ($count)") },
                            modifier = Modifier.testTag("weekly_apply_source_day_$dow")
                        )
                    }
                }

                Text(
                    text = tr("적용 대상 날짜", "Target Date"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { targetEpochDay -= 1L },
                        modifier = Modifier.testTag("weekly_apply_prev_date_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = tr("하루 이전", "Previous day")
                        )
                    }
                    Text(
                        text = if (isKo) {
                            "${targetDate.year}년 ${targetDate.month}월 ${targetDate.day}일 (${PlannerDate.isoDayLabel(targetDate.dayOfWeekIso, true)})"
                        } else {
                            "${targetDate.toIsoString()} (${PlannerDate.isoDayLabel(targetDate.dayOfWeekIso, false)})"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.testTag("weekly_apply_target_date_label")
                    )
                    IconButton(
                        onClick = { targetEpochDay += 1L },
                        modifier = Modifier.testTag("weekly_apply_next_date_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = tr("하루 다음", "Next day")
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = targetEpochDay == today.epochDay,
                        onClick = { targetEpochDay = today.epochDay },
                        label = { Text(tr("오늘", "Today")) }
                    )
                    FilterChip(
                        selected = targetEpochDay == today.epochDay + 1L,
                        onClick = { targetEpochDay = today.epochDay + 1L },
                        label = { Text(tr("내일", "Tomorrow")) }
                    )
                    FilterChip(
                        selected = targetEpochDay == thisWeekSameDow.epochDay,
                        onClick = { targetEpochDay = thisWeekSameDow.epochDay },
                        label = {
                            Text(
                                tr(
                                    "이번 주 ${PlannerDate.isoDayLabel(sourceDow, true)}요일",
                                    "This ${PlannerDate.isoDayLabel(sourceDow, false)}"
                                )
                            )
                        }
                    )
                }

                Text(
                    text = if (sourceCount > 0) {
                        tr(
                            "${PlannerDate.isoDayLabel(sourceDow, true)}요일 루틴 ${sourceCount}건을 일일 계획에 적용합니다.",
                            "Applies $sourceCount routine(s) to the daily plan."
                        )
                    } else {
                        tr("선택한 요일에 등록된 루틴이 없습니다.", "No routines on the selected weekday.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
        confirmButton = {
            Button(
                onClick = { onConfirm(sourceDow, targetDate) },
                enabled = sourceCount > 0,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("weekly_apply_confirm_btn")
            ) {
                Text(tr("적용", "Apply"))
            }
        }
    )
}

private fun formatRoutineTimeRange(item: WeeklyRoutineItem): String {
    val sh = item.startHour.toString().padStart(2, '0')
    val sm = item.startMinute.toString().padStart(2, '0')
    val eh = item.endHour.toString().padStart(2, '0')
    val em = item.endMinute.toString().padStart(2, '0')
    return "$sh:$sm – $eh:$em"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyRoutineEditDialog(
    initialItem: WeeklyRoutineItem?,
    initialDayOfWeek: Int,
    monthlyPlans: List<AnnualStudyPlanEntity>,
    isSaving: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (content: String, dayOfWeek: Int, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int, linkedAnnualPlanId: String?) -> Unit,
    onDelete: () -> Unit
) {
    val isKo = isKoreanLocale()
    var content by rememberSaveable(initialItem?.id) { mutableStateOf(initialItem?.content ?: "") }
    var dayOfWeek by rememberSaveable(initialItem?.id, initialDayOfWeek) {
        mutableIntStateOf(initialItem?.dayOfWeek ?: initialDayOfWeek.coerceIn(1, 7))
    }
    var startHour by rememberSaveable(initialItem?.id) { mutableIntStateOf(initialItem?.startHour ?: 9) }
    var startMinute by rememberSaveable(initialItem?.id) { mutableIntStateOf(initialItem?.startMinute ?: 0) }
    var endHour by rememberSaveable(initialItem?.id) { mutableIntStateOf(initialItem?.endHour ?: 10) }
    var endMinute by rememberSaveable(initialItem?.id) { mutableIntStateOf(initialItem?.endMinute ?: 0) }
    var linkedAnnualPlanId by rememberSaveable(initialItem?.id) { mutableStateOf(initialItem?.linkedAnnualPlanId) }

    val resolvedError = when (errorMessage) {
        null -> null
        "EMPTY_CONTENT" -> tr("루틴 이름을 입력해 주세요.", "Please enter a routine title.")
        "INVALID_TIME_RANGE" -> tr("종료 시각은 시작 시각보다 늦어야 합니다.", "End time must be after start time.")
        "SAVE_FAILED" -> tr("루틴을 저장하지 못했습니다.", "Failed to save routine.")
        "DELETE_FAILED" -> tr("루틴을 삭제하지 못했습니다.", "Failed to delete routine.")
        else -> errorMessage
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("weekly_routine_edit_dialog"),
        title = {
            Text(
                text = if (initialItem == null) {
                    tr("루틴 블록 추가", "Add Routine Block")
                } else {
                    tr("루틴 블록 편집", "Edit Routine Block")
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        if (errorMessage != null) onClearError()
                    },
                    enabled = !isSaving,
                    label = { Text(tr("루틴 내용", "Routine title")) },
                    placeholder = { Text(tr("예: 국어 실모, 수학 기출...", "e.g. Math practice...")) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weekly_routine_content_input")
                )

                Text(
                    text = tr("요일 선택", "Day of Week"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { dow ->
                        FilterChip(
                            selected = dayOfWeek == dow,
                            onClick = { dayOfWeek = dow },
                            label = { Text(PlannerDate.isoDayLabel(dow, isKo)) },
                            modifier = Modifier.testTag("weekly_routine_pick_day_$dow")
                        )
                    }
                }

                RoutineTimeStepperRow(
                    label = tr("시작 시각", "Start"),
                    hour = startHour,
                    minute = startMinute,
                    onHourChange = {
                        startHour = it
                        if (errorMessage != null) onClearError()
                    },
                    onMinuteChange = {
                        startMinute = it
                        if (errorMessage != null) onClearError()
                    }
                )

                RoutineTimeStepperRow(
                    label = tr("종료 시각", "End"),
                    hour = endHour,
                    minute = endMinute,
                    onHourChange = {
                        endHour = it
                        if (errorMessage != null) onClearError()
                    },
                    onMinuteChange = {
                        endMinute = it
                        if (errorMessage != null) onClearError()
                    }
                )

                if (monthlyPlans.isNotEmpty()) {
                    Text(
                        text = tr("월별 학습 계획 연결 (선택)", "Linked Monthly Plan (Optional)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = linkedAnnualPlanId == null,
                            onClick = { linkedAnnualPlanId = null },
                            label = { Text(tr("연결 안 함", "None")) }
                        )
                        monthlyPlans.take(10).forEach { mp ->
                            val mPrefix = if (isKo) "${mp.targetMonth ?: 1}월" else "M${mp.targetMonth ?: 1}"
                            FilterChip(
                                selected = linkedAnnualPlanId == mp.id,
                                onClick = { linkedAnnualPlanId = mp.id },
                                label = {
                                    Text("$mPrefix · ${mp.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            )
                        }
                    }
                }

                if (resolvedError != null) {
                    Text(
                        text = resolvedError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("weekly_routine_dialog_error")
                    )
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (initialItem != null && initialItem.id != 0L) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("weekly_routine_delete_btn")
                    ) {
                        Text(tr("삭제", "Delete"))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(content, dayOfWeek, startHour, startMinute, endHour, endMinute, linkedAnnualPlanId) },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("weekly_routine_save_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        }
    )
}

@Composable
private fun RoutineTimeStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onHourChange((hour + 23) % 24) }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
            Text(
                text = hour.toString().padStart(2, '0'),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            IconButton(onClick = { onHourChange((hour + 1) % 24) }) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
            }
            Text(text = ":", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onMinuteChange((minute + 50) % 60) }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
            Text(
                text = minute.toString().padStart(2, '0'),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            IconButton(onClick = { onMinuteChange((minute + 10) % 60) }) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
            }
        }
    }
}
