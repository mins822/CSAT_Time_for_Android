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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.planner.StudyChip
import com.example.data.model.planner.deriveStudyChips
import com.example.data.model.progress.MaterialType
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.TaskColorPool
import com.example.ui.theme.UnifiedServiceColors
import com.example.ui.features.planner.DayPlannerViewModel
import com.example.ui.theme.ClothTier
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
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
    onAddedToYear: (() -> Unit)? = null,
    onAddedToWeekly: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val appContainer = remember(context) { AppContainer.get(context) }
    val repository = appContainer.dailyPlanRepository
    val plannerRepository = appContainer.plannerRepository
    val weeklyRoutineRepository = appContainer.weeklyRoutineRepository
    val subjectRepository = appContainer.subjectRepository
    val progressRepository = appContainer.progressRepository
    val scope = rememberCoroutineScope()
    val viewModel: DayPlannerViewModel = viewModel(
        key = "day_planner",
        factory = DayPlannerViewModel.Factory(repository)
    )
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(subjectRepository) {
        subjectRepository.ensureDefault2015CsatSubjects()
    }
    LaunchedEffect(date) { viewModel.setDate(date) }

    val allSubjects by subjectRepository.allSubjects.collectAsStateWithLifecycle(initialValue = emptyList())
    val allMaterials by progressRepository.materials.collectAsStateWithLifecycle()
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
                        viewModel = viewModel
                    )
                }
            }

            // 하단 3분할 저장/등록 버튼 바 (오늘 일정 / 연간 일정 / 주간 루틴)
            val savedTodayMsg = tr("오늘 일정에 저장되었습니다.", "Saved to today's plan.")
            val savedYearMsg = tr("연간 일정에 추가되었습니다.", "Added to year planner.")
            val savedWeeklyMsg = tr("주간 루틴에 추가되었습니다.", "Added to weekly routine.")
            val emptyExportMsg = tr("추가할 과목이나 일정을 먼저 입력해 주세요.", "Enter a subject or task first.")
            val weeklyDupMsg = tr("이미 같은 시간의 루틴이 등록되어 있습니다.", "Matching routines already exist.")

            DayPlannerBottomActionsBar(
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 920.dp)
                    .align(Alignment.CenterHorizontally),
                onAddToday = {
                    val snapshot = plans
                    viewModel.flush()
                    scope.launch {
                        snapshot.forEach { runCatching { repository.save(it) } }
                        Toast.makeText(context, savedTodayMsg, Toast.LENGTH_SHORT).show()
                    }
                },
                onAddYear = {
                    val snapshot = plans
                    viewModel.flush()
                    scope.launch {
                        snapshot.forEach { runCatching { repository.save(it) } }
                        val orderedSubjects = snapshot
                            .flatMap { extractOrderedSubjectsForYear(it) }
                            .distinct()
                        if (orderedSubjects.isEmpty()) {
                            Toast.makeText(context, emptyExportMsg, Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val existing = runCatching {
                            plannerRepository.getItemForDate(date.year, date.month, date.day)
                        }.getOrNull()
                        val merged = mergeYearPlannerContent(existing?.content, orderedSubjects)
                        val item = PlannerItem(
                            id = existing?.id ?: 0L,
                            year = date.year,
                            month = date.month,
                            day = date.day,
                            content = merged,
                            isHighlighted = existing?.isHighlighted ?: false,
                            colorHex = existing?.colorHex ?: subjectColorHexForName(orderedSubjects.first())
                        )
                        runCatching { plannerRepository.saveItem(item) }
                        Toast.makeText(context, savedYearMsg, Toast.LENGTH_SHORT).show()
                        onAddedToYear?.invoke()
                    }
                },
                onAddWeekly = {
                    val snapshot = plans
                    viewModel.flush()
                    scope.launch {
                        snapshot.forEach { runCatching { repository.save(it) } }
                        val generated = snapshot.flatMap { buildWeeklyRoutinesFromDayPlan(it) }
                        if (generated.isEmpty()) {
                            Toast.makeText(context, emptyExportMsg, Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val existingList = runCatching {
                            weeklyRoutineRepository.getAllRoutinesOnce()
                        }.getOrDefault(emptyList())
                            .filter { it.dayOfWeek == date.dayOfWeekIso }
                        val existingKeys = existingList.mapTo(hashSetOf()) {
                            "${it.startHour}:${it.startMinute}-${it.endHour}:${it.endMinute}:${it.content.trim()}"
                        }
                        var addedCount = 0
                        generated.forEach { routine ->
                            val key = "${routine.startHour}:${routine.startMinute}-${routine.endHour}:${routine.endMinute}:${routine.content.trim()}"
                            if (existingKeys.add(key)) {
                                runCatching { weeklyRoutineRepository.saveRoutine(routine) }
                                addedCount++
                            }
                        }
                        val msg = if (addedCount > 0) savedWeeklyMsg else weeklyDupMsg
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        onAddedToWeekly?.invoke()
                    }
                }
            )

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

@Composable
private fun DayPlannerBottomActionsBar(
    enabled: Boolean,
    onAddToday: () -> Unit,
    onAddYear: () -> Unit,
    onAddWeekly: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.testTag("day_planner_bottom_actions"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DayPlannerActionPill(
            id = "day_planner_save_today_btn",
            label = tr("오늘 일정에 추가", "Add to Today"),
            enabled = enabled,
            onClick = onAddToday,
            modifier = Modifier.weight(1f).testTag("day_planner_save_today_btn")
        )
        DayPlannerActionPill(
            id = "day_planner_add_year_btn",
            label = tr("연간 일정에 추가", "Add to Year"),
            enabled = enabled,
            onClick = onAddYear,
            modifier = Modifier.weight(1f).testTag("day_planner_add_year_btn")
        )
        DayPlannerActionPill(
            id = "day_planner_add_weekly_btn",
            label = tr("주간 루틴에 추가", "Add to Weekly"),
            enabled = enabled,
            onClick = onAddWeekly,
            modifier = Modifier.weight(1f).testTag("day_planner_add_weekly_btn")
        )
    }
}

@Composable
private fun DayPlannerActionPill(
    id: String,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsClothCard(
        id = id,
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = ClothTier.LIFT_CARD,
        verticalArrangement = Arrangement.Center,
        onClick = if (enabled) onClick else null,
        modifier = modifier.height(48.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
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
    viewModel: DayPlannerViewModel
) {
    val isKo = isKoreanLocale()
    val colors = LocalPaperPalette.current
    val pad = if (isWide) 22.dp else 14.dp
    // 외부 카드 곡률(28dp)과 내부 패딩을 고려해 자연스럽게 어울리는 모서리 반경
    val headerShape = RoundedCornerShape(if (isWide) 16.dp else 14.dp)
    val studyText = formatStudyTime(plan.studyMinutes, isKo)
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
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(headerShape)
            ) {
                HeaderCell(
                    label = "DATE",
                    modifier = Modifier.fillMaxWidth().heightIn(min = HeaderMinHeight),
                    fillHeight = false
                ) { PaperText(dateText, 15.sp) }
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
    Column(modifier = Modifier.fillMaxWidth().testTag("day_planner_tasks")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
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
            Row(
                modifier = Modifier.fillMaxWidth().height(rowHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                PaperCheckBox(
                    checked = item.done,
                    label = tr("할 일 ${index + 1} 완료", "Task ${index + 1} done"),
                    onCheckedChange = { c -> viewModel.updateTask(plan.planIndex, index) { it.copy(done = c) } }
                )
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
