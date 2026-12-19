package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppContainer
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate
import com.example.ui.components.ClothLiftShape
import com.example.ui.features.planner.DayPlannerViewModel
import com.example.ui.theme.ClothTier
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Locale

/** 노트 앱의 종이 페이지처럼 테마와 무관하게 고정된 용지 색상 (템플릿 SVG 기준) */
private object PaperColors {
    val page = Color(0xFFFFFFFF)
    val ink = Color(0xFF5D5E5B)
    val text = Color(0xFF2B2C2A)
    val hint = Color(0xFFB9BBB7)
    val line = Color(0xFFD4D5D2)
    val strongLine = Color(0xFFAEB1AD)
    val headerBg = Color(0xFFF2F2F0)
    val labelBg = Color(0xFFFAFAF9)
    val boxStroke = Color(0xFFC5C7C3)
}

/** 과목 순서: 국어, 수학, 영어, 탐구1, 탐구2 (격자 문자 '0'..'4'와 대응) */
private val SubjectColors = listOf(
    Color(0xFFE57F7F),
    Color(0xFF6E9FD6),
    Color(0xFF7DBB8F),
    Color(0xFFE3B05A),
    Color(0xFFA68BD3)
)

private const val ERASER_BRUSH = -1
private val WideBreakpoint = 560.dp

/**
 * 일일 플래너(Day Planner) 패널.
 *
 * - 학습 계획 > 일일 탭(태블릿: 전체 서비스 우측 상세 영역, 폰: 전체 화면)과
 *   독립 `DayPlannerActivity`에서 공통으로 사용합니다.
 * - 노트 앱처럼 용지 한 장을 보여 주며, 넓은 화면에서는 템플릿과 같은 2단(할 일 | 시간표),
 *   좁은 화면에서는 같은 데이터를 1단으로 재배치합니다.
 * - 날짜는 상위에서 제어합니다([date], [onDateChange]).
 */
@Composable
internal fun DayPlannerPane(
    date: PlannerDate,
    onDateChange: (PlannerDate) -> Unit,
    modifier: Modifier = Modifier,
    contentHorizontalPadding: Dp = 0.dp
) {
    val context = LocalContext.current
    val repository = remember(context) { AppContainer.get(context).dailyPlanRepository }
    val viewModel: DayPlannerViewModel = viewModel(
        key = "day_planner",
        factory = DayPlannerViewModel.Factory(repository)
    )
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(date) { viewModel.setDate(date) }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.flush()
        }
    }

    val plan = viewModel.plan
    val enabled = viewModel.isLoaded
    val today by rememberCurrentPlannerDate()
    var brush by rememberSaveable { mutableIntStateOf(0) }
    val subjectNames = listOf(
        tr("국어", "Korean"),
        tr("수학", "Math"),
        tr("영어", "English"),
        tr("탐구1", "Elective 1"),
        tr("탐구2", "Elective 2")
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth().testTag("day_planner_pane")) {
        val isWide = maxWidth - contentHorizontalPadding * 2 >= WideBreakpoint
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DayPlannerToolbar(
                date = date,
                today = today,
                onPrevious = { onDateChange(shiftDate(date, -1)) },
                onNext = { onDateChange(shiftDate(date, 1)) },
                onToday = { onDateChange(today) }
            )

            SettingsClothCard(
                id = "day_planner_paper",
                shape = RoundedCornerShape(28.dp),
                clothShape = ClothLiftShape.RoundedRect(28.dp),
                lift = ClothTier.LIFT_CARD,
                containerColor = PaperColors.page,
                verticalArrangement = Arrangement.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 920.dp)
                    .align(Alignment.CenterHorizontally)
                    .testTag("day_planner_paper")
            ) {
                DayPaper(
                    plan = plan,
                    isWide = isWide,
                    enabled = enabled,
                    brush = brush,
                    onBrushChange = { brush = it },
                    subjectNames = subjectNames,
                    viewModel = viewModel
                )
            }

            // 소프트 키보드가 올라오면 그만큼 스크롤 가능 높이를 늘려 하단 입력칸이 가려지지 않게 합니다.
            Spacer(modifier = Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.ime))
        }
    }
}

private fun shiftDate(date: PlannerDate, days: Int): PlannerDate =
    PlannerDate.fromEpochDay(date.epochDay + days)

@Composable
private fun DayPlannerToolbar(
    date: PlannerDate,
    today: PlannerDate,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    val isKo = isKoreanLocale()
    val dow = PlannerDate.isoDayLabel(date.dayOfWeekIso, isKo)
    val diff = (date.epochDay - today.epochDay).toInt()
    val relative = when {
        diff == 0 -> tr("오늘", "Today")
        diff == 1 -> tr("내일", "Tomorrow")
        diff == -1 -> tr("어제", "Yesterday")
        diff > 0 -> tr("${diff}일 후", "in $diff days")
        else -> tr("${-diff}일 전", "${-diff} days ago")
    }
    SettingsClothCard(
        id = "day_planner_toolbar",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = ClothTier.LIFT_CARD,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().testTag("day_planner_toolbar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp).testTag("day_planner_prev")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = tr("이전 날", "Previous day")
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = String.format(Locale.US, "%04d.%02d.%02d (%s)", date.year, date.month, date.day, dow),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = relative,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToday, modifier = Modifier.size(48.dp).testTag("day_planner_today")) {
                Icon(
                    imageVector = Icons.Default.Today,
                    contentDescription = tr("오늘로 이동", "Go to today")
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(48.dp).testTag("day_planner_next")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = tr("다음 날", "Next day")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPaper(
    plan: DayPlan,
    isWide: Boolean,
    enabled: Boolean,
    brush: Int,
    onBrushChange: (Int) -> Unit,
    subjectNames: List<String>,
    viewModel: DayPlannerViewModel
) {
    val isKo = isKoreanLocale()
    val pad = if (isWide) 22.dp else 14.dp
    val studyText = formatStudyTime(plan.studyMinutes, isKo)
    val dateText = String.format(
        Locale.US, "%04d.%02d.%02d (%s)",
        plan.date.year, plan.date.month, plan.date.day,
        PlannerDate.isoDayLabel(plan.date.dayOfWeekIso, isKo)
    )

    val header: @Composable () -> Unit = {
        if (isWide) {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSizeHeader)) {
                HeaderCell("DATE", Modifier.weight(1f)) { PaperText(dateText, 15.sp) }
                HeaderDivider()
                HeaderCell("D-DAY", Modifier.weight(1f)) {
                    PaperField(
                        value = plan.ddayText,
                        onValueChange = viewModel::setDdayText,
                        placeholder = "D-000",
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().testTag("day_planner_dday")
                    )
                }
                HeaderDivider()
                HeaderCell("STUDY TIME", Modifier.weight(1f)) { PaperText(studyText, 15.sp) }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                HeaderCell("DATE", Modifier.fillMaxWidth()) { PaperText(dateText, 15.sp) }
                Spacer(Modifier.height(1.dp))
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSizeHeader)) {
                    HeaderCell("D-DAY", Modifier.weight(1f)) {
                        PaperField(
                            value = plan.ddayText,
                            onValueChange = viewModel::setDdayText,
                            placeholder = "D-000",
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth().testTag("day_planner_dday")
                        )
                    }
                    HeaderDivider()
                    HeaderCell("STUDY TIME", Modifier.weight(1f)) { PaperText(studyText, 15.sp) }
                }
            }
        }
    }

    val playlist: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("♪ PLAYLIST")
            PaperField(
                value = plan.playlist,
                onValueChange = viewModel::setPlaylist,
                placeholder = tr("오늘의 플레이리스트", "Today's playlist"),
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("day_planner_playlist")
            )
            PaperLine()
        }
    }

    val tasks: @Composable () -> Unit = {
        TaskTable(plan = plan, enabled = enabled, viewModel = viewModel, rowHeight = if (isWide) 44.dp else 52.dp)
    }

    val tracker: @Composable () -> Unit = {
        TimeTracker(
            plan = plan,
            brush = brush,
            subjectNames = subjectNames,
            onBrushChange = onBrushChange,
            onPaint = { indices, value -> viewModel.paintCells(indices, value) },
            onClear = viewModel::clearTimeGrid
        )
    }

    val resolution: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("RESOLUTION")
            plan.resolutions.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperField(
                        value = item.text,
                        onValueChange = { v -> viewModel.updateResolution(index) { it.copy(text = v) } },
                        placeholder = if (index == 0) tr("오늘의 다짐", "Today's resolution") else "",
                        enabled = enabled,
                        modifier = Modifier.weight(1f).testTag("day_planner_resolution_$index")
                    )
                    PaperCheckBox(
                        checked = item.done,
                        label = tr("다짐 ${index + 1} 완료", "Resolution ${index + 1} done"),
                        onCheckedChange = { c -> viewModel.updateResolution(index) { it.copy(done = c) } }
                    )
                }
                PaperLine()
            }
        }
    }

    val memo: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("MEMO & GOAL")
            PaperField(
                value = plan.memo,
                onValueChange = viewModel::setMemo,
                placeholder = tr("메모와 목표를 적어 보세요", "Write notes and goals"),
                singleLine = false,
                minLines = 6,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp)
                    .padding(top = 8.dp)
                    .testTag("day_planner_memo")
            )
            PaperLine()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(pad),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        header()
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Column(
                    modifier = Modifier.weight(0.61f),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    playlist()
                    tasks()
                }
                Column(modifier = Modifier.weight(0.39f)) { tracker() }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Box(modifier = Modifier.weight(0.61f)) { resolution() }
                Box(modifier = Modifier.weight(0.39f)) { memo() }
            }
        } else {
            playlist()
            tasks()
            tracker()
            resolution()
            memo()
        }
    }
}

private val IntrinsicSizeHeader = 68.dp

@Composable
private fun HeaderCell(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(PaperColors.headerBg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(text = label, fontSize = 11.sp, color = PaperColors.ink)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun HeaderDivider() {
    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(PaperColors.line))
}

@Composable
private fun SectionLabel(text: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = PaperColors.ink,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
        )
        PaperLine(strong = true)
    }
}

@Composable
private fun PaperLine(strong: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (strong) PaperColors.strongLine else PaperColors.line)
    )
}

@Composable
private fun PaperText(text: String, size: TextUnit) {
    Text(text = text, fontSize = size, color = PaperColors.text, maxLines = 1)
}

@Composable
private fun PaperField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    fontSize: TextUnit = 14.sp,
    enabled: Boolean = true
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        textStyle = TextStyle(
            color = PaperColors.text,
            fontSize = fontSize,
            lineHeight = fontSize * 1.5f
        ),
        cursorBrush = SolidColor(PaperColors.text),
        decorationBox = { inner ->
            Box(
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(text = placeholder, fontSize = fontSize, color = PaperColors.hint, maxLines = 1)
                }
                inner()
            }
        }
    )
}

/** 시각 크기는 18dp, 최소 48dp 터치 영역을 확보한 용지 체크박스 */
@Composable
private fun PaperCheckBox(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
    tint: Color = PaperColors.ink
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .semantics {
                contentDescription = label
                stateDescription = if (checked) "checked" else "unchecked"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (checked) tint.copy(alpha = 0.14f) else Color.Transparent)
                .border(1.dp, if (checked) tint else PaperColors.boxStroke, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun TaskTable(
    plan: DayPlan,
    enabled: Boolean,
    viewModel: DayPlannerViewModel,
    rowHeight: Dp
) {
    Column(modifier = Modifier.fillMaxWidth().testTag("day_planner_tasks")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            Text(
                text = "CATEGORY",
                fontSize = 11.5.sp,
                color = PaperColors.ink,
                modifier = Modifier.weight(0.3f).padding(start = 2.dp)
            )
            Text(
                text = "TASK",
                fontSize = 11.5.sp,
                color = PaperColors.ink,
                modifier = Modifier.weight(0.7f).padding(start = 10.dp)
            )
        }
        PaperLine(strong = true)
        plan.tasks.forEachIndexed { index, item ->
            Row(
                modifier = Modifier.fillMaxWidth().height(rowHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PaperField(
                    value = item.category,
                    onValueChange = { v -> viewModel.updateTask(index) { it.copy(category = v) } },
                    enabled = enabled,
                    modifier = Modifier.weight(0.3f).padding(horizontal = 2.dp).testTag("day_planner_category_$index")
                )
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(PaperColors.line))
                PaperField(
                    value = item.task,
                    onValueChange = { v -> viewModel.updateTask(index) { it.copy(task = v) } },
                    enabled = enabled,
                    modifier = Modifier.weight(0.7f).padding(start = 10.dp, end = 2.dp).testTag("day_planner_task_$index")
                )
                PaperCheckBox(
                    checked = item.done,
                    label = tr("할 일 ${index + 1} 완료", "Task ${index + 1} done"),
                    onCheckedChange = { c -> viewModel.updateTask(index) { it.copy(done = c) } }
                )
            }
            PaperLine(strong = index == plan.tasks.lastIndex)
        }
    }
}

/**
 * 과목 브러시 + 24시간 × 10분 학습 시간표.
 * - 칸 탭: 선택한 과목으로 칠하기/지우기 토글
 * - 가로 드래그: 한 시간 행을 따라 연속으로 칠하기(시작 칸이 이미 같은 과목이면 지우기 모드)
 * - 세로 스크롤과 충돌하지 않도록 세로 방향 드래그에는 반응하지 않습니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeTracker(
    plan: DayPlan,
    brush: Int,
    subjectNames: List<String>,
    onBrushChange: (Int) -> Unit,
    onPaint: (List<Int>, Char) -> Unit,
    onClear: () -> Unit
) {
    val density = LocalDensity.current
    val labelWidth = 38.dp
    val rowHeight = 26.dp
    val labelPx = with(density) { labelWidth.toPx() }
    val rowPx = with(density) { rowHeight.toPx() }
    var widthPx by remember { mutableIntStateOf(0) }

    val gridNow by rememberUpdatedState(plan.timeGrid)
    val brushNow by rememberUpdatedState(brush)
    val paintNow by rememberUpdatedState(onPaint)
    val cols = DayPlan.GRID_COLUMNS
    val rows = DayPlan.GRID_HOURS

    fun colAt(x: Float): Int {
        val cellW = (widthPx - labelPx) / cols
        if (cellW <= 0f) return -1
        return ((x - labelPx) / cellW).toInt().coerceIn(0, cols - 1)
    }

    fun cellAt(x: Float, y: Float): Int {
        if (x < labelPx || x > widthPx) return -1
        val row = ((y - rowPx) / rowPx).toInt()
        if (y < rowPx || row !in 0 until rows) return -1
        val col = colAt(x)
        return if (col < 0) -1 else row * cols + col
    }

    fun valueFor(index: Int): Char {
        val b = brushNow
        return if (b == ERASER_BRUSH || gridNow.getOrNull(index) == DayPlan.subjectChar(b)) {
            DayPlan.EMPTY_CELL
        } else {
            DayPlan.subjectChar(b)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().testTag("day_planner_time_tracker")) {
        // 과목 브러시 (자동 체크: 해당 과목을 한 칸이라도 칠했으면 ✓)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            subjectNames.forEachIndexed { i, name ->
                val minutes = plan.minutesForSubject(i)
                BrushChip(
                    label = name,
                    color = SubjectColors[i],
                    selected = brush == i,
                    used = minutes > 0,
                    onClick = { onBrushChange(i) },
                    modifier = Modifier.testTag("day_planner_brush_$i")
                )
            }
            BrushChip(
                label = tr("지우개", "Eraser"),
                color = PaperColors.ink,
                selected = brush == ERASER_BRUSH,
                used = false,
                onClick = { onBrushChange(ERASER_BRUSH) },
                modifier = Modifier.testTag("day_planner_brush_eraser")
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight * (rows + 1))
                .onSizeChanged { widthPx = it.width }
                .drawBehind {
                    val cellW = (size.width - labelPx) / cols
                    drawRect(PaperColors.headerBg, Offset.Zero, Size(size.width, rowPx))
                    drawRect(PaperColors.labelBg, Offset(0f, rowPx), Size(labelPx, size.height - rowPx))
                    val g = gridNow
                    for (i in 0 until DayPlan.GRID_SIZE) {
                        val ch = g.getOrNull(i) ?: continue
                        if (ch == DayPlan.EMPTY_CELL) continue
                        val s = (ch - '0').coerceIn(0, SubjectColors.size - 1)
                        val r = i / cols
                        val c = i % cols
                        drawRect(
                            color = SubjectColors[s].copy(alpha = 0.85f),
                            topLeft = Offset(labelPx + c * cellW + 0.5f, rowPx * (r + 1) + 0.5f),
                            size = Size(cellW - 1f, rowPx - 1f)
                        )
                    }
                    for (k in 0..rows + 1) {
                        val y = (rowPx * k).coerceAtMost(size.height - 0.5f)
                        val strong = k == 0 || k == 1 || k == 1 + 8 || k == 1 + 20 || k == rows + 1
                        drawLine(
                            color = if (strong) PaperColors.strongLine else PaperColors.line,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = if (strong) 1.2f else 0.8f
                        )
                    }
                    for (c in 0..cols) {
                        val x = if (c == 0) labelPx else labelPx + c * cellW
                        drawLine(
                            color = if (c == 0) PaperColors.strongLine else PaperColors.line,
                            start = Offset(x.coerceAtMost(size.width - 0.5f), 0f),
                            end = Offset(x.coerceAtMost(size.width - 0.5f), size.height),
                            strokeWidth = if (c == 0) 1.2f else 0.8f
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val index = cellAt(offset.x, offset.y)
                        if (index >= 0) paintNow(listOf(index), valueFor(index))
                    }
                }
                .pointerInput(Unit) {
                    var activeRow = -1
                    var lastCol = -1
                    var paintValue = DayPlan.EMPTY_CELL
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val index = cellAt(offset.x, offset.y)
                            if (index >= 0) {
                                activeRow = index / cols
                                lastCol = index % cols
                                paintValue = valueFor(index)
                                paintNow(listOf(index), paintValue)
                            } else {
                                activeRow = -1
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (activeRow >= 0) {
                                val col = colAt(change.position.x)
                                if (col >= 0 && col != lastCol) {
                                    val range = if (col > lastCol) (lastCol + 1)..col else col until lastCol
                                    paintNow(range.map { activeRow * cols + it }, paintValue)
                                    lastCol = col
                                }
                            }
                        },
                        onDragEnd = { activeRow = -1 },
                        onDragCancel = { activeRow = -1 }
                    )
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
                    GridLabel("Time", Modifier.width(labelWidth), bold = true)
                    for (c in 1..cols) {
                        GridLabel((c * 10).toString(), Modifier.weight(1f))
                    }
                }
                for (r in 0 until rows) {
                    Row(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
                        GridLabel(DayPlan.hourLabel(r).toString(), Modifier.width(labelWidth))
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Text(
            text = tr("칸을 탭하거나 가로로 끌어 칠합니다", "Tap a cell or drag across a row to fill"),
            fontSize = 11.sp,
            color = PaperColors.hint,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (plan.timeGrid.any { it != DayPlan.EMPTY_CELL }) {
            Text(
                text = tr("시간표 모두 지우기", "Clear time table"),
                fontSize = 12.sp,
                color = PaperColors.ink,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = onClear)
                    .padding(vertical = 12.dp)
                    .testTag("day_planner_clear_grid")
            )
        }
    }
}

@Composable
private fun GridLabel(text: String, modifier: Modifier, bold: Boolean = false) {
    Box(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal,
            color = PaperColors.ink,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BrushChip(
    label: String,
    color: Color,
    selected: Boolean,
    used: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(if (selected) color.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, if (selected) color else PaperColors.boxStroke, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "selected" else "not selected" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text = label, fontSize = 12.5.sp, color = PaperColors.text)
        if (used) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun formatStudyTime(minutes: Int, isKo: Boolean): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (isKo) "${h}시간 ${m}분" else "${h}h ${m}m"
}
