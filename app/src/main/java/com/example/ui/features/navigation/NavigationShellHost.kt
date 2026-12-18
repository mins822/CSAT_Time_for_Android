package com.example.ui.features.navigation

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.MainLayout
import com.example.ui.components.ActivePlaybackDialog
import com.example.ui.components.EditGroupDialog
import com.example.ui.components.EditScheduleDialog
import com.example.ui.features.common.StandaloneAudioUriResolver
import com.example.ui.viewmodel.SoundViewModel
import com.example.update.PlayUpdateUiState
import com.example.utils.tr

/**
 * 공통 네비게이션 UI 셸([MainLayout] + 예약/그룹 편집 다이얼로그 + 활성 재생 오버레이 + SAF 음원 피커).
 *
 * - 독립 [com.mins822.csattime.navigation.NavigationActivity]와
 *   런처/외부 파일 인텐트 호환 진입점 [com.example.MainActivity]가
 *   동일한 네비게이션 UI를 코드 중복 없이 100% 동일하게 공유하도록 합니다.
 */
@Composable
fun NavigationShellHost(
    activity: ComponentActivity,
    viewModel: SoundViewModel,
    pendingRestoreUri: Uri?,
    onClearPendingRestoreUri: () -> Unit,
    playUpdateUiState: PlayUpdateUiState = PlayUpdateUiState(),
    onCheckForPlayUpdate: () -> Unit = {},
    onStartPlayUpdate: () -> Unit = {},
    onCompletePlayUpdate: () -> Unit = {},
    onOpenPlayStoreListing: () -> Unit = {}
) {
    var editingSchedule by remember { mutableStateOf<SoundSchedule?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }

    var editingGroup by remember { mutableStateOf<SoundGroup?>(null) }
    var showGroupDialog by remember { mutableStateOf(false) }

    val activePlayback by viewModel.activePlayback.collectAsStateWithLifecycle()

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            var addedCount = 0
            uris.forEach { uri ->
                runCatching {
                    activity.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val fileName = StandaloneAudioUriResolver.resolveFileName(activity, uri) ?: activity.tr(
                    "사용자 음원 (${System.currentTimeMillis() % 1000})",
                    "Custom Sound (${System.currentTimeMillis() % 1000})"
                )
                viewModel.addCustomSound(fileName, uri.toString())
                addedCount++
            }
            Toast.makeText(
                activity,
                activity.tr("${addedCount}개의 음원 추가 완료", "Added $addedCount sound(s)"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    MainLayout(
        viewModel = viewModel,
        onSelectCustomAudioFile = { audioPickerLauncher.launch("audio/*") },
        initialPendingRestoreUri = pendingRestoreUri,
        onClearPendingRestoreUri = onClearPendingRestoreUri,
        onOpenAddScheduleDialog = {
            PlaybackLogger.logEventIfEnabled(activity, "UI_INTERACTION_OPEN_ADD_SCHEDULE", "알람 추가 창 열기")
            editingSchedule = null
            showScheduleDialog = true
        },
        onOpenAddGroupDialog = {
            PlaybackLogger.logEventIfEnabled(activity, "UI_INTERACTION_OPEN_ADD_GROUP", "그룹 추가 창 열기")
            editingGroup = null
            showGroupDialog = true
        },
        onClickEditSchedule = { schedule ->
            PlaybackLogger.logEventIfEnabled(activity, "UI_INTERACTION_OPEN_EDIT_SCHEDULE", "알람 편집 창 열기 (ID: ${schedule.id})")
            editingSchedule = schedule
            showScheduleDialog = true
        },
        onClickEditGroup = { group ->
            PlaybackLogger.logEventIfEnabled(activity, "UI_INTERACTION_OPEN_EDIT_GROUP", "그룹 편집 창 열기 (ID: ${group.id})")
            editingGroup = group
            showGroupDialog = true
        },
        playUpdateUiState = playUpdateUiState,
        onCheckForPlayUpdate = onCheckForPlayUpdate,
        onStartPlayUpdate = onStartPlayUpdate,
        onCompletePlayUpdate = onCompletePlayUpdate,
        onOpenPlayStoreListing = onOpenPlayStoreListing
    )

    if (showScheduleDialog) {
        val groups by viewModel.allGroups.collectAsState()
        val customSounds by viewModel.allCustomSounds.collectAsState()
        val isTestingSound by viewModel.isTestingSound.collectAsState()
        val selectedGroupFilter by viewModel.selectedGroupFilter.collectAsState()
        val rememberedTemplate = viewModel.getRememberedScheduleTemplate()
        val defaultVibrate by viewModel.defaultVibrate.collectAsState()
        val defaultVolume by viewModel.defaultVolume.collectAsState()
        val autoSelectAmPmInEditor by viewModel.autoSelectAmPmInEditor.collectAsState()
        val showBtMacInEditor by viewModel.showBtMacInEditor.collectAsState()
        val logCategoryAlarmEdit by viewModel.logCategoryAlarmEdit.collectAsState()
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
                PlaybackLogger.logEventIfEnabled(activity.applicationContext, "ALARM_EDIT: $message")
            },
            initialGroupId = selectedGroupFilter,
            onTestPlaySound = { uri, vol, dev -> viewModel.testPlaySound(uri, vol, dev) },
            onStopTestSound = { viewModel.stopTestSound() },
            onSelectCustomFile = { audioPickerLauncher.launch("audio/*") },
            onSave = { savedSchedule ->
                viewModel.saveSchedule(savedSchedule)
                showScheduleDialog = false
            },
            onDelete = { scheduleToDelete ->
                viewModel.deleteSchedule(scheduleToDelete)
                showScheduleDialog = false
            },
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showGroupDialog) {
        val allSchedulesList by viewModel.allSchedules.collectAsState()
        val filteredSchedules = editingGroup?.let { g ->
            allSchedulesList.filter { it.groupId == g.id }
        } ?: emptyList()
        EditGroupDialog(
            group = editingGroup,
            groupSchedules = filteredSchedules,
            onSave = { savedGroup, schedulesToSync ->
                viewModel.saveGroup(savedGroup, schedulesToSync)
                showGroupDialog = false
            },
            onDelete = { groupToDelete ->
                viewModel.deleteGroup(groupToDelete)
                showGroupDialog = false
            },
            onDismiss = { showGroupDialog = false }
        )
    }

    activePlayback?.let { playback ->
        var userDismissedActiveDialog by remember(playback.title, playback.soundTitle) { mutableStateOf(false) }
        val isSnoozing by viewModel.isSnoozing.collectAsState()
        val snoozeEndTime by viewModel.snoozeEndTime.collectAsState()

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
