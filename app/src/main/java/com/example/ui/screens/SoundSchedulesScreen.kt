package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.Stars
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity

import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticCommand
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.zIndex
import com.example.billing.PremiumBillingManager
import com.example.billing.PremiumFeatureArea
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.components.AmbientBackground
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.ClothLiftSurface
import com.example.ui.components.ClothPrewarmSpec
import com.example.ui.components.clothLiftElement
import com.example.ui.components.GroupCard
import com.example.ui.components.GroupCardSummary
import com.example.ui.components.M3DialogOptionTile
import com.example.ui.components.SamsungBanner
import com.example.ui.components.ScheduleCard
import com.example.ui.components.ShiftGroupAlarmsDialog
import com.example.ui.components.TimeCache
import com.example.ui.components.BulkEditAlarmsDialog
import com.example.ui.components.ReorderGroupsDialog
import com.example.ui.components.computeGroupCardSummary
import com.example.ui.viewmodel.BulkEditParams
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.example.ui.components.PreparedGroupBuckets
import com.example.ui.components.buildPreparedGroupBuckets
import com.example.ui.utils.CardListRenderProfile
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ScrollPerfTrace
import com.example.ui.utils.TabletRenderProfileResolver
import com.example.ui.utils.ahead
import com.example.ui.utils.behind
import com.example.ui.utils.groupAhead
import com.example.ui.utils.groupBehind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr

import androidx.compose.foundation.ExperimentalFoundationApi

private fun sortSchedulesByOption(
    list: List<SoundSchedule>,
    option: ScheduleSortOption
): List<SoundSchedule> = when (option) {
    ScheduleSortOption.TIME_ASC -> list.sortedWith(
        compareBy<SoundSchedule> { it.hour }
            .thenBy { it.minute }
            .thenBy { it.title }
    )
    ScheduleSortOption.TIME_DESC -> list.sortedWith(
        compareByDescending<SoundSchedule> { it.hour }
            .thenByDescending { it.minute }
            .thenBy { it.title }
    )
    ScheduleSortOption.ENABLED_FIRST -> list.sortedWith(
        compareByDescending<SoundSchedule> { it.isEnabled }
            .thenBy { it.hour }
            .thenBy { it.minute }
    )
    ScheduleSortOption.NAME_ASC -> list.sortedWith(
        compareBy<SoundSchedule> { it.title.ifBlank { "zzz" } }
            .thenBy { it.hour }
            .thenBy { it.minute }
    )
    ScheduleSortOption.NEWEST_FIRST -> list.sortedWith(
        compareByDescending<SoundSchedule> { it.id }
    )
    ScheduleSortOption.CUSTOM -> list.sortedWith(
        compareBy<SoundSchedule> { it.sortOrder }
            .thenBy { it.hour }
            .thenBy { it.minute }
    )
}

enum class ScheduleSortOption(val label: String, val labelEn: String) {
    TIME_ASC("시간순 (빠른 순)", "Time (Earliest)"),
    TIME_DESC("시간순 (늦은 순)", "Time (Latest)"),
    ENABLED_FIRST("켜진 예약 우선", "Active First"),
    NAME_ASC("이름순", "Name (A–Z)"),
    NEWEST_FIRST("최신 등록순", "Newest First"),
    CUSTOM("사용자 지정", "Custom Order");

    fun localizedLabel(isKorean: Boolean): String = if (isKorean) label else labelEn
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SoundSchedulesScreen(
    nextAlarmText: String,
    schedules: List<SoundSchedule>,
    preparedSoundGroupBuckets: PreparedGroupBuckets? = null,
    sqlGroupSummaries: Map<Long?, GroupCardSummary> = emptyMap(),
    filteredScheduleCount: Int? = null,
    scheduleListSnapshot: com.example.ui.viewmodel.ScheduleListSnapshot? = null,
    pagedSchedules: androidx.paging.compose.LazyPagingItems<SoundSchedule>?,
    groups: List<SoundGroup>,
    customSounds: List<com.example.data.model.CustomSound> = emptyList(),
    selectedFilterGroupId: Long?,
    onSelectFilterGroup: (Long?) -> Unit,
    onSortOptionChanged: ((Long?, String) -> Unit)? = null,
    onToggleSchedule: (SoundSchedule) -> Unit,
    onToggleGroup: (SoundGroup) -> Unit,
    onClickSchedule: (SoundSchedule) -> Unit,
    onClickAddSchedule: () -> Unit,
    onClickAddGroup: () -> Unit,
    onClickEditGroup: (SoundGroup) -> Unit = {},
    onDeleteGroup: (SoundGroup) -> Unit = {},
    onDeleteGroupOnly: (SoundGroup) -> Unit = onDeleteGroup,
    onDeleteGroupAndSchedules: (SoundGroup) -> Unit = onDeleteGroup,
    onDeleteSchedule: (SoundSchedule) -> Unit = {},
    onBatchDeleteSchedules: (Set<Long>) -> Unit = {},
    onBatchMoveSchedulesToGroup: (Set<Long>, Long?) -> Unit = { _, _ -> },
    onBatchCopySchedulesToGroup: (Set<Long>, Long?) -> Unit = { _, _ -> },
    onBatchShiftSchedulesTime: (Set<Long>, com.example.ui.components.DelayMode, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onExportSchedules: (Set<Long>) -> Unit = {},
    onExportGroup: (Long) -> Unit = {},
    onImportBackupIntoGroup: (android.net.Uri, Long) -> Unit = { _, _ -> },

    onReorderSchedules: (List<SoundSchedule>) -> Unit = {},
    onSaveBulkEditSchedules: (List<SoundSchedule>) -> Unit = {},
    onBatchUpdateSchedules: (Set<Long>, BulkEditParams) -> Unit = { _, _ -> },
    onReorderGroups: (List<SoundGroup>) -> Unit = {},
    onShiftGroupAlarms: (groupId: Long, offsetMinutes: Int) -> Unit = { _, _ -> },
    enableHaptic: Boolean = true,
    defaultVibrate: Boolean = true,
    targetCategory: String = "ALL",
    isSelectionMode: Boolean = false,
    onSelectionModeChange: (Boolean) -> Unit = {},
    isInitialDataLoaded: Boolean = true,
    soundTabReadyState: com.example.ui.viewmodel.SoundTabReadyState? = null,
    ambientEnabled: Boolean = true,
    availableContentWidthDp: Int? = null,
    onOpenGroupManagement: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val displaySchedules = remember(schedules, targetCategory) {
        if (targetCategory == "ALL") schedules
        else schedules.filter { it.category == targetCategory }
    }
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE) }
    var isSpeedDialExpandedPref by remember {
        mutableStateOf(sharedPrefs.getBoolean("speed_dial_expanded", true))
    }

    var isSpeedDialExpanded by remember { mutableStateOf(false) }

    // 세대(dataRevision) 일치 기반 초기 데이터 준비 완료 판정:
    // snapshotReady && groupsReady && dataRevision == preparedRevision 인 경우에만 완전 준비 판정
    val isDataReady = soundTabReadyState?.isReady ?: isInitialDataLoaded
    val isGroupsReady = soundTabReadyState?.groupsReady ?: isDataReady
    val activeDataRevision = soundTabReadyState?.dataRevision ?: 0L

    // P1-2: 일반 사운드 탭은 Paging 3를 단일 표시 경로로 사용(초기 로딩 중 스켈레톤 -> 완료 후 즉시 Paging 표시, 경로 전환 없음)
    val isPagingPrimary = targetCategory == "SOUND" && pagedSchedules != null
    val isPagingRefreshLoading = isPagingPrimary &&
        pagedSchedules!!.loadState.refresh is androidx.paging.LoadState.Loading &&
        pagedSchedules.itemCount == 0
    val isListDataReady = isDataReady && !isPagingRefreshLoading

    var lastCompletedDataRevision by remember { mutableLongStateOf(-1L) }
    var lastCompletedGroupCount by remember { mutableIntStateOf(-1) }
    var isFirstContentPlaced by remember { mutableStateOf(false) }

    // P0-4: DB 최초 방출·세대 일치·그룹 준비 완료 AND (첫 실제 알람 카드 또는 빈 목록 안내 실제 배치 완료) 기준 TTFD 보고
    ReportDrawnWhen { isListDataReady && isFirstContentPlaced }

    LaunchedEffect(isListDataReady, activeDataRevision, groups.size, selectedFilterGroupId) {
        if (!isListDataReady) return@LaunchedEffect
        val revisionKey = if (activeDataRevision > 0L) {
            activeDataRevision
        } else {
            ((schedules.size.toLong() shl 20) xor groups.size.toLong()).coerceAtLeast(1L)
        }
        if (revisionKey != lastCompletedDataRevision || groups.size != lastCompletedGroupCount) {
            isFirstContentPlaced = false
            lastCompletedDataRevision = revisionKey
            lastCompletedGroupCount = groups.size
            ScrollPerfTrace.instant(PerfettoTraceCategories.SOUND_TAB_READY_TRANSITION)
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "SOUND_TAB_DATA_LOAD_RECEIVED",
                "사운드 탭 세대 기반 데이터 준비 완료 감지 (rev=$revisionKey, 필터알람 ${filteredScheduleCount ?: schedules.size}개, 그룹 ${groups.size}개)"
            )
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "SOUND_TAB_LAYOUT_RENDER_START",
                "사운드 탭 목록 컴포저블 첫 콘텐츠 배치 대기 시작 (rev=$revisionKey)"
            )
        }
    }

    var selectedScheduleIds by remember { mutableStateOf(setOf<Long>()) }
    var selectedGroupIds by remember { mutableStateOf(setOf<Long>()) }
    var selectedSelectionModeFabCategory by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isSelectionMode) {
        if (isSelectionMode) {
            isSpeedDialExpanded = isSpeedDialExpandedPref
        } else {
            isSpeedDialExpanded = false
            selectedSelectionModeFabCategory = null
            selectedScheduleIds = emptySet()
            selectedGroupIds = emptySet()
        }
    }

    // 🔙 뒤로가기 누를 때 다중 선택 모드 해제
    BackHandler(enabled = isSelectionMode) {
        onSelectionModeChange(false)
        selectedScheduleIds = emptySet()
        selectedGroupIds = emptySet()
        isSpeedDialExpanded = false
        selectedSelectionModeFabCategory = null
    }
    var showDelaySchedulesDialog by remember { mutableStateOf(false) }
    var showBulkEditDialog by remember { mutableStateOf(false) }
    var showReorderGroupsDialog by remember { mutableStateOf(false) }
    var targetSchedulesForBulkEdit by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var contextSchedule by remember { mutableStateOf<SoundSchedule?>(null) }
    var contextGroup by remember { mutableStateOf<SoundGroup?>(null) }
    var groupPendingDelete by remember { mutableStateOf<SoundGroup?>(null) }
    var groupPendingBulkEdit by remember { mutableStateOf<SoundGroup?>(null) }
    var groupPendingShiftAlarms by remember { mutableStateOf<SoundGroup?>(null) }
    var showMoveGroupSheet by remember { mutableStateOf(false) }
    var targetSchedulesToMove by remember { mutableStateOf(setOf<Long>()) }
    var showCopyGroupSheet by remember { mutableStateOf(false) }
    var targetSchedulesToCopy by remember { mutableStateOf(setOf<Long>()) }

    var groupPendingBackupImport by remember { mutableStateOf<SoundGroup?>(null) }
    val importIntoGroupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val target = groupPendingBackupImport
            if (target != null) {
                onImportBackupIntoGroup(uri, target.id)
            }
        }
        groupPendingBackupImport = null
    }

    // 태블릿/휴대폰 모드 완전 분리:
    // 휴대폰 모드(isTabletMode == false)는 기존 1열·기존 프리페치 설정을 100% 그대로 유지하고,
    // 태블릿 모드(isTabletMode == true)에서만 사이드바를 제외한 실제 콘텐츠 영역 폭(availableContentWidthDp)을 기준으로 열 수와 프리페치를 적용합니다.
    val isTabletMode = TabletRenderProfileResolver.isTabletMode(screenWidth)
    var listContainerWidthPx by remember { mutableIntStateOf(0) }
    val screenDensity = LocalDensity.current
    val measuredContentWidthDp = if (listContainerWidthPx > 0) {
        with(screenDensity) { listContainerWidthPx.toDp().value.roundToInt() }
    } else {
        0
    }
    val effectiveContentWidthDp = when {
        !isTabletMode -> screenWidth
        availableContentWidthDp != null && availableContentWidthDp > 0 -> availableContentWidthDp.coerceAtMost(1200)
        measuredContentWidthDp > 0 -> measuredContentWidthDp.coerceAtMost(1200)
        else -> screenWidth.coerceAtMost(1200)
    }
    val gridCardSpacing = when {
        !isTabletMode -> 20.dp
        effectiveContentWidthDp >= 850 -> 24.dp
        else -> 22.dp
    }
    val gridHorizontalPadding = if (isTabletMode) 20.dp else 18.dp
    val renderProfile: CardListRenderProfile = remember(
        isTabletMode,
        effectiveContentWidthDp,
        gridHorizontalPadding,
        gridCardSpacing
    ) {
        TabletRenderProfileResolver.resolveProfile(
            isTabletMode = isTabletMode,
            availableContentWidthDp = effectiveContentWidthDp,
            horizontalPaddingDp = gridHorizontalPadding.value.roundToInt(),
            cardSpacingDp = gridCardSpacing.value.roundToInt()
        )
    }

    val groupMap = remember(groups) { groups.associateBy { it.id } }
    
    // PHASE 1: ViewModel(Dispatchers.Default)에서 분 경계 및 데이터 변경에 따라 사전 계산된 그룹 분류·요약 사용
    val usePrecomputedBuckets = preparedSoundGroupBuckets != null && targetCategory == "SOUND"
    val fallbackSyncBuckets = remember(displaySchedules, usePrecomputedBuckets) {
        if (usePrecomputedBuckets) {
            null
        } else if (displaySchedules.size <= 48) {
            buildPreparedGroupBuckets(displaySchedules, TimeCache.getDayOfWeekAndMinutes().second)
        } else {
            null
        }
    }
    val fallbackAsyncBuckets by produceState(
        initialValue = fallbackSyncBuckets ?: PreparedGroupBuckets.EMPTY,
        key1 = displaySchedules,
        key2 = usePrecomputedBuckets
    ) {
        if (!usePrecomputedBuckets && displaySchedules.size > 48) {
            val nowMin = TimeCache.getDayOfWeekAndMinutes().second
            value = withContext(Dispatchers.Default) {
                buildPreparedGroupBuckets(displaySchedules, nowMin)
            }
        }
    }
    val preparedBuckets = if (usePrecomputedBuckets) {
        preparedSoundGroupBuckets!!
    } else {
        fallbackSyncBuckets ?: fallbackAsyncBuckets
    }
    val schedulesByGroup = preparedBuckets.schedulesByGroup
    val groupSummaryMap = if (sqlGroupSummaries.isNotEmpty() && targetCategory == "SOUND") {
        sqlGroupSummaries
    } else {
        preparedBuckets.groupSummaryMap
    }

    // Filter schedules based on active group chip filter (skip empty pre-DB logging)
    val filteredSchedules = remember(schedulesByGroup, selectedFilterGroupId, displaySchedules, isDataReady) {
        if (!isDataReady) {
            emptyList()
        } else {
            val startTime = System.nanoTime()
            val result = when (selectedFilterGroupId) {
                null -> schedulesByGroup[null] ?: emptyList()
                -1L -> schedulesByGroup[null] ?: emptyList()
                else -> schedulesByGroup[selectedFilterGroupId] ?: emptyList()
            }
            val durationMs = (System.nanoTime() - startTime) / 1_000_000.0
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "HEAVY_COMPUTATION_FILTER_SCHEDULES",
                "알람 일정 그룹 필터링 수행 완료 (선택 그룹 ID: ${selectedFilterGroupId ?: "미지정"}, 소요 시간: ${String.format("%.3f", durationMs)} ms, 결과 개수: ${result.size}개)"
            )
            result
        }
    }

    val isKo = isKoreanLocale()
    // 📋 Long-Press Context Menu Floating Dialog for Alarm
    if (contextSchedule != null) {
        val scheduleToEdit = contextSchedule!!
        val formatAmPm = AppLocale.formatAmPm(scheduleToEdit.hour >= 12, isKo)
        val displayHour12 = when (val h = scheduleToEdit.hour % 12) { 0 -> 12 else -> h }
        val displayTime = if (isKo) {
            "$formatAmPm $displayHour12:${String.format("%02d", scheduleToEdit.minute)}"
        } else {
            "$displayHour12:${String.format("%02d", scheduleToEdit.minute)} $formatAmPm"
        }

        val titleText = if (scheduleToEdit.title.isNotBlank()) scheduleToEdit.title else displayTime
        val subtitleText = if (scheduleToEdit.title.isNotBlank()) "$displayTime · ${scheduleToEdit.soundTitle}" else scheduleToEdit.soundTitle

        AlertDialog(
            onDismissRequest = { contextSchedule = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            },
            text = {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        M3DialogOptionTile(
                            title = tr("예약 편집", "Edit Schedule"),
                            icon = Icons.Default.Edit,
                            trailingIcon = Icons.Default.ChevronRight,
                            onClick = {
                                val temp = contextSchedule
                                contextSchedule = null
                                if (temp != null) onClickSchedule(temp)
                            }
                        )

                        M3DialogOptionTile(
                            title = tr("특정 그룹으로 이동", "Move to Group"),
                            icon = Icons.Default.DriveFileMove,
                            trailingIcon = Icons.Default.KeyboardArrowDown,
                            onClick = {
                                val temp = contextSchedule
                                contextSchedule = null
                                if (temp != null) {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                        targetSchedulesToMove = setOf(temp.id)
                                        showMoveGroupSheet = true
                                    }
                                }
                            }
                        )

                        M3DialogOptionTile(
                            title = tr("특정 그룹으로 복사", "Copy to Group"),
                            icon = Icons.Default.ContentCopy,
                            trailingIcon = Icons.Default.KeyboardArrowDown,
                            onClick = {
                                val temp = contextSchedule
                                contextSchedule = null
                                if (temp != null) {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                        targetSchedulesToCopy = setOf(temp.id)
                                        showCopyGroupSheet = true
                                    }
                                }
                            }
                        )

                        M3DialogOptionTile(
                            title = tr("다중 선택 모드 시작", "Multi-Select Mode"),
                            icon = Icons.Default.Checklist,
                            trailingIcon = Icons.Default.KeyboardArrowDown,
                            onClick = {
                                val temp = contextSchedule
                                contextSchedule = null
                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                    com.example.alarm.PlaybackLogger.logEventIfEnabled(context, "UI_INTERACTION_MULTI_SELECT", "다중 선택 모드 진입 (예약 컨텍스트 메뉴)")
                                    onSelectionModeChange(true)
                                    if (temp != null) {
                                        selectedScheduleIds = setOf(temp.id)
                                    }
                                }
                            }
                        )

                        M3DialogOptionTile(
                            title = tr("예약 삭제", "Delete Schedule"),
                            icon = Icons.Default.Delete,
                            trailingIcon = Icons.Default.Delete,
                            isDestructive = true,
                            onClick = {
                                val temp = contextSchedule
                                contextSchedule = null
                                if (temp != null) onDeleteSchedule(temp)
                            }
                        )
                    }
                }
            },
            confirmButton = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    TextButton(onClick = { contextSchedule = null }) {
                        Text(
                            text = tr("닫기", "Close"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }

    // 📋 Long-Press Context Menu Floating Dialog for Group
    if (contextGroup != null) {
        val targetGroup = contextGroup!!
        val groupSchedules = schedulesByGroup[targetGroup.id] ?: emptyList()

        com.example.ui.components.GroupContextMenuDialog(
            group = targetGroup,
            containedSchedulesCount = groupSchedules.size,
            onDismiss = { contextGroup = null },
            onEditGroup = { onClickEditGroup(targetGroup) },
            onToggleGroup = { onToggleGroup(targetGroup) },
            onDeleteGroup = { groupPendingDelete = targetGroup },
            onFilterGroup = { onSelectFilterGroup(targetGroup.id) },
            onExportGroup = { onExportGroup(targetGroup.id) },
            onImportToGroup = {
                groupPendingBackupImport = targetGroup
                importIntoGroupLauncher.launch(arrayOf("application/json"))
            },
            onBulkEditSchedules = {
                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                    groupPendingBulkEdit = targetGroup
                }
            },
            onShiftAlarms = {
                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                    groupPendingShiftAlarms = targetGroup
                }
            }
        )
    }

    // 📝 Bulk Edit Schedules Dialog
    if (groupPendingBulkEdit != null) {
        com.example.ui.components.BulkEditSchedulesDialog(
            targetGroup = groupPendingBulkEdit!!,
            schedules = schedulesByGroup[groupPendingBulkEdit!!.id] ?: emptyList(),
            customSounds = customSounds,
            defaultVibrate = defaultVibrate,
            onSave = {
                onSaveBulkEditSchedules(it)
                groupPendingBulkEdit = null
            },
            onDismiss = { groupPendingBulkEdit = null }
        )
    }

    // ⏱️ Delay / Shift Batch Schedules Dialog
    if (showDelaySchedulesDialog) {
        val selectedSchedulesList = remember(selectedScheduleIds, schedules) {
            schedules.filter { it.id in selectedScheduleIds }
        }
        com.example.ui.components.DelaySchedulesDialog(
            selectedSchedules = selectedSchedulesList,
            onApplyDelay = { mode, offsetMinutes, absoluteHour, absoluteMinute ->
                onBatchShiftSchedulesTime(selectedScheduleIds, mode, offsetMinutes, absoluteHour, absoluteMinute)
                showDelaySchedulesDialog = false
                onSelectionModeChange(false)
                selectedScheduleIds = emptySet()
            },
            onDismiss = { showDelaySchedulesDialog = false }
        )
    }

    // ⏰ Shift Group Alarms Dialog
    if (groupPendingShiftAlarms != null) {
        ShiftGroupAlarmsDialog(
            group = groupPendingShiftAlarms!!,
            onApplyShift = { offsetMinutes ->
                onShiftGroupAlarms(groupPendingShiftAlarms!!.id, offsetMinutes)
                groupPendingShiftAlarms = null
            },
            onDismiss = { groupPendingShiftAlarms = null }
        )
    }

    // 🗑️ Group Delete Options Dialog
    if (groupPendingDelete != null) {
        val targetGroup = groupPendingDelete!!
        val containedCount = schedules.count { it.groupId == targetGroup.id }

        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("'${targetGroup.name}' 그룹 삭제", "Delete '${targetGroup.name}'"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr("소속된 예약 처리 방식을 선택하세요", "Choose how to handle schedules in this group"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    M3DialogOptionTile(
                        title = tr("그룹만 삭제 (예약은 미지정 상태로 유지)", "Delete group only (keep schedules unassigned)"),
                        icon = Icons.Default.Folder,
                        onClick = {
                            val g = groupPendingDelete
                            groupPendingDelete = null
                            if (g != null) onDeleteGroupOnly(g)
                        }
                    )

                    M3DialogOptionTile(
                        title = tr("그룹 및 소속 예약(${containedCount}개) 전체 삭제", "Delete group & all $containedCount schedules"),
                        icon = Icons.Default.DeleteForever,
                        isDestructive = true,
                        onClick = {
                            val g = groupPendingDelete
                            groupPendingDelete = null
                            if (g != null) onDeleteGroupAndSchedules(g)
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text(tr("취소", "Cancel"), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // 📁 Move to Group Target Picker Dialog
    if (showMoveGroupSheet) {
        AlertDialog(
            onDismissRequest = { showMoveGroupSheet = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.DriveFileMove,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = tr("이동할 대상 그룹 선택 (${targetSchedulesToMove.size}개 예약)", "Move ${targetSchedulesToMove.size} schedules to group"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Option: No Group (Unassigned)
                    M3DialogOptionTile(
                        title = tr("그룹 없음 (미지정)", "No Group (Unassigned)"),
                        icon = Icons.Default.FolderOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            onBatchMoveSchedulesToGroup(targetSchedulesToMove, null)
                            showMoveGroupSheet = false
                            onSelectionModeChange(false)
                            selectedScheduleIds = emptySet()
                        }
                    )

                    // Available Groups
                    val isDarkMoveDialog = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    groups.forEach { group ->
                        val accentColor = com.example.ui.theme.resolveAchromaticGroupColor(
                            colorHex = group.colorHex,
                            isDark = isDarkMoveDialog,
                            defaultColor = MaterialTheme.colorScheme.primary
                        )

                        M3DialogOptionTile(
                            title = group.name,
                            icon = Icons.Default.Folder,
                            iconTint = accentColor,
                            onClick = {
                                onBatchMoveSchedulesToGroup(targetSchedulesToMove, group.id)
                                showMoveGroupSheet = false
                                onSelectionModeChange(false)
                                selectedScheduleIds = emptySet()
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveGroupSheet = false }) {
                    Text(tr("취소", "Cancel"), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // 📋 Copy to Group Target Picker Dialog
    if (showCopyGroupSheet) {
        AlertDialog(
            onDismissRequest = { showCopyGroupSheet = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = tr("복사할 대상 그룹 선택 (${targetSchedulesToCopy.size}개 예약)", "Copy ${targetSchedulesToCopy.size} schedules to group"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Option: No Group (Unassigned)
                    M3DialogOptionTile(
                        title = tr("그룹 없음 (미지정)", "No Group (Unassigned)"),
                        icon = Icons.Default.FolderOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = {
                            onBatchCopySchedulesToGroup(targetSchedulesToCopy, null)
                            showCopyGroupSheet = false
                            onSelectionModeChange(false)
                            selectedScheduleIds = emptySet()
                        }
                    )

                    // Available Groups
                    val isDarkCopyDialog = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    groups.forEach { group ->
                        val accentColor = com.example.ui.theme.resolveAchromaticGroupColor(
                            colorHex = group.colorHex,
                            isDark = isDarkCopyDialog,
                            defaultColor = MaterialTheme.colorScheme.primary
                        )

                        M3DialogOptionTile(
                            title = group.name,
                            icon = Icons.Default.Folder,
                            iconTint = accentColor,
                            onClick = {
                                onBatchCopySchedulesToGroup(targetSchedulesToCopy, group.id)
                                showCopyGroupSheet = false
                                onSelectionModeChange(false)
                                selectedScheduleIds = emptySet()
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCopyGroupSheet = false }) {
                    Text(tr("취소", "Cancel"), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val haptic = LocalHapticFeedback.current
    var sortOptionByGroup by remember {
        mutableStateOf<Map<Long?, ScheduleSortOption>>(emptyMap())
    }
    fun getGroupSortOption(groupId: Long?): ScheduleSortOption {
        sortOptionByGroup[groupId]?.let { return it }
        val key = "schedule_sort_group_${groupId ?: -1L}"
        val savedName = sharedPrefs.getString(key, null)
        val resolved = savedName?.let {
            runCatching { ScheduleSortOption.valueOf(it) }.getOrNull()
        } ?: ScheduleSortOption.TIME_ASC
        return resolved
    }
    fun setGroupSortOption(option: ScheduleSortOption, groupId: Long? = selectedFilterGroupId) {
        val nextMap = sortOptionByGroup.toMutableMap()
        nextMap[groupId] = option
        sortOptionByGroup = nextMap
        val key = "schedule_sort_group_${groupId ?: -1L}"
        sharedPrefs.edit().putString(key, option.name).apply()
        onSortOptionChanged?.invoke(groupId, option.name)
        com.example.alarm.PlaybackLogger.logEventIfEnabled(
            context,
            "GROUP_SORT_OPTION_CHANGED",
            "그룹별 독립 정렬 방식 변경 (그룹 ID=${groupId ?: "미지정"} -> ${option.label})"
        )
    }
    val currentSortOption = remember(sortOptionByGroup, selectedFilterGroupId) {
        getGroupSortOption(selectedFilterGroupId)
    }

    var holdingStage1ScheduleId by remember { mutableStateOf<Long?>(null) }
    var draggingScheduleId by remember { mutableStateOf<Long?>(null) }
    var dragWorkingSchedules by remember { mutableStateOf<List<SoundSchedule>?>(null) }
    var autoScrollDirection by remember { mutableFloatStateOf(0f) }
    // 스크롤·드래그 중 onGloballyPositioned 및 포인터 콜백에서 SnapshotState 무효화(전체 화면 리컴포지션)가
    // 발생하지 않도록 비스냅샷 런타임 오프셋 홀더로 분리
    val runtimeOffsets = remember {
        object {
            var gridRootOffset: Offset = Offset.Zero
            var groupRowRootOffset: Offset = Offset.Zero
            var dragAccumulatedY: Float = 0f
            var draggingTouchY: Float = 0f
        }
    }
    // 태블릿과 휴대폰의 LazyLayoutCacheWindow를 완전 분리하되,
    // 사이드바 확장/축소로 열 수가 바뀌어도 rememberLazyListState가 재생성되지 않도록
    // 캐시 윈도우 인스턴스는 isTabletMode 전환 시에만 remember로 고정합니다.
    // - 태블릿(isTabletMode == true): 세로 Ahead 128dp / Behind 64dp, 가로 그룹 Ahead 200dp / Behind 64dp
    // - 휴대폰(isTabletMode == false): 기존 세로 Ahead 200dp / Behind 100dp, 가로 그룹 Ahead 240dp / Behind 80dp 그대로 유지
    val listCacheWindow = remember(isTabletMode) {
        LazyLayoutCacheWindow(
            ahead = renderProfile.ahead,
            behind = renderProfile.behind
        )
    }
    val listState = rememberLazyListState(
        cacheWindow = listCacheWindow
    )
    val scope = rememberCoroutineScope()
    val viscoelasticPhysicsManager = com.example.ui.utils.rememberViscoelasticCardPhysicsManager()

    val groupRowCacheWindow = remember(isTabletMode) {
        LazyLayoutCacheWindow(
            ahead = renderProfile.groupAhead,
            behind = renderProfile.groupBehind
        )
    }
    val groupRowState = rememberLazyListState(
        cacheWindow = groupRowCacheWindow
    )
    val groupPhysicsManager = com.example.ui.utils.rememberViscoelasticCardPhysicsManager()
    var draggingGroupId by remember { mutableStateOf<Long?>(null) }
    var dragWorkingGroups by remember { mutableStateOf<List<SoundGroup>?>(null) }
    var groupAutoScrollDir by remember { mutableFloatStateOf(0f) }
    val activeGroups = dragWorkingGroups ?: groups

    // 스크롤 중 프레임당 Rect 할당 0건 및 O(1) 양방향 좌표 등록/이탈 해제(CardCoordinateRegistry)
    val scheduleCoordsMap = remember { com.example.ui.utils.CardCoordinateRegistry(64) }
    val groupCoordsMap = remember { com.example.ui.utils.CardCoordinateRegistry(32) }

    LaunchedEffect(selectedFilterGroupId) {
        dragWorkingSchedules = null
        draggingScheduleId = null
        holdingStage1ScheduleId = null
        scheduleCoordsMap.clear()
    }

    LaunchedEffect(autoScrollDirection) {
        while (autoScrollDirection != 0f) {
            listState.scrollBy(autoScrollDirection * 20f)
            withFrameNanos { }
        }
    }

    LaunchedEffect(draggingGroupId, groupAutoScrollDir) {
        while (draggingGroupId != null && groupAutoScrollDir != 0f) {
            groupRowState.scrollBy(groupAutoScrollDir * 18f)
            withFrameNanos { }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { isScrolling ->
                if (isScrolling) {
                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                        context,
                        "SOUND_TAB_SCROLL_START",
                        "사용자가 사운드 탭 목록 스크롤 시작 (첫 번째 보이는 아이템 인덱스: ${listState.firstVisibleItemIndex})"
                    )
                } else {
                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                        context,
                        "SOUND_TAB_SCROLL_STOP",
                        "사용자가 사운드 탭 목록 스크롤 정지 (첫 번째 보이는 아이템 인덱스: ${listState.firstVisibleItemIndex})"
                    )
                }
            }
    }

    // 최초 수직 스크롤 1회 앱 내부 프레임 간격 보조 진단 (정식 P95/P99는 Macrobenchmark FrameTimingMetric 기준)
    var hasRecordedFirstScrollJank by remember { mutableStateOf(false) }
    LaunchedEffect(listState, isDataReady) {
        if (!isDataReady || hasRecordedFirstScrollJank) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.first { it }
        hasRecordedFirstScrollJank = true

        val refreshHz = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                context.display?.refreshRate
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay?.refreshRate
            }
        }.getOrNull()?.takeIf { it >= 30f } ?: 60f
        val budgetMs = 1000.0 / refreshHz.toDouble()
        val jankThresholdMs = budgetMs + 2.0

        val frameDurationsMs = ArrayList<Double>(128)
        var jankFrameCount = 0
        var maxOverrunMs = 0.0
        var prevFrameNs = 0L
        val cookie = System.identityHashCode(listState) xor 0x51C0
        ScrollPerfTrace.beginAsync(PerfettoTraceCategories.FIRST_SCROLL_JANK, cookie)
        try {
            while (listState.isScrollInProgress) {
                withFrameNanos { nowNs ->
                    if (prevFrameNs != 0L) {
                        val dtMs = (nowNs - prevFrameNs) / 1_000_000.0
                        if (dtMs in 0.5..500.0) {
                            frameDurationsMs.add(dtMs)
                            if (dtMs > jankThresholdMs) {
                                jankFrameCount++
                                val overrun = dtMs - budgetMs
                                if (overrun > maxOverrunMs) maxOverrunMs = overrun
                                ScrollPerfTrace.instant(PerfettoTraceCategories.FIRST_SCROLL_JANK)
                            }
                        }
                    }
                    prevFrameNs = nowNs
                }
            }
        } finally {
            ScrollPerfTrace.endAsync(PerfettoTraceCategories.FIRST_SCROLL_JANK, cookie)
        }

        if (frameDurationsMs.isNotEmpty()) {
            frameDurationsMs.sort()
            val n = frameDurationsMs.size
            val p50 = frameDurationsMs[(n * 0.50).toInt().coerceIn(0, n - 1)]
            val p95 = frameDurationsMs[(n * 0.95).toInt().coerceIn(0, n - 1)]
            val p99 = frameDurationsMs[(n * 0.99).toInt().coerceIn(0, n - 1)]
            val maxMs = frameDurationsMs[n - 1]
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "FIRST_SCROLL_JANK",
                "최초 세로 스크롤 내부 프레임 간격 보조 계측 완료 (주사율=${String.format("%.0f", refreshHz)}Hz, 예산=${String.format("%.2f", budgetMs)}ms, 총프레임=${n}, 드롭=${jankFrameCount}프레임, P50=${String.format("%.2f", p50)}ms, P95=${String.format("%.2f", p95)}ms, P99=${String.format("%.2f", p99)}ms, 최대=${String.format("%.2f", maxMs)}ms, 최대초과=${String.format("%.2f", maxOverrunMs)}ms)"
            )
        }
    }

    // 카드 Composition 완료(CARD_COMPOSITION_COMMITTED), 최초 Layout(CARD_FIRST_LAYOUT), 최초 가시성 진입(CARD_FIRST_VISIBLE) 분리 계측
    val seenVisibleKeys = remember { HashSet<String>(64) }
    val seenCommittedKeys = remember { HashSet<String>(64) }
    val seenFirstLayoutKeys = remember { HashSet<String>(64) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.key.toString() } }
            .collect { visibleKeys ->
                for (i in 0 until visibleKeys.size) {
                    val k = visibleKeys[i]
                    if ((k.startsWith("schedule_")) && seenVisibleKeys.add(k)) {
                        ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_FIRST_VISIBLE)
                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                            context,
                            "CARD_FIRST_VISIBLE",
                            "알람 카드/행 최초 화면 진입 (key=$k, 누적가시=${seenVisibleKeys.size})"
                        )
                    }
                }
            }
    }

    LaunchedEffect(groupRowState) {
        snapshotFlow { groupRowState.layoutInfo.visibleItemsInfo.map { "group_${it.key}" } }
            .collect { visibleKeys ->
                for (i in 0 until visibleKeys.size) {
                    val k = visibleKeys[i]
                    if (seenVisibleKeys.add(k)) {
                        ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_FIRST_VISIBLE)
                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                            context,
                            "CARD_FIRST_VISIBLE",
                            "그룹 카드 최초 화면 진입 (key=$k, 누적가시=${seenVisibleKeys.size})"
                        )
                    }
                }
            }
    }

    // PHASE 1: ViewModel(Dispatchers.Default + mapLatest) 사전 준비 스냅샷을 우선 재사용하여 UI 스레드 중복 필터링/정렬 제거
    val usePrecomputedSnapshot = scheduleListSnapshot != null &&
        targetCategory == "SOUND" &&
        scheduleListSnapshot.filterGroupId == selectedFilterGroupId &&
        scheduleListSnapshot.sortOptionName == currentSortOption.name

    val syncSortedSchedules = remember(filteredSchedules, currentSortOption, isDataReady, usePrecomputedSnapshot) {
        if (usePrecomputedSnapshot) {
            null
        } else if (!isDataReady || filteredSchedules.isEmpty()) {
            emptyList()
        } else if (filteredSchedules.size <= 48) {
            val startTime = System.nanoTime()
            val result = sortSchedulesByOption(filteredSchedules, currentSortOption)
            val durationMs = (System.nanoTime() - startTime) / 1_000_000.0
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "HEAVY_COMPUTATION_SORT_SCHEDULES",
                "알람 일정 정렬 완료 (정렬 방식: ${currentSortOption.label}, 소요 시간: ${String.format("%.3f", durationMs)} ms, 전체 아이템 개수: ${filteredSchedules.size}개)"
            )
            result
        } else {
            null
        }
    }
    val asyncSortedSchedules by produceState(
        syncSortedSchedules ?: emptyList(),
        filteredSchedules,
        currentSortOption,
        isDataReady,
        usePrecomputedSnapshot
    ) {
        if (!usePrecomputedSnapshot && isDataReady && filteredSchedules.size > 48) {
            val startTime = System.nanoTime()
            val sorted = withContext(Dispatchers.Default) {
                sortSchedulesByOption(filteredSchedules, currentSortOption)
            }
            val durationMs = (System.nanoTime() - startTime) / 1_000_000.0
            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                context,
                "HEAVY_COMPUTATION_SORT_SCHEDULES",
                "알람 일정 백그라운드 정렬 완료 (정렬 방식: ${currentSortOption.label}, 소요 시간: ${String.format("%.3f", durationMs)} ms, 전체 아이템 개수: ${filteredSchedules.size}개)"
            )
            value = sorted
        }
    }
    val sortedSchedules = if (usePrecomputedSnapshot) {
        scheduleListSnapshot!!.sortedSchedules
    } else {
        syncSortedSchedules ?: asyncSortedSchedules
    }

    var selectedReservationTypeFilter by rememberSaveable { mutableStateOf("ALL") } // "ALL", "BELL", "SOUND"
    val baseActiveSchedules = dragWorkingSchedules ?: sortedSchedules
    val activeSchedules = remember(baseActiveSchedules, selectedReservationTypeFilter) {
        when (selectedReservationTypeFilter) {
            "BELL" -> baseActiveSchedules.filter { it.normalizedReservationType() == "BELL" }
            "SOUND" -> baseActiveSchedules.filter { it.normalizedReservationType() == "SOUND" }
            else -> baseActiveSchedules
        }
    }

    // activeSchedules는 이미 selectedFilterGroupId로 1회 필터링되어 있으므로 중복 filter 순회 제거
    val activeGroupIdKey = if (selectedFilterGroupId == null || selectedFilterGroupId == -1L) null else selectedFilterGroupId
    val activeGroupTitle = remember(groupMap, activeGroupIdKey) {
        groupMap[activeGroupIdKey]?.name ?: "미지정"
    }
    val activeScheduleIdSet = remember(activeSchedules) {
        val set = HashSet<Long>(activeSchedules.size * 2)
        for (i in 0 until activeSchedules.size) {
            set.add(activeSchedules[i].id)
        }
        set
    }

    val isWideScreen = configuration.screenWidthDp >= 600
    // 하단 플로팅 네비게이션 바(높이 78.dp + 하단 오프셋 20.dp + ClothLift 에이프런 14.dp = 112.dp)와 절대 겹치지 않도록 보장
    val fabBottomPadding = if (isWideScreen) {
        (configuration.screenHeightDp.dp * 0.04f).coerceAtLeast(24.dp)
    } else {
        (configuration.screenHeightDp.dp * 0.12f).coerceAtLeast(112.dp)
    }
    val fabEndPadding = if (isWideScreen) (configuration.screenHeightDp.dp * 0.04f).coerceAtLeast(16.dp) else 4.dp

    // 아이템 진입 프레임의 로컬 클로저 할당을 줄이기 위해 드래그 재정렬 평가 함수를 화면 스코프로 호이스팅
    fun evaluateAndApplyGroupRowOverlapReorder(
        draggedId: Long,
        desiredSlotRootPos: Offset,
        cardSizePx: IntSize,
        isFinalRelease: Boolean
    ): Int? {
        val visibleInfos = groupRowState.layoutInfo.visibleItemsInfo.filter { it.key is Long }
        if (visibleInfos.isEmpty()) return null

        val dragLeft = desiredSlotRootPos.x - runtimeOffsets.groupRowRootOffset.x - groupRowState.layoutInfo.beforeContentPadding
        val cardW = cardSizePx.width.toFloat().coerceAtLeast(1f)
        val cardH = cardSizePx.height.toFloat().coerceAtLeast(1f)
        val dragRight = dragLeft + cardW
        val dragCenterX = dragLeft + cardW * 0.5f

        var bestTargetId = draggedId
        var maxOverlapW = -1f
        var currentSlotOverlapW = 0f

        for (info in visibleInfos) {
            val id = info.key as Long
            val sLeft = info.offset.toFloat()
            val sRight = sLeft + info.size.toFloat()
            val overlapW = (kotlin.math.min(dragRight, sRight) - kotlin.math.max(dragLeft, sLeft)).coerceAtLeast(0f)
            if (id == draggedId) {
                currentSlotOverlapW = overlapW
            }
            if (overlapW > maxOverlapW) {
                maxOverlapW = overlapW
                bestTargetId = id
            }
        }

        if (maxOverlapW <= 0f) {
            var minDist = Float.MAX_VALUE
            for (info in visibleInfos) {
                val id = info.key as Long
                val cx = info.offset + info.size * 0.5f
                val dist = kotlin.math.abs(dragCenterX - cx)
                if (dist < minDist) {
                    minDist = dist
                    bestTargetId = id
                }
            }
        }

        val shouldSwap = if (bestTargetId == draggedId) {
            false
        } else if (isFinalRelease) {
            maxOverlapW >= currentSlotOverlapW
        } else {
            maxOverlapW > currentSlotOverlapW + cardW * 0.025f && maxOverlapW >= cardW * 0.12f
        }

        val oldOffsetsMap = visibleInfos.associate { (it.key as Long) to it.offset }

        if (shouldSwap) {
            val currentList = (dragWorkingGroups ?: groups).toMutableList()
            val fromIdx = currentList.indexOfFirst { it.id == draggedId }
            val toIdx = currentList.indexOfFirst { it.id == bestTargetId }
            if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                val visibleOrderedSlots = currentList.mapNotNull { oldOffsetsMap[it.id] }
                val moved = currentList.removeAt(fromIdx)
                currentList.add(toIdx, moved)

                val visibleAfter = currentList.filter { oldOffsetsMap.containsKey(it.id) }
                var newDraggedSlotX: Int? = null

                for (rank in visibleAfter.indices) {
                    val gId = visibleAfter[rank].id
                    val newSlotX = visibleOrderedSlots.getOrNull(rank) ?: continue
                    val oldSlotX = oldOffsetsMap[gId] ?: continue
                    if (gId == draggedId) {
                        newDraggedSlotX = newSlotX
                    } else if (newSlotX != oldSlotX) {
                        groupPhysicsManager.dispatch(
                            ViscoelasticCommand.TriggerSlotShift(
                                bodyId = gId + 10_000_000L,
                                fromSlotDeltaPxX = (oldSlotX - newSlotX).toFloat(),
                                fromSlotDeltaPxY = 0f,
                                cardWidthPx = cardW,
                                cardHeightPx = cardH,
                                profile = ViscoelasticProfilePresets.CARD_SLOT_SWAP,
                                context = context,
                                cardTag = "GroupRow(id=$gId)"
                            )
                        )
                    }
                }

                dragWorkingGroups = currentList
                com.example.alarm.PlaybackLogger.logEventIfEnabled(
                    context,
                    "GROUP_ROW_REORDER_SWAP",
                    "사운드 탭 상단 그룹 카드 드래그 스왑 (그룹 ID=$draggedId: $fromIdx -> $toIdx)"
                )
                return newDraggedSlotX ?: oldOffsetsMap[bestTargetId]
            }
        }

        return oldOffsetsMap[draggedId]
    }

    fun evaluateAndApplyMaxOverlapReorder(
        targetGroupId: Long?,
        draggedId: Long,
        desiredSlotRootPos: Offset,
        cardSizePx: IntSize,
        isFinalRelease: Boolean
    ): Offset? {
        val dragLeft = desiredSlotRootPos.x
        val dragTop = desiredSlotRootPos.y
        val cardW = cardSizePx.width.toFloat().coerceAtLeast(1f)
        val cardH = cardSizePx.height.toFloat().coerceAtLeast(1f)
        val dragRight = dragLeft + cardW
        val dragBottom = dragTop + cardH
        val dragCenterX = dragLeft + cardW * 0.5f
        val dragCenterY = dragTop + cardH * 0.5f

        val currentList = (dragWorkingSchedules ?: sortedSchedules).toMutableList()
        val sameGroupIds = currentList.filter { it.groupId == targetGroupId }.map { it.id }.toSet()
        val candidateRects = scheduleCoordsMap.liveBounds().entries.filter { it.key in sameGroupIds }
        if (candidateRects.isEmpty()) return null

        var bestTargetId: Long = draggedId
        var maxOverlapArea = -1f
        var currentSlotOverlapArea = 0f

        for ((id, rect) in candidateRects) {
            val overlapW = (kotlin.math.min(dragRight, rect.right) - kotlin.math.max(dragLeft, rect.left)).coerceAtLeast(0f)
            val overlapH = (kotlin.math.min(dragBottom, rect.bottom) - kotlin.math.max(dragTop, rect.top)).coerceAtLeast(0f)
            val area = overlapW * overlapH

            if (id == draggedId) {
                currentSlotOverlapArea = area
            }
            if (area > maxOverlapArea) {
                maxOverlapArea = area
                bestTargetId = id
            }
        }

        if (maxOverlapArea <= 0f) {
            var minDistSq = Float.MAX_VALUE
            for ((id, rect) in candidateRects) {
                val cx = rect.left + rect.width * 0.5f
                val cy = rect.top + rect.height * 0.5f
                val dx = dragCenterX - cx
                val dy = dragCenterY - cy
                val d2 = dx * dx + dy * dy
                if (d2 < minDistSq) {
                    minDistSq = d2
                    bestTargetId = id
                }
            }
        }

        val shouldSwap = if (bestTargetId == draggedId) {
            false
        } else if (isFinalRelease) {
            maxOverlapArea >= currentSlotOverlapArea
        } else {
            val cardArea = cardW * cardH
            maxOverlapArea > currentSlotOverlapArea + cardArea * 0.025f &&
                maxOverlapArea >= cardArea * 0.12f
        }

        val oldOffsetsMap = candidateRects.associate { it.key to Offset(it.value.left, it.value.top) }

        if (shouldSwap) {
            val fromIdx = currentList.indexOfFirst { it.id == draggedId }
            val toIdx = currentList.indexOfFirst { it.id == bestTargetId }
            if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                val visibleOrderedSlots = currentList.mapNotNull { oldOffsetsMap[it.id] }
                val moved = currentList.removeAt(fromIdx)
                currentList.add(toIdx, moved)

                val visibleCardsAfter = currentList.filter { oldOffsetsMap.containsKey(it.id) }
                var newDraggedSlotOffset: Offset? = null

                for (rank in visibleCardsAfter.indices) {
                    val cId = visibleCardsAfter[rank].id
                    val newSlot = visibleOrderedSlots.getOrNull(rank) ?: continue
                    val oldSlot = oldOffsetsMap[cId] ?: continue
                    if (cId == draggedId) {
                        newDraggedSlotOffset = newSlot
                    } else if (newSlot != oldSlot) {
                        viscoelasticPhysicsManager.dispatch(
                            ViscoelasticCommand.TriggerSlotShift(
                                bodyId = cId,
                                fromSlotDeltaPxX = oldSlot.x - newSlot.x,
                                fromSlotDeltaPxY = oldSlot.y - newSlot.y,
                                cardWidthPx = cardW,
                                cardHeightPx = cardH,
                                profile = ViscoelasticProfilePresets.CARD_SLOT_SWAP,
                                context = context,
                                cardTag = "Schedule(id=$cId)"
                            )
                        )
                    }
                }

                setGroupSortOption(ScheduleSortOption.CUSTOM, targetGroupId)
                dragWorkingSchedules = currentList
                com.example.alarm.PlaybackLogger.logEventIfEnabled(
                    context,
                    "DRAG_REORDER_SLOT_SWAP",
                    "알람 카드 슬롯 스왑 (그룹=${targetGroupId ?: "미지정"}, 카드 ID=$draggedId: $fromIdx -> $toIdx)"
                )
                return newDraggedSlotOffset ?: oldOffsetsMap[bestTargetId]
            }
        }

        return oldOffsetsMap[draggedId]
    }

    val isDarkClothFab = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Box(modifier = modifier) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            floatingActionButton = {
                val isDarkCloth = isDarkClothFab
                val fabBg = if (isDarkCloth) Color(0xE61C1E24) else Color(0xF6FFFFFF)
                val fabActiveBg = if (isDarkCloth) Color(0xF2272A32) else Color(0xFAF2F2F2)
                val fabBorder = if (isDarkCloth) Color(0x36FFFFFF) else Color(0x1E000000)
                val fabIconTint = MaterialTheme.colorScheme.onSurface
                val speedDialPillBg = if (isDarkCloth) Color(0xEE181A20) else Color(0xF6FFFFFF)
                val speedDialPillBorder = if (isDarkCloth) Color(0x2EFFFFFF) else Color(0x1A000000)
                val speedDialTextTint = MaterialTheme.colorScheme.onSurface

                // 고정 FAB / SpeedDial 영역을 독립 하드웨어 그래픽 레이어로 분리하여 스크롤 목록 재합성 영향 차단
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = fabBottomPadding, end = fabEndPadding)
                        .graphicsLayer {
                            clip = false
                            compositingStrategy = CompositingStrategy.Auto
                        },
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ViscoelasticAnimatedVisibility(
                        visible = isSpeedDialExpanded,
                        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
                        initialScale = 0.84f,
                        slideFactorY = 0.15f,
                        label = "speedDialViscoelasticVisibility"
                    ) {
                        if (!isSelectionMode) {
                            // 🌟 일반 모드 SpeedDial (사운드 탭 카드와 통일된 중립 다크/크림 패브릭 알약 버튼)
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // 1. 예약 추가
                                Surface(
                                    onClick = {
                                        isSpeedDialExpanded = false
                                        onClickAddSchedule()
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    color = speedDialPillBg,
                                    border = BorderStroke(1.dp, speedDialPillBorder),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AlarmAdd,
                                            contentDescription = tr("예약 추가", "Add Schedule"),
                                            tint = speedDialTextTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = tr("예약 추가", "Add Schedule"),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = speedDialTextTint
                                        )
                                    }
                                }

                                // 2. 새 그룹 추가
                                Surface(
                                    onClick = {
                                        isSpeedDialExpanded = false
                                        onClickAddGroup()
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    color = speedDialPillBg,
                                    border = BorderStroke(1.dp, speedDialPillBorder),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = tr("새 그룹 추가", "Add Group"),
                                            tint = speedDialTextTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = tr("새 그룹 추가", "Add Group"),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = speedDialTextTint
                                        )
                                    }
                                }
                            }
                        } else {
                            // 📌 다중 선택/편집 모드 시 정돈된 단일 일괄 작업 카드 패널 (컴팩트 & 알약형 디자인)
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                shadowElevation = 8.dp,
                                modifier = Modifier.widthIn(min = 230.dp, max = 255.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Segmented Header Tab (예약 작업 vs 그룹 작업) - Pill Shape
                                    val isAlarmTab = selectedSelectionModeFabCategory != "GROUP"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                            .padding(3.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        Surface(
                                            onClick = { selectedSelectionModeFabCategory = "ALARM" },
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (isAlarmTab) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = tr("예약 (${selectedScheduleIds.size})", "Schedules (${selectedScheduleIds.size})"),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isAlarmTab) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = { selectedSelectionModeFabCategory = "GROUP" },
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (!isAlarmTab) MaterialTheme.colorScheme.secondary else Color.Transparent,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = tr("그룹 (${selectedGroupIds.size})", "Groups (${selectedGroupIds.size})"),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (!isAlarmTab) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    if (isAlarmTab) {
                                        // ⏰ 예약 일괄 액션들
                                        SelectionMenuActionButton(
                                            icon = Icons.Default.EditNote,
                                            label = tr("선택 예약 일괄 수정", "Bulk Edit Selected"),
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    if (selectedScheduleIds.isNotEmpty()) {
                                                        targetSchedulesForBulkEdit = selectedScheduleIds
                                                        showBulkEditDialog = true
                                                    } else {
                                                        Toast.makeText(context, context.tr("수정할 예약을 선택해주세요.", "Select schedules to edit."), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.DriveFileMove,
                                            label = tr("그룹으로 이동", "Move to Group"),
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    if (selectedScheduleIds.isNotEmpty()) {
                                                        targetSchedulesToMove = selectedScheduleIds
                                                        showMoveGroupSheet = true
                                                    } else {
                                                        Toast.makeText(context, context.tr("이동할 예약을 선택해주세요.", "Select schedules to move."), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.ContentCopy,
                                            label = tr("그룹으로 복사", "Copy to Group"),
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    if (selectedScheduleIds.isNotEmpty()) {
                                                        targetSchedulesToCopy = selectedScheduleIds
                                                        showCopyGroupSheet = true
                                                    } else {
                                                        Toast.makeText(context, context.tr("복사할 예약을 선택해주세요.", "Select schedules to copy."), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.Snooze,
                                            label = tr("선택 예약 일괄 미루기", "Delay Selected"),
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    if (selectedScheduleIds.isNotEmpty()) {
                                                        showDelaySchedulesDialog = true
                                                    } else {
                                                        Toast.makeText(context, context.tr("미룰 예약을 선택해주세요.", "Select schedules to delay."), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )

                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 2.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.Delete,
                                            label = tr("선택 예약 삭제", "Delete Selected"),
                                            isDestructive = true,
                                            onClick = {
                                                if (selectedScheduleIds.isNotEmpty()) {
                                                    onBatchDeleteSchedules(selectedScheduleIds)
                                                    selectedScheduleIds = emptySet()
                                                    if (selectedGroupIds.isEmpty()) onSelectionModeChange(false)
                                                } else {
                                                    Toast.makeText(context, context.tr("삭제할 예약을 선택해주세요.", "Select schedules to delete."), Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    } else {
                                        // 📁 그룹 일괄 액션들
                                        SelectionMenuActionButton(
                                            icon = Icons.Default.Add,
                                            label = tr("새 그룹 추가", "Add Group"),
                                            onClick = {
                                                onClickAddGroup()
                                            }
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.SwapVert,
                                            label = tr("그룹 순서 변경", "Reorder Groups"),
                                            onClick = {
                                                showReorderGroupsDialog = true
                                            }
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.AccessTime,
                                            label = tr("그룹 예약 시간 시프트", "Shift Group Times"),
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    val currentFilterGroup = groups.find { it.id == selectedFilterGroupId }
                                                    if (currentFilterGroup != null) {
                                                        groupPendingShiftAlarms = currentFilterGroup
                                                    } else if (groups.isNotEmpty()) {
                                                        groupPendingShiftAlarms = groups.first()
                                                    } else {
                                                        Toast.makeText(context, context.tr("편집할 그룹이 없습니다.", "No group to edit."), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )

                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 2.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )

                                        SelectionMenuActionButton(
                                            icon = Icons.Default.Delete,
                                            label = tr("선택 그룹 삭제", "Delete Selected Groups"),
                                            isDestructive = true,
                                            onClick = {
                                                if (selectedGroupIds.isNotEmpty()) {
                                                    selectedGroupIds.forEach { gId ->
                                                        val g = groups.find { it.id == gId }
                                                        if (g != null) onDeleteGroupOnly(g)
                                                    }
                                                    selectedGroupIds = emptySet()
                                                    if (selectedScheduleIds.isEmpty()) onSelectionModeChange(false)
                                                } else {
                                                    Toast.makeText(context, context.tr("삭제할 그룹을 선택해주세요.", "Select groups to delete."), Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Main Toggle FAB (사운드 탭 카드와 통일된 ClothLift 원형 버튼 디자인, 테두리 없음)
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clothLiftElement(
                                id = "sound_tab_main_fab",
                                shape = ClothLiftShape.Circle,
                                lift = if (isSpeedDialExpanded) 1.20f else 1.08f,
                                isExpandedDrag = isSpeedDialExpanded,
                                clipOutInterior = true
                            )
                            .clip(CircleShape)
                            .background(if (isSpeedDialExpanded) fabActiveBg else fabBg)
                            .clickable {
                                val newExpanded = !isSpeedDialExpanded
                                isSpeedDialExpanded = newExpanded
                                if (isSelectionMode) {
                                    isSpeedDialExpandedPref = newExpanded
                                    sharedPrefs.edit().putBoolean("speed_dial_expanded", newExpanded).apply()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSpeedDialExpanded) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = if (isSpeedDialExpanded) tr("닫기", "Close") else tr("추가", "Add"),
                            tint = fabIconTint,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            },
            containerColor = Color.Transparent
        ) { innerPadding ->
            // PHASE 3: 실제 카드 크기 기반 대표 ClothLift 음영 레이어(그룹/알람 × 활성 1.0 / 비활성 0.45) 선제 워밍업
            // 드래그 재정렬 중에는 사이드바나 창 크기 변경이 발생해도 드래그 대상의 슬롯 좌표가 어긋나지 않도록 열 수를 고정합니다.
            var lockedDragColumns by remember { mutableIntStateOf(renderProfile.columns) }
            val isScheduleDragActive = holdingStage1ScheduleId != null || draggingScheduleId != null
            if (!isScheduleDragActive && lockedDragColumns != renderProfile.columns) {
                lockedDragColumns = renderProfile.columns
            }
            val effectiveColumns = if (isTabletMode) {
                if (isScheduleDragActive) lockedDragColumns else renderProfile.columns
            } else {
                1
            }
            val groupCardWidth = if (screenWidth > 600) 220.dp else 160.dp

            var measuredScheduleHeightPx by remember { mutableIntStateOf(0) }

            // 태블릿에서 사이드바 확장/축소 또는 화면 회전으로 인해 열 수(effectiveColumns)가 변경될 때
            // 사용자가 보고 있던 첫 번째 카드(선형 인덱스 또는 안정적인 카드 ID)와 스크롤 오프셋을 보존합니다.
            val headerItemCountBeforeRows = if (groups.isNotEmpty()) 4 else 3
            var anchorCardLinearIndex by rememberSaveable { mutableIntStateOf(0) }
            var anchorScrollOffsetPx by rememberSaveable { mutableIntStateOf(0) }
            var lastAppliedColumns by rememberSaveable { mutableIntStateOf(effectiveColumns) }

            LaunchedEffect(listState, effectiveColumns, headerItemCountBeforeRows) {
                snapshotFlow {
                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }.collect { (firstIdx, offsetPx) ->
                    if (firstIdx >= headerItemCountBeforeRows) {
                        val rowIdx = firstIdx - headerItemCountBeforeRows
                        anchorCardLinearIndex = rowIdx * effectiveColumns
                        anchorScrollOffsetPx = offsetPx
                    } else {
                        anchorCardLinearIndex = 0
                        anchorScrollOffsetPx = offsetPx
                    }
                }
            }

            LaunchedEffect(effectiveColumns) {
                val prevCols = lastAppliedColumns
                if (prevCols != effectiveColumns) {
                    lastAppliedColumns = effectiveColumns
                    if (isTabletMode) {
                        val curFirstIdx = listState.firstVisibleItemIndex
                        if (curFirstIdx >= headerItemCountBeforeRows && anchorCardLinearIndex > 0) {
                            val targetLazyIdx = TabletRenderProfileResolver.computeRestoredLazyRowIndex(
                                headerItemCount = headerItemCountBeforeRows,
                                anchorItemLinearIndex = anchorCardLinearIndex,
                                newColumns = effectiveColumns
                            )
                            listState.scrollToItem(targetLazyIdx, anchorScrollOffsetPx)
                        }
                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                            context,
                            "TABLET_RENDER_PROFILE_UPDATED",
                            "태블릿 콘텐츠 폭 변경에 따른 열 수 재계산 및 스크롤 앵커 보존 (가용폭=${effectiveContentWidthDp}dp, 열 수=${prevCols}->${effectiveColumns}, 기준카드순번=$anchorCardLinearIndex, 프리페치=${renderProfile.aheadDp}/${renderProfile.behindDp}dp)"
                        )
                    }
                }
            }

            val hasSelectedGroup = (selectedFilterGroupId != null && selectedFilterGroupId != -1L) ||
                (isSelectionMode && selectedGroupIds.isNotEmpty())

            val clothPrewarmSpecs = remember(
                listContainerWidthPx,
                measuredScheduleHeightPx,
                groupCardWidth,
                gridHorizontalPadding,
                gridCardSpacing,
                effectiveColumns,
                screenDensity.density,
                hasSelectedGroup,
                isSelectionMode,
                isScheduleDragActive
            ) {
                val groupInnerPx = with(screenDensity) { (groupCardWidth - 4.dp).toPx() }
                val specs = ArrayList<ClothPrewarmSpec>(8)
                val fabPx = with(screenDensity) { 58.dp.toPx() }
                specs.add(ClothPrewarmSpec(fabPx, fabPx, ClothLiftShape.Circle, 1.08f, "sound_fab_idle"))
                if (groupInnerPx > 2f) {
                    specs.add(ClothPrewarmSpec(groupInnerPx, groupInnerPx, ClothLiftShape.RoundedRect(32.dp), 1.0f, "group_on"))
                    specs.add(ClothPrewarmSpec(groupInnerPx, groupInnerPx, ClothLiftShape.RoundedRect(32.dp), 0.45f, "group_off"))
                    // 선택된 그룹이 있을 때만 선택 리프트(1.14f) 1장을 유휴 시간 선제 베이크해 CACHE_MISS 제거
                    if (hasSelectedGroup) {
                        specs.add(ClothPrewarmSpec(groupInnerPx, groupInnerPx, ClothLiftShape.RoundedRect(32.dp), 1.14f, "group_selected"))
                    }
                }
                if (listContainerWidthPx > 0) {
                    val hPadPx = with(screenDensity) { gridHorizontalPadding.toPx() }
                    val gapPx = with(screenDensity) { gridCardSpacing.toPx() }
                    val availW = (listContainerWidthPx.toFloat() - hPadPx * 2f - gapPx * (effectiveColumns - 1)).coerceAtLeast(2f)
                    val scheduleW = availW / effectiveColumns.toFloat()
                    val scheduleH = if (measuredScheduleHeightPx > 0) {
                        measuredScheduleHeightPx.toFloat()
                    } else {
                        with(screenDensity) { 124.dp.toPx() }
                    }
                    specs.add(ClothPrewarmSpec(scheduleW, scheduleH, ClothLiftShape.RoundedRect(36.dp), 1.0f, "schedule_on"))
                    specs.add(ClothPrewarmSpec(scheduleW, scheduleH, ClothLiftShape.RoundedRect(36.dp), 0.45f, "schedule_off"))
                    if (isSelectionMode) {
                        specs.add(ClothPrewarmSpec(scheduleW, scheduleH, ClothLiftShape.RoundedRect(36.dp), 1.14f, "schedule_selected"))
                    }
                    if (isScheduleDragActive) {
                        specs.add(ClothPrewarmSpec(scheduleW, scheduleH, ClothLiftShape.RoundedRect(36.dp), 1.22f, "schedule_drag"))
                    }
                }
                specs
            }

            // P7: preferredFrameRate(FrameRateCategory.High)는 당장 제거하지 않고 실측(FIRST_SCROLL_JANK) 비교 기준 유지
            val listFrameRateCategory = FrameRateCategory.High

            ClothLiftSurface(
                ambientEnabled = ambientEnabled,
                isScrollingProvider = { listState.isScrollInProgress || groupRowState.isScrollInProgress },
                prewarmSpecs = clothPrewarmSpecs,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .semantics { testTagsAsResourceId = true }
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxSize()
                        .widthIn(max = if (isWideScreen) 1200.dp else 680.dp)
                ) {
                    // Draw 페이즈(graphicsLayer)에서만 alpha를 읽어 다중 선택 전환 시 전체 그리드 리컴포지션 차단
                    val topHeaderAlphaState = rememberViscoelasticFloatAsState(
                        targetValue = if (isSelectionMode) 0f else 1f,
                        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
                        visibilityThreshold = 0.002f,
                        label = "topHeaderAlphaViscoelastic"
                    )

                    // 1. 고정 상단 안전 영역 (검색 바 / 다중 선택 툴바 영역을 스크롤 컨테이너 외부에 엄격 분리)
                    //    -> 스크롤 중 목록 전체가 상단 고정 UI 뒤로 밀려 올라가거나 위로 튀는 현상을 원천 방지
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                clip = false
                                compositingStrategy = CompositingStrategy.Auto
                            }
                    ) {
                        com.example.ui.components.TopSafeZoneSpacer()
                    }

                    // 2. 독립 Vulkan 하드웨어 그래픽 레이어로 격리된 LazyColumn 알람 목록 컨테이너
                    //    clip = false 로 설정하여 알람/그룹 카드의 좌우 및 상하 ClothLift 22.dp 그림자 에이프런이 잘리지 않도록 보장
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = true,
                        overscrollEffect = null,
                        modifier = Modifier
                                .testTag("sound_schedules_list")
                                .weight(1f)
                                .fillMaxWidth()
                                .preferredFrameRate(listFrameRateCategory)
                                .graphicsLayer {
                                    clip = false
                                    compositingStrategy = CompositingStrategy.Auto
                                }
                                .onGloballyPositioned { coords ->
                                    runtimeOffsets.gridRootOffset = coords.positionInRoot()
                                    val size = coords.size
                                    if (size.width > 0 && listContainerWidthPx != size.width) {
                                        listContainerWidthPx = size.width
                                    }
                                },
                            verticalArrangement = Arrangement.spacedBy(gridCardSpacing),
                            contentPadding = PaddingValues(
                                start = gridHorizontalPadding,
                                end = gridHorizontalPadding,
                                top = 8.dp,
                                bottom = com.example.ui.components.AppDesignDimensions.BottomNavContentPadding
                            )
                        ) {
                            // Top Header (Title + Pencil + Next Alarm):
                            // 다중 선택 모드 진입 시 숨기되 레이아웃 위치·높이는 전혀 변하지 않도록 고정하여 화면 점프 원천 방지
                            item(key = "header_top_fixed", contentType = "header_top") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = topHeaderAlphaState.value
                                            clip = false
                                            compositingStrategy = CompositingStrategy.Auto
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = tr("예약", "Schedules"),
                                            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(
                                            onClick = {
                                                if (!isSelectionMode) {
                                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(context, "UI_INTERACTION_MULTI_SELECT", "다중 선택 모드 진입 (상단 편집 아이콘)")
                                                        onSelectionModeChange(true)
                                                    }
                                                }
                                            },
                                            enabled = !isSelectionMode
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = tr("편집", "Edit"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(24.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = nextAlarmText.ifEmpty { " " },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = if (nextAlarmText.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            // P0-3: 첫 프레임에서는 기본 화면 골격과 경량 스켈레톤을 즉시 표시하고,
                            // 그룹 데이터가 먼저 도착하면 SQL 집계 요약으로 그룹 영역을 우선 노출한 뒤 알람 목록을 단계 표시합니다.
                            if (!isGroupsReady) {
                                item(key = "initial_skeleton_loader", contentType = "skeleton_loader") {
                                    SoundTabSkeletonPlaceholder(screenWidth = screenWidth)
                                }
                            } else {
                            // Top Group Cards Row (Full Width)
                    if (groups.isNotEmpty()) {
                        item(key = "groups_row", contentType = "groups_row") {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = tr("그룹 목록", "Groups"),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val headerPillBg = if (isDarkClothFab) Color(0x16FFFFFF) else Color(0x0A000000)
                                    val headerPillBorder = if (isDarkClothFab) Color(0x26FFFFFF) else Color(0x14000000)

                                    // 특정 그룹 선택 시 해당 그룹 내 알람 일괄 수정 버튼 (테두리 제거)
                                    if (selectedFilterGroupId != null && selectedFilterGroupId != -1L) {
                                        val filterGroupSchedules = schedulesByGroup[selectedFilterGroupId] ?: emptyList()
                                        if (filterGroupSchedules.isNotEmpty()) {
                                            Surface(
                                                onClick = {
                                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                        targetSchedulesForBulkEdit = filterGroupSchedules.map { it.id }.toSet()
                                                        showBulkEditDialog = true
                                                    }
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                                color = headerPillBg,
                                                border = null,
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.EditNote,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = tr("그룹 예약 일괄 수정", "Bulk Edit Group"),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // 그룹 순서 변경 버튼 (테두리 제거)
                                    Surface(
                                        onClick = { showReorderGroupsDialog = true },
                                        shape = RoundedCornerShape(16.dp),
                                        color = headerPillBg,
                                        border = null,
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SwapVert,
                                                contentDescription = tr("그룹 순서 변경", "Reorder Groups"),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = tr("그룹 순서 변경", "Reorder"),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            val groupRowSpacing = when {
                                screenWidth >= 850 -> 20.dp
                                screenWidth >= 600 -> 18.dp
                                else -> 16.dp
                            }
                            val rowDensity = LocalDensity.current
                            val extraHorizBleedDp = 12.dp
                            val rowBleedPx = with(rowDensity) { (gridHorizontalPadding + extraHorizBleedDp).roundToPx() }
                            val topTrimPx = with(rowDensity) { 14.dp.roundToPx() }
                            val bottomTrimPx = with(rowDensity) { 6.dp.roundToPx() }
                            LazyRow(
                                state = groupRowState,
                                userScrollEnabled = true,
                                modifier = Modifier
                                    .testTag("sound_groups_row")
                                    .fillMaxWidth()
                                    .preferredFrameRate(listFrameRateCategory)
                                    .graphicsLayer {
                                        clip = false
                                        compositingStrategy = CompositingStrategy.Auto
                                    }
                                    .layout { measurable, constraints ->
                                        val expandedMaxW = if (constraints.hasBoundedWidth) {
                                            constraints.maxWidth + rowBleedPx * 2
                                        } else {
                                            constraints.maxWidth
                                        }
                                        val placeable = measurable.measure(
                                            constraints.copy(
                                                minWidth = expandedMaxW,
                                                maxWidth = expandedMaxW
                                            )
                                        )
                                        val trimmedHeight = (placeable.height - topTrimPx - bottomTrimPx).coerceAtLeast(0)
                                        layout(constraints.maxWidth, trimmedHeight) {
                                            placeable.placeRelative(-rowBleedPx, -topTrimPx)
                                        }
                                    }
                                    .onGloballyPositioned { coords ->
                                        runtimeOffsets.groupRowRootOffset = coords.positionInRoot()
                                    },
                                horizontalArrangement = Arrangement.spacedBy(groupRowSpacing),
                                contentPadding = PaddingValues(
                                    start = gridHorizontalPadding + extraHorizBleedDp,
                                    end = gridHorizontalPadding + extraHorizBleedDp,
                                    // LazyRow 내부 clipScrollableContainer가 그룹 카드 상하단 ClothLift 광원을 절대 자르지 않도록 충분한 헤드룸 확보
                                    top = 24.dp,
                                    bottom = 18.dp
                                )
                            ) {
                                items(activeGroups, key = { it.id }, contentType = { "group_card" }) { group ->
                                    val groupSummary = groupSummaryMap[group.id]
                                    val groupSchedules = schedulesByGroup[group.id] ?: emptyList()
                                    val totalCount = groupSummary?.totalCount ?: groupSchedules.size
                                    val enabledCount = groupSummary?.enabledCount ?: 0
                                    val isFilterSelected = selectedFilterGroupId == group.id
                                    val isGroupMultiSelected = selectedGroupIds.contains(group.id)
                                    val groupBodyId = group.id + 10_000_000L

                                    SideEffect {
                                        val cKey = "group_${group.id}"
                                        if (seenCommittedKeys.add(cKey) && !seenVisibleKeys.contains(cKey)) {
                                            ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_COMPOSITION_COMMITTED)
                                            com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                                context,
                                                "CARD_COMPOSITION_COMMITTED",
                                                "그룹 카드 Composition 커밋 완료 (key=$cKey, Layout/Draw 이전)"
                                            )
                                        }
                                    }

                                    GroupCard(
                                        group = group,
                                        totalSchedulesCount = totalCount,
                                        enabledSchedulesCount = enabledCount,
                                        groupSchedules = groupSchedules,
                                        summary = groupSummary,
                                        cardWidth = groupCardWidth,
                                        onToggleGroup = onToggleGroup,
                                        onClickGroup = {
                                            if (isSelectionMode) {
                                                val newGroupSet = selectedGroupIds.toMutableSet()
                                                val newScheduleSet = selectedScheduleIds.toMutableSet()
                                                if (newGroupSet.contains(group.id)) {
                                                    newGroupSet.remove(group.id)
                                                    newScheduleSet.removeAll(groupSchedules.map { s -> s.id }.toSet())
                                                } else {
                                                    newGroupSet.add(group.id)
                                                    newScheduleSet.addAll(groupSchedules.map { s -> s.id })
                                                }
                                                selectedGroupIds = newGroupSet
                                                selectedScheduleIds = newScheduleSet
                                            } else {
                                                if (isFilterSelected) {
                                                    onSelectFilterGroup(null)
                                                } else {
                                                    onSelectFilterGroup(group.id)
                                                }
                                            }
                                        },
                                        onLongClickGroup = { g ->
                                            if (!isSelectionMode) {
                                                com.example.alarm.PlaybackLogger.logEventIfEnabled(context, "UI_INTERACTION_MULTI_SELECT", "다중 선택 모드 진입 (그룹 롱클릭)")
                                            }
                                            onSelectionModeChange(true)
                                            val newGroupSet = selectedGroupIds.toMutableSet()
                                            val newScheduleSet = selectedScheduleIds.toMutableSet()
                                            if (!newGroupSet.contains(g.id)) {
                                                newGroupSet.add(g.id)
                                                newScheduleSet.addAll(groupSchedules.map { s -> s.id })
                                            }
                                            selectedGroupIds = newGroupSet
                                            selectedScheduleIds = newScheduleSet
                                        },
                                        isSelected = isFilterSelected || (isSelectionMode && isGroupMultiSelected),
                                        isSelectionMode = isSelectionMode,
                                        isMultiSelected = isGroupMultiSelected,
                                        isDragging = draggingGroupId == group.id,
                                        physicsBody = null,
                                        physicsManager = groupPhysicsManager,
                                        physicsBodyId = groupBodyId,
                                        onLayoutCoordinates = { coords ->
                                            groupCoordsMap.register(group.id, coords)
                                            val lKey = "group_${group.id}"
                                            if (seenFirstLayoutKeys.add(lKey)) {
                                                ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_FIRST_LAYOUT)
                                                com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                                    context,
                                                    "CARD_FIRST_LAYOUT",
                                                    "그룹 카드 최초 Layout 배치 완료 (key=$lKey, size=${coords.size.width}x${coords.size.height})"
                                                )
                                            }
                                        },
                                        onUnregisterCoordinates = { id, coords ->
                                            groupCoordsMap.unregister(id, coords)
                                        },
                                        onSweepSelectAtRootPos = { rootPos ->
                                            val hitGroupId = groupCoordsMap.liveBounds().entries.firstOrNull { (_, rect) ->
                                                rect.contains(rootPos)
                                            }?.key
                                            if (hitGroupId != null && hitGroupId !in selectedGroupIds) {
                                                val hitSchedules = schedulesByGroup[hitGroupId] ?: emptyList()
                                                selectedGroupIds = selectedGroupIds + hitGroupId
                                                selectedScheduleIds = selectedScheduleIds + hitSchedules.map { it.id }
                                                if (enableHaptic) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                                    context,
                                                    "GROUP_MULTI_SELECT_SWEEP_ITEM_ADDED",
                                                    "연속 다중 선택 스윕으로 그룹 추가 선택 (그룹 ID=$hitGroupId)"
                                                )
                                            }
                                        },
                                        onDragStart2D = { _, _, _ ->
                                            draggingGroupId = group.id
                                            dragWorkingGroups = groups
                                        },
                                        onDrag2D = { desiredSlotRootPos, _, touchRootPos, cardSizePx ->
                                            if (draggingGroupId != group.id) return@GroupCard
                                            val localTouchX = touchRootPos.x - runtimeOffsets.groupRowRootOffset.x
                                            val layoutInfo = groupRowState.layoutInfo
                                            val viewportStart = layoutInfo.viewportStartOffset.toFloat()
                                            val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
                                            val edgeThreshold = 90f
                                            groupAutoScrollDir = when {
                                                localTouchX < viewportStart + edgeThreshold -> -1f
                                                localTouchX > viewportEnd - edgeThreshold -> 1f
                                                else -> 0f
                                            }
                                            evaluateAndApplyGroupRowOverlapReorder(
                                                draggedId = group.id,
                                                desiredSlotRootPos = desiredSlotRootPos,
                                                cardSizePx = cardSizePx,
                                                isFinalRelease = false
                                            )
                                        },
                                        onDragEnd2D = { desiredSlotRootPos, cardSizePx ->
                                            groupAutoScrollDir = 0f
                                            val finalSlotX = evaluateAndApplyGroupRowOverlapReorder(
                                                draggedId = group.id,
                                                desiredSlotRootPos = desiredSlotRootPos,
                                                cardSizePx = cardSizePx,
                                                isFinalRelease = true
                                            )
                                            val gBody = groupPhysicsManager.getOrCreateBody(groupBodyId, context)
                                            val dragLeft = desiredSlotRootPos.x - runtimeOffsets.groupRowRootOffset.x - groupRowState.layoutInfo.beforeContentPadding
                                            val remX = if (finalSlotX != null) dragLeft - finalSlotX.toFloat() else gBody.slotOffsetX
                                            gBody.releaseGrabToTargetSlot(
                                                remainingOffsetPxX = remX,
                                                remainingOffsetPxY = 0f,
                                                cardWidthPx = cardSizePx.width.toFloat(),
                                                cardHeightPx = cardSizePx.height.toFloat(),
                                                context = context,
                                                cardTag = "GroupRow(id=${group.id})"
                                            )
                                            dragWorkingGroups?.let { committedGroups ->
                                                onReorderGroups(committedGroups)
                                            }
                                            dragWorkingGroups = null
                                            draggingGroupId = null
                                        },
                                        onDragCancel2D = {
                                            groupAutoScrollDir = 0f
                                            dragWorkingGroups?.let { committedGroups ->
                                                onReorderGroups(committedGroups)
                                            }
                                            dragWorkingGroups = null
                                            draggingGroupId = null
                                        },
                                        enableHaptic = enableHaptic
                                    )
                                }
                            }
                        }
                    }
                }

                // Reservation Section Header, Borderless Type Filter Button & Sort Option Dropdown
                item(key = "alarm_section_header", contentType = "alarm_section_header") {
                    var isSortMenuExpanded by remember { mutableStateOf(false) }
                    var isTypeFilterMenuExpanded by remember { mutableStateOf(false) }

                    val allCountInGroup = if (targetCategory == "SOUND" && filteredScheduleCount != null && baseActiveSchedules.isEmpty() && !isDataReady) {
                        filteredScheduleCount
                    } else {
                        baseActiveSchedules.size
                    }
                    val bellCountInGroup = remember(baseActiveSchedules) {
                        baseActiveSchedules.count { it.normalizedReservationType() == "BELL" }
                    }
                    val soundCountInGroup = remember(baseActiveSchedules) {
                        baseActiveSchedules.count { it.normalizedReservationType() == "SOUND" }
                    }
                    val badgeCount = when (selectedReservationTypeFilter) {
                        "BELL" -> bellCountInGroup
                        "SOUND" -> soundCountInGroup
                        else -> if (targetCategory == "SOUND" && filteredScheduleCount != null) filteredScheduleCount else allCountInGroup
                    }
                    val badgeButtonText = when (selectedReservationTypeFilter) {
                        "BELL" -> tr("타종 $badgeCount", "Bell $badgeCount")
                        "SOUND" -> tr("사운드 $badgeCount", "Sound $badgeCount")
                        else -> "$badgeCount"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp)
                            .heightIn(min = 40.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val headerPillBg = if (isDarkClothFab) Color(0x16FFFFFF) else Color(0x0A000000)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("예약 목록", "Schedules"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Box {
                                Surface(
                                    onClick = { isTypeFilterMenuExpanded = true },
                                    color = if (selectedReservationTypeFilter == "ALL") {
                                        headerPillBg
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    border = null,
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = badgeButtonText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (selectedReservationTypeFilter == "ALL") {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            }
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = tr("예약 종류 필터", "Filter schedule type"),
                                            tint = if (selectedReservationTypeFilter == "ALL") {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = isTypeFilterMenuExpanded,
                                    onDismissRequest = { isTypeFilterMenuExpanded = false },
                                    shape = RoundedCornerShape(22.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    tonalElevation = 6.dp,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier.widthIn(min = 190.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = tr("예약 표시 구분", "Filter Schedules"),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                        val filterOptions = listOf(
                                            Triple("ALL", tr("전체 예약", "All Schedules"), allCountInGroup),
                                            Triple("BELL", tr("타종 예약", "Bell Schedules"), bellCountInGroup),
                                            Triple("SOUND", tr("사운드 예약", "Sound Schedules"), soundCountInGroup)
                                        )
                                        filterOptions.forEach { (filterKey, filterLabel, countVal) ->
                                            val isSelected = selectedReservationTypeFilter == filterKey
                                            val itemIcon = when (filterKey) {
                                                "BELL" -> Icons.Default.NotificationsActive
                                                "SOUND" -> Icons.Default.MusicNote
                                                else -> Icons.Default.Apps
                                            }
                                            Surface(
                                                onClick = {
                                                    selectedReservationTypeFilter = filterKey
                                                    isTypeFilterMenuExpanded = false
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    Color.Transparent
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = itemIcon,
                                                            contentDescription = null,
                                                            tint = if (isSelected) {
                                                                MaterialTheme.colorScheme.onPrimaryContainer
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            },
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = filterLabel,
                                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                            ),
                                                            color = if (isSelected) {
                                                                MaterialTheme.colorScheme.onPrimaryContainer
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurface
                                                            }
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = tr("${countVal}개", "$countVal"),
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = FontWeight.SemiBold
                                                            ),
                                                            color = if (isSelected) {
                                                                MaterialTheme.colorScheme.onPrimaryContainer
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            }
                                                        )
                                                        if (isSelected) {
                                                            Icon(
                                                                imageVector = Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.size(16.dp)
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

                        // Sort Dropdown Button on Top Right (테두리 제거 및 팝업 UI 개선)
                        Box {
                            Surface(
                                onClick = { isSortMenuExpanded = true },
                                shape = RoundedCornerShape(20.dp),
                                color = headerPillBg,
                                border = null
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sort,
                                        contentDescription = tr("정렬 기준", "Sort by"),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = currentSortOption.localizedLabel(isKo),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = isSortMenuExpanded,
                                onDismissRequest = { isSortMenuExpanded = false },
                                shape = RoundedCornerShape(22.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 6.dp,
                                shadowElevation = 10.dp,
                                modifier = Modifier.widthIn(min = 215.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Sort,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = tr("정렬 기준 선택", "Sort By"),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    ScheduleSortOption.values().forEach { option ->
                                        val isSelected = option == currentSortOption
                                        val optionIcon = when (option) {
                                            ScheduleSortOption.TIME_ASC -> Icons.Default.AccessTime
                                            ScheduleSortOption.TIME_DESC -> Icons.Default.History
                                            ScheduleSortOption.ENABLED_FIRST -> Icons.Default.NotificationsActive
                                            ScheduleSortOption.NAME_ASC -> Icons.Default.SortByAlpha
                                            ScheduleSortOption.NEWEST_FIRST -> Icons.Default.NewReleases
                                            ScheduleSortOption.CUSTOM -> Icons.Default.Tune
                                        }
                                        Surface(
                                            onClick = {
                                                setGroupSortOption(option, selectedFilterGroupId)
                                                isSortMenuExpanded = false
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                Color.Transparent
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = optionIcon,
                                                        contentDescription = null,
                                                        tint = if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = option.localizedLabel(isKo),
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                        ),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                }
                                                if (isSelected) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(16.dp)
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

                // Schedule Cards Items (P1-2: 일반 사운드 탭은 Room Paging 3 단일 경로 사용, 예약 종류 필터 또는 드래그 재정렬 중에는 activeSchedules 반영)
                val usePagingSource = dragWorkingSchedules == null && isPagingPrimary && selectedReservationTypeFilter == "ALL"
                val effectiveItemCount = if (usePagingSource) pagedSchedules!!.itemCount else activeSchedules.size

                if (!isListDataReady) {
                    item(key = "alarm_list_skeleton_loader", contentType = "alarm_skeleton_loader") {
                        SoundTabAlarmSkeletonRows()
                    }
                } else if (effectiveItemCount == 0) {
                    item(key = "empty_msg", contentType = "empty_msg") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp)
                                .onGloballyPositioned { coords ->
                                    if (!isFirstContentPlaced && coords.size.width > 0 && coords.size.height > 0) {
                                        isFirstContentPlaced = true
                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "SOUND_TAB_LAYOUT_RENDER_COMPLETE",
                                            "사운드 탭 실제 빈 목록 안내 화면 배치 완료 (rev=$activeDataRevision, 그룹 ${groups.size}개)"
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val emptyMsg = if (selectedFilterGroupId == null) {
                                tr(
                                    "그룹 미소속 예약이 없습니다.\n그룹 카드를 누르거나 [+] 버튼을 눌러 새 예약을 추가해보세요.",
                                    "No ungrouped schedules.\nTap a group card or [+] to add a new schedule."
                                )
                            } else {
                                tr(
                                    "선택한 그룹에 예약이 없습니다.\n하단 [+] 버튼을 눌러 새 예약을 추가해보세요.",
                                    "No schedules in this group.\nTap [+] below to add a new schedule."
                                )
                            }
                            Text(
                                text = emptyMsg,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    val gId = activeGroupIdKey
                    val gName = activeGroupTitle
                    val group = groupMap[gId]

                    // Group Header
                    item(key = "group_header_${gId ?: -1}", contentType = "group_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 4.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { group?.let { onClickEditGroup(it) } }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = gName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Default.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    val rowCount = (effectiveItemCount + effectiveColumns - 1) / effectiveColumns
                    items(
                        count = rowCount,
                        key = { rowIdx ->
                            val firstIdx = rowIdx * effectiveColumns
                            val firstId = if (usePagingSource) {
                                pagedSchedules!!.peek(firstIdx)?.id ?: -(firstIdx.toLong() + 1L)
                            } else {
                                activeSchedules[firstIdx].id
                            }
                            if (effectiveColumns == 1) "schedule_$firstId" else "schedule_row_${gId ?: -1}_${rowIdx}_$firstId"
                        },
                        contentType = { if (effectiveColumns == 1) "schedule_card" else "schedule_row" }
                    ) { rowIdx ->
                        val startIdx = rowIdx * effectiveColumns
                        val endIdx = minOf(startIdx + effectiveColumns, effectiveItemCount)

                        @Composable
                        fun RenderScheduleSlot(index: Int, slotModifier: Modifier) {
                            val schedule = if (usePagingSource) {
                                pagedSchedules!![index]
                            } else {
                                activeSchedules.getOrNull(index)
                            } ?: run {
                                Spacer(modifier = slotModifier.height(104.dp))
                                return
                            }
                            val isItemSelected = schedule.id in selectedScheduleIds

                            SideEffect {
                                val cKey = "schedule_${schedule.id}"
                                if (seenCommittedKeys.add(cKey) && !seenVisibleKeys.contains(cKey)) {
                                    ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_COMPOSITION_COMMITTED)
                                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                        context,
                                        "CARD_COMPOSITION_COMMITTED",
                                        "알람 카드 Composition 커밋 완료 (key=$cKey, Layout/Draw 이전)"
                                    )
                                }
                            }

                            ScheduleCard(
                                schedule = schedule,
                                groupName = null,
                                onToggle = onToggleSchedule,
                                onClickCard = onClickSchedule,
                                onLongClickCard = { item ->
                                    if (!isSelectionMode) {
                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(context, "UI_INTERACTION_MULTI_SELECT", "다중 선택 모드 진입 (알람 카드 롱클릭)")
                                    }
                                    onSelectionModeChange(true)
                                    val newSet = selectedScheduleIds.toMutableSet()
                                    if (!newSet.contains(item.id)) {
                                        newSet.add(item.id)
                                    }
                                    selectedScheduleIds = newSet
                                    if (item.groupId != null) {
                                        val groupSchedules = schedulesByGroup[item.groupId] ?: emptyList()
                                        if (groupSchedules.isNotEmpty() && groupSchedules.all { it.id in newSet }) {
                                            val newGroupSet = selectedGroupIds.toMutableSet()
                                            newGroupSet.add(item.groupId)
                                            selectedGroupIds = newGroupSet
                                        }
                                    }
                                },
                                isSelectionMode = isSelectionMode,
                                isSelected = isItemSelected,
                                onSelectToggle = { item ->
                                    val newSet = selectedScheduleIds.toMutableSet()
                                    val isRemoving = newSet.contains(item.id)
                                    if (isRemoving) newSet.remove(item.id) else newSet.add(item.id)
                                    selectedScheduleIds = newSet

                                    if (item.groupId != null) {
                                        val newGroupSet = selectedGroupIds.toMutableSet()
                                        if (isRemoving) {
                                            newGroupSet.remove(item.groupId)
                                        } else {
                                            val groupSchedules = schedulesByGroup[item.groupId] ?: emptyList()
                                            if (groupSchedules.isNotEmpty() && groupSchedules.all { it.id in newSet }) {
                                                newGroupSet.add(item.groupId)
                                            }
                                        }
                                        selectedGroupIds = newGroupSet
                                    }
                                },
                                isDragging = draggingScheduleId == schedule.id,
                                physicsBody = null,
                                physicsManager = viscoelasticPhysicsManager,
                                physicsBodyId = schedule.id,
                                onHoldStage1Start = {
                                    holdingStage1ScheduleId = schedule.id
                                },
                                onHoldStage1Release = {
                                    if (holdingStage1ScheduleId == schedule.id) {
                                        holdingStage1ScheduleId = null
                                    }
                                    autoScrollDirection = 0f
                                },
                                onLayoutCoordinates = { coords ->
                                    scheduleCoordsMap.register(schedule.id, coords)
                                    val lKey = "schedule_${schedule.id}"
                                    if (seenFirstLayoutKeys.add(lKey)) {
                                        ScrollPerfTrace.instant(PerfettoTraceCategories.CARD_FIRST_LAYOUT)
                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "CARD_FIRST_LAYOUT",
                                            "알람 카드 최초 Layout 배치 완료 (key=$lKey, size=${coords.size.width}x${coords.size.height})"
                                        )
                                    }
                                    if (index == 0 && !isFirstContentPlaced && isListDataReady && coords.size.width > 0 && coords.size.height > 0) {
                                        isFirstContentPlaced = true
                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "SOUND_TAB_LAYOUT_RENDER_COMPLETE",
                                            "사운드 탭 첫 실제 알람 카드 배치 완료 (rev=$activeDataRevision, cardId=${schedule.id}, size=${coords.size.width}x${coords.size.height} px, 열 수=$effectiveColumns)"
                                        )
                                    }
                                },
                                onUnregisterCoordinates = { id, coords ->
                                    scheduleCoordsMap.unregister(id, coords)
                                },
                                onMeasuredCardHeightPx = { h ->
                                    if (h > 0 && measuredScheduleHeightPx == 0) {
                                        measuredScheduleHeightPx = h
                                    }
                                },
                                onSweepSelectAtRootPos = { rootPos ->
                                    val localTouchY = rootPos.y - runtimeOffsets.gridRootOffset.y
                                    val layoutInfo = listState.layoutInfo
                                    val viewportTop = layoutInfo.viewportStartOffset.toFloat()
                                    val viewportBottom = layoutInfo.viewportEndOffset.toFloat()
                                    val edgeThreshold = 100f
                                    autoScrollDirection = when {
                                        localTouchY < viewportTop + edgeThreshold -> -0.7f
                                        localTouchY > viewportBottom - edgeThreshold -> 0.7f
                                        else -> 0f
                                    }

                                    val hitId = scheduleCoordsMap.liveBounds().entries.firstOrNull { (id, rect) ->
                                        rect.contains(rootPos) && (activeScheduleIdSet.isEmpty() || id in activeScheduleIdSet)
                                    }?.key
                                    if (hitId != null && hitId !in selectedScheduleIds) {
                                        val newSet = selectedScheduleIds + hitId
                                        selectedScheduleIds = newSet
                                        if (schedule.groupId != null) {
                                            val groupSchedules = schedulesByGroup[schedule.groupId] ?: emptyList()
                                            if (groupSchedules.isNotEmpty() && groupSchedules.all { it.id in newSet }) {
                                                selectedGroupIds = selectedGroupIds + schedule.groupId
                                            }
                                        }
                                        if (enableHaptic) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "MULTI_SELECT_SWEEP_ITEM_ADDED",
                                            "연속 다중 선택 스윕으로 알람 카드 추가 선택 (ID=$hitId, 총 선택=${newSet.size}개)"
                                        )
                                    }
                                },
                                onDragStart2D = { _, touchRootPos, _ ->
                                    draggingScheduleId = schedule.id
                                    runtimeOffsets.draggingTouchY = touchRootPos.y - runtimeOffsets.gridRootOffset.y
                                    runtimeOffsets.dragAccumulatedY = 0f
                                    dragWorkingSchedules = sortedSchedules
                                    setGroupSortOption(ScheduleSortOption.CUSTOM, schedule.groupId)
                                },
                                onDrag2D = { desiredSlotRootPos, deltaRoot, touchRootPos, cardSizePx ->
                                    if (draggingScheduleId != schedule.id) return@ScheduleCard

                                    val localTouchY = touchRootPos.y - runtimeOffsets.gridRootOffset.y
                                    runtimeOffsets.draggingTouchY = localTouchY
                                    runtimeOffsets.dragAccumulatedY += deltaRoot.y

                                    val layoutInfo = listState.layoutInfo
                                    val viewportTop = layoutInfo.viewportStartOffset.toFloat()
                                    val viewportBottom = layoutInfo.viewportEndOffset.toFloat()
                                    val edgeThreshold = 120f

                                    autoScrollDirection = when {
                                        localTouchY < viewportTop + edgeThreshold -> -1f
                                        localTouchY > viewportBottom - edgeThreshold -> 1f
                                        else -> 0f
                                    }

                                    evaluateAndApplyMaxOverlapReorder(
                                        targetGroupId = schedule.groupId,
                                        draggedId = schedule.id,
                                        desiredSlotRootPos = desiredSlotRootPos,
                                        cardSizePx = cardSizePx,
                                        isFinalRelease = false
                                    )
                                },
                                onDragEnd2D = { desiredSlotRootPos, cardSizePx ->
                                    autoScrollDirection = 0f
                                    val finalSlotRoot = evaluateAndApplyMaxOverlapReorder(
                                        targetGroupId = schedule.groupId,
                                        draggedId = schedule.id,
                                        desiredSlotRootPos = desiredSlotRootPos,
                                        cardSizePx = cardSizePx,
                                        isFinalRelease = true
                                    )
                                    val sBody = viscoelasticPhysicsManager.getOrCreateBody(schedule.id, context)
                                    val remX = if (finalSlotRoot != null) desiredSlotRootPos.x - finalSlotRoot.x else sBody.slotOffsetX
                                    val remY = if (finalSlotRoot != null) desiredSlotRootPos.y - finalSlotRoot.y else sBody.slotOffsetY
                                    sBody.releaseGrabToTargetSlot(
                                        remainingOffsetPxX = remX,
                                        remainingOffsetPxY = remY,
                                        cardWidthPx = cardSizePx.width.toFloat(),
                                        cardHeightPx = cardSizePx.height.toFloat(),
                                        context = context,
                                        cardTag = "Schedule(id=${schedule.id})"
                                    )
                                    val committedList = dragWorkingSchedules
                                    if (committedList != null) {
                                        setGroupSortOption(ScheduleSortOption.CUSTOM, schedule.groupId)
                                        onReorderSchedules(committedList)
                                    }
                                    dragWorkingSchedules = null
                                    draggingScheduleId = null
                                    holdingStage1ScheduleId = null
                                    runtimeOffsets.dragAccumulatedY = 0f
                                },
                                onDragCancel2D = {
                                    autoScrollDirection = 0f
                                    dragWorkingSchedules?.let { committedList ->
                                        setGroupSortOption(ScheduleSortOption.CUSTOM, schedule.groupId)
                                        onReorderSchedules(committedList)
                                    }
                                    dragWorkingSchedules = null
                                    draggingScheduleId = null
                                    holdingStage1ScheduleId = null
                                    runtimeOffsets.dragAccumulatedY = 0f
                                },
                                canMoveUp = index > 0,
                                canMoveDown = index < effectiveItemCount - 1,
                                onMoveUp = if (isSelectionMode && index > 0) { {
                                    val fullList = sortedSchedules.toMutableList()
                                    val fullIdx = fullList.indexOfFirst { it.id == schedule.id }
                                    if (fullIdx > 0) {
                                        val prevSchedule = fullList[fullIdx - 1]
                                        val curRect = scheduleCoordsMap.boundsOf(schedule.id)
                                        val prevRect = scheduleCoordsMap.boundsOf(prevSchedule.id)
                                        if (curRect != null && prevRect != null) {
                                            val w = curRect.width
                                            val h = curRect.height
                                            val dx = curRect.left - prevRect.left
                                            val dy = curRect.top - prevRect.top
                                            viscoelasticPhysicsManager.getOrCreateBody(schedule.id, context)
                                                .triggerSlotShiftTransition(dx, dy, w, h, context, "Schedule(${schedule.id})")
                                            viscoelasticPhysicsManager.getOrCreateBody(prevSchedule.id, context)
                                                .triggerSlotShiftTransition(-dx, -dy, w, h, context, "Schedule(${prevSchedule.id})")
                                        }
                                        val temp = fullList[fullIdx]
                                        fullList[fullIdx] = fullList[fullIdx - 1]
                                        fullList[fullIdx - 1] = temp
                                        setGroupSortOption(ScheduleSortOption.CUSTOM, schedule.groupId)
                                        onReorderSchedules(fullList)
                                    }
                                } } else null,
                                onMoveDown = if (isSelectionMode && index < effectiveItemCount - 1) { {
                                    val fullList = sortedSchedules.toMutableList()
                                    val fullIdx = fullList.indexOfFirst { it.id == schedule.id }
                                    if (fullIdx in 0 until fullList.size - 1) {
                                        val nextSchedule = fullList[fullIdx + 1]
                                        val curRect = scheduleCoordsMap.boundsOf(schedule.id)
                                        val nextRect = scheduleCoordsMap.boundsOf(nextSchedule.id)
                                        if (curRect != null && nextRect != null) {
                                            val w = curRect.width
                                            val h = curRect.height
                                            val dx = curRect.left - nextRect.left
                                            val dy = curRect.top - nextRect.top
                                            viscoelasticPhysicsManager.getOrCreateBody(schedule.id, context)
                                                .triggerSlotShiftTransition(dx, dy, w, h, context, "Schedule(${schedule.id})")
                                            viscoelasticPhysicsManager.getOrCreateBody(nextSchedule.id, context)
                                                .triggerSlotShiftTransition(-dx, -dy, w, h, context, "Schedule(${nextSchedule.id})")
                                        }
                                        val temp = fullList[fullIdx]
                                        fullList[fullIdx] = fullList[fullIdx + 1]
                                        fullList[fullIdx + 1] = temp
                                        setGroupSortOption(ScheduleSortOption.CUSTOM, schedule.groupId)
                                        onReorderSchedules(fullList)
                                    }
                                } } else null,
                                modifier = slotModifier
                            )
                        }

                        if (effectiveColumns == 1) {
                            RenderScheduleSlot(index = startIdx, slotModifier = Modifier.fillMaxWidth())
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gridCardSpacing),
                                verticalAlignment = Alignment.Top
                            ) {
                                for (col in 0 until effectiveColumns) {
                                    val itemIdx = startIdx + col
                                    if (itemIdx < endIdx) {
                                        val slotKey = if (usePagingSource) {
                                            pagedSchedules!!.peek(itemIdx)?.id ?: -(itemIdx.toLong() + 1L)
                                        } else {
                                            activeSchedules[itemIdx].id
                                        }
                                        key(slotKey) {
                                            RenderScheduleSlot(index = itemIdx, slotModifier = Modifier.weight(1f))
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
                } // end of if (isInitialDataLoaded)
                        }
                    }
                }
            }

        // 🔍 Floating Selection Mode Bar (독립 하드웨어 그래픽 레이어로 스크롤 목록과 완전 분리)
        ViscoelasticAnimatedVisibility(
            visible = isSelectionMode,
            profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
            initialScale = 0.92f,
            slideFactorY = -0.5f,
            label = "selectionModeBarViscoelasticVisibility",
            modifier = Modifier
                .then(if (!isWideScreen) Modifier.statusBarsPadding() else Modifier)
                .padding(
                    start = 16.dp,
                    end = if (isWideScreen) 240.dp else 16.dp,
                    top = 8.dp,
                    bottom = 8.dp
                )
                .widthIn(max = if (isWideScreen) 520.dp else 420.dp)
                .align(if (isWideScreen) Alignment.TopStart else Alignment.TopCenter)
                .zIndex(100f)
                .graphicsLayer {
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
        ) {
                    val totalSelectedCount = selectedScheduleIds.size + selectedGroupIds.size
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                        shape = RoundedCornerShape(36.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        shadowElevation = 10.dp,
                        tonalElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 삭제 버튼
                                val hasSelection = selectedScheduleIds.isNotEmpty() || selectedGroupIds.isNotEmpty()
                                IconButton(
                                    enabled = hasSelection,
                                    onClick = {
                                        if (selectedScheduleIds.isNotEmpty()) {
                                            onBatchDeleteSchedules(selectedScheduleIds)
                                        }
                                        selectedGroupIds.forEach { gId ->
                                            val g = groups.find { it.id == gId }
                                            if (g != null) {
                                                val groupSchedules = schedules.filter { it.groupId == gId }
                                                val allGroupSchedulesSelected = groupSchedules.isEmpty() || groupSchedules.all { it.id in selectedScheduleIds }
                                                if (allGroupSchedulesSelected) {
                                                    onDeleteGroupOnly(g)
                                                }
                                            }
                                        }
                                        selectedScheduleIds = emptySet()
                                        selectedGroupIds = emptySet()
                                        onSelectionModeChange(false)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = tr("삭제", "Delete"),
                                        tint = if (hasSelection) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }

                                Text(
                                    text = if (totalSelectedCount > 0) tr("${totalSelectedCount}개 선택됨", "$totalSelectedCount selected") else tr("선택 안 됨", "None selected"),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 일괄 수정
                                if (selectedScheduleIds.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                targetSchedulesForBulkEdit = selectedScheduleIds
                                                showBulkEditDialog = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.EditNote,
                                            contentDescription = tr("일괄 수정", "Bulk edit"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // 전체 선택 / 해제
                                IconButton(
                                    onClick = {
                                        if (selectedScheduleIds.size == filteredSchedules.size && selectedGroupIds.size == groups.size) {
                                            selectedScheduleIds = emptySet()
                                            selectedGroupIds = emptySet()
                                        } else {
                                            selectedScheduleIds = filteredSchedules.map { it.id }.toSet()
                                            selectedGroupIds = groups.map { it.id }.toSet()
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SelectAll,
                                        contentDescription = tr("전체 선택", "Select all"),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }

                                // 내보내기
                                if (selectedScheduleIds.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onExportSchedules(selectedScheduleIds) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = tr("내보내기", "Export"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // 그룹 이동
                                if (selectedScheduleIds.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                targetSchedulesToMove = selectedScheduleIds
                                                showMoveGroupSheet = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DriveFileMove,
                                            contentDescription = tr("그룹 이동", "Move to group"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // 그룹 복사
                                if (selectedScheduleIds.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                targetSchedulesToCopy = selectedScheduleIds
                                                showCopyGroupSheet = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = tr("그룹 복사", "Copy to group"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // 닫기 버튼
                                IconButton(
                                    onClick = {
                                        onSelectionModeChange(false)
                                        selectedScheduleIds = emptySet()
                                        selectedGroupIds = emptySet()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = tr("선택 취소", "Cancel selection"),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }

        // 좌측 하단 원형 그룹 목록 진입 버튼 (우측 FAB와 완전히 동일한 높이·크기·ClothLift 스타일, 테두리 없음)
        if (!isSelectionMode) {
            val groupFabBg = if (isDarkClothFab) Color(0xE61C1E24) else Color(0xF6FFFFFF)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = fabBottomPadding + 16.dp, start = fabEndPadding + 16.dp)
                    .size(58.dp)
                    .graphicsLayer {
                        clip = false
                        compositingStrategy = CompositingStrategy.Auto
                    }
                    .clothLiftElement(
                        id = "sound_tab_group_list_fab",
                        shape = ClothLiftShape.Circle,
                        lift = 1.08f,
                        clipOutInterior = true
                    )
                    .clip(CircleShape)
                    .background(groupFabBg)
                    .clickable {
                        isSpeedDialExpanded = false
                        onOpenGroupManagement()
                    }
                    .testTag("reservation_group_list_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = tr("그룹 목록", "Groups"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        if (showBulkEditDialog) {
            BulkEditAlarmsDialog(
                selectedCount = targetSchedulesForBulkEdit.size,
                groups = groups,
                customSounds = customSounds,
                onDismiss = { showBulkEditDialog = false },
                onConfirm = { params ->
                    onBatchUpdateSchedules(targetSchedulesForBulkEdit, params)
                    showBulkEditDialog = false
                    onSelectionModeChange(false)
                    selectedScheduleIds = emptySet()
                    selectedGroupIds = emptySet()
                }
            )
        }

        if (showReorderGroupsDialog) {
            ReorderGroupsDialog(
                groups = groups,
                onDismiss = { showReorderGroupsDialog = false },
                onConfirm = { newGroupList ->
                    onReorderGroups(newGroupList)
                    showReorderGroupsDialog = false
                }
            )
        }
    }
}

@Composable
private fun SelectionMenuActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (isDestructive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(
            1.dp,
            if (isDestructive) MaterialTheme.colorScheme.error.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                ),
                color = if (isDestructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SoundTabSkeletonPlaceholder(screenWidth: Int) {
    val groupCardWidth = if (screenWidth > 600) 220.dp else 160.dp
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val subPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Skeleton Group Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 22.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(placeholderColor)
            )
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(placeholderColor)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(3) {
                Column(
                    modifier = Modifier.width(groupCardWidth),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(32.dp))
                            .background(placeholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(18.dp)
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(subPlaceholderColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Skeleton Alarm Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 22.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(placeholderColor)
            )
            Box(
                modifier = Modifier
                    .size(width = 110.dp, height = 30.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(placeholderColor)
            )
        }

        // Skeleton Alarm Cards (Top 4 visible slots)
        SoundTabAlarmSkeletonRows()
    }
}

@Composable
private fun SoundTabAlarmSkeletonRows() {
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val subPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(4) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(placeholderColor)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(subPlaceholderColor)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(subPlaceholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(subPlaceholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(20.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(subPlaceholderColor)
                    )
                }
            }
        }
    }
}
