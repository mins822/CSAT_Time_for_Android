package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.alarm.LogCategory
import com.example.alarm.LogCategoryGroup
import com.example.ui.AllServicesActivityLauncher
import com.example.data.local.AppStorageManager
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageLayout
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.screens.timer.CsatBuilderModal
import com.example.ui.screens.timer.CsatInfoModal
import com.example.ui.screens.timer.CsatPalettes
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerUiState
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.screens.timer.CsatToastOverlay
import com.example.ui.utils.NavHapticHelper
import com.example.ui.viewmodel.NavigationViewModel
import com.example.update.PlayUpdateUiState
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 전체 서비스(All Services) 최상위 화면:
 * - 시험 운영 / 학습 관리 / 일정 관리 3대 최상위 범주를 기본 펼침 상태로 제공
 * - 시험 운영(타종 관리, 시험장 모드, 타종 음원 관리, 시험 진행 시간표), 학습 관리(학습 계획, 학습 기록, 진도 관리, 과목 관리),
 *   일정 관리(시험 및 모의고사 일정, 수업 및 학원 일정, 개인 일정, D-Day, 일정 알림) 계층 연결
 * - 우측 상단 바로가기(⚙ 설정 / 📅 예약)로 종속 설정 화면 및 예약 화면 즉시 진입
 */
@Composable
fun AllServicesScreen(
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
    progressAllDisplayMode: com.example.data.model.progress.ProgressAllDisplayMode = com.example.data.model.progress.ProgressAllDisplayMode.SIDE_BY_SIDE,
    onProgressAllDisplayModeChange: (com.example.data.model.progress.ProgressAllDisplayMode) -> Unit = {},
    progressPrimaryFirstType: com.example.data.model.progress.MaterialType = com.example.data.model.progress.MaterialType.COURSE,
    onProgressPrimaryFirstTypeChange: (com.example.data.model.progress.MaterialType) -> Unit = {},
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
        includeDeveloperSettings: Boolean,
        includeLearningData: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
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
    onBackToMain: () -> Unit = { onNavigateToTab(NavigationViewModel.BELL_TAB_INDEX) },
    csatTimerVm: CsatTimerViewModel? = null,
    allServicesDestinationKey: String? = null,
    onAllServicesDestinationChange: (String?) -> Unit = {},
    expandedServiceCategoriesEncoded: String = ServiceCategoryId.encodeExpandedSet(ServiceCategoryId.defaultExpandedIds),
    onToggleServiceCategoryExpanded: (String) -> Unit = {},
    selectedSettingsCategoryId: String? = null,
    onSelectSettingsCategoryId: ((String?) -> Unit)? = null,
    mobileSettingsDetailCategoryId: String? = null,
    onMobileSettingsDetailCategoryChange: ((String?) -> Unit)? = null,
    useFloatingTopExitButton: Boolean = false,
    playUpdateUiState: PlayUpdateUiState = PlayUpdateUiState(),
    onCheckForPlayUpdate: () -> Unit = {},
    onStartPlayUpdate: () -> Unit = {},
    onCompletePlayUpdate: () -> Unit = {},
    onOpenPlayStoreListing: () -> Unit = {},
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

    // SAF Launchers (타종 관리 > 영어 듣기 평가 관리 & 타종 구성 JSON)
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
    var pendingProgressMaterialId by remember { mutableStateOf<String?>(null) }
    var pendingSubjectId by remember { mutableStateOf<String?>(null) }

    val destination = remember(allServicesDestinationKey) {
        AllServicesDestination.deserialize(allServicesDestinationKey)
    }
    val expandedCategories = remember(expandedServiceCategoriesEncoded) {
        ServiceCategoryId.decodeExpandedSet(expandedServiceCategoriesEncoded)
    }

    // 검색 결과 선택 시 시험 운영 하위 화면 또는 종속 설정 화면으로 즉시 라우팅
    LaunchedEffect(pendingScrollIndex, developerModeEnabled) {
        pendingScrollIndex?.let { index ->
            if (SettingsCategoryId.isExamOperationSearchIndex(index)) {
                val examItem = SettingsCategoryId.examOperationItemForSearchIndex(index)
                    ?: ExamOperationItemId.BELL_MANAGEMENT
                if (isWideScreen) {
                    autoExpandPresets = (index == SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
                    autoExpandJson = (index == SettingsCategoryId.SEARCH_INDEX_BELL_JSON)
                    onAllServicesDestinationChange(AllServicesDestination.ExamOperation(examItem).serialize())
                } else {
                    AllServicesActivityLauncher.launchExamOperation(localContext, examItem)
                }
                onResetScrollIndex()
            } else {
                val targetCategory = SettingsCategoryId.fromSearchScrollIndex(index, developerModeEnabled)
                onSelectSettingsCategoryId?.invoke(targetCategory.name)
                onMobileSettingsDetailCategoryChange?.invoke(targetCategory.name)
                onAllServicesDestinationChange(AllServicesDestination.Settings.serialize())
                onResetScrollIndex()
            }
        }
    }

    BackHandler(enabled = csatState.isBuilderOpen || csatState.isInfoModalOpen) {
        when {
            csatState.isBuilderOpen -> timerVm.closeBuilder()
            csatState.isInfoModalOpen -> timerVm.closeInfoModal()
        }
    }

    val isSubItemDetailOpen = destination is AllServicesDestination.ExamOperation ||
        destination is AllServicesDestination.Learning ||
        destination is AllServicesDestination.Schedule
    BackHandler(enabled = isSubItemDetailOpen && !csatState.isBuilderOpen && !csatState.isInfoModalOpen) {
        onAllServicesDestinationChange(null)
    }

    val isDarkChrome = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val modalPalette = remember(isDarkChrome) {
        CsatPalettes.resolve(
            pref = if (isDarkChrome) CsatThemePref.DARK else CsatThemePref.LIGHT,
            systemIsDark = isDarkChrome
        )
    }
    val modalBlurRadius by animateDpAsState(
        targetValue = if (csatState.isBuilderOpen || csatState.isInfoModalOpen) 18.dp else 0.dp,
        animationSpec = tween(240),
        label = "allServicesModalBlurRadius"
    )

    val renderExamOperationDetail: @Composable (ExamOperationItemId) -> Unit = { examItem ->
        when (examItem) {
            ExamOperationItemId.BELL_MANAGEMENT -> ExamOperationBellManagementPane(
                cardShape = cardShape,
                csatState = csatState,
                autoExpandJson = autoExpandJson,
                autoExpandPresets = autoExpandPresets,
                onOpenBuilder = { timerVm.openBuilder(initialStep = 1) },
                onExportJson = { exportJsonLauncher.launch("csat_bell_settings.json") },
                onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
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
                onToggleKeepScreenOn = timerVm::setKeepScreenOn
            )
            ExamOperationItemId.EXAM_HALL_MODE -> ExamHallModeDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                onToggleExamHallEnabled = timerVm::setExamHallEnabled,
                onToggleStandalonePreview = timerVm::toggleExamHallStandalone,
                onTestExamHallSound = timerVm::testExamHallSound,
                onReseedSchedule = timerVm::reseedExamHallSchedule,
                onSelectSeat = timerVm::selectExamHallSeat,
                onVolumeChange = timerVm::setExamHallVolume,
                onStudentCountChange = timerVm::setExamHallStudentCount,
                onToggleAmbientAir = timerVm::setExamHallAmbientAir
            )
            ExamOperationItemId.BELL_SOUND_MANAGEMENT -> BellSoundManagementDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                onBellVolumeChange = timerVm::setBellVolume,
                audioStreamUsageMode = audioStreamUsageMode,
                onAudioStreamUsageModeChange = onAudioStreamUsageModeChange,
                defaultVolume = defaultVolume,
                onDefaultVolumeChange = onDefaultVolumeChange,
                isTestingSound = isTestingSound,
                onTestPlaySound = onTestPlaySound,
                onStopTestSound = onStopTestSound,
                onPickEnglishAudio = { englishAudioPicker.launch(arrayOf("audio/*")) },
                onClearEnglishAudio = { timerVm.setEnglishAudioFile(null, null) },
                onEnglishVolumeChange = timerVm::setEnglishVolume,
                onOpenSoundLibrary = { onNavigateToTab(4) }
            )
            ExamOperationItemId.EXAM_TIMETABLE -> ExamTimetableDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                onSelectTimetableMode = timerVm::setTimetableMode,
                onScheduleTimeChange = timerVm::setScheduledStartHm,
                onToggleScheduleActive = timerVm::toggleScheduledStart,
                onOpenTimetableInfo = {
                    infoModalSectionIndex = 0
                    timerVm.openInfoModal()
                },
                onOpenBuilder = { timerVm.openBuilder(initialStep = 1) }
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val modalMetrics = remember(maxWidth, maxHeight) {
            CsatAdaptiveMetrics.from(maxWidth, maxHeight)
        }

        val contentModifier = Modifier
            .fillMaxSize()
            .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && modalBlurRadius > 0.dp) {
                    Modifier.blur(modalBlurRadius)
                } else {
                    Modifier
                }
            )

        AnimatedContent(
            targetState = destination is AllServicesDestination.Settings,
            transitionSpec = {
                (fadeIn(tween(180)) togetherWith fadeOut(tween(130)))
                    .using(SizeTransform(clip = false))
            },
            label = "allServicesSettingsLayerTransition",
            modifier = contentModifier
        ) { isSettingsDestination ->
        if (isSettingsDestination) {
            SettingsScreen(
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
                defaultVibrate = defaultVibrate,
                onDefaultVibrateToggle = onDefaultVibrateToggle,
                enableHapticOnToggle = enableHapticOnToggle,
                onEnableHapticOnToggleToggle = onEnableHapticOnToggleToggle,
                onUnifiedVibrationMasterToggle = onUnifiedVibrationMasterToggle,
                defaultVolume = defaultVolume,
                onDefaultVolumeChange = onDefaultVolumeChange,
                rememberGroupTimeoutMinutes = rememberGroupTimeoutMinutes,
                enableTempSaveSettings = enableTempSaveSettings,
                onEnableTempSaveSettingsToggle = onEnableTempSaveSettingsToggle,
                playbackLoggingEnabled = playbackLoggingEnabled,
                onPlaybackLoggingToggle = onPlaybackLoggingToggle,
                logCategoryStates = logCategoryStates,
                onLogCategoryToggle = onLogCategoryToggle,
                onLogCategoryGroupToggle = onLogCategoryGroupToggle,
                onAllLogCategoriesToggle = onAllLogCategoriesToggle,
                playbackLoggingAppend = playbackLoggingAppend,
                onPlaybackLoggingAppendToggle = onPlaybackLoggingAppendToggle,
                isLoggingActive = isLoggingActive,
                onLoggingActiveToggle = onLoggingActiveToggle,
                activationFailureMessage = activationFailureMessage,
                developerModeEnabled = developerModeEnabled,
                onDeveloperModeToggle = onDeveloperModeToggle,
                autoSelectAmPmInEditor = autoSelectAmPmInEditor,
                onAutoSelectAmPmInEditorToggle = onAutoSelectAmPmInEditorToggle,
                showBtMacInEditor = showBtMacInEditor,
                onShowBtMacInEditorToggle = onShowBtMacInEditorToggle,
                testGroupPositionMode = testGroupPositionMode,
                onTestGroupPositionModeChange = onTestGroupPositionModeChange,
                onCreateTestGroup = onCreateTestGroup,
                allGroups = allGroups,
                allSchedules = allSchedules,
                allCustomSounds = allCustomSounds,
                onDeleteAllTestGroups = onDeleteAllTestGroups,
                onDeleteSelectedTestGroups = onDeleteSelectedTestGroups,
                globalSearchEnabled = globalSearchEnabled,
                onGlobalSearchToggle = onGlobalSearchToggle,
                gestureSearchEnabled = gestureSearchEnabled,
                onGestureSearchToggle = onGestureSearchToggle,
                progressAllDisplayMode = progressAllDisplayMode,
                onProgressAllDisplayModeChange = onProgressAllDisplayModeChange,
                progressPrimaryFirstType = progressPrimaryFirstType,
                onProgressPrimaryFirstTypeChange = onProgressPrimaryFirstTypeChange,
                blockNotificationSettingsRedirect = blockNotificationSettingsRedirect,
                onBlockNotificationSettingsRedirectToggle = onBlockNotificationSettingsRedirectToggle,
                liveNotificationsEnabled = liveNotificationsEnabled,
                onLiveNotificationsToggle = onLiveNotificationsToggle,
                devDisableLiveNotifications = devDisableLiveNotifications,
                onDevDisableLiveNotificationsToggle = onDevDisableLiveNotificationsToggle,
                onRememberGroupTimeoutChange = onRememberGroupTimeoutChange,
                isTestingSound = isTestingSound,
                testingSoundUri = testingSoundUri,
                onTestPlaySound = onTestPlaySound,
                backupExportPath = backupExportPath,
                onSetBackupExportPath = onSetBackupExportPath,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
                onRestoreFileSelected = onRestoreFileSelected,
                onImportAudioFile = onImportAudioFile,
                onDeleteCustomSound = onDeleteCustomSound,
                onExportCustomSounds = onExportCustomSounds,
                managedStorageSnapshot = managedStorageSnapshot,
                onRefreshManagedStorage = onRefreshManagedStorage,
                onCleanupOrphanedStorage = onCleanupOrphanedStorage,
                onStopTestSound = onStopTestSound,
                audioStreamUsageMode = audioStreamUsageMode,
                onAudioStreamUsageModeChange = onAudioStreamUsageModeChange,
                pendingScrollIndex = pendingScrollIndex,
                onResetScrollIndex = onResetScrollIndex,
                onNavigateToTab = onNavigateToTab,
                onBackToAllServices = { onAllServicesDestinationChange(null) },
                onOpenCsatInfoSection = { secIdx ->
                    infoModalSectionIndex = secIdx
                    timerVm.openInfoModal()
                },
                csatTimerVm = timerVm,
                selectedCategoryId = selectedSettingsCategoryId,
                onSelectCategoryId = onSelectSettingsCategoryId,
                mobileDetailCategoryId = mobileSettingsDetailCategoryId,
                onMobileDetailCategoryChange = onMobileSettingsDetailCategoryChange,
                hideInlineBackButtons = useFloatingTopExitButton,
                playUpdateUiState = playUpdateUiState,
                onCheckForPlayUpdate = onCheckForPlayUpdate,
                onStartPlayUpdate = onStartPlayUpdate,
                onCompletePlayUpdate = onCompletePlayUpdate,
                onOpenPlayStoreListing = onOpenPlayStoreListing,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            BasePageLayout(
                horizontalPadding = 0.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                val screenHorizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
                val openSettingsAt: (SettingsCategoryId?) -> Unit = { cat ->
                    if (cat != null) {
                        onSelectSettingsCategoryId?.invoke(cat.name)
                        onMobileSettingsDetailCategoryChange?.invoke(cat.name)
                    } else {
                        onMobileSettingsDetailCategoryChange?.invoke(null)
                    }
                    onAllServicesDestinationChange(AllServicesDestination.Settings.serialize())
                }

                if (isWideScreen) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("all_services_tablet_two_pane")
                    ) {
                        TopSafeZoneSpacer()
                        AllServicesHeader(
                            title = tr("전체 서비스", "All Services"),
                            subtitle = tr(
                                "시험 운영, 학습 관리, 일정 관리 서비스를 한곳에서 이용합니다.",
                                "Access Exam Operation, Learning Management, and Schedule Management."
                            ),
                            onOpenSettings = { openSettingsAt(null) },
                            onOpenReservation = onOpenReservation,
                            modifier = Modifier.padding(horizontal = screenHorizontalPadding)
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        var measuredSeamXPx by remember { mutableFloatStateOf(0f) }
                        val seamAnimatable = remember { Animatable(0f) }
                        var seamInitialized by remember { mutableStateOf(false) }
                        LaunchedEffect(measuredSeamXPx) {
                            if (measuredSeamXPx > 0f) {
                                if (!seamInitialized) {
                                    seamAnimatable.snapTo(measuredSeamXPx)
                                    seamInitialized = true
                                } else {
                                    seamAnimatable.animateTo(
                                        targetValue = measuredSeamXPx,
                                        animationSpec = tween(durationMillis = 200)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                AllServicesHubListPane(
                                    destination = destination,
                                    expandedCategories = expandedCategories,
                                    onToggleCategoryExpand = onToggleServiceCategoryExpanded,
                                    csatState = csatState,
                                    audioStreamUsageMode = audioStreamUsageMode,
                                    enableHaptic = enableHapticOnToggle,
                                    isTwoPane = true,
                                    cardShape = cardShape,
                                    startContentPadding = screenHorizontalPadding,
                                    endContentPadding = 12.dp,
                                    topContentPadding = 24.dp,
                                    bottomContentPadding = 44.dp,
                                    onSelectExamOperationItem = { item ->
                                        val isAlreadySelected = (destination as? AllServicesDestination.ExamOperation)?.item == item
                                        onAllServicesDestinationChange(
                                            if (isAlreadySelected) null else AllServicesDestination.ExamOperation(item).serialize()
                                        )
                                    },
                                    onSelectLearningItem = { item ->
                                        val isAlreadySelected = (destination as? AllServicesDestination.Learning)?.item == item
                                        onAllServicesDestinationChange(
                                            if (isAlreadySelected) null else AllServicesDestination.Learning(item).serialize()
                                        )
                                    },
                                    onSelectScheduleItem = { item ->
                                        val isAlreadySelected = (destination as? AllServicesDestination.Schedule)?.item == item
                                        onAllServicesDestinationChange(
                                            if (isAlreadySelected) null else AllServicesDestination.Schedule(item).serialize()
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(0.40f)
                                        .widthIn(min = 268.dp, max = 420.dp)
                                        .fillMaxHeight()
                                        .onGloballyPositioned { coords ->
                                            val rightEdge = coords.positionInParent().x + coords.size.width
                                            if (abs(measuredSeamXPx - rightEdge) > 0.5f) {
                                                measuredSeamXPx = rightEdge
                                            }
                                        }
                                )

                            Box(
                                modifier = Modifier
                                    .weight(0.60f)
                                    .fillMaxHeight()
                                    .testTag("all_services_tablet_detail_pane")
                            ) {
                                AnimatedContent(
                                    targetState = destination,
                                    transitionSpec = {
                                        (fadeIn(tween(180)) togetherWith fadeOut(tween(140)))
                                            .using(SizeTransform(clip = false))
                                    },
                                    label = "tabletAllServicesDetailTransition",
                                    modifier = Modifier.fillMaxSize()
                                ) { activeDest ->
                                    when (activeDest) {
                                        is AllServicesDestination.ExamOperation -> {
                                            val detailScroll = rememberScrollState()
                                            BindScrollToClothTracker(detailScroll.isScrollInProgress)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(detailScroll)
                                                    .padding(
                                                        start = screenHorizontalPadding,
                                                        end = screenHorizontalPadding,
                                                        top = 24.dp,
                                                        bottom = 52.dp
                                                    )
                                            ) {
                                                AllServicesSubDetailHeader(
                                                    title = activeDest.item.localizedTitle(),
                                                    subtitle = activeDest.item.localizedShortDescription(),
                                                    icon = activeDest.item.icon,
                                                    showBackButton = false,
                                                    onBack = {}
                                                )
                                                Spacer(modifier = Modifier.height(20.dp))
                                                renderExamOperationDetail(activeDest.item)
                                            }
                                        }
                                        is AllServicesDestination.Learning -> {
                                            val detailScroll = rememberScrollState()
                                            val scrollScope = rememberCoroutineScope()
                                            BindScrollToClothTracker(detailScroll.isScrollInProgress)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(detailScroll)
                                                    .padding(top = 24.dp, bottom = 52.dp)
                                            ) {
                                                AllServicesSubDetailHeader(
                                                    title = activeDest.item.localizedTitle(),
                                                    subtitle = activeDest.item.localizedShortDescription(),
                                                    icon = activeDest.item.icon,
                                                    showBackButton = false,
                                                    onBack = {},
                                                    modifier = Modifier.padding(horizontal = screenHorizontalPadding)
                                                )
                                                Spacer(modifier = Modifier.height(20.dp))
                                                LearningManagementPlaceholderPane(
                                                    item = activeDest.item,
                                                    cardShape = cardShape,
                                                    contentHorizontalPadding = screenHorizontalPadding,
                                                    progressAllDisplayMode = progressAllDisplayMode,
                                                    progressPrimaryFirstType = progressPrimaryFirstType,
                                                    pendingProgressMaterialId = pendingProgressMaterialId,
                                                    onConsumedProgressMaterialId = { pendingProgressMaterialId = null },
                                                    pendingSubjectId = pendingSubjectId,
                                                    onConsumedSubjectId = { pendingSubjectId = null },
                                                    onOpenProgressMaterial = { materialId ->
                                                        pendingProgressMaterialId = materialId
                                                        onAllServicesDestinationChange(
                                                            AllServicesDestination.Learning(LearningManagementItemId.PROGRESS_MANAGEMENT).serialize()
                                                        )
                                                    },
                                                    onOpenProgressManagement = {
                                                        onAllServicesDestinationChange(
                                                            AllServicesDestination.Learning(LearningManagementItemId.PROGRESS_MANAGEMENT).serialize()
                                                        )
                                                    },
                                                    onOpenSubjectManagement = { subjectId ->
                                                        pendingSubjectId = subjectId
                                                        onAllServicesDestinationChange(
                                                            AllServicesDestination.Learning(LearningManagementItemId.SUBJECT_MANAGEMENT).serialize()
                                                        )
                                                    },
                                                    onOpenStudyRecords = {
                                                        onAllServicesDestinationChange(
                                                            AllServicesDestination.Learning(LearningManagementItemId.STUDY_RECORD).serialize()
                                                        )
                                                    },
                                                    onRequestScrollToTop = {
                                                        scrollScope.launch { detailScroll.scrollTo(0) }
                                                    }
                                                )
                                            }
                                        }
                                        is AllServicesDestination.Schedule -> {
                                            val detailScroll = rememberScrollState()
                                            BindScrollToClothTracker(detailScroll.isScrollInProgress)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(detailScroll)
                                                    .padding(
                                                        start = screenHorizontalPadding,
                                                        end = screenHorizontalPadding,
                                                        top = 24.dp,
                                                        bottom = 52.dp
                                                    )
                                            ) {
                                                AllServicesSubDetailHeader(
                                                    title = activeDest.item.localizedTitle(),
                                                    subtitle = activeDest.item.localizedShortDescription(),
                                                    icon = activeDest.item.icon,
                                                    showBackButton = false,
                                                    onBack = {}
                                                )
                                                Spacer(modifier = Modifier.height(20.dp))
                                                ScheduleManagementPlaceholderPane(
                                                    item = activeDest.item,
                                                    cardShape = cardShape,
                                                    onOpenReservation = onOpenReservation
                                                )
                                            }
                                        }
                                        else -> Spacer(modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                            }

                            AllServicesPaneSeamEffect(
                                seamXPxProvider = { seamAnimatable.value },
                                modifier = Modifier.align(Alignment.CenterStart)
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = {
                            (fadeIn(tween(180)) togetherWith fadeOut(tween(130)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "mobileAllServicesTransition",
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("all_services_mobile_single_pane")
                    ) { activeDest ->
                        when (activeDest) {
                            AllServicesDestination.Hub,
                            AllServicesDestination.Settings -> {
                                AllServicesHubListPane(
                                    destination = AllServicesDestination.Hub,
                                    expandedCategories = expandedCategories,
                                    onToggleCategoryExpand = onToggleServiceCategoryExpanded,
                                    csatState = csatState,
                                    audioStreamUsageMode = audioStreamUsageMode,
                                    enableHaptic = enableHapticOnToggle,
                                    isTwoPane = false,
                                    cardShape = cardShape,
                                    startContentPadding = screenHorizontalPadding,
                                    endContentPadding = screenHorizontalPadding,
                                    topContentPadding = 0.dp,
                                    bottomContentPadding = AppDesignDimensions.BottomNavContentPadding,
                                    onOpenSettings = { openSettingsAt(null) },
                                    onOpenReservation = onOpenReservation,
                                    onSelectExamOperationItem = { item ->
                                        AllServicesActivityLauncher.launchExamOperation(localContext, item)
                                    },
                                    onSelectLearningItem = { item ->
                                        AllServicesActivityLauncher.launchLearningItem(localContext, item)
                                    },
                                    onSelectScheduleItem = { item ->
                                        AllServicesActivityLauncher.launchScheduleManagement(localContext, item)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            is AllServicesDestination.ExamOperation -> {
                                val mobileScroll = rememberScrollState()
                                BindScrollToClothTracker(mobileScroll.isScrollInProgress)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(mobileScroll)
                                        .padding(
                                            start = screenHorizontalPadding,
                                            end = screenHorizontalPadding,
                                            bottom = AppDesignDimensions.BottomNavContentPadding
                                        )
                                ) {
                                    TopSafeZoneSpacer()
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AllServicesSubDetailHeader(
                                        title = activeDest.item.localizedTitle(),
                                        subtitle = activeDest.item.localizedShortDescription(),
                                        icon = activeDest.item.icon,
                                        showBackButton = !useFloatingTopExitButton,
                                        onBack = { onAllServicesDestinationChange(null) }
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    renderExamOperationDetail(activeDest.item)
                                }
                            }
                            is AllServicesDestination.Learning -> {
                                val mobileScroll = rememberScrollState()
                                val scrollScope = rememberCoroutineScope()
                                BindScrollToClothTracker(mobileScroll.isScrollInProgress)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(mobileScroll)
                                        .padding(bottom = AppDesignDimensions.BottomNavContentPadding)
                                ) {
                                    TopSafeZoneSpacer()
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AllServicesSubDetailHeader(
                                        title = activeDest.item.localizedTitle(),
                                        subtitle = activeDest.item.localizedShortDescription(),
                                        icon = activeDest.item.icon,
                                        showBackButton = !useFloatingTopExitButton,
                                        onBack = { onAllServicesDestinationChange(null) },
                                        modifier = Modifier.padding(horizontal = screenHorizontalPadding)
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    LearningManagementPlaceholderPane(
                                        item = activeDest.item,
                                        cardShape = cardShape,
                                        contentHorizontalPadding = screenHorizontalPadding,
                                        progressAllDisplayMode = progressAllDisplayMode,
                                        progressPrimaryFirstType = progressPrimaryFirstType,
                                        pendingProgressMaterialId = pendingProgressMaterialId,
                                        onConsumedProgressMaterialId = { pendingProgressMaterialId = null },
                                        pendingSubjectId = pendingSubjectId,
                                        onConsumedSubjectId = { pendingSubjectId = null },
                                        onOpenProgressMaterial = { materialId ->
                                            pendingProgressMaterialId = materialId
                                            onAllServicesDestinationChange(
                                                AllServicesDestination.Learning(LearningManagementItemId.PROGRESS_MANAGEMENT).serialize()
                                            )
                                        },
                                        onOpenProgressManagement = {
                                            onAllServicesDestinationChange(
                                                AllServicesDestination.Learning(LearningManagementItemId.PROGRESS_MANAGEMENT).serialize()
                                            )
                                        },
                                        onOpenSubjectManagement = { subjectId ->
                                            pendingSubjectId = subjectId
                                            onAllServicesDestinationChange(
                                                AllServicesDestination.Learning(LearningManagementItemId.SUBJECT_MANAGEMENT).serialize()
                                            )
                                        },
                                        onOpenStudyRecords = {
                                            onAllServicesDestinationChange(
                                                AllServicesDestination.Learning(LearningManagementItemId.STUDY_RECORD).serialize()
                                            )
                                        },
                                        onRequestScrollToTop = {
                                            scrollScope.launch { mobileScroll.scrollTo(0) }
                                        }
                                    )
                                }
                            }
                            is AllServicesDestination.Schedule -> {
                                val mobileScroll = rememberScrollState()
                                BindScrollToClothTracker(mobileScroll.isScrollInProgress)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(mobileScroll)
                                        .padding(
                                            start = screenHorizontalPadding,
                                            end = screenHorizontalPadding,
                                            bottom = AppDesignDimensions.BottomNavContentPadding
                                        )
                                ) {
                                    TopSafeZoneSpacer()
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AllServicesSubDetailHeader(
                                        title = activeDest.item.localizedTitle(),
                                        subtitle = activeDest.item.localizedShortDescription(),
                                        icon = activeDest.item.icon,
                                        showBackButton = !useFloatingTopExitButton,
                                        onBack = { onAllServicesDestinationChange(null) }
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    ScheduleManagementPlaceholderPane(
                                        item = activeDest.item,
                                        cardShape = cardShape,
                                        onOpenReservation = onOpenReservation
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // 타종 영역 · 타종 선택 구성 3단계 빌더 모달 (타종 관리 > 타종 구성에서 실행)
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

        // 수능 타종 정보 모달 (설정 > 앱 정보 또는 전체 검색 바로가기에서 실행)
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

        // 타종 관리 작업 피드백 토스트 오버레이
        CsatToastOverlay(
            message = csatState.toastMessage,
            palette = modalPalette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        )
    }
}

@Composable
private fun AllServicesHubListPane(
    destination: AllServicesDestination,
    expandedCategories: Set<String>,
    onToggleCategoryExpand: (String) -> Unit,
    csatState: CsatTimerUiState,
    audioStreamUsageMode: String,
    enableHaptic: Boolean,
    isTwoPane: Boolean,
    cardShape: Shape,
    startContentPadding: androidx.compose.ui.unit.Dp = AppDesignDimensions.ScreenHorizontalPadding,
    endContentPadding: androidx.compose.ui.unit.Dp = AppDesignDimensions.ScreenHorizontalPadding,
    topContentPadding: androidx.compose.ui.unit.Dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onOpenSettings: () -> Unit = {},
    onOpenReservation: () -> Unit = {},
    onSelectExamOperationItem: (ExamOperationItemId) -> Unit,
    onSelectLearningItem: (LearningManagementItemId) -> Unit,
    onSelectScheduleItem: (ScheduleManagementItemId) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    BindScrollToClothTracker(listState.isScrollInProgress)
    val localView = LocalView.current
    val haptic = LocalHapticFeedback.current
    val isKo = isKoreanLocale()

    fun hapticClick() {
        NavHapticHelper.performNavTabSwitchHaptic(
            view = localView,
            haptic = haptic,
            enabled = enableHaptic,
            isGestureStep = false,
            targetTab = NavigationViewModel.ALL_SERVICES_TAB_INDEX
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier.testTag("all_services_hub_list"),
        contentPadding = PaddingValues(
            start = startContentPadding,
            end = endContentPadding,
            top = topContentPadding,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        if (!isTwoPane) {
            item(key = "all_services_mobile_header", contentType = "header") {
                TopSafeZoneSpacer()
                AllServicesHeader(
                    title = tr("전체 서비스", "All Services"),
                    subtitle = tr(
                        "시험 운영, 학습 관리, 일정 관리 서비스로 빠르게 이동합니다.",
                        "Quickly access Exam Operation, Learning, or Schedule Management."
                    ),
                    onOpenSettings = onOpenSettings,
                    onOpenReservation = onOpenReservation
                )
            }
        }

        // 1. 시험 운영
        item(key = ServiceCategoryId.EXAM_OPERATION.name, contentType = "service_section") {
            AllServicesSectionCard(
                category = ServiceCategoryId.EXAM_OPERATION,
                isExpanded = ServiceCategoryId.EXAM_OPERATION.name in expandedCategories,
                onToggleExpand = { onToggleCategoryExpand(ServiceCategoryId.EXAM_OPERATION.name) },
                cardShape = cardShape
            ) {
                ExamOperationItemId.entries.forEach { item ->
                    val dynamicSubtitle = when (item) {
                        ExamOperationItemId.BELL_MANAGEMENT -> {
                            val count = csatState.customConfig.selectedIds.size
                            val savedCount = csatState.bookmarks.size
                            tr("선택 ${count}개 · 저장된 구성 ${savedCount}개", "$count selected · $savedCount saved presets")
                        }
                        ExamOperationItemId.EXAM_HALL_MODE -> {
                            val eh = csatState.examHallSettings
                            if (eh.enabled) {
                                tr(
                                    "연동 켜짐 · ${eh.mySeatCol + 1}분단 ${eh.mySeatRow + 1}번 · ${eh.studentCount}명",
                                    "Active · Seat ${eh.mySeatCol + 1}-${eh.mySeatRow + 1} · ${eh.studentCount} examinees"
                                )
                            } else {
                                item.localizedShortDescription()
                            }
                        }
                        ExamOperationItemId.BELL_SOUND_MANAGEMENT -> {
                            val volPct = (csatState.bellVolume * 100f).roundToInt()
                            val stream = if (audioStreamUsageMode == "USAGE_ALARM") {
                                if (isKo) "알람 스트림" else "Alarm"
                            } else {
                                if (isKo) "미디어 스트림" else "Media"
                            }
                            val audioLabel = csatState.englishAudioName?.let { " · $it" } ?: ""
                            if (isKo) "$stream · 타종 ${volPct}%$audioLabel" else "$stream · Bell ${volPct}%$audioLabel"
                        }
                        ExamOperationItemId.EXAM_TIMETABLE -> {
                            if (csatState.scheduledStartActive) {
                                tr("시작 예약 ${csatState.scheduledStartHm}", "Scheduled ${csatState.scheduledStartHm}")
                            } else {
                                item.localizedShortDescription()
                            }
                        }
                    }
                    val selectedOnWide = isTwoPane && (destination as? AllServicesDestination.ExamOperation)?.item == item
                    AllServicesChildTile(
                        id = "all_services_exam_${item.name}",
                        title = item.localizedTitle(),
                        subtitle = dynamicSubtitle,
                        icon = item.icon,
                        isSelected = selectedOnWide,
                        isExternalRoute = false,
                        badgeText = null,
                        testTag = "all_services_exam_${item.name}",
                        onClick = {
                            hapticClick()
                            onSelectExamOperationItem(item)
                        }
                    )
                }
            }
        }

        // 2. 학습 관리
        item(key = ServiceCategoryId.LEARNING_MANAGEMENT.name, contentType = "service_section") {
            AllServicesSectionCard(
                category = ServiceCategoryId.LEARNING_MANAGEMENT,
                isExpanded = ServiceCategoryId.LEARNING_MANAGEMENT.name in expandedCategories,
                onToggleExpand = { onToggleCategoryExpand(ServiceCategoryId.LEARNING_MANAGEMENT.name) },
                cardShape = cardShape
            ) {
                LearningManagementItemId.entries.forEach { item ->
                    val selectedOnWide = isTwoPane && (destination as? AllServicesDestination.Learning)?.item == item
                    AllServicesChildTile(
                        id = "all_services_learning_${item.name}",
                        title = item.localizedTitle(),
                        subtitle = item.localizedShortDescription(),
                        icon = item.icon,
                        isSelected = selectedOnWide,
                        isExternalRoute = false,
                        badgeText = null,
                        testTag = "all_services_learning_${item.name}",
                        onClick = {
                            hapticClick()
                            onSelectLearningItem(item)
                        }
                    )
                }
            }
        }

        // 3. 일정 관리
        item(key = ServiceCategoryId.SCHEDULE_MANAGEMENT.name, contentType = "service_section") {
            AllServicesSectionCard(
                category = ServiceCategoryId.SCHEDULE_MANAGEMENT,
                isExpanded = ServiceCategoryId.SCHEDULE_MANAGEMENT.name in expandedCategories,
                onToggleExpand = { onToggleCategoryExpand(ServiceCategoryId.SCHEDULE_MANAGEMENT.name) },
                cardShape = cardShape
            ) {
                ScheduleManagementItemId.entries.forEach { item ->
                    val selectedOnWide = isTwoPane && (destination as? AllServicesDestination.Schedule)?.item == item
                    AllServicesChildTile(
                        id = "all_services_schedule_${item.name}",
                        title = item.localizedTitle(),
                        subtitle = item.localizedShortDescription(),
                        icon = item.icon,
                        isSelected = selectedOnWide,
                        isExternalRoute = false,
                        badgeText = null,
                        testTag = "all_services_schedule_${item.name}",
                        onClick = {
                            hapticClick()
                            onSelectScheduleItem(item)
                        }
                    )
                }
            }
        }
    }
}
