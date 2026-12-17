package com.example.ui.features.reservation

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.alarm.PlaybackLogger
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.components.ActivePlaybackDialog
import com.example.ui.components.DelayMode
import com.example.ui.components.EditGroupDialog
import com.example.ui.components.EditScheduleDialog
import com.example.ui.components.GroupCardSummary
import com.example.ui.components.PreparedGroupBuckets
import com.example.ui.features.common.StandaloneAudioUriResolver
import com.example.ui.features.common.StandaloneFeatureSurface
import com.example.ui.screens.SoundSchedulesScreen
import com.example.ui.viewmodel.BulkEditParams
import com.example.ui.viewmodel.ScheduleListSnapshot
import com.example.ui.viewmodel.SoundTabReadyState
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.tr

/**
 * 예약(사운드 알람 스케줄) 공통 기능 화면.
 *
 * - [com.example.MainActivity] 예약 탭과 독립 [com.mins822.csattime.reservation.ReservationActivity]가
 *   동일한 [SoundSchedulesScreen] Compose 컴포넌트를 공유합니다.
 */
@Composable
fun ReservationScreen(
    nextAlarmText: String,
    schedules: List<SoundSchedule>,
    preparedSoundGroupBuckets: PreparedGroupBuckets? = null,
    sqlGroupSummaries: Map<Long?, GroupCardSummary> = emptyMap(),
    filteredScheduleCount: Int? = null,
    scheduleListSnapshot: ScheduleListSnapshot? = null,
    pagedSchedules: LazyPagingItems<SoundSchedule>?,
    groups: List<SoundGroup>,
    customSounds: List<CustomSound> = emptyList(),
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
    onBatchShiftSchedulesTime: (Set<Long>, DelayMode, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onExportSchedules: (Set<Long>) -> Unit = {},
    onExportGroup: (Long) -> Unit = {},
    onImportBackupIntoGroup: (Uri, Long) -> Unit = { _, _ -> },
    onReorderSchedules: (List<SoundSchedule>) -> Unit = {},
    onSaveBulkEditSchedules: (List<SoundSchedule>) -> Unit = {},
    onBatchUpdateSchedules: (Set<Long>, BulkEditParams) -> Unit = { _, _ -> },
    onReorderGroups: (List<SoundGroup>) -> Unit = {},
    onShiftGroupAlarms: (groupId: Long, offsetMinutes: Int) -> Unit = { _, _ -> },
    enableHaptic: Boolean = true,
    defaultVibrate: Boolean = true,
    targetCategory: String = "SOUND",
    isSelectionMode: Boolean = false,
    onSelectionModeChange: (Boolean) -> Unit = {},
    isInitialDataLoaded: Boolean = true,
    soundTabReadyState: SoundTabReadyState? = null,
    ambientEnabled: Boolean = true,
    availableContentWidthDp: Int? = null,
    onOpenGroupManagement: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    SoundSchedulesScreen(
        nextAlarmText = nextAlarmText,
        schedules = schedules,
        preparedSoundGroupBuckets = preparedSoundGroupBuckets,
        sqlGroupSummaries = sqlGroupSummaries,
        filteredScheduleCount = filteredScheduleCount,
        scheduleListSnapshot = scheduleListSnapshot,
        pagedSchedules = pagedSchedules,
        groups = groups,
        customSounds = customSounds,
        selectedFilterGroupId = selectedFilterGroupId,
        onSelectFilterGroup = onSelectFilterGroup,
        onSortOptionChanged = onSortOptionChanged,
        onToggleSchedule = onToggleSchedule,
        onToggleGroup = onToggleGroup,
        onClickSchedule = onClickSchedule,
        onClickAddSchedule = onClickAddSchedule,
        onClickAddGroup = onClickAddGroup,
        onClickEditGroup = onClickEditGroup,
        onDeleteGroup = onDeleteGroup,
        onDeleteGroupOnly = onDeleteGroupOnly,
        onDeleteGroupAndSchedules = onDeleteGroupAndSchedules,
        onDeleteSchedule = onDeleteSchedule,
        onBatchDeleteSchedules = onBatchDeleteSchedules,
        onBatchMoveSchedulesToGroup = onBatchMoveSchedulesToGroup,
        onBatchCopySchedulesToGroup = onBatchCopySchedulesToGroup,
        onBatchShiftSchedulesTime = onBatchShiftSchedulesTime,
        onExportSchedules = onExportSchedules,
        onExportGroup = onExportGroup,
        onImportBackupIntoGroup = onImportBackupIntoGroup,
        onReorderSchedules = onReorderSchedules,
        onSaveBulkEditSchedules = onSaveBulkEditSchedules,
        onBatchUpdateSchedules = onBatchUpdateSchedules,
        onReorderGroups = onReorderGroups,
        onShiftGroupAlarms = onShiftGroupAlarms,
        enableHaptic = enableHaptic,
        defaultVibrate = defaultVibrate,
        targetCategory = targetCategory,
        isSelectionMode = isSelectionMode,
        onSelectionModeChange = onSelectionModeChange,
        isInitialDataLoaded = isInitialDataLoaded,
        soundTabReadyState = soundTabReadyState,
        ambientEnabled = ambientEnabled,
        availableContentWidthDp = availableContentWidthDp,
        onOpenGroupManagement = onOpenGroupManagement,
        modifier = modifier
    )
}

/**
 * 독립 [com.mins822.csattime.reservation.ReservationActivity]에서 실행되는 예약 화면 래퍼.
 * 일정/그룹 편집 다이얼로그, SAF 음원 선택, 활성 재생 오버레이 및 뒤로가기를 일관되게 처리합니다.
 */
@Composable
fun ReservationStandaloneScreen(
    soundViewModel: SoundViewModel,
    reservationViewModel: ReservationViewModel,
    initialGroupFilterId: Long? = null,
    onBack: () -> Unit,
    onOpenGroupManagement: () -> Unit
) {
    val localCtx = LocalContext.current
    val nextAlarmText by soundViewModel.nextScheduledSoundText.collectAsStateWithLifecycle()
    val schedules by soundViewModel.allSchedules.collectAsStateWithLifecycle()
    val groups by soundViewModel.allGroups.collectAsStateWithLifecycle()
    val customSounds by soundViewModel.allCustomSounds.collectAsStateWithLifecycle()
    val preparedSoundGroupBuckets by soundViewModel.preparedSoundGroupBuckets.collectAsStateWithLifecycle()
    val sqlGroupSummaries by soundViewModel.sqlGroupSummaries.collectAsStateWithLifecycle()
    val filteredScheduleCount by soundViewModel.filteredScheduleCount.collectAsStateWithLifecycle()
    val scheduleListSnapshot by soundViewModel.scheduleListSnapshot.collectAsStateWithLifecycle()
    val soundTabReadyState by soundViewModel.soundTabReadyState.collectAsStateWithLifecycle()
    val pagedSchedules = soundViewModel.pagedSchedules.collectAsLazyPagingItems()
    val selectedGroupFilter by soundViewModel.selectedGroupFilter.collectAsStateWithLifecycle()
    val isSelectionMode by soundViewModel.isSelectionMode.collectAsStateWithLifecycle()
    val enableHaptic by soundViewModel.enableHapticOnToggle.collectAsStateWithLifecycle()
    val defaultVibrate by soundViewModel.defaultVibrate.collectAsStateWithLifecycle()
    val isInitialDataLoaded by soundViewModel.isInitialDataLoaded.collectAsStateWithLifecycle()
    val ambientEnabled by soundViewModel.ambientEnabled.collectAsStateWithLifecycle()
    val activePlayback by soundViewModel.activePlayback.collectAsStateWithLifecycle()

    var editingSchedule by remember { mutableStateOf<SoundSchedule?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<SoundGroup?>(null) }
    var showGroupDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialGroupFilterId) {
        if (initialGroupFilterId != null) {
            reservationViewModel.setSelectedGroupFilter(initialGroupFilterId)
            soundViewModel.setGroupFilter(initialGroupFilterId)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            var addedCount = 0
            uris.forEach { uri ->
                runCatching {
                    localCtx.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val fileName = StandaloneAudioUriResolver.resolveFileName(localCtx, uri)
                    ?: localCtx.tr(
                        "사용자 음원 (${System.currentTimeMillis() % 1000})",
                        "Custom Sound (${System.currentTimeMillis() % 1000})"
                    )
                soundViewModel.addCustomSound(fileName, uri.toString())
                addedCount++
            }
            Toast.makeText(
                localCtx,
                localCtx.tr("${addedCount}개의 음원 추가 완료", "Added $addedCount sound(s)"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    BackHandler(enabled = isSelectionMode) {
        soundViewModel.setSelectionMode(false)
    }

    StandaloneFeatureSurface(
        soundViewModel = soundViewModel,
        backButtonTestTag = "reservation_standalone_back_btn",
        showBackButton = !isSelectionMode,
        onBack = {
            if (isSelectionMode) {
                soundViewModel.setSelectionMode(false)
            } else {
                onBack()
            }
        }
    ) {
        ReservationScreen(
            nextAlarmText = nextAlarmText,
            schedules = schedules,
            preparedSoundGroupBuckets = preparedSoundGroupBuckets,
            sqlGroupSummaries = sqlGroupSummaries,
            filteredScheduleCount = filteredScheduleCount,
            scheduleListSnapshot = scheduleListSnapshot,
            soundTabReadyState = soundTabReadyState,
            pagedSchedules = pagedSchedules,
            groups = groups,
            customSounds = customSounds,
            selectedFilterGroupId = selectedGroupFilter,
            isSelectionMode = isSelectionMode,
            onSelectionModeChange = soundViewModel::setSelectionMode,
            onSelectFilterGroup = { groupId ->
                reservationViewModel.setSelectedGroupFilter(groupId)
                soundViewModel.setGroupFilter(groupId)
            },
            onSortOptionChanged = soundViewModel::setGroupSortOption,
            onToggleSchedule = remember(soundViewModel, localCtx) { { soundViewModel.toggleSchedule(it, localCtx) } },
            onToggleGroup = soundViewModel::toggleGroup,
            enableHaptic = enableHaptic,
            defaultVibrate = defaultVibrate,
            isInitialDataLoaded = isInitialDataLoaded,
            ambientEnabled = ambientEnabled,
            targetCategory = "SOUND",
            onClickSchedule = { schedule ->
                editingSchedule = schedule
                showScheduleDialog = true
            },
            onClickAddSchedule = {
                editingSchedule = null
                showScheduleDialog = true
            },
            onClickAddGroup = {
                editingGroup = null
                showGroupDialog = true
            },
            onOpenGroupManagement = onOpenGroupManagement,
            onClickEditGroup = { group ->
                editingGroup = group
                showGroupDialog = true
            },
            onDeleteGroup = soundViewModel::deleteGroup,
            onDeleteGroupOnly = soundViewModel::deleteGroupOnly,
            onDeleteGroupAndSchedules = soundViewModel::deleteGroupAndSchedules,
            onDeleteSchedule = soundViewModel::deleteSchedule,
            onBatchDeleteSchedules = soundViewModel::batchDeleteSchedules,
            onBatchMoveSchedulesToGroup = soundViewModel::batchMoveSchedulesToGroup,
            onBatchCopySchedulesToGroup = soundViewModel::batchCopySchedulesToGroup,
            onBatchShiftSchedulesTime = soundViewModel::batchShiftSchedulesTime,
            onReorderSchedules = soundViewModel::reorderSchedules,
            onSaveBulkEditSchedules = soundViewModel::saveSchedules,
            onBatchUpdateSchedules = soundViewModel::batchUpdateSchedules,
            onReorderGroups = soundViewModel::reorderGroups,
            onShiftGroupAlarms = soundViewModel::shiftGroupAlarms,
            onExportSchedules = { ids ->
                val exportSchedules = soundViewModel.allSchedules.value.filter { s -> ids.contains(s.id) }
                soundViewModel.exportBackup(localCtx, exportSchedules, emptyList(), emptyList()) { success ->
                    Toast.makeText(
                        localCtx,
                        if (success) localCtx.tr("내보내기 성공!", "Export succeeded!") else localCtx.tr("내보내기 실패", "Export failed"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onExportGroup = { groupId ->
                val exportGroup = groups.filter { g -> g.id == groupId }
                val exportSchedules = soundViewModel.allSchedules.value.filter { s -> s.groupId == groupId }
                soundViewModel.exportBackup(localCtx, exportSchedules, exportGroup, emptyList()) { success ->
                    Toast.makeText(
                        localCtx,
                        if (success) localCtx.tr("그룹 내보내기 성공!", "Group exported!") else localCtx.tr("내보내기 실패", "Export failed"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onImportBackupIntoGroup = { uri, groupId ->
                soundViewModel.importBackupSchedulesIntoGroup(localCtx, uri, groupId) { success ->
                    Toast.makeText(
                        localCtx,
                        if (success) localCtx.tr("그룹에 예약 추가 성공!", "Schedules imported into group!") else localCtx.tr("예약 추가 실패", "Failed to import schedules"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    if (showScheduleDialog) {
        val isTestingSound by soundViewModel.isTestingSound.collectAsState()
        val rememberedTemplate = soundViewModel.getRememberedScheduleTemplate()
        val defaultVolume by soundViewModel.defaultVolume.collectAsState()
        val autoSelectAmPmInEditor by soundViewModel.autoSelectAmPmInEditor.collectAsState()
        val showBtMacInEditor by soundViewModel.showBtMacInEditor.collectAsState()
        val logCategoryAlarmEdit by soundViewModel.logCategoryAlarmEdit.collectAsState()
        val templateSchedule = if (rememberedTemplate != null) {
            if (selectedGroupFilter != null) rememberedTemplate.copy(groupId = selectedGroupFilter) else rememberedTemplate
        } else null

        EditScheduleDialog(
            schedule = editingSchedule,
            groups = groups,
            customSounds = customSounds,
            isTestingSound = isTestingSound,
            templateSchedule = templateSchedule,
            defaultVibrate = defaultVibrate,
            defaultVolume = defaultVolume,
            autoSelectAmPmInEditor = autoSelectAmPmInEditor,
            showBtMacInEditor = showBtMacInEditor,
            logCategoryAlarmEdit = logCategoryAlarmEdit,
            onLogEvent = { message ->
                PlaybackLogger.logEventIfEnabled(localCtx.applicationContext, "ALARM_EDIT: $message")
            },
            initialGroupId = selectedGroupFilter,
            onTestPlaySound = { uri, vol, dev -> soundViewModel.testPlaySound(uri, vol, dev) },
            onStopTestSound = { soundViewModel.stopTestSound() },
            onSelectCustomFile = { audioPickerLauncher.launch("audio/*") },
            onSave = { savedSchedule ->
                soundViewModel.saveSchedule(savedSchedule)
                showScheduleDialog = false
            },
            onDelete = { scheduleToDelete ->
                soundViewModel.deleteSchedule(scheduleToDelete)
                showScheduleDialog = false
            },
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showGroupDialog) {
        val filteredSchedules = editingGroup?.let { g ->
            schedules.filter { it.groupId == g.id }
        } ?: emptyList()

        EditGroupDialog(
            group = editingGroup,
            groupSchedules = filteredSchedules,
            onSave = { savedGroup, schedulesToSync ->
                soundViewModel.saveGroup(savedGroup, schedulesToSync)
                showGroupDialog = false
            },
            onDelete = { groupToDelete ->
                soundViewModel.deleteGroup(groupToDelete)
                showGroupDialog = false
            },
            onDismiss = { showGroupDialog = false }
        )
    }

    activePlayback?.let { playback ->
        var userDismissedActiveDialog by remember(playback.title, playback.soundTitle) { mutableStateOf(false) }
        val isSnoozing by soundViewModel.isSnoozing.collectAsState()
        val snoozeEndTime by soundViewModel.snoozeEndTime.collectAsState()

        if (!userDismissedActiveDialog) {
            ActivePlaybackDialog(
                title = playback.title,
                soundTitle = playback.soundTitle,
                isSnoozing = isSnoozing,
                snoozeEndTime = snoozeEndTime,
                onDismiss = { userDismissedActiveDialog = true }
            )
        }
    }
}
