package com.example.ui.screens

import android.app.AlarmManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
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
import com.example.ui.components.fadingVerticalScrollEdges
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.screens.timer.CsatInfoModal
import com.example.ui.screens.timer.CsatPalettes
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.utils.NavHapticHelper
import com.example.update.PlayUpdateStatus
import com.example.update.PlayUpdateUiState
import com.example.utils.isKoreanLocale
import com.example.utils.tr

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
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?>
    ) -> Unit = { _, _ -> },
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
    onBackToAllServices: (() -> Unit)? = null,
    onOpenCsatInfoSection: ((Int) -> Unit)? = null,
    csatTimerVm: CsatTimerViewModel? = null,
    selectedCategoryId: String? = null,
    onSelectCategoryId: ((String?) -> Unit)? = null,
    mobileDetailCategoryId: String? = null,
    onMobileDetailCategoryChange: ((String?) -> Unit)? = null,
    hideInlineBackButtons: Boolean = false,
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
    val settingsVm: com.example.ui.features.settings.SettingsViewModel = viewModel()
    val studyGoalReachedAlertEnabled by settingsVm.studyGoalReachedAlertEnabled.collectAsStateWithLifecycle()
    val mockExamLogRange by settingsVm.mockExamLogRange.collectAsStateWithLifecycle()
    val registeredStudyApps by remember(localContext) {
        com.example.data.local.AppContainer.get(localContext).studyAppRepository.registeredApps
    }.collectAsStateWithLifecycle()

    LaunchedEffect(allCustomSounds) {
        timerVm.syncCustomSounds(allCustomSounds)
    }

    var localInfoModalSectionIndex by remember { mutableIntStateOf(0) }

    val versionName = BuildConfig.VERSION_NAME

    val displayVersion = remember(versionName, developerModeEnabled) {
        val parts = versionName.split(".")
        if (parts.size >= 4) {
            if (developerModeEnabled) versionName else parts.take(3).joinToString(".")
        } else {
            versionName
        }
    }

    // NavigationViewModel 연동 또는 단독 호출 시 메모리 전용 폴백 (앱 종료 후 재실행 시 미선택 null 유지)
    var fallbackSelectedCategoryId by remember { mutableStateOf<String?>(null) }
    var fallbackMobileDetailCategoryId by remember { mutableStateOf<String?>(null) }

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
            if (!SettingsCategoryId.isExamOperationSearchIndex(index)) {
                val targetCategory = SettingsCategoryId.fromSearchScrollIndex(index, developerModeEnabled)
                updateSelectedCategory(targetCategory)
                updateMobileDetailCategory(targetCategory)
                onResetScrollIndex()
            }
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
                onRememberGroupTimeoutChange = onRememberGroupTimeoutChange,
                progressAllDisplayMode = progressAllDisplayMode,
                onProgressAllDisplayModeChange = onProgressAllDisplayModeChange,
                progressPrimaryFirstType = progressPrimaryFirstType,
                onProgressPrimaryFirstTypeChange = onProgressPrimaryFirstTypeChange,
                studyGoalReachedAlertEnabled = studyGoalReachedAlertEnabled,
                onStudyGoalReachedAlertToggle = settingsVm::setStudyGoalReachedAlertEnabled,
                mockExamLogRange = mockExamLogRange,
                onMockExamLogRangeChange = settingsVm::setMockExamLogRange
            )
            SettingsCategoryId.STUDY_APPS -> StudyAppsSettingsDetailPane(
                cardShape = cardShape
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
                playUpdateUiState = playUpdateUiState,
                onCheckForPlayUpdate = onCheckForPlayUpdate,
                onStartPlayUpdate = onStartPlayUpdate,
                onCompletePlayUpdate = onCompletePlayUpdate,
                onOpenPlayStoreListing = onOpenPlayStoreListing,
                onOpenCsatInfoSection = { secIdx ->
                    if (onOpenCsatInfoSection != null) {
                        onOpenCsatInfoSection(secIdx)
                    } else {
                        localInfoModalSectionIndex = secIdx
                        timerVm.openInfoModal()
                    }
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
        defaultVolume,
        defaultVibrate,
        enableHapticOnToggle,
        globalSearchEnabled,
        progressAllDisplayMode,
        enableTempSaveSettings,
        rememberGroupTimeoutMinutes,
        isExactAlarmAllowed,
        liveNotificationsEnabled,
        backupExportPath,
        displayVersion,
        isLoggingActive,
        playUpdateUiState.status,
        studyGoalReachedAlertEnabled,
        mockExamLogRange,
        registeredStudyApps.size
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
                    val layoutLabel = if (isKo) progressAllDisplayMode.titleKo else progressAllDisplayMode.titleEn
                    val goalAlertLabel = if (studyGoalReachedAlertEnabled) {
                        if (isKo) "목표 알림 켜짐" else "Goal Alert On"
                    } else {
                        if (isKo) "목표 알림 꺼짐" else "Goal Alert Off"
                    }
                    "$searchLabel · $memLabel · $layoutLabel · $goalAlertLabel"
                }
                SettingsCategoryId.STUDY_APPS -> {
                    val count = registeredStudyApps.size
                    if (count == 0) {
                        if (isKo) "연결된 앱 없음" else "No connected apps"
                    } else {
                        if (isKo) "연결된 앱 ${count}개" else "$count connected app(s)"
                    }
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
                SettingsCategoryId.APP_INFO -> when (playUpdateUiState.status) {
                    PlayUpdateStatus.UPDATE_AVAILABLE ->
                        if (isKo) "수능 타종 정보 · 새 업데이트 있음" else "CSAT Bell Info · Update available"
                    PlayUpdateStatus.DOWNLOADED ->
                        if (isKo) "수능 타종 정보 · 재시작 후 설치" else "CSAT Bell Info · Ready to install"
                    else ->
                        if (isKo) "수능 타종 정보 · 버전 $displayVersion" else "CSAT Bell Info · v$displayVersion"
                }
                SettingsCategoryId.DEVELOPER -> if (isLoggingActive) {
                    if (isKo) "개발자 진단 활성 · 로깅 기록 중" else "Developer Diagnostics · Logging Active"
                } else {
                    if (isKo) "개발자 진단 및 테스트 도구" else "Developer Diagnostics & Test Tools"
                }
            }
        }
    }

    if (onOpenCsatInfoSection == null) {
        BackHandler(enabled = csatState.isInfoModalOpen) {
            timerVm.closeInfoModal()
        }
    }

    BackHandler(
        enabled = onBackToAllServices != null &&
            !csatState.isBuilderOpen &&
            !csatState.isInfoModalOpen &&
            (isWideScreen || resolvedMobileDetailCategory == null)
    ) {
        onBackToAllServices?.invoke()
    }

    val isSettingsDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val modalPalette = remember(isSettingsDark) {
        CsatPalettes.resolve(
            pref = if (isSettingsDark) CsatThemePref.DARK else CsatThemePref.LIGHT,
            systemIsDark = isSettingsDark
        )
    }
    val settingsModalBlurRadius by animateDpAsState(
        targetValue = if (onOpenCsatInfoSection == null && csatState.isInfoModalOpen) 18.dp else 0.dp,
        animationSpec = tween(240),
        label = "settingsModalBlurRadius"
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val modalMetrics = remember(maxWidth, maxHeight) {
            CsatAdaptiveMetrics.from(maxWidth, maxHeight)
        }

        BasePageLayout(
            horizontalPadding = 0.dp,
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
            val screenHorizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
            if (isWideScreen) {
                // 🖥️ 태블릿 및 폴더블 내부 대화면: 전체 서비스와 동일한 헤더·좌우 분할(40:60)·여백 기준 1:1 정렬
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("settings_tablet_two_pane")
                ) {
                    TopSafeZoneSpacer()
                    SettingsRootHeader(
                        isWideScreen = true,
                        onBackToAllServices = if (hideInlineBackButtons) null else onBackToAllServices,
                        modifier = Modifier.padding(horizontal = screenHorizontalPadding)
                    )
                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        // 좌측 영역 (상위 영역): 전체 서비스 목록과 동일한 위치·너비(weight 0.40, 268~420dp, start 24dp / end 12dp)
                        SettingsMasterListPane(
                            categories = visibleCategories,
                            selectedCategory = resolvedWideCategory,
                            isTwoPane = true,
                            enableHaptic = enableHapticOnToggle,
                            statusSummaryProvider = categoryStatusSummary,
                            onSelectCategory = { cat -> updateSelectedCategory(cat) },
                            onBackToAllServices = if (hideInlineBackButtons) null else onBackToAllServices,
                            cardShape = cardShape,
                            startContentPadding = screenHorizontalPadding,
                            endContentPadding = 12.dp,
                            topContentPadding = 24.dp,
                            bottomContentPadding = 44.dp,
                            modifier = Modifier
                                .weight(0.40f)
                                .widthIn(min = 268.dp, max = 420.dp)
                                .fillMaxHeight()
                        )

                        // 우측 영역 (하위 영역): 전체 서비스 우측 세부 패널과 동일한 시작/끝 여백 정렬
                        Box(
                            modifier = Modifier
                                .weight(0.60f)
                                .fillMaxHeight()
                                .testTag("settings_tablet_detail_pane")
                        ) {
                            AnimatedContent(
                                targetState = resolvedWideCategory,
                                transitionSpec = {
                                    (fadeIn(tween(180)) togetherWith fadeOut(tween(140)))
                                        .using(SizeTransform(clip = false))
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
                                            .fadingVerticalScrollEdges(detailScrollState)
                                            .verticalScroll(detailScrollState)
                                            .padding(
                                                start = screenHorizontalPadding,
                                                end = screenHorizontalPadding,
                                                top = 24.dp,
                                                bottom = 52.dp
                                            )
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
                // 📱 스마트폰 화면: 전체 서비스 목록과 동일한 헤더·카드 좌우/상단 위치 정렬
                BackHandler(enabled = resolvedMobileDetailCategory != null && !csatState.isBuilderOpen && !csatState.isInfoModalOpen) {
                    updateMobileDetailCategory(null)
                }

                AnimatedContent(
                    targetState = resolvedMobileDetailCategory,
                    transitionSpec = {
                        (fadeIn(tween(180)) togetherWith fadeOut(tween(130)))
                            .using(SizeTransform(clip = false))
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
                            onBackToAllServices = if (hideInlineBackButtons) null else onBackToAllServices,
                            cardShape = cardShape,
                            startContentPadding = screenHorizontalPadding,
                            endContentPadding = screenHorizontalPadding,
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
                                .fadingVerticalScrollEdges(mobileDetailScroll)
                                .verticalScroll(mobileDetailScroll)
                                .padding(
                                    start = screenHorizontalPadding,
                                    end = screenHorizontalPadding,
                                    bottom = AppDesignDimensions.BottomNavContentPadding
                                )
                        ) {
                            TopSafeZoneSpacer()
                            Spacer(modifier = Modifier.height(6.dp))
                            SettingsMobileDetailHeader(
                                category = mobileDetailCat,
                                showBackButton = !hideInlineBackButtons,
                                onBack = { updateMobileDetailCategory(null) }
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            renderDetailContent(mobileDetailCat)
                        }
                    }
                }
            }
        }

        if (onOpenCsatInfoSection == null) {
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
                initialSectionIndex = localInfoModalSectionIndex
            )
        }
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
            onConfirm = { selectedDomains, selectedItemKeysByDomain ->
                onExportBackup(selectedDomains, selectedItemKeysByDomain)
                showExportDialog = false
            },
            onDismiss = { showExportDialog = false }
        )
    }
}

/**
 * 설정 상단 헤더:
 * - 모바일·태블릿 모두 [AllServicesHeader]("전체 서비스")와 제목·부제 텍스트의 좌측·상단 위치 및
 *   48dp 타이틀 행 높이를 1:1로 일치시켜 탭 전환 시 시각적 위치 흔들림을 제거합니다.
 */
@Composable
private fun SettingsRootHeader(
    isWideScreen: Boolean,
    onBackToAllServices: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val description = if (isWideScreen) {
        tr("좌측 항목을 선택하면 우측에서 세부 옵션을 바로 제어할 수 있습니다.", "Select a category on the left to configure details on the right.")
    } else {
        tr("원하는 항목을 선택하여 세부 설정을 변경합니다.", "Select a category to adjust its settings.")
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("설정", "Settings"),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            if (onBackToAllServices != null) {
                FilledTonalIconButton(
                    onClick = onBackToAllServices,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .settingsClothPill(
                            id = "settings_back_to_all_services_btn",
                            lift = 0.58f,
                            shape = ClothLiftShape.Circle
                        )
                        .testTag("settings_back_to_all_services_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = tr("전체 서비스로 돌아가기", "Back to All Services")
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
    onBackToAllServices: (() -> Unit)?,
    cardShape: Shape,
    startContentPadding: androidx.compose.ui.unit.Dp = AppDesignDimensions.ScreenHorizontalPadding,
    endContentPadding: androidx.compose.ui.unit.Dp = AppDesignDimensions.ScreenHorizontalPadding,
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
        modifier = modifier
            .fadingVerticalScrollEdges(masterListState)
            .testTag("settings_master_list"),
        contentPadding = PaddingValues(
            start = startContentPadding,
            end = endContentPadding,
            top = topContentPadding,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (!isTwoPane) {
            item(key = "master_header", contentType = "header") {
                TopSafeZoneSpacer()
                SettingsRootHeader(
                    isWideScreen = false,
                    onBackToAllServices = onBackToAllServices
                )
                // AllServicesHubListPane(spacedBy 26dp)와 첫 카드 상단 시작 위치를 1:1 일치시킴 (18 + 8 = 26dp)
                Spacer(modifier = Modifier.height(8.dp))
            }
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
    showBackButton: Boolean = true,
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
                .padding(
                    horizontal = if (showBackButton) 12.dp else 20.dp,
                    vertical = if (showBackButton) 10.dp else 14.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val circleBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)
            if (showBackButton) {
                FilledTonalIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = circleBg,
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
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .settingsClothPill(
                            id = "settings_mobile_header_icon_${category.name}",
                            lift = 0.52f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(circleBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
            }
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
