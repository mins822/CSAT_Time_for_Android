package com.example.ui.screens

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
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
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlin.math.roundToInt

/**
 * 전체 서비스(All Services) 최상위 화면:
 * - 타종 관리 / 학습 관리 2개 영역을 기본 펼침 상태로 제공
 * - 타종 관리 하위 기능(타종 설정, 타종 구성, 영어 듣기 평가 관리, 저장된 타종 구성) 및 학습 관리(일정, 강좌 관리, 교재, 학습 정리, 예약) 연결
 * - 우측 상단 바로가기(⚙ 설정 / 📅 예약)로 설정 화면 및 예약 화면 즉시 진입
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

    val destination = remember(allServicesDestinationKey) {
        AllServicesDestination.deserialize(allServicesDestinationKey)
    }
    val expandedCategories = remember(expandedServiceCategoriesEncoded) {
        ServiceCategoryId.decodeExpandedSet(expandedServiceCategoriesEncoded)
    }

    // 검색 결과 선택 시 타종 관리 하위 화면 또는 종속 설정 화면으로 즉시 라우팅
    LaunchedEffect(pendingScrollIndex, developerModeEnabled) {
        pendingScrollIndex?.let { index ->
            if (SettingsCategoryId.isBellManagementSearchIndex(index)) {
                val bellItem = SettingsCategoryId.bellManagementItemForSearchIndex(index)
                    ?: BellManagementItemId.BELL_SETTINGS
                autoExpandPresets = (index == SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
                autoExpandJson = (index == SettingsCategoryId.SEARCH_INDEX_BELL_JSON)
                onAllServicesDestinationChange(AllServicesDestination.Bell(bellItem).serialize())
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

    val isSubItemDetailOpen = destination is AllServicesDestination.Bell || destination is AllServicesDestination.Learning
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

    val renderBellDetail: @Composable (BellManagementItemId) -> Unit = { bellItem ->
        when (bellItem) {
            BellManagementItemId.BELL_SETTINGS -> BellSettingsDetailPane(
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
                onScheduleTimeChange = timerVm::setScheduledStartHm,
                onToggleScheduleActive = timerVm::toggleScheduledStart,
                onToggleKeepScreenOn = timerVm::setKeepScreenOn
            )
            BellManagementItemId.BELL_CONFIGURATION -> BellConfigurationDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                autoExpandJson = autoExpandJson,
                onOpenBuilder = { timerVm.openBuilder(initialStep = 1) },
                onExportJson = { exportJsonLauncher.launch("csat_bell_settings.json") },
                onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            )
            BellManagementItemId.ENGLISH_LISTENING -> EnglishListeningDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                onPickEnglishAudio = { englishAudioPicker.launch(arrayOf("audio/*")) },
                onClearEnglishAudio = { timerVm.setEnglishAudioFile(null, null) },
                onEnglishVolumeChange = timerVm::setEnglishVolume
            )
            BellManagementItemId.SAVED_BELL_CONFIGURATIONS -> SavedBellConfigurationsDetailPane(
                cardShape = cardShape,
                csatState = csatState,
                autoExpandPresets = autoExpandPresets,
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
                onUndoDeleteBookmark = timerVm::restoreDeletedBookmark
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
                if (targetState) {
                    (slideInHorizontally(tween(240)) { fullW -> fullW / 4 } + fadeIn(tween(210))) togetherWith
                        (slideOutHorizontally(tween(200)) { fullW -> -fullW / 6 } + fadeOut(tween(150)))
                } else {
                    (slideInHorizontally(tween(220)) { fullW -> -fullW / 5 } + fadeIn(tween(210))) togetherWith
                        (slideOutHorizontally(tween(200)) { fullW -> fullW / 4 } + fadeOut(tween(150)))
                }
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
                modifier = Modifier.fillMaxSize()
            )
        } else {
            BasePageLayout(modifier = Modifier.fillMaxSize()) {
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
                                "타종 관리와 학습 관리 영역을 한곳에서 이동하고 관리합니다.",
                                "Access bell management and learning management in one place."
                            ),
                            onBack = {
                                if (destination != AllServicesDestination.Hub) {
                                    onAllServicesDestinationChange(null)
                                } else {
                                    onBackToMain()
                                }
                            },
                            onOpenSettings = { openSettingsAt(null) },
                            onOpenReservation = onOpenReservation,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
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
                                topContentPadding = 16.dp,
                                bottomContentPadding = 44.dp,
                                onSelectBellItem = { item ->
                                    val isAlreadySelected = (destination as? AllServicesDestination.Bell)?.item == item
                                    onAllServicesDestinationChange(
                                        if (isAlreadySelected) null else AllServicesDestination.Bell(item).serialize()
                                    )
                                },
                                onSelectLearningItem = { item ->
                                    if (item == LearningManagementItemId.RESERVATION) {
                                        onOpenReservation()
                                    } else {
                                        val isAlreadySelected = (destination as? AllServicesDestination.Learning)?.item == item
                                        onAllServicesDestinationChange(
                                            if (isAlreadySelected) null else AllServicesDestination.Learning(item).serialize()
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(0.42f)
                                    .widthIn(min = 280.dp, max = 420.dp)
                                    .fillMaxHeight()
                            )

                            Box(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                                    .testTag("all_services_tablet_detail_pane")
                            ) {
                                AnimatedContent(
                                    targetState = destination,
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                    label = "tabletAllServicesDetailTransition",
                                    modifier = Modifier.fillMaxSize()
                                ) { activeDest ->
                                    when (activeDest) {
                                        is AllServicesDestination.Bell -> {
                                            val detailScroll = rememberScrollState()
                                            BindScrollToClothTracker(detailScroll.isScrollInProgress)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(detailScroll)
                                                    .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 52.dp)
                                            ) {
                                                AllServicesSubDetailHeader(
                                                    title = activeDest.item.localizedTitle(),
                                                    subtitle = activeDest.item.localizedShortDescription(),
                                                    icon = activeDest.item.icon,
                                                    showBackButton = false,
                                                    onBack = {}
                                                )
                                                Spacer(modifier = Modifier.height(20.dp))
                                                renderBellDetail(activeDest.item)
                                            }
                                        }
                                        is AllServicesDestination.Learning -> {
                                            val detailScroll = rememberScrollState()
                                            BindScrollToClothTracker(detailScroll.isScrollInProgress)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(detailScroll)
                                                    .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 52.dp)
                                            ) {
                                                AllServicesSubDetailHeader(
                                                    title = activeDest.item.localizedTitle(),
                                                    subtitle = activeDest.item.localizedShortDescription(),
                                                    icon = activeDest.item.icon,
                                                    showBackButton = false,
                                                    onBack = {}
                                                )
                                                Spacer(modifier = Modifier.height(20.dp))
                                                LearningManagementPlaceholderPane(
                                                    item = activeDest.item,
                                                    cardShape = cardShape
                                                )
                                            }
                                        }
                                        else -> Spacer(modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = {
                            if (targetState != AllServicesDestination.Hub && initialState == AllServicesDestination.Hub) {
                                (slideInHorizontally(tween(230)) { fullW -> fullW / 4 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(200)) { fullW -> -fullW / 6 } + fadeOut(tween(150)))
                            } else if (targetState == AllServicesDestination.Hub && initialState != AllServicesDestination.Hub) {
                                (slideInHorizontally(tween(220)) { fullW -> -fullW / 5 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(200)) { fullW -> fullW / 4 } + fadeOut(tween(150)))
                            } else {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            }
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
                                    topContentPadding = 0.dp,
                                    bottomContentPadding = AppDesignDimensions.BottomNavContentPadding,
                                    onBack = onBackToMain,
                                    onOpenSettings = { openSettingsAt(null) },
                                    onOpenReservation = onOpenReservation,
                                    onSelectBellItem = { item ->
                                        onAllServicesDestinationChange(AllServicesDestination.Bell(item).serialize())
                                    },
                                    onSelectLearningItem = { item ->
                                        if (item == LearningManagementItemId.RESERVATION) {
                                            onOpenReservation()
                                        } else {
                                            onAllServicesDestinationChange(AllServicesDestination.Learning(item).serialize())
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            is AllServicesDestination.Bell -> {
                                val mobileScroll = rememberScrollState()
                                BindScrollToClothTracker(mobileScroll.isScrollInProgress)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(mobileScroll)
                                        .padding(start = 12.dp, end = 12.dp, bottom = AppDesignDimensions.BottomNavContentPadding)
                                ) {
                                    TopSafeZoneSpacer()
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AllServicesSubDetailHeader(
                                        title = activeDest.item.localizedTitle(),
                                        subtitle = activeDest.item.localizedShortDescription(),
                                        icon = activeDest.item.icon,
                                        showBackButton = true,
                                        onBack = { onAllServicesDestinationChange(null) }
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    renderBellDetail(activeDest.item)
                                }
                            }
                            is AllServicesDestination.Learning -> {
                                val mobileScroll = rememberScrollState()
                                BindScrollToClothTracker(mobileScroll.isScrollInProgress)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(mobileScroll)
                                        .padding(start = 12.dp, end = 12.dp, bottom = AppDesignDimensions.BottomNavContentPadding)
                                ) {
                                    TopSafeZoneSpacer()
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AllServicesSubDetailHeader(
                                        title = activeDest.item.localizedTitle(),
                                        subtitle = activeDest.item.localizedShortDescription(),
                                        icon = activeDest.item.icon,
                                        showBackButton = true,
                                        onBack = { onAllServicesDestinationChange(null) }
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    LearningManagementPlaceholderPane(
                                        item = activeDest.item,
                                        cardShape = cardShape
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
    topContentPadding: androidx.compose.ui.unit.Dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenReservation: () -> Unit = {},
    onSelectBellItem: (BellManagementItemId) -> Unit,
    onSelectLearningItem: (LearningManagementItemId) -> Unit,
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
            start = if (isTwoPane) 8.dp else 0.dp,
            end = if (isTwoPane) 8.dp else 0.dp,
            top = topContentPadding,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (!isTwoPane) {
            item(key = "all_services_mobile_header", contentType = "header") {
                TopSafeZoneSpacer()
                AllServicesHeader(
                    title = tr("전체 서비스", "All Services"),
                    subtitle = tr(
                        "타종 관리와 학습 관리 서비스로 빠르게 이동합니다.",
                        "Quickly jump to Bell Management or Learning Management."
                    ),
                    onBack = onBack,
                    onOpenSettings = onOpenSettings,
                    onOpenReservation = onOpenReservation
                )
            }
        }

        // 1. 타종 관리
        item(key = ServiceCategoryId.BELL_MANAGEMENT.name, contentType = "service_section") {
            AllServicesSectionCard(
                category = ServiceCategoryId.BELL_MANAGEMENT,
                isExpanded = ServiceCategoryId.BELL_MANAGEMENT.name in expandedCategories,
                onToggleExpand = { onToggleCategoryExpand(ServiceCategoryId.BELL_MANAGEMENT.name) },
                cardShape = cardShape
            ) {
                BellManagementItemId.entries.forEach { item ->
                    val dynamicSubtitle = when (item) {
                        BellManagementItemId.BELL_SETTINGS -> {
                            val volPct = (csatState.bellVolume * 100f).roundToInt()
                            val stream = if (audioStreamUsageMode == "USAGE_ALARM") {
                                if (isKo) "알람 스트림" else "Alarm"
                            } else {
                                if (isKo) "미디어 스트림" else "Media"
                            }
                            if (isKo) "$stream · 타종 음량 ${volPct}%" else "$stream · Bell Vol ${volPct}%"
                        }
                        BellManagementItemId.BELL_CONFIGURATION -> {
                            val count = csatState.customConfig.selectedIds.size
                            val muted = csatState.customConfig.mutedIds.size
                            if (muted > 0) {
                                tr("선택 ${count}개 · ${muted}개 음소거", "$count selected · $muted muted")
                            } else {
                                tr("선택 ${count}개 · JSON 관리", "$count selected · JSON")
                            }
                        }
                        BellManagementItemId.ENGLISH_LISTENING -> {
                            csatState.englishAudioName ?: item.localizedShortDescription()
                        }
                        BellManagementItemId.SAVED_BELL_CONFIGURATIONS -> {
                            tr("저장된 구성 ${csatState.bookmarks.size}개", "${csatState.bookmarks.size} saved presets")
                        }
                    }
                    val selectedOnWide = isTwoPane && (destination as? AllServicesDestination.Bell)?.item == item
                    AllServicesChildTile(
                        id = "all_services_bell_${item.name}",
                        title = item.localizedTitle(),
                        subtitle = dynamicSubtitle,
                        icon = item.icon,
                        isSelected = selectedOnWide,
                        isExternalRoute = false,
                        badgeText = null,
                        testTag = "all_services_bell_${item.name}",
                        onClick = {
                            hapticClick()
                            onSelectBellItem(item)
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
                        isExternalRoute = item.isExternalScreen,
                        badgeText = if (item.isExternalScreen) tr("별도 화면", "Screen") else null,
                        testTag = "all_services_learning_${item.name}",
                        onClick = {
                            hapticClick()
                            onSelectLearningItem(item)
                        }
                    )
                }
            }
        }
    }
}
