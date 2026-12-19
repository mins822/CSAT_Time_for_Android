package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppContainer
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

/**
 * 주간 루틴(Weekly Routine) 통합 패널.
 * - 7개 요일 카드를 모두 ClothLift(`SettingsClothCard`)로 렌더링하며 외곽 테두리를 제거합니다.
 * - 오늘 요일은 `ClothTier.LIFT_CARD`, 나머지 6개 요일은 `ClothTier.LIFT_CARD_RESTING`(1/4)을 적용합니다.
 * - 요일 헤더(월~일) 탭 시 Day Planner 훅(`onOpenDayPlanner`)으로 ISO 주 기준 해당 날짜를 전달합니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeeklyRoutinePane(
    contentHorizontalPadding: Dp = 0.dp,
    onOpenDayPlanner: ((PlannerDate) -> Unit)? = null,
    onOpenStandalone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val routineRepository = remember(context) { AppContainer.get(context).weeklyRoutineRepository }
    val viewModel: WeeklyRoutineViewModel = viewModel(
        key = "weekly_routine",
        factory = WeeklyRoutineViewModel.Factory(routineRepository)
    )

    val isKo = isKoreanLocale()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val routinesByDay = remember(routines) {
        routines.groupBy { it.dayOfWeek }
    }
    val days = remember { (1..7).toList() }

    val coroutineScope = rememberCoroutineScope()
    val today by rememberCurrentPlannerDate()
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

    val configuration = LocalConfiguration.current
    val viewportHeight = remember(configuration.screenHeightDp) {
        (configuration.screenHeightDp.dp - 98.dp - 250.dp).coerceIn(420.dp, 760.dp)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 컨트롤 카드 (연간 화면 컨트롤 카드와 동일한 크기·요소 배치, 외곽 테두리 없음)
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

                    Text(
                        text = tr(
                            "등록 루틴 ${routines.size}건",
                            "${routines.size} routines"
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
                            if (onOpenDayPlanner != null) {
                                onOpenDayPlanner(today)
                            } else {
                                viewModel.clearError()
                                editingItem = null
                                defaultDayOfWeek = today.dayOfWeekIso
                                showEditor = true
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("weekly_routine_add_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("루틴 추가", "Add Routine"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.clearError()
                            editingItem = null
                            defaultDayOfWeek = today.dayOfWeekIso
                            showEditor = true
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("weekly_routine_quick_add_btn")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("직접 추가", "Quick Add"), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(weeklyRoutineTargetIndex(PlannerDate.today()))
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("weekly_routine_today_btn")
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
                                .testTag("weekly_routine_open_standalone_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("독립 창", "Open Window"), maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. 요일 열(월~일) 가로 스크롤 영역 — 모든 요일 카드 ClothLift 적용(외곽 테두리 없음)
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
                        // 폰(1열)에서는 80dp 페이드가 카드 폭의 상당 부분을 지우므로 좌우 여백(sidePadding)만큼만 적용
                        fadeLength = if (visibleColumns == 1) sidePadding else FadeEdgeTokens.HorizontalFadeDp,
                        deadZone = if (visibleColumns == 1) 0f else FadeEdgeTokens.HORIZONTAL_DEAD_ZONE
                    )
                    .testTag("weekly_routine_row"),
                // ClothLift 오늘 요일 카드의 외곽 에이프런이 잘리지 않도록 상하 충분한 패딩 확보
                contentPadding = PaddingValues(horizontal = sidePadding, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                items(items = days, key = { it }) { dayOfWeek ->
                    val dayItems = routinesByDay[dayOfWeek].orEmpty()
                    val isTodayDay = dayOfWeek == todayIso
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
                                        onOpenDayPlanner?.invoke(
                                            PlannerDate.currentWeekDateForIsoDay(dayOfWeek, today)
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("weekly_routine_day_header_$dayOfWeek"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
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
                                    text = "${dayItems.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                        val accentColor = remember(item.colorHex) {
                                            parseHexColorOrNull(item.colorHex)
                                        } ?: MaterialTheme.colorScheme.primary
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable {
                                                    viewModel.clearError()
                                                    editingItem = item
                                                    defaultDayOfWeek = item.dayOfWeek
                                                    showEditor = true
                                                }
                                                .testTag("weekly_routine_item_${item.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(4.dp)
                                                        .height(32.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(accentColor)
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = formatRoutineTimeRange(item),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = accentColor
                                                    )
                                                    Text(
                                                        text = item.content,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface,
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
            }
        }
    }

    if (showEditor) {
        WeeklyRoutineEditDialog(
            initialItem = editingItem,
            initialDayOfWeek = defaultDayOfWeek,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onClearError = viewModel::clearError,
            onDismiss = {
                viewModel.clearError()
                showEditor = false
                editingItem = null
            },
            onSave = { content, dow, sh, sm, eh, em ->
                viewModel.saveRoutine(
                    id = editingItem?.id ?: 0L,
                    content = content,
                    dayOfWeek = dow,
                    startHour = sh,
                    startMinute = sm,
                    endHour = eh,
                    endMinute = em,
                    colorHex = editingItem?.colorHex ?: "",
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
    isSaving: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (content: String, dayOfWeek: Int, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) -> Unit,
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
                onClick = { onSave(content, dayOfWeek, startHour, startMinute, endHour, endMinute) },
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
