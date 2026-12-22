package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.StarOutline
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppContainer
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyChip
import com.example.data.model.planner.deriveStudyChips
import com.example.data.model.subject.LearningRecordEntity
import com.example.ui.components.ClothLiftShape
import com.example.ui.features.planner.DayPlannerViewModel
import com.example.ui.theme.ClothTier
import com.example.ui.theme.TaskColorPool
import com.example.ui.theme.UnifiedServiceColors
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Locale

/** 노트 앱의 종이 페이지 색상 (라이트/다크 모드 자동 대응) */
internal data class PaperPalette(
    val isDark: Boolean,
    val page: Color,
    val ink: Color,
    val text: Color,
    val hint: Color,
    val line: Color,
    val strongLine: Color,
    val headerBg: Color,
    val labelBg: Color,
    val boxStroke: Color
)

internal val LightPaperPalette = PaperPalette(
    isDark = false,
    page = Color(0xFFFFFFFF),
    ink = Color(0xFF5D5E5B),
    text = Color(0xFF2B2C2A),
    hint = Color(0xFFB9BBB7),
    line = Color(0xFFD4D5D2),
    strongLine = Color(0xFFAEB1AD),
    headerBg = Color(0xFFF2F2F0),
    labelBg = Color(0xFFFAFAF9),
    boxStroke = Color(0xFFC5C7C3)
)

internal val DarkPaperPalette = PaperPalette(
    isDark = true,
    page = Color(0xFF1A1B1E),
    ink = Color(0xFFA7ABB2),
    text = Color(0xFFECEEF2),
    hint = Color(0xFF636872),
    line = Color(0xFF2F3238),
    strongLine = Color(0xFF474C56),
    headerBg = Color(0xFF23252A),
    labelBg = Color(0xFF1F2126),
    boxStroke = Color(0xFF525864)
)

internal val LocalPaperPalette = compositionLocalOf { LightPaperPalette }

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
    contentHorizontalPadding: Dp = 0.dp,
    onOpenStudyRecords: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val appContainer = remember(context) { AppContainer.get(context) }
    val repository = appContainer.dailyPlanRepository
    val plannerRepository = appContainer.plannerRepository
    val weeklyRoutineRepository = appContainer.weeklyRoutineRepository
    val subjectRepository = appContainer.subjectRepository
    val progressRepository = appContainer.progressRepository
    val viewModel: DayPlannerViewModel = viewModel(
        key = "day_planner",
        factory = DayPlannerViewModel.Factory(
            repository = repository,
            plannerRepository = plannerRepository,
            weeklyRoutineRepository = weeklyRoutineRepository
        )
    )
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(subjectRepository) {
        subjectRepository.ensureDefault2015CsatSubjects()
    }
    LaunchedEffect(date) { viewModel.setDate(date) }

    val allSubjects by subjectRepository.allSubjects.collectAsStateWithLifecycle(initialValue = emptyList())
    val allMaterials by progressRepository.materials.collectAsStateWithLifecycle()
    val allLearningRecords by subjectRepository.allLearningRecords.collectAsStateWithLifecycle(initialValue = emptyList())
    val learningRecordsById = remember(allLearningRecords) {
        allLearningRecords.associateBy { it.id }
    }
    val subjectOptions = remember(allSubjects) {
        allSubjects
            .filter { it.isActive && it.effectiveName.isNotBlank() }
            .map { DayPlannerSubjectOption(id = it.id, name = it.effectiveName.trim()) }
    }
    val materialOptions = remember(allMaterials) {
        allMaterials
            .filter { it.title.isNotBlank() }
            .map {
                DayPlannerMaterialOption(
                    id = it.id,
                    title = it.title.trim(),
                    materialType = it.materialType,
                    institution = it.institution,
                    instructor = it.instructor,
                    subjectIds = it.selectedSubjectIds,
                    linkedMaterialIds = it.linkedMaterialIds,
                    titleLinkedSourceId = it.titleLinkedSourceId,
                    seasons = it.seriesConfig
                        ?.activeSeasons
                        .orEmpty()
                        .map { season ->
                            DayPlannerSeasonOption(
                                id = season.id,
                                name = season.name,
                                totalUnits = season.safeTotalUnits
                            )
                        }
                )
            }
    }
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

    val plans = viewModel.plans
    val currentPlan = viewModel.plan
    val enabled = viewModel.isLoaded
    val today by rememberCurrentPlannerDate()
    var showImportToTodayDialog by remember { mutableStateOf(false) }

    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val paperPalette = if (isDarkTheme) DarkPaperPalette else LightPaperPalette

    CompositionLocalProvider(LocalPaperPalette provides paperPalette) {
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
                onToday = { onDateChange(today) },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 920.dp)
                    .align(Alignment.CenterHorizontally)
            )

            if (date != today && enabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp)
                        .align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = { showImportToTodayDialog = true },
                        enabled = currentPlan.blocks.isNotEmpty(),
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("day_planner_import_today_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (currentPlan.blocks.isNotEmpty()) {
                                tr("오늘로 가져오기 (이관 / 복사)", "Import to Today (Move / Copy)")
                            } else {
                                tr("가져올 시간표 블록 없음", "No Blocks to Import")
                            }
                        )
                    }
                }
            }

            key(currentPlan.planIndex) {
                var selectedChipKey by rememberSaveable(currentPlan.planIndex) { mutableStateOf<String?>(null) }
                SettingsClothCard(
                    id = "day_planner_paper_${currentPlan.planIndex}",
                    shape = RoundedCornerShape(28.dp),
                    clothShape = ClothLiftShape.RoundedRect(28.dp),
                    lift = ClothTier.LIFT_CARD,
                    containerColor = paperPalette.page,
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp)
                        .align(Alignment.CenterHorizontally)
                        .testTag("day_planner_paper_${currentPlan.planIndex}")
                ) {
                    DayPaper(
                        plan = currentPlan,
                        isWide = isWide,
                        enabled = enabled,
                        selectedChipKey = selectedChipKey,
                        onSelectChipKey = { selectedChipKey = it },
                        subjectOptions = subjectOptions,
                        materialOptions = materialOptions,
                        learningRecords = allLearningRecords,
                        learningRecordsById = learningRecordsById,
                        onOpenStudyRecords = onOpenStudyRecords,
                        viewModel = viewModel
                    )
                }
            }

            // 소프트 키보드가 올라오면 그만큼 스크롤 가능 높이를 늘려 하단 입력칸이 가려지지 않게 합니다.
            Spacer(modifier = Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.ime))
        }
    }
    }

    if (showImportToTodayDialog) {
        CrossDateBlockImportDialog(
            sourcePlan = currentPlan,
            targetDate = today,
            onExecuteTransfer = { selectedIds, isMove, placementMode, conflictResolution ->
                viewModel.importBlocksToToday(
                    sourceDate = date,
                    todayDate = today,
                    selectedBlockIds = selectedIds,
                    isMove = isMove,
                    placementMode = placementMode,
                    conflictResolution = conflictResolution
                )
            },
            onCompleted = {
                onDateChange(today)
            },
            onDismiss = { showImportToTodayDialog = false }
        )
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
    onToday: () -> Unit,
    modifier: Modifier = Modifier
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
        modifier = modifier.testTag("day_planner_toolbar")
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
    selectedChipKey: String?,
    onSelectChipKey: (String?) -> Unit,
    subjectOptions: List<DayPlannerSubjectOption>,
    materialOptions: List<DayPlannerMaterialOption>,
    learningRecords: List<LearningRecordEntity>,
    learningRecordsById: Map<String, LearningRecordEntity>,
    onOpenStudyRecords: (() -> Unit)?,
    viewModel: DayPlannerViewModel
) {
    val isKo = isKoreanLocale()
    val colors = LocalPaperPalette.current
    val pad = if (isWide) 22.dp else 14.dp
    val headerShape = RoundedCornerShape(if (isWide) 16.dp else 14.dp)
    val studyText = formatStudyTime(plan.studyMinutes, isKo)
    val achievementPercent = plan.achievementPercent
    val dateText = String.format(
        Locale.US, "%04d.%02d.%02d (%s)",
        plan.date.year, plan.date.month, plan.date.day,
        PlannerDate.isoDayLabel(plan.date.dayOfWeekIso, isKo)
    )
    val pIdx = plan.planIndex

    val header: @Composable () -> Unit = {
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = HeaderMinHeight)
                    .clip(headerShape)
            ) {
                HeaderCell("DATE", Modifier.weight(1f)) { PaperText(dateText, 15.sp) }
                HeaderDivider()
                HeaderCell("D-DAY", Modifier.weight(1f)) {
                    PaperField(
                        value = plan.ddayText,
                        onValueChange = { viewModel.setDdayText(pIdx, it) },
                        placeholder = "D-000",
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().testTag("day_planner_dday")
                    )
                }
                HeaderDivider()
                HeaderCell("STUDY TIME", Modifier.weight(1f)) { PaperText(studyText, 15.sp) }
                if (achievementPercent != null) {
                    HeaderDivider()
                    HeaderCell(
                        label = tr("달성률", "ACHIEVEMENT"),
                        modifier = Modifier.weight(0.9f).testTag("day_planner_achievement_cell")
                    ) {
                        PaperText(
                            text = "${achievementPercent}% (${plan.completedTaskCount}/${plan.nonBlankTaskCount})",
                            size = 15.sp
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(headerShape)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .heightIn(min = HeaderMinHeight)
                ) {
                    HeaderCell("DATE", Modifier.weight(1f)) { PaperText(dateText, 15.sp) }
                    if (achievementPercent != null) {
                        HeaderDivider()
                        HeaderCell(
                            label = tr("달성률", "ACHIEVEMENT"),
                            modifier = Modifier.weight(0.85f).testTag("day_planner_achievement_cell")
                        ) {
                            PaperText(
                                text = "${achievementPercent}% (${plan.completedTaskCount}/${plan.nonBlankTaskCount})",
                                size = 14.sp
                            )
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .heightIn(min = HeaderMinHeight)
                ) {
                    HeaderCell("D-DAY", Modifier.weight(1f)) {
                        PaperField(
                            value = plan.ddayText,
                            onValueChange = { viewModel.setDdayText(pIdx, it) },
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

    val tasks: @Composable () -> Unit = {
        TaskTable(
            plan = plan,
            enabled = enabled,
            subjectOptions = subjectOptions,
            materialOptions = materialOptions,
            learningRecords = learningRecords,
            learningRecordsById = learningRecordsById,
            onOpenStudyRecords = onOpenStudyRecords,
            viewModel = viewModel,
            rowHeight = if (isWide) 44.dp else 52.dp
        )
    }

    val tracker: @Composable () -> Unit = {
        TimeTracker(
            plan = plan,
            selectedChipKey = selectedChipKey,
            onSelectChipKey = onSelectChipKey,
            onPaintChip = { chip, indices, erase ->
                viewModel.paintCellsWithChip(pIdx, chip, indices, erase)
            },
            onClear = { viewModel.clearTimeBlocks(pIdx) }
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
                        onValueChange = { v -> viewModel.updateResolution(pIdx, index) { it.copy(text = v) } },
                        placeholder = if (index == 0) tr("오늘의 다짐", "Today's resolution") else "",
                        enabled = enabled,
                        modifier = Modifier.weight(1f).testTag("day_planner_resolution_$index")
                    )
                    PaperCheckBox(
                        checked = item.done,
                        label = tr("다짐 ${index + 1} 완료", "Resolution ${index + 1} done"),
                        onCheckedChange = { c -> viewModel.updateResolution(pIdx, index) { it.copy(done = c) } }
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
                onValueChange = { viewModel.setMemo(pIdx, it) },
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
            tasks()
            tracker()
            resolution()
            memo()
        }
    }
}

private val HeaderMinHeight = 76.dp

@Composable
private fun HeaderCell(
    label: String,
    modifier: Modifier,
    fillHeight: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = LocalPaperPalette.current
    Column(
        modifier = modifier
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            .background(colors.headerBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = label, fontSize = 11.sp, color = colors.ink)
        content()
    }
}

@Composable
private fun HeaderDivider() {
    val colors = LocalPaperPalette.current
    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(colors.line))
}

@Composable
private fun SectionLabel(text: String) {
    val colors = LocalPaperPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = colors.ink,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
        )
        PaperLine(strong = true)
    }
}

@Composable
private fun PaperLine(strong: Boolean = false) {
    val colors = LocalPaperPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (strong) colors.strongLine else colors.line)
    )
}

@Composable
private fun PaperText(text: String, size: TextUnit) {
    val colors = LocalPaperPalette.current
    Text(text = text, fontSize = size, color = colors.text, maxLines = 1)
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
    val colors = LocalPaperPalette.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        textStyle = TextStyle(
            color = colors.text,
            fontSize = fontSize,
            lineHeight = fontSize * 1.5f
        ),
        cursorBrush = SolidColor(colors.text),
        decorationBox = { inner ->
            Box(
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(text = placeholder, fontSize = fontSize, color = colors.hint, maxLines = 1)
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
    tint: Color = Color.Unspecified
) {
    val colors = LocalPaperPalette.current
    val resolvedTint = if (tint == Color.Unspecified) colors.ink else tint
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
                .background(if (checked) resolvedTint.copy(alpha = 0.16f) else Color.Transparent)
                .border(1.dp, if (checked) resolvedTint else colors.boxStroke, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = resolvedTint,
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
    subjectOptions: List<DayPlannerSubjectOption>,
    materialOptions: List<DayPlannerMaterialOption>,
    learningRecords: List<LearningRecordEntity>,
    learningRecordsById: Map<String, LearningRecordEntity>,
    onOpenStudyRecords: (() -> Unit)?,
    viewModel: DayPlannerViewModel,
    rowHeight: Dp
) {
    val colors = LocalPaperPalette.current
    val focusManager = LocalFocusManager.current
    val isKo = isKoreanLocale()
    val lectureLabel = tr("강좌", "Course")
    val bookLabel = tr("교재", "Book")
    val selfStudyLabel = tr("자율 학습", "Self Study")
    val firstRowCategoryHint = tr("과목 (, 구분)", "Subjects (,)")
    val firstRowTaskHint = tr("강좌·교재·할 일 (, 구분)", "Courses, books, tasks (,)")
    val categoryRequesters = remember(plan.tasks.size) { List(plan.tasks.size) { FocusRequester() } }
    val taskRequesters = remember(plan.tasks.size) { List(plan.tasks.size) { FocusRequester() } }
    var detailTaskIndex by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxWidth().testTag("day_planner_tasks")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(48.dp))
            Text(
                text = "CATEGORY",
                fontSize = 11.5.sp,
                color = colors.ink,
                modifier = Modifier.weight(0.3f).padding(start = 2.dp)
            )
            Text(
                text = "TASK",
                fontSize = 11.5.sp,
                color = colors.ink,
                modifier = Modifier.weight(0.7f).padding(start = 10.dp)
            )
        }
        PaperLine(strong = true)
        plan.tasks.forEachIndexed { index, item ->
            val categorySuggestions = remember(item.category, subjectOptions) {
                filterSubjectSuggestions(item.category, subjectOptions)
            }
            val taskSuggestions = remember(
                item.task,
                item.category,
                subjectOptions,
                materialOptions,
                lectureLabel,
                bookLabel,
                selfStudyLabel,
                isKo
            ) {
                filterMaterialSuggestions(
                    query = item.task,
                    categoryText = item.category,
                    subjects = subjectOptions,
                    materials = materialOptions,
                    lectureLabel = lectureLabel,
                    bookLabel = bookLabel,
                    selfStudyLabel = selfStudyLabel,
                    isKo = isKo
                )
            }
            val linkedRecord = item.linkedRecordId?.let { learningRecordsById[it] }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = maxOf(rowHeight, 48.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.updateTask(plan.planIndex, index) {
                                it.copy(isImportant = !it.isImportant)
                            }
                        },
                        enabled = enabled,
                        modifier = Modifier.testTag("day_planner_task_star_$index")
                    ) {
                        Icon(
                            imageVector = if (item.isImportant) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (item.isImportant) {
                                tr("중요 일정 별표 해제", "Remove important star")
                            } else {
                                tr("중요 일정 별표 표시", "Mark as important")
                            },
                            tint = if (item.isImportant) MaterialTheme.colorScheme.primary else colors.hint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    AutocompletePaperField(
                        value = item.category,
                        onValueChange = { v -> viewModel.updateTask(plan.planIndex, index) { it.copy(category = v) } },
                        suggestions = categorySuggestions,
                        popupTagPrefix = "day_planner_category_${plan.planIndex}_$index",
                        placeholder = if (index == 0) firstRowCategoryHint else "",
                        enabled = enabled,
                        focusRequester = categoryRequesters[index],
                        imeAction = ImeAction.Next,
                        onMoveNext = { runCatching { taskRequesters[index].requestFocus() } },
                        onMovePrevious = if (index > 0) {
                            { runCatching { taskRequesters[index - 1].requestFocus() } }
                        } else {
                            null
                        },
                        onSuggestionSelected = { suggestion ->
                            val next = applyCategorySuggestion(item.category, suggestion)
                            viewModel.updateTask(plan.planIndex, index) { it.copy(category = next) }
                            next
                        },
                        modifier = Modifier.weight(0.3f).padding(horizontal = 2.dp).testTag("day_planner_category_$index")
                    )
                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(colors.line))
                    AutocompletePaperField(
                        value = item.task,
                        onValueChange = { v ->
                            viewModel.updateTask(plan.planIndex, index) { current ->
                                current.copy(
                                    task = v,
                                    entries = syncTaskEntriesWithText(v, current.entries)
                                )
                            }
                        },
                        suggestions = taskSuggestions,
                        popupTagPrefix = "day_planner_task_${plan.planIndex}_$index",
                        placeholder = if (index == 0) firstRowTaskHint else "",
                        enabled = enabled,
                        focusRequester = taskRequesters[index],
                        imeAction = if (index < plan.tasks.lastIndex) ImeAction.Next else ImeAction.Done,
                        onMoveNext = {
                            if (index < plan.tasks.lastIndex) {
                                runCatching { categoryRequesters[index + 1].requestFocus() }
                            } else {
                                focusManager.clearFocus()
                            }
                        },
                        onMovePrevious = { runCatching { categoryRequesters[index].requestFocus() } },
                        onSuggestionSelected = { suggestion ->
                            val updated = applyTaskSuggestion(
                                currentText = item.task,
                                currentEntries = item.entries,
                                suggestion = suggestion,
                                materials = materialOptions,
                                lectureLabel = lectureLabel,
                                bookLabel = bookLabel,
                                selfStudyLabel = selfStudyLabel,
                                isKo = isKo
                            )
                            viewModel.updateTask(plan.planIndex, index) {
                                it.copy(task = updated.text, entries = updated.entries)
                            }
                            updated.text
                        },
                        onCommit = {
                            viewModel.updateTask(plan.planIndex, index) { current ->
                                val consolidated = consolidateTaskCellFromText(
                                    currentText = current.task,
                                    currentEntries = current.entries,
                                    materials = materialOptions,
                                    lectureLabel = lectureLabel,
                                    bookLabel = bookLabel,
                                    selfStudyLabel = selfStudyLabel,
                                    isKo = isKo
                                )
                                current.copy(task = consolidated.text, entries = consolidated.entries)
                            }
                        },
                        modifier = Modifier.weight(0.7f).padding(start = 10.dp, end = 2.dp).testTag("day_planner_task_$index")
                    )
                    if (!item.isBlank) {
                        IconButton(
                            onClick = { detailTaskIndex = index },
                            enabled = enabled,
                            modifier = Modifier.testTag("day_planner_task_detail_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = tr("목표량·시간·메모·기록 연결 설정", "Configure target, time, memo & record link"),
                                tint = if (item.hasExtendedMeta) MaterialTheme.colorScheme.primary else colors.hint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    PaperCheckBox(
                        checked = item.done,
                        label = tr("할 일 ${index + 1} 완료", "Task ${index + 1} done"),
                        onCheckedChange = { c -> viewModel.updateTask(plan.planIndex, index) { it.copy(done = c) } }
                    )
                }

                if (item.hasExtendedMeta) {
                    val summaryTokens = remember(item, linkedRecord, isKo) {
                        buildList {
                            if (item.targetAmount > 0) {
                                val unit = item.targetUnit.ifBlank { if (isKo) "개" else "" }
                                add(if (isKo) "목표 ${item.targetAmount}$unit" else "Goal ${item.targetAmount}$unit")
                            }
                            if (item.targetMinutes > 0) {
                                add(if (isKo) "예정 ${item.targetMinutes}분" else "${item.targetMinutes}m")
                            }
                            if (linkedRecord != null) {
                                val dur = formatStudyDurationSeconds(linkedRecord.durationSeconds, isKo)
                                add(if (isKo) "기록 $dur" else "Log $dur")
                            } else if (!item.linkedRecordId.isNullOrBlank()) {
                                add(if (isKo) "기록 연결됨" else "Record linked")
                            }
                            if (item.memo.isNotBlank()) {
                                add(item.memo.trim())
                            }
                        }
                    }
                    if (summaryTokens.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) { detailTaskIndex = index }
                                .padding(start = 4.dp, end = 8.dp, bottom = 6.dp)
                                .testTag("day_planner_task_meta_$index"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (linkedRecord != null || !item.linkedRecordId.isNullOrBlank()) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = summaryTokens.joinToString(" · "),
                                fontSize = 11.5.sp,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            PaperLine(strong = index == plan.tasks.lastIndex)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.headerBg)
                .clickable(enabled = enabled, role = Role.Button) {
                    viewModel.addTaskRow(plan.planIndex)
                }
                .testTag("day_planner_add_task_row"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = tr("일정 추가", "Add task"),
                tint = colors.ink,
                modifier = Modifier.size(20.dp)
            )
        }
    }

    val editingIdx = detailTaskIndex
    if (editingIdx != null && editingIdx in plan.tasks.indices) {
        val targetTask = plan.tasks[editingIdx]
        DayTaskDetailDialog(
            task = targetTask,
            learningRecords = learningRecords,
            onOpenStudyRecords = onOpenStudyRecords,
            onDismiss = { detailTaskIndex = null },
            onSave = { targetAmount, targetUnit, targetMinutes, memo, linkedRecordId ->
                viewModel.updateTask(plan.planIndex, editingIdx) { current ->
                    current.copy(
                        targetAmount = targetAmount.coerceAtLeast(0),
                        targetUnit = targetUnit.trim(),
                        targetMinutes = targetMinutes.coerceAtLeast(0),
                        memo = memo.trim(),
                        linkedRecordId = linkedRecordId?.takeIf { it.isNotBlank() }
                    )
                }
                detailTaskIndex = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayTaskDetailDialog(
    task: DayTask,
    learningRecords: List<LearningRecordEntity>,
    onOpenStudyRecords: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (targetAmount: Int, targetUnit: String, targetMinutes: Int, memo: String, linkedRecordId: String?) -> Unit
) {
    val isKo = isKoreanLocale()
    var amountText by rememberSaveable(task.id) {
        mutableStateOf(if (task.targetAmount > 0) task.targetAmount.toString() else "")
    }
    var unitText by rememberSaveable(task.id) {
        mutableStateOf(task.targetUnit.ifBlank { if (isKo) "강" else "ep" })
    }
    var minutesText by rememberSaveable(task.id) {
        mutableStateOf(if (task.targetMinutes > 0) task.targetMinutes.toString() else "")
    }
    var memoText by rememberSaveable(task.id) { mutableStateOf(task.memo) }
    var linkedRecordId by rememberSaveable(task.id) { mutableStateOf(task.linkedRecordId) }

    val unitPresets = remember(isKo) {
        if (isKo) listOf("강", "쪽", "문제", "회", "세트") else listOf("ep", "p", "Q", "rd", "set")
    }
    val minutePresets = remember { listOf(30, 60, 90, 120) }
    val recentRecords = remember(learningRecords) {
        learningRecords.sortedByDescending { it.completedAt ?: it.createdAt }.take(8)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("day_task_detail_dialog"),
        title = {
            val title = listOf(task.category.trim(), task.task.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
                .ifBlank { tr("할 일 상세 설정", "Task Details") }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
                    text = tr("목표량", "Target Amount"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter(Char::isDigit).take(5) },
                        label = { Text(tr("수량", "Amount")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("day_task_detail_amount_input")
                    )
                    OutlinedTextField(
                        value = unitText,
                        onValueChange = { unitText = it.take(8) },
                        label = { Text(tr("단위", "Unit")) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .width(96.dp)
                            .testTag("day_task_detail_unit_input")
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    unitPresets.forEach { preset ->
                        FilterChip(
                            selected = unitText == preset,
                            onClick = { unitText = preset },
                            label = { Text(preset) }
                        )
                    }
                }

                Text(
                    text = tr("예상 학습 시간 (분)", "Planned Study Time (min)"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter(Char::isDigit).take(4) },
                    label = { Text(tr("분 단위 입력", "Minutes")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("day_task_detail_minutes_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    minutePresets.forEach { mins ->
                        FilterChip(
                            selected = minutesText.toIntOrNull() == mins,
                            onClick = { minutesText = mins.toString() },
                            label = { Text(if (isKo) "${mins}분" else "${mins}m") }
                        )
                    }
                }

                OutlinedTextField(
                    value = memoText,
                    onValueChange = { memoText = it },
                    label = { Text(tr("메모", "Memo")) },
                    placeholder = { Text(tr("학습 포인트나 범위를 남겨 보세요", "Add notes or scope")) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("day_task_detail_memo_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("학습 기록 연결", "Link Study Record"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (onOpenStudyRecords != null) {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenStudyRecords()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("day_task_detail_open_records_btn")
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("학습 기록 열기", "Open Records"))
                        }
                    }
                }

                if (recentRecords.isEmpty()) {
                    Text(
                        text = tr("연결할 학습 기록이 아직 없습니다.", "No study records available to link yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentRecords.forEach { record ->
                            val isSelected = linkedRecordId == record.id
                            val titleLabel = record.materialTitleSnapshot
                                .ifBlank { record.content.orEmpty() }
                                .ifBlank { tr("학습 기록", "Study Record") }
                            val durationLabel = formatStudyDurationSeconds(record.durationSeconds, isKo)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        linkedRecordId = if (isSelected) null else record.id
                                    }
                                    .testTag("day_task_detail_record_${record.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = titleLabel,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${record.logDate.ifBlank { formatKstDateLabel(record.createdAt) }} · $durationLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = tr("선택됨", "Selected"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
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
                onClick = {
                    onSave(
                        amountText.toIntOrNull() ?: 0,
                        unitText,
                        minutesText.toIntOrNull() ?: 0,
                        memoText,
                        linkedRecordId
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("day_task_detail_save_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        }
    )
}

/**
 * CATEGORY/TASK 칩 브러시 + 24시간 × 10분 학습 시간표.
 * - 초기 상태는 "선택 없음"(selectedChipKey == null)이며, 칩 미선택 상태에서 칸 탭/드래그 시 안내 문구를 띄웁니다.
 * - 칩 탭 시 선택, 같은 칩 재탭 시 선택 해제됩니다.
 * - 같은 칩의 연속 구간이 블록 1개(학습 플랜 1개)로 저장됩니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeTracker(
    plan: DayPlan,
    selectedChipKey: String?,
    onSelectChipKey: (String?) -> Unit,
    onPaintChip: (StudyChip, List<Int>, Boolean) -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val labelWidth = 38.dp
    val rowHeight = 26.dp
    val labelPx = with(density) { labelWidth.toPx() }
    val rowPx = with(density) { rowHeight.toPx() }
    var widthPx by remember { mutableIntStateOf(0) }

    val colors = LocalPaperPalette.current
    val chips = remember(plan.tasks, plan.blocks, colors.isDark) {
        plan.deriveStudyChips(darkTheme = colors.isDark)
    }
    val selectedChip = remember(chips, selectedChipKey) {
        chips.firstOrNull { it.chipKey == selectedChipKey }
    }
    LaunchedEffect(chips, selectedChipKey) {
        if (selectedChipKey != null && chips.none { it.chipKey == selectedChipKey }) {
            onSelectChipKey(null)
        }
    }

    val blocksNow by rememberUpdatedState(plan.blocks)
    val selectedChipNow by rememberUpdatedState(selectedChip)
    val paintChipNow by rememberUpdatedState(onPaintChip)
    val selectChipMsg = tr("칩을 먼저 선택하세요", "Select a chip first")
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

    fun isCellOwnedByChip(index: Int, chipKey: String): Boolean =
        blocksNow.any { b ->
            b.chipKey == chipKey && index in b.startCell until b.endCellExclusive
        }

    val fallbackBrushColor = MaterialTheme.colorScheme.primary
    Column(modifier = Modifier.fillMaxWidth().testTag("day_planner_time_tracker")) {
        if (chips.isEmpty()) {
            Text(
                text = tr(
                    "할 일(CATEGORY/TASK)을 입력하면 시간표에 칠할 칩이 자동으로 만들어집니다.",
                    "Enter tasks above to generate timetable chips."
                ),
                fontSize = 11.5.sp,
                color = colors.hint,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chips.forEachIndexed { i, chip ->
                    val minutes = plan.minutesForChip(chip.chipKey)
                    val themedHex = TaskColorPool.resolveTokenHex(
                        tokenId = chip.colorTokenId,
                        fallbackHex = chip.colorHex,
                        darkTheme = colors.isDark
                    )
                    val chipColor = UnifiedServiceColors.parseColor(themedHex, fallbackBrushColor)
                    val isSelected = selectedChip?.chipKey == chip.chipKey
                    BrushChip(
                        label = chip.label,
                        color = chipColor,
                        selected = isSelected,
                        used = minutes > 0,
                        onClick = {
                            onSelectChipKey(if (isSelected) null else chip.chipKey)
                        },
                        modifier = Modifier.testTag("day_planner_brush_$i")
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight * (rows + 1))
                .onSizeChanged { widthPx = it.width }
                .drawBehind {
                    val cellW = (size.width - labelPx) / cols
                    drawRect(colors.headerBg, Offset.Zero, Size(size.width, rowPx))
                    drawRect(colors.labelBg, Offset(0f, rowPx), Size(labelPx, size.height - rowPx))
                    blocksNow.forEach { block ->
                        val themedHex = TaskColorPool.resolveTokenHex(
                            tokenId = block.colorTokenId,
                            fallbackHex = block.colorHex,
                            darkTheme = colors.isDark
                        )
                        val blockColor = UnifiedServiceColors.parseColor(themedHex, fallbackBrushColor)
                            .copy(alpha = if (colors.isDark) 0.80f else 0.88f)
                        for (idx in block.startCell until block.endCellExclusive) {
                            if (idx !in 0 until DayPlan.GRID_SIZE) continue
                            val r = idx / cols
                            val c = idx % cols
                            drawRect(
                                color = blockColor,
                                topLeft = Offset(labelPx + c * cellW + 0.9f, rowPx * (r + 1) + 0.9f),
                                size = Size((cellW - 1.8f).coerceAtLeast(1f), (rowPx - 1.8f).coerceAtLeast(1f))
                            )
                        }
                    }
                    for (k in 0..rows + 1) {
                        val y = (rowPx * k).coerceAtMost(size.height - 0.5f)
                        val strong = k == 0 || k == 1 || k == 1 + 8 || k == 1 + 20 || k == rows + 1
                        drawLine(
                            color = if (strong) colors.strongLine else colors.line,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = if (strong) 1.2f else 0.8f
                        )
                    }
                    for (c in 0..cols) {
                        val x = if (c == 0) labelPx else labelPx + c * cellW
                        drawLine(
                            color = if (c == 0) colors.strongLine else colors.line,
                            start = Offset(x.coerceAtMost(size.width - 0.5f), 0f),
                            end = Offset(x.coerceAtMost(size.width - 0.5f), size.height),
                            strokeWidth = if (c == 0) 1.2f else 0.8f
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val index = cellAt(offset.x, offset.y)
                        if (index < 0) return@detectTapGestures
                        val chip = selectedChipNow
                        if (chip == null) {
                            Toast.makeText(context, selectChipMsg, Toast.LENGTH_SHORT).show()
                            return@detectTapGestures
                        }
                        val shouldErase = isCellOwnedByChip(index, chip.chipKey)
                        paintChipNow(chip, listOf(index), shouldErase)
                    }
                }
                .pointerInput(Unit) {
                    var activeRow = -1
                    var lastCol = -1
                    var eraseMode = false
                    var dragChip: StudyChip? = null
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val index = cellAt(offset.x, offset.y)
                            if (index >= 0) {
                                val chip = selectedChipNow
                                if (chip == null) {
                                    activeRow = -1
                                    dragChip = null
                                    Toast.makeText(context, selectChipMsg, Toast.LENGTH_SHORT).show()
                                } else {
                                    dragChip = chip
                                    activeRow = index / cols
                                    lastCol = index % cols
                                    eraseMode = isCellOwnedByChip(index, chip.chipKey)
                                    paintChipNow(chip, listOf(index), eraseMode)
                                }
                            } else {
                                activeRow = -1
                                dragChip = null
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            val chip = dragChip
                            if (activeRow >= 0 && chip != null) {
                                val col = colAt(change.position.x)
                                if (col >= 0 && col != lastCol) {
                                    val range = if (col > lastCol) (lastCol + 1)..col else col until lastCol
                                    paintChipNow(chip, range.map { activeRow * cols + it }, eraseMode)
                                    lastCol = col
                                }
                            }
                        },
                        onDragEnd = {
                            activeRow = -1
                            dragChip = null
                        },
                        onDragCancel = {
                            activeRow = -1
                            dragChip = null
                        }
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
            text = tr(
                "칩을 선택한 뒤 칸을 탭하거나 가로로 끌어 칠합니다",
                "Select a chip, then tap or drag across a row to fill"
            ),
            fontSize = 11.sp,
            color = colors.hint,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (plan.blocks.isNotEmpty()) {
            Text(
                text = tr("시간표 모두 지우기", "Clear time table"),
                fontSize = 12.sp,
                color = colors.ink,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onClear)
                    .padding(vertical = 12.dp)
                    .testTag("day_planner_clear_grid")
            )
        }
    }
}

@Composable
private fun GridLabel(text: String, modifier: Modifier, bold: Boolean = false) {
    val colors = LocalPaperPalette.current
    Box(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal,
            color = colors.ink,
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
    val colors = LocalPaperPalette.current
    val shape = RoundedCornerShape(999.dp)
    val baseSurface = MaterialTheme.colorScheme.surface
    val containerColor = lerp(
        start = if (selected) baseSurface else colors.headerBg,
        stop = color,
        fraction = when {
            colors.isDark && selected -> 0.28f
            colors.isDark -> 0.16f
            selected -> 0.18f
            else -> 0.10f
        }
    )
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(containerColor)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "selected" else "not selected" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = colors.text
        )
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
