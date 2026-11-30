package com.example.ui.screens

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.alarm.LogCategory
import com.example.alarm.LogCategoryGroup
import com.example.data.local.AppStorageManager
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.viewmodel.NavigationViewModel
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageHeader
import com.example.ui.components.BasePageLayout
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.ExportDataDialog
import com.example.ui.components.LiveActivityDiagnosticDialog
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.screens.timer.CsatBuilderModal
import com.example.ui.screens.timer.CsatInfoModal
import com.example.ui.screens.timer.CsatPalettes
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.screens.timer.CsatToastOverlay
import com.example.ui.utils.NavHapticHelper
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    themeMode: Int,
    onThemeModeSelected: (Int) -> Unit,
    dynamicColorEnabled: Boolean = true,
    onDynamicColorToggle: (Boolean) -> Unit = {},
    ambientEnabled: Boolean = true,
    onAmbientEnabledToggle: (Boolean) -> Unit = {},
    ambientIntensity: Float = 1.0f,
    onAmbientIntensityChange: (Float) -> Unit = {},
    ambientColorPalette: Int = 0,
    onAmbientColorPaletteSelect: (Int) -> Unit = {},
    onEnterAmbientOnlyMode: () -> Unit = {},
    defaultVibrate: Boolean = true,
    onDefaultVibrateToggle: (Boolean) -> Unit = {},
    enableHapticOnToggle: Boolean = true,
    onEnableHapticOnToggleToggle: (Boolean) -> Unit = {},
    onUnifiedVibrationMasterToggle: ((Boolean) -> Unit)? = null,
    defaultVolume: Float = 0.8f,
    onDefaultVolumeChange: (Float) -> Unit = {},
    rememberGroupTimeoutMinutes: Int = 5,
    enableTempSaveSettings: Boolean = true,
    onEnableTempSaveSettingsToggle: (Boolean) -> Unit = {},
    playbackLoggingEnabled: Boolean = false,
    onPlaybackLoggingToggle: (Boolean) -> Unit = {},
    logCategoryStates: Map<LogCategory, Boolean> = LogCategory.defaultStates(),
    onLogCategoryToggle: (LogCategory, Boolean) -> Unit = { _, _ -> },
    onLogCategoryGroupToggle: (LogCategoryGroup, Boolean) -> Unit = { _, _ -> },
    onAllLogCategoriesToggle: (Boolean) -> Unit = {},
    playbackLoggingAppend: Boolean = false,
    onPlaybackLoggingAppendToggle: (Boolean) -> Unit = {},
    isLoggingActive: Boolean = false,
    onLoggingActiveToggle: (Boolean) -> Unit = {},
    activationFailureMessage: String? = null,
    developerModeEnabled: Boolean = false,
    onDeveloperModeToggle: (Boolean) -> Unit = {},
    autoSelectAmPmInEditor: Boolean = false,
    onAutoSelectAmPmInEditorToggle: (Boolean) -> Unit = {},
    showBtMacInEditor: Boolean = true,
    onShowBtMacInEditorToggle: (Boolean) -> Unit = {},
    testGroupPositionMode: String = "BOTTOM",
    onTestGroupPositionModeChange: (String) -> Unit = {},
    onCreateTestGroup: () -> Unit = {},
    allGroups: List<SoundGroup> = emptyList(),
    allSchedules: List<SoundSchedule> = emptyList(),
    allCustomSounds: List<CustomSound> = emptyList(),
    onDeleteAllTestGroups: () -> Unit = {},
    onDeleteSelectedTestGroups: (List<SoundGroup>) -> Unit = {},
    globalSearchEnabled: Boolean = false,
    onGlobalSearchToggle: (Boolean) -> Unit = {},
    gestureSearchEnabled: Boolean = true,
    onGestureSearchToggle: (Boolean) -> Unit = {},
    blockNotificationSettingsRedirect: Boolean = false,
    onBlockNotificationSettingsRedirectToggle: (Boolean) -> Unit = {},
    liveNotificationsEnabled: Boolean = true,
    onLiveNotificationsToggle: (Boolean) -> Unit = {},
    devDisableLiveNotifications: Boolean = false,
    onDevDisableLiveNotificationsToggle: (Boolean) -> Unit = {},
    onRememberGroupTimeoutChange: (Int) -> Unit = {},
    isTestingSound: Boolean = false,
    testingSoundUri: String? = null,
    onTestPlaySound: (String, Float) -> Unit = { _, _ -> },
    backupExportPath: String? = null,
    onSetBackupExportPath: () -> Unit = {},
    onExportBackup: (
        selectedAlarms: List<SoundSchedule>,
        selectedGroups: List<SoundGroup>,
        selectedSounds: List<CustomSound>,
        exportSettings: Boolean,
        includeDeveloperSettings: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    onImportBackup: () -> Unit = {},
    onRestoreFileSelected: (Uri) -> Unit = {},
    onImportAudioFile: () -> Unit = {},
    onDeleteCustomSound: (CustomSound) -> Unit = {},
    onExportCustomSounds: () -> Unit = {},
    managedStorageSnapshot: AppStorageManager.ManagedStorageSnapshot = AppStorageManager.ManagedStorageSnapshot(),
    onRefreshManagedStorage: () -> Unit = {},
    onCleanupOrphanedStorage: () -> Unit = {},
    onStopTestSound: () -> Unit = {},
    audioStreamUsageMode: String = "USAGE_MEDIA",
    onAudioStreamUsageModeChange: (String) -> Unit = {},
    pendingScrollIndex: Int? = null,
    onResetScrollIndex: () -> Unit = {},
    onNavigateToTab: (Int) -> Unit = {},
    onOpenReservation: () -> Unit = {},
    csatTimerVm: CsatTimerViewModel? = null,
    selectedCategoryId: String? = null,
    onSelectCategoryId: ((String?) -> Unit)? = null,
    mobileDetailCategoryId: String? = null,
    onMobileDetailCategoryChange: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val localContext = LocalContext.current
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val isKo = isKoreanLocale()

    val timerVm: CsatTimerViewModel = csatTimerVm ?: viewModel()
    val csatState by timerVm.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(allCustomSounds) {
        timerVm.syncCustomSounds(allCustomSounds)
    }

    // SAF Launchers (영어 듣기 음원 & 타종 설정 JSON — 설정 02. 타종 및 재생에서 관리)
    val englishAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                localContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            var displayName: String? = null
            runCatching {
                localContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && cursor.moveToFirst()) {
                        displayName = cursor.getString(nameIdx)
                    }
                }
            }
            timerVm.setEnglishAudioFile(uri, displayName ?: uri.lastPathSegment ?: "listening_audio")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val json = timerVm.buildExportJson()
                localContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                timerVm.showToast(if (isKo) "타종 설정 JSON 저장 완료" else "Bell settings JSON exported")
            }.onFailure {
                timerVm.showToast(if (isKo) "JSON 저장에 실패했습니다." else "Failed to export JSON.")
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                localContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    timerVm.importSettingsJson(text)
                }
            }.onFailure {
                timerVm.showToast(if (isKo) "JSON 파일을 읽을 수 없습니다." else "Unable to read JSON file.")
            }
        }
    }

    var infoModalSectionIndex by remember { mutableIntStateOf(0) }
    var autoExpandPresets by remember { mutableStateOf(false) }
    var autoExpandJson by remember { mutableStateOf(false) }

    val versionName = remember {
        try {
            localContext.packageManager.getPackageInfo(localContext.packageName, 0).versionName
        } catch (e: Exception) {
            "1.0.1850.20261127111522"
        }
    }

    val displayVersion = remember(versionName, developerModeEnabled) {
        if (versionName != null) {
            val parts = versionName.split(".")
            if (parts.size >= 4) {
                if (developerModeEnabled) versionName else parts.take(3).joinToString(".")
            } else {
                versionName
            }
        } else {
            "1.0.1850"
        }
    }

    // NavigationViewModel(프로세스 재생성 복원) 연동 또는 단독 호출 시 rememberSaveable 폴백 (초기 진입 시 미선택 null 유지)
    var fallbackSelectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var fallbackMobileDetailCategoryId by rememberSaveable { mutableStateOf<String?>(null) }

    val resolvedWideCategory = SettingsCategoryId.fromNullableId(
        id = if (onSelectCategoryId != null) selectedCategoryId else fallbackSelectedCategoryId,
        developerModeEnabled = developerModeEnabled
    )
    val resolvedMobileDetailCategory = SettingsCategoryId.fromNullableId(
        id = if (onMobileDetailCategoryChange != null) mobileDetailCategoryId else fallbackMobileDetailCategoryId,
        developerModeEnabled = developerModeEnabled
    )

    val updateSelectedCategory: (SettingsCategoryId?) -> Unit = { cat ->
        if (onSelectCategoryId != null) {
            onSelectCategoryId(cat?.name)
        } else {
            fallbackSelectedCategoryId = cat?.name
        }
    }

    val updateMobileDetailCategory: (SettingsCategoryId?) -> Unit = { cat ->
        if (onMobileDetailCategoryChange != null) {
            onMobileDetailCategoryChange(cat?.name)
        } else {
            fallbackMobileDetailCategoryId = cat?.name
        }
        if (cat != null) {
            updateSelectedCategory(cat)
        }
    }

    // 검색 결과에서 특정 설정 항목을 탭했을 때 해당 대분류의 세부정보를 즉시 오픈
    LaunchedEffect(pendingScrollIndex, developerModeEnabled) {
        pendingScrollIndex?.let { index ->
            val targetCategory = SettingsCategoryId.fromSearchScrollIndex(index, developerModeEnabled)
            autoExpandPresets = (index == SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
            autoExpandJson = (index == SettingsCategoryId.SEARCH_INDEX_BELL_JSON)
            updateSelectedCategory(targetCategory)
            updateMobileDetailCategory(targetCategory)
            onResetScrollIndex()
        }
    }

    var isExactAlarmAllowed by remember { mutableStateOf(checkExactAlarmPermission(localContext)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, localContext) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isExactAlarmAllowed = checkExactAlarmPermission(localContext)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showExportDialog by remember { mutableStateOf(false) }
    var showLiveActivityDiagnosticDialog by remember { mutableStateOf(false) }

    val effectiveMasterVibrationToggle: (Boolean) -> Unit = { enabled ->
        if (onUnifiedVibrationMasterToggle != null) {
            onUnifiedVibrationMasterToggle(enabled)
        } else {
            onDefaultVibrateToggle(enabled)
            onEnableHapticOnToggleToggle(enabled)
        }
    }

    val visibleCategories = remember(developerModeEnabled) {
        SettingsCategoryId.visibleCategories(developerModeEnabled)
    }

    val renderDetailContent: @Composable (SettingsCategoryId) -> Unit = { category ->
        when (category) {
            SettingsCategoryId.DISPLAY -> DisplayThemeDetailPane(
                cardShape = cardShape,
                themeMode = themeMode,
                onThemeModeSelected = onThemeModeSelected,
                dynamicColorEnabled = dynamicColorEnabled,
                onDynamicColorToggle = onDynamicColorToggle,
                ambientEnabled = ambientEnabled,
                onAmbientEnabledToggle = onAmbientEnabledToggle,
                ambientIntensity = ambientIntensity,
                onAmbientIntensityChange = onAmbientIntensityChange,
                ambientColorPalette = ambientColorPalette,
                onAmbientColorPaletteSelect = onAmbientColorPaletteSelect,
                onEnterAmbientOnlyMode = onEnterAmbientOnlyMode,
                csatThemePref = csatState.themePref,
                onSelectCsatTheme = timerVm::setThemePref,
                mainBellBlurAnim = csatState.mainBellBlurAnim,
                onToggleMainBlur = timerVm::setMainBellBlurAnim,
                prepBellBlurAnim = csatState.prepBellBlurAnim,
                onTogglePrepBlur = timerVm::setPrepBellBlurAnim
            )
            SettingsCategoryId.BELL_PLAYBACK -> BellPlaybackSettingsDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                autoExpandPresets = autoExpandPresets,
                autoExpandJson = autoExpandJson,
                onOpenBuilder = { timerVm.openBuilder(initialStep = 1) },
                onSelectBookmarkFolder = timerVm::setActiveBookmarkFolder,
                onCreateFolder = timerVm::createBookmarkFolder,
                onDeleteFolder = timerVm::deleteBookmarkFolder,
                onSaveCurrentBookmark = { name, folderId ->
                    timerVm.saveCurrentAsBookmark(name = name, folderId = folderId, useBuilderDraft = false)
                },
                onApplyBookmark = { bm -> timerVm.applyBookmark(bm, toDraftOnly = false) },
                onRenameBookmark = timerVm::renameBookmark,
                onOverwriteBookmark = timerVm::overwriteBookmarkWithCurrent,
                onDuplicateBookmark = timerVm::duplicateBookmark,
                onDeleteBookmark = timerVm::deleteBookmarkWithUndo,
                onUndoDeleteBookmark = timerVm::restoreDeletedBookmark,
                onPickEnglishAudio = { englishAudioPicker.launch(arrayOf("audio/*")) },
                onClearEnglishAudio = { timerVm.setEnglishAudioFile(null, null) },
                onBellVolumeChange = timerVm::setBellVolume,
                onEnglishVolumeChange = timerVm::setEnglishVolume,
                audioStreamUsageMode = audioStreamUsageMode,
                onAudioStreamUsageModeChange = onAudioStreamUsageModeChange,
                defaultVolume = defaultVolume,
                onDefaultVolumeChange = onDefaultVolumeChange,
                isTestingSound = isTestingSound,
                onTestPlaySound = onTestPlaySound,
                onStopTestSound = onStopTestSound,
                onScheduleTimeChange = timerVm::setScheduledStartHm,
                onToggleScheduleActive = timerVm::toggleScheduledStart,
                onToggleKeepScreenOn = timerVm::setKeepScreenOn,
                onExportJson = { exportJsonLauncher.launch("csat_bell_settings.json") },
                onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            )
            SettingsCategoryId.VIBRATION -> VibrationSettingsDetailPane(
                cardShape = cardShape,
                defaultVibrate = defaultVibrate,
                onDefaultVibrateToggle = onDefaultVibrateToggle,
                enableHapticOnToggle = enableHapticOnToggle,
                onEnableHapticOnToggleToggle = onEnableHapticOnToggleToggle,
                onUnifiedVibrationMasterToggle = effectiveMasterVibrationToggle
            )
            SettingsCategoryId.CONVENIENCE -> ConvenienceSettingsDetailPane(
                cardShape = cardShape,
                globalSearchEnabled = globalSearchEnabled,
                onGlobalSearchToggle = onGlobalSearchToggle,
                gestureSearchEnabled = gestureSearchEnabled,
                onGestureSearchToggle = onGestureSearchToggle,
                enableTempSaveSettings = enableTempSaveSettings,
                onEnableTempSaveSettingsToggle = onEnableTempSaveSettingsToggle,
                rememberGroupTimeoutMinutes = rememberGroupTimeoutMinutes,
                onRememberGroupTimeoutChange = onRememberGroupTimeoutChange
            )
            SettingsCategoryId.DATA_MANAGEMENT -> DataManagementDetailPane(
                cardShape = cardShape,
                customSounds = allCustomSounds,
                isTestingSound = isTestingSound,
                testingSoundUri = testingSoundUri,
                onTestPlaySound = onTestPlaySound,
                onStopTestSound = onStopTestSound,
                onImportAudioFile = onImportAudioFile,
                onDeleteCustomSound = onDeleteCustomSound,
                onExportCustomSounds = onExportCustomSounds,
                backupExportPath = backupExportPath,
                onSetBackupExportPath = onSetBackupExportPath,
                onOpenExportDialog = { showExportDialog = true },
                onImportBackup = onImportBackup,
                onRestoreFileSelected = onRestoreFileSelected,
                managedStorageSnapshot = managedStorageSnapshot,
                onRefreshManagedStorage = onRefreshManagedStorage,
                onCleanupOrphanedStorage = onCleanupOrphanedStorage
            )
            SettingsCategoryId.PERMISSIONS -> PermissionsSettingsDetailPane(
                cardShape = cardShape,
                isExactAlarmAllowed = isExactAlarmAllowed,
                liveNotificationsEnabled = liveNotificationsEnabled,
                onLiveNotificationsToggle = onLiveNotificationsToggle,
                blockNotificationSettingsRedirect = blockNotificationSettingsRedirect,
                onBlockNotificationSettingsRedirectToggle = onBlockNotificationSettingsRedirectToggle,
                onOpenLiveActivityDiagnostic = { showLiveActivityDiagnosticDialog = true }
            )
            SettingsCategoryId.APP_INFO -> AppInfoSettingsDetailPane(
                cardShape = cardShape,
                displayVersion = displayVersion,
                onOpenCsatInfoSection = { secIdx ->
                    infoModalSectionIndex = secIdx
                    timerVm.openInfoModal()
                }
            )
            SettingsCategoryId.DEVELOPER -> DeveloperOptionsSection(
                cardShape = cardShape,
                developerModeEnabled = developerModeEnabled,
                onDeveloperModeToggle = onDeveloperModeToggle,
                devDisableLiveNotifications = devDisableLiveNotifications,
                onDevDisableLiveNotificationsToggle = onDevDisableLiveNotificationsToggle,
                playbackLoggingEnabled = playbackLoggingEnabled,
                onPlaybackLoggingToggle = onPlaybackLoggingToggle,
                playbackLoggingAppend = playbackLoggingAppend,
                onPlaybackLoggingAppendToggle = onPlaybackLoggingAppendToggle,
                isLoggingActive = isLoggingActive,
                onLoggingActiveToggle = onLoggingActiveToggle,
                logCategoryStates = logCategoryStates,
                onLogCategoryToggle = onLogCategoryToggle,
                onLogCategoryGroupToggle = onLogCategoryGroupToggle,
                onAllLogCategoriesToggle = onAllLogCategoriesToggle,
                autoSelectAmPmInEditor = autoSelectAmPmInEditor,
                onAutoSelectAmPmInEditorToggle = onAutoSelectAmPmInEditorToggle,
                showBtMacInEditor = showBtMacInEditor,
                onShowBtMacInEditorToggle = onShowBtMacInEditorToggle,
                allGroups = allGroups,
                onCreateTestGroup = onCreateTestGroup,
                onDeleteAllTestGroups = onDeleteAllTestGroups,
                onDeleteSelectedTestGroups = onDeleteSelectedTestGroups,
                testGroupPositionMode = testGroupPositionMode,
                onTestGroupPositionModeChange = onTestGroupPositionModeChange,
                onOpenLiveActivityDiagnostic = { showLiveActivityDiagnosticDialog = true }
            )
        }
    }

    val categoryStatusSummary: (SettingsCategoryId) -> String = remember(
        isKo,
        themeMode,
        dynamicColorEnabled,
        ambientEnabled,
        ambientIntensity,
        csatState.themePref,
        csatState.customConfig.selectedIds.size,
        csatState.bellVolume,
        csatState.englishAudioName,
        csatState.scheduledStartActive,
        audioStreamUsageMode,
        defaultVolume,
        defaultVibrate,
        enableHapticOnToggle,
        globalSearchEnabled,
        enableTempSaveSettings,
        rememberGroupTimeoutMinutes,
        isExactAlarmAllowed,
        liveNotificationsEnabled,
        backupExportPath,
        displayVersion,
        isLoggingActive
    ) {
        { cat ->
            when (cat) {
                SettingsCategoryId.DISPLAY -> {
                    val modeText = when (themeMode) {
                        1 -> if (isKo) "라이트" else "Light"
                        2 -> if (isKo) "다크" else "Dark"
                        else -> if (isKo) "시스템" else "System"
                    }
                    val bellThemeText = when (csatState.themePref) {
                        CsatThemePref.AUTO -> if (isKo) "타종 자동" else "Bell Auto"
                        CsatThemePref.LIGHT -> if (isKo) "타종 라이트" else "Bell Light"
                        CsatThemePref.DARK -> if (isKo) "타종 다크" else "Bell Dark"
                        CsatThemePref.SEPIA -> if (isKo) "타종 세피아" else "Bell Sepia"
                    }
                    val ambText = if (ambientEnabled) {
                        if (isKo) "앰비언트 ${(ambientIntensity * 100).toInt()}%" else "Ambient ${(ambientIntensity * 100).toInt()}%"
                    } else {
                        if (isKo) "앰비언트 꺼짐" else "Ambient Off"
                    }
                    "$modeText · $bellThemeText · $ambText"
                }
                SettingsCategoryId.BELL_PLAYBACK -> {
                    val bellCount = csatState.customConfig.selectedIds.size
                    val bellVolPct = (csatState.bellVolume * 100f).roundToInt()
                    val audioTag = if (csatState.englishAudioName != null) {
                        if (isKo) "듣기 등록됨" else "Audio Set"
                    } else if (csatState.scheduledStartActive) {
                        if (isKo) "시작 예약 활성" else "Scheduled"
                    } else {
                        if (audioStreamUsageMode == "USAGE_ALARM") {
                            if (isKo) "알람 스트림" else "Alarm Stream"
                        } else {
                            if (isKo) "미디어 스트림" else "Media Stream"
                        }
                    }
                    if (isKo) "타종 ${bellCount}개 · 음량 ${bellVolPct}% · $audioTag" else "$bellCount bells · Vol ${bellVolPct}% · $audioTag"
                }
                SettingsCategoryId.VIBRATION -> when {
                    defaultVibrate && enableHapticOnToggle -> if (isKo) "알람 동시 진동 · 내비게이션 햅틱 켜짐" else "Schedule vibration & haptics on"
                    defaultVibrate -> if (isKo) "알람 동시 진동만 켜짐" else "Schedule vibration only"
                    enableHapticOnToggle -> if (isKo) "내비게이션 · 터치 햅틱만 켜짐" else "Navigation & touch haptics only"
                    else -> if (isKo) "모든 진동 꺼짐" else "All vibrations off"
                }
                SettingsCategoryId.CONVENIENCE -> {
                    val searchLabel = if (globalSearchEnabled) {
                        if (isKo) "통합 검색" else "Global Search"
                    } else {
                        if (isKo) "탭 내 검색" else "In-Tab Search"
                    }
                    val memLabel = if (enableTempSaveSettings && rememberGroupTimeoutMinutes > 0) {
                        if (isKo) "${rememberGroupTimeoutMinutes}분 기억" else "Remember ${rememberGroupTimeoutMinutes}m"
                    } else {
                        if (isKo) "기억 안 함" else "Don't remember"
                    }
                    "$searchLabel · $memLabel"
                }
                SettingsCategoryId.DATA_MANAGEMENT -> {
                    val pathSummary = if (backupExportPath.isNullOrEmpty()) {
                        if (isKo) "기본 Download 백업" else "Default Download Folder"
                    } else {
                        if (isKo) "지정 폴더 백업" else "Custom Backup Folder"
                    }
                    if (isKo) "사운드 목록 관리 · $pathSummary" else "Sound Library · $pathSummary"
                }
                SettingsCategoryId.PERMISSIONS -> {
                    val exactLabel = if (isExactAlarmAllowed) {
                        if (isKo) "정확 알람 허용" else "Exact Alarm Allowed"
                    } else {
                        if (isKo) "권한 확인 필요" else "Permission Needed"
                    }
                    val liveLabel = if (liveNotificationsEnabled) {
                        if (isKo) "실시간 알림 켜짐" else "Live Updates On"
                    } else {
                        if (isKo) "실시간 알림 꺼짐" else "Live Updates Off"
                    }
                    "$exactLabel · $liveLabel"
                }
                SettingsCategoryId.APP_INFO -> if (isKo) "수능 타종 정보 · 버전 $displayVersion" else "CSAT Bell Info · v$displayVersion"
                SettingsCategoryId.DEVELOPER -> if (isLoggingActive) {
                    if (isKo) "개발자 진단 활성 · 로깅 기록 중" else "Developer Diagnostics · Logging Active"
                } else {
                    if (isKo) "개발자 진단 및 테스트 도구" else "Developer Diagnostics & Test Tools"
                }
            }
        }
    }

    BackHandler(enabled = csatState.isBuilderOpen || csatState.isInfoModalOpen) {
        when {
            csatState.isBuilderOpen -> timerVm.closeBuilder()
            csatState.isInfoModalOpen -> timerVm.closeInfoModal()
        }
    }

    val isSettingsDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val modalPalette = remember(isSettingsDark) {
        CsatPalettes.resolve(
            pref = if (isSettingsDark) CsatThemePref.DARK else CsatThemePref.LIGHT,
            systemIsDark = isSettingsDark
        )
    }
    val settingsModalBlurRadius by animateDpAsState(
        targetValue = if (csatState.isBuilderOpen || csatState.isInfoModalOpen) 18.dp else 0.dp,
        animationSpec = tween(240),
        label = "settingsModalBlurRadius"
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val modalMetrics = remember(maxWidth, maxHeight) {
            CsatAdaptiveMetrics.from(maxWidth, maxHeight)
        }

        BasePageLayout(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settingsModalBlurRadius > 0.dp) {
                        Modifier.blur(settingsModalBlurRadius)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (isWideScreen) {
                // 🖥️ 태블릿 및 폴더블 내부 대화면: 상단 공통 헤더 아래에서 좌측(예약 관리 + 8대 카테고리)과 우측(하위 세부정보) 수평 라인 1:1 정렬
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_tablet_two_pane")
                ) {
                    TopSafeZoneSpacer()
                    BasePageHeader(
                        title = tr("설정", "Settings"),
                        description = tr("좌측 항목을 선택하면 우측에서 세부 옵션을 바로 제어할 수 있습니다.", "Select a category on the left to configure details on the right."),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        // 좌측 영역 (상위 영역): 최상단 독립 카드(예약 관리) + 8대 카테고리 목록
                        SettingsMasterListPane(
                            categories = visibleCategories,
                            selectedCategory = resolvedWideCategory,
                            isTwoPane = true,
                            enableHaptic = enableHapticOnToggle,
                            statusSummaryProvider = categoryStatusSummary,
                            onSelectCategory = { cat -> updateSelectedCategory(cat) },
                            onOpenReservation = onOpenReservation,
                            cardShape = cardShape,
                            topContentPadding = 18.dp,
                            bottomContentPadding = 44.dp,
                            modifier = Modifier
                                .weight(0.40f)
                                .widthIn(min = 268.dp, max = 396.dp)
                                .fillMaxHeight()
                        )

                        // 우측 영역 (하위 영역): 최상단 라인을 좌측 최상단 카드와 1:1 정렬
                        Box(
                            modifier = Modifier
                                .weight(0.60f)
                                .fillMaxHeight()
                                .testTag("settings_tablet_detail_pane")
                        ) {
                            AnimatedContent(
                                targetState = resolvedWideCategory,
                                transitionSpec = {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                },
                                label = "tabletSettingsDetailTransition",
                                modifier = Modifier.fillMaxSize()
                            ) { activeCategory ->
                                if (activeCategory == null) {
                                    Spacer(modifier = Modifier.fillMaxSize())
                                } else {
                                    val detailScrollState = rememberScrollState()
                                    BindScrollToClothTracker(detailScrollState.isScrollInProgress)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(detailScrollState)
                                            .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 52.dp)
                                    ) {
                                        SettingsDetailBannerHeader(
                                            category = activeCategory,
                                            summary = categoryStatusSummary(activeCategory)
                                        )
                                        Spacer(modifier = Modifier.height(20.dp))
                                        renderDetailContent(activeCategory)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 📱 스마트폰 화면: 단일 영역(Single-Pane) 목록 → 세부정보 전환 구조
                BackHandler(enabled = resolvedMobileDetailCategory != null && !csatState.isBuilderOpen && !csatState.isInfoModalOpen) {
                    updateMobileDetailCategory(null)
                }

                AnimatedContent(
                    targetState = resolvedMobileDetailCategory,
                    transitionSpec = {
                        if (targetState != null && initialState == null) {
                            (slideInHorizontally(tween(230)) { fullW -> fullW / 4 } + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(tween(200)) { fullW -> -fullW / 6 } + fadeOut(tween(150)))
                        } else if (targetState == null && initialState != null) {
                            (slideInHorizontally(tween(220)) { fullW -> -fullW / 5 } + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(tween(200)) { fullW -> fullW / 4 } + fadeOut(tween(150)))
                        } else {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                        }
                    },
                    label = "mobileSettingsListDetailTransition",
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_mobile_single_pane")
                ) { mobileDetailCat ->
                    if (mobileDetailCat == null) {
                        SettingsMasterListPane(
                            categories = visibleCategories,
                            selectedCategory = null,
                            isTwoPane = false,
                            enableHaptic = enableHapticOnToggle,
                            statusSummaryProvider = categoryStatusSummary,
                            onSelectCategory = { cat -> updateMobileDetailCategory(cat) },
                            onOpenReservation = onOpenReservation,
                            cardShape = cardShape,
                            topContentPadding = 0.dp,
                            bottomContentPadding = AppDesignDimensions.BottomNavContentPadding,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val mobileDetailScroll = rememberScrollState()
                        BindScrollToClothTracker(mobileDetailScroll.isScrollInProgress)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(mobileDetailScroll)
                                .padding(start = 12.dp, end = 12.dp, bottom = AppDesignDimensions.BottomNavContentPadding)
                        ) {
                            TopSafeZoneSpacer()
                            Spacer(modifier = Modifier.height(6.dp))
                            SettingsMobileDetailHeader(
                                category = mobileDetailCat,
                                onBack = { updateMobileDetailCategory(null) }
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            renderDetailContent(mobileDetailCat)
                        }
                    }
                }
            }
        }

        // 타종 영역 · 타종 선택 구성 3단계 빌더 모달 (02. 타종 및 재생에서 실행)
        CsatBuilderModal(
            state = csatState,
            palette = modalPalette,
            metrics = modalMetrics,
            previewState = csatState.previewState,
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeBuilder,
            onSetStep = timerVm::setBuilderStep,
            onMutateDraft = timerVm::mutateBuilderDraft,
            onUndo = timerVm::undoBuilderDraft,
            onRedo = timerVm::redoBuilderDraft,
            onApplyBookmarkToDraft = { bm -> timerVm.applyBookmark(bm, toDraftOnly = true) },
            onSaveDraftAsBookmark = { name -> timerVm.saveCurrentAsBookmark(name, useBuilderDraft = true) },
            onCreateFolder = timerVm::createBookmarkFolder,
            onSelectBookmarkFolder = timerVm::setActiveBookmarkFolder,
            onRequestSave = timerVm::requestSaveBuilderDraft,
            onDismissRunningConfirm = timerVm::dismissRunningSaveConfirm,
            onConfirmRunningSave = timerVm::confirmRunningSaveAndRestart,
            onDeleteBookmark = timerVm::deleteBookmarkWithUndo,
            onMoveBookmarkToFolder = timerVm::moveBookmarkToFolder,
            onRenameFolder = timerVm::renameBookmarkFolder,
            onDeleteFolder = timerVm::deleteBookmarkFolder,
            onSaveDraftBookmarkToFolder = { name, folderId ->
                timerVm.saveCurrentAsBookmark(name = name, folderId = folderId, useBuilderDraft = true)
            }
        )

        // 수능 타종 정보 모달 (07. 앱 정보 -> 전체 시간표 / 타종 정보 / 타종·버전 정보)
        CsatInfoModal(
            isOpen = csatState.isInfoModalOpen,
            previewState = csatState.previewState,
            developerModeEnabled = developerModeEnabled,
            audioController = timerVm.audioController,
            palette = modalPalette,
            metrics = modalMetrics,
            onJumpToNodeId = { nodeId ->
                timerVm.closeInfoModal()
                timerVm.setStopwatchMode(false)
                timerVm.startFromTimetableNodeId(nodeId)
                onNavigateToTab(NavigationViewModel.BELL_TAB_INDEX)
            },
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeInfoModal,
            activeNodeId = csatState.activePreset.steps.getOrNull(csatState.currentStepIndex)?.nodeId,
            englishAudioName = csatState.englishAudioName,
            initialSectionIndex = infoModalSectionIndex
        )

        // 타종 설정 작업 피드백 토스트 오버레이
        CsatToastOverlay(
            message = csatState.toastMessage,
            palette = modalPalette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        )
    }

    if (showLiveActivityDiagnosticDialog) {
        LiveActivityDiagnosticDialog(
            isLiveNotificationEnabledInApp = liveNotificationsEnabled,
            onToggleLiveNotificationInApp = onLiveNotificationsToggle,
            onDismiss = { showLiveActivityDiagnosticDialog = false }
        )
    }

    if (showExportDialog) {
        ExportDataDialog(
            allSchedules = allSchedules,
            allGroups = allGroups,
            allCustomSounds = allCustomSounds,
            developerModeEnabled = developerModeEnabled,
            onConfirm = { selectedAlarms, selectedGroups, selectedSounds, settings, dev ->
                onExportBackup(selectedAlarms, selectedGroups, selectedSounds, settings, dev)
                showExportDialog = false
            },
            onDismiss = { showExportDialog = false }
        )
    }
}

@Composable
private fun SettingsMasterListPane(
    categories: List<SettingsCategoryId>,
    selectedCategory: SettingsCategoryId?,
    isTwoPane: Boolean,
    enableHaptic: Boolean,
    statusSummaryProvider: (SettingsCategoryId) -> String,
    onSelectCategory: (SettingsCategoryId?) -> Unit,
    onOpenReservation: () -> Unit,
    cardShape: Shape,
    topContentPadding: androidx.compose.ui.unit.Dp = 0.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val masterListState = rememberLazyListState()
    BindScrollToClothTracker(masterListState.isScrollInProgress)
    val localView = LocalView.current
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        state = masterListState,
        modifier = modifier.testTag("settings_master_list"),
        contentPadding = PaddingValues(
            start = if (isTwoPane) 8.dp else 0.dp,
            end = if (isTwoPane) 8.dp else 0.dp,
            top = topContentPadding,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (!isTwoPane) {
            item(key = "master_header", contentType = "header") {
                TopSafeZoneSpacer()
                BasePageHeader(
                    title = tr("설정", "Settings"),
                    description = tr("원하는 항목을 선택하여 세부 설정을 변경합니다.", "Select a category to adjust its settings.")
                )
            }
        }

        // 최상단 독립 카드: 예약 관리 (별도 화면 이동)
        item(key = "reservation_quick_nav", contentType = "quick_nav") {
            SettingsReservationQuickNavCard(
                onClick = {
                    NavHapticHelper.performNavTabSwitchHaptic(
                        view = localView,
                        haptic = haptic,
                        enabled = enableHaptic,
                        isGestureStep = false,
                        targetTab = NavigationViewModel.RESERVATION_TAB_INDEX
                    )
                    onOpenReservation()
                }
            )
        }

        items(
            items = categories,
            key = { it.name },
            contentType = { "master_category" }
        ) { category ->
            val isSelected = isTwoPane && selectedCategory == category
            SettingsMasterCategoryCard(
                category = category,
                summaryText = statusSummaryProvider(category),
                isSelected = isSelected,
                shape = CircleShape,
                onClick = {
                    NavHapticHelper.performNavTabSwitchHaptic(
                        view = localView,
                        haptic = haptic,
                        enabled = enableHaptic,
                        isGestureStep = false,
                        targetTab = 5
                    )
                    if (isTwoPane && isSelected) {
                        onSelectCategory(null)
                    } else {
                        onSelectCategory(category)
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsReservationQuickNavCard(
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val iconCircleBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)
    val badgeBg = if (isDark) Color(0xFF2D2D2D) else Color(0xFFEEEEEE)
    SettingsClothCard(
        id = "settings_reservation_quick_nav",
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .testTag("settings_reservation_quick_nav"),
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.98f,
        isSelected = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 15.dp),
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
                            id = "settings_reservation_quick_nav_icon",
                            lift = 0.52f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(iconCircleBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.EventNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = tr("예약 관리", "Schedule Manager"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = CircleShape,
                            color = badgeBg
                        ) {
                            Text(
                                text = tr("별도 화면", "Screen"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tr("시간별 사운드 예약 및 그룹 관리 화면으로 이동합니다.", "Open the dedicated sound schedule and group manager."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = tr("예약 관리 화면 열기", "Open schedule manager"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsMasterCategoryCard(
    category: SettingsCategoryId,
    summaryText: String,
    isSelected: Boolean,
    shape: Shape,
    onClick: () -> Unit
) {
    SettingsClothCard(
        id = "settings_master_cat_${category.name}",
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .testTag("settings_category_${category.name}"),
        shape = shape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.98f,
        isSelected = isSelected
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .settingsClothPill(
                            id = "settings_master_icon_${category.name}",
                            lift = 0.50f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = null,
                        tint = if (isSelected)
                            MaterialTheme.colorScheme.onSurface
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = category.localizedTitle(),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = tr("${category.localizedTitle()} 열기", "Open ${category.localizedTitle()}"),
                tint = if (isSelected)
                    MaterialTheme.colorScheme.onSurface
                else
                    MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsDetailBannerHeader(
    category: SettingsCategoryId,
    summary: String
) {
    SettingsClothCard(
        id = "settings_detail_banner_${category.name}",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.98f,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .settingsClothPill(
                        id = "settings_banner_icon_${category.name}",
                        lift = 0.52f,
                        shape = ClothLiftShape.Circle
                    )
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.localizedTitle(),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsMobileDetailHeader(
    category: SettingsCategoryId,
    onBack: () -> Unit
) {
    SettingsClothCard(
        id = "settings_mobile_header_${category.name}",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.98f,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            FilledTonalIconButton(
                onClick = onBack,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .settingsClothPill(
                        id = "settings_mobile_back_btn",
                        lift = 0.58f,
                        shape = ClothLiftShape.Circle
                    )
                    .testTag("settings_detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = tr("설정 목록으로 돌아가기", "Back to settings list")
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
            ) {
                Text(
                    text = category.localizedTitle(),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = category.localizedShortDescription(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun checkExactAlarmPermission(localContext: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val alarmManager = localContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.canScheduleExactAlarms()
    } else {
        true
    }
}
