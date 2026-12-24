package com.mins822.csattime.allservices

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppStorageManager
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.components.RestoreSelectionDialog
import com.example.ui.features.allservices.AllServicesViewModel
import com.example.ui.features.common.StandaloneAudioUriResolver
import com.example.ui.features.common.StandaloneFeatureSurface
import com.example.ui.screens.AllServicesScreen
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.viewmodel.NavigationViewModel
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.tr
import kotlinx.coroutines.launch

/**
 * 전체 서비스(All Services) 독립 실행 Activity.
 *
 * - 패키지 규격: `com.mins822.csattime.allservices`
 * - 기존 [AllServicesScreen]의 스마트폰 단일 목록 화면 및 태블릿 2분할 구조를
 *   시각적 변경 없이 그대로 재사용합니다.
 */
class AllServicesActivity : ComponentActivity() {
    private val allServicesViewModel: AllServicesViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()
    private val csatTimerViewModel: CsatTimerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            val localCtx = LocalContext.current
            val destinationKey by allServicesViewModel.destinationKey.collectAsStateWithLifecycle()
            val expandedCategoriesEncoded by allServicesViewModel.expandedCategoriesEncoded.collectAsStateWithLifecycle()
            val selectedSettingsCategoryId by allServicesViewModel.selectedSettingsCategoryId.collectAsStateWithLifecycle()
            val mobileSettingsDetailCategoryId by allServicesViewModel.mobileSettingsDetailCategoryId.collectAsStateWithLifecycle()
            val pendingScrollIndex by allServicesViewModel.pendingScrollIndex.collectAsStateWithLifecycle()

            val schedules by soundViewModel.allSchedules.collectAsStateWithLifecycle(emptyList())
            val groups by soundViewModel.allGroups.collectAsStateWithLifecycle(emptyList())
            val customSounds by soundViewModel.allCustomSounds.collectAsStateWithLifecycle(emptyList())
            val themeMode by soundViewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColorEnabled by soundViewModel.dynamicColorEnabled.collectAsStateWithLifecycle()
            val ambientEnabled by soundViewModel.ambientEnabled.collectAsStateWithLifecycle()
            val ambientIntensity by soundViewModel.ambientIntensity.collectAsStateWithLifecycle()
            val ambientColorPalette by soundViewModel.ambientColorPalette.collectAsStateWithLifecycle()
            val defaultVibrate by soundViewModel.defaultVibrate.collectAsStateWithLifecycle()
            val enableHapticOnToggle by soundViewModel.enableHapticOnToggle.collectAsStateWithLifecycle()
            val defaultVolume by soundViewModel.defaultVolume.collectAsStateWithLifecycle()
            val rememberGroupTimeoutMinutes by soundViewModel.rememberGroupTimeoutMinutes.collectAsStateWithLifecycle()
            val enableTempSaveSettings by soundViewModel.enableTempSaveSettings.collectAsStateWithLifecycle()
            val playbackLoggingEnabled by soundViewModel.playbackLoggingEnabled.collectAsStateWithLifecycle()
            val logCategoryStates by soundViewModel.logCategoryStates.collectAsStateWithLifecycle()
            val playbackLoggingAppend by soundViewModel.playbackLoggingAppend.collectAsStateWithLifecycle()
            val isLoggingActive by soundViewModel.isLoggingActive.collectAsStateWithLifecycle()
            val activationFailureMessage by soundViewModel.currentActivationFailureMessage.collectAsStateWithLifecycle()
            val developerModeEnabled by soundViewModel.developerModeEnabled.collectAsStateWithLifecycle()
            val autoSelectAmPmInEditor by soundViewModel.autoSelectAmPmInEditor.collectAsStateWithLifecycle()
            val showBtMacInEditor by soundViewModel.showBtMacInEditor.collectAsStateWithLifecycle()
            val testGroupPositionMode by soundViewModel.testGroupPositionMode.collectAsStateWithLifecycle()
            val globalSearchEnabled by soundViewModel.globalSearchEnabled.collectAsStateWithLifecycle()
            val gestureSearchEnabled by soundViewModel.gestureSearchEnabled.collectAsStateWithLifecycle()
            val progressAllDisplayMode by soundViewModel.progressAllDisplayMode.collectAsStateWithLifecycle()
            val progressPrimaryFirstType by soundViewModel.progressPrimaryFirstType.collectAsStateWithLifecycle()
            val blockNotificationSettingsRedirect by soundViewModel.blockNotificationSettingsRedirect.collectAsStateWithLifecycle()
            val liveNotificationsEnabled by soundViewModel.liveNotificationsEnabled.collectAsStateWithLifecycle()
            val devDisableLiveNotifications by soundViewModel.devDisableLiveNotifications.collectAsStateWithLifecycle()
            val isTestingSound by soundViewModel.isTestingSound.collectAsStateWithLifecycle()
            val testingSoundUri by soundViewModel.testingSoundUri.collectAsStateWithLifecycle()
            val audioStreamUsageMode by soundViewModel.audioStreamUsageMode.collectAsStateWithLifecycle()
            val backupExportPath by soundViewModel.backupExportPath.collectAsStateWithLifecycle()
            val managedStorageSnapshot by soundViewModel.managedStorageSnapshot.collectAsStateWithLifecycle()
            val backupProgress by soundViewModel.backupProgress.collectAsStateWithLifecycle()

            var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
            var showRestoreSelectionDialog by remember { mutableStateOf(false) }
            val restoreStagingScope = androidx.compose.runtime.rememberCoroutineScope()

            val stageAndOpenRestoreDialog: (Uri) -> Unit = { incomingUri ->
                restoreStagingScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val staged = com.example.data.backup.BackupZip.stageIncomingUri(localCtx, incomingUri)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        pendingRestoreUri = staged
                        showRestoreSelectionDialog = true
                    }
                }
            }

            val audioPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetMultipleContents()
            ) { uris: List<Uri> ->
                if (uris.isNotEmpty()) {
                    var addedCount = 0
                    uris.forEach { uri ->
                        runCatching {
                            contentResolver.takePersistableUriPermission(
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

            val dirPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri: Uri? ->
                if (uri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }
                    soundViewModel.setBackupExportPath(uri.toString())
                }
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) {
                    stageAndOpenRestoreDialog(uri)
                }
            }

            val handleBack: () -> Unit = {
                if (!allServicesViewModel.consumeBackStep()) {
                    finish()
                }
            }

            BackHandler(enabled = destinationKey != null || mobileSettingsDetailCategoryId != null) {
                handleBack()
            }

            LaunchedEffect(Unit) {
                soundViewModel.refreshManagedStorageSnapshot()
            }

            FeatureActivityHost(activity = this) {
                StandaloneFeatureSurface(
                    soundViewModel = soundViewModel,
                    backButtonTestTag = "all_services_activity_back_button",
                    onBack = handleBack
                ) {
                    AllServicesScreen(
                        pendingScrollIndex = pendingScrollIndex,
                        onResetScrollIndex = { allServicesViewModel.setPendingScrollIndex(null) },
                        onNavigateToTab = { tabIndex ->
                            when (tabIndex) {
                                NavigationViewModel.RESERVATION_TAB_INDEX ->
                                    AllServicesActivityLauncher.launchReservation(this)
                                NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX ->
                                    AllServicesActivityLauncher.launchGroupManagement(this)
                                NavigationViewModel.SOUND_LIBRARY_TAB_INDEX ->
                                    AllServicesActivityLauncher.launchSoundLibrary(this)
                                NavigationViewModel.BELL_TAB_INDEX ->
                                    AllServicesActivityLauncher.launchBell(this)
                                NavigationViewModel.STOPWATCH_TAB_INDEX ->
                                    AllServicesActivityLauncher.launchStopwatch(this)
                                else -> AllServicesActivityLauncher.launchNavigation(this, tabIndex)
                            }
                        },
                        onOpenReservation = {
                            AllServicesActivityLauncher.launchReservation(this)
                        },
                        onBackToMain = handleBack,
                        csatTimerVm = csatTimerViewModel,
                        allServicesDestinationKey = destinationKey,
                        onAllServicesDestinationChange = { allServicesViewModel.setDestinationKey(it) },
                        expandedServiceCategoriesEncoded = expandedCategoriesEncoded,
                        onToggleServiceCategoryExpanded = { allServicesViewModel.toggleCategoryExpanded(it) },
                        selectedSettingsCategoryId = selectedSettingsCategoryId,
                        onSelectSettingsCategoryId = { allServicesViewModel.setSelectedSettingsCategoryId(it) },
                        mobileSettingsDetailCategoryId = mobileSettingsDetailCategoryId,
                        onMobileSettingsDetailCategoryChange = { allServicesViewModel.setMobileSettingsDetailCategoryId(it) },
                        useFloatingTopExitButton = true,
                        backupExportPath = backupExportPath,
                        onSetBackupExportPath = { dirPickerLauncher.launch(null) },
                        onExportBackup = { selectedDomains, selectedItemKeysByDomain ->
                            soundViewModel.exportBackupDomains(
                                localCtx,
                                selectedDomains,
                                selectedItemKeysByDomain
                            ) { success ->
                                Toast.makeText(
                                    localCtx,
                                    if (success) localCtx.tr("백업 성공!", "Backup succeeded!")
                                    else localCtx.tr("백업 실패", "Backup failed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        allSchedules = schedules,
                        allCustomSounds = customSounds,
                        onImportAudioFile = { audioPickerLauncher.launch("audio/*") },
                        onDeleteCustomSound = { soundViewModel.deleteCustomSound(it) },
                        onExportCustomSounds = {
                            soundViewModel.exportUserCustomSounds(localCtx) { success ->
                                Toast.makeText(
                                    localCtx,
                                    if (success) localCtx.tr("음원 목록 내보내기 성공!", "Sound library exported!")
                                    else localCtx.tr("내보내기 실패", "Export failed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        managedStorageSnapshot = managedStorageSnapshot,
                        onRefreshManagedStorage = { soundViewModel.refreshManagedStorageSnapshot() },
                        onCleanupOrphanedStorage = {
                            soundViewModel.cleanupOrphanedStorageFiles { res ->
                                val msg = if (res.deletedFileCount > 0) {
                                    localCtx.tr(
                                        "불필요한 파일 ${res.deletedFileCount}개 정리 완료 (${AppStorageManager.formatBytes(res.freedBytes)} 확보)",
                                        "Cleaned ${res.deletedFileCount} unused files (${AppStorageManager.formatBytes(res.freedBytes)} freed)"
                                    )
                                } else {
                                    localCtx.tr("정리할 불필요한 잔여 파일이 없습니다.", "No unused leftover files found.")
                                }
                                Toast.makeText(localCtx, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onImportBackup = { filePickerLauncher.launch(arrayOf("*/*")) },
                        onRestoreFileSelected = { uri ->
                            stageAndOpenRestoreDialog(uri)
                        },
                        themeMode = themeMode,
                        onThemeModeSelected = { soundViewModel.setThemeMode(it) },
                        dynamicColorEnabled = dynamicColorEnabled,
                        onDynamicColorToggle = { soundViewModel.setDynamicColorEnabled(it) },
                        ambientEnabled = ambientEnabled,
                        onAmbientEnabledToggle = { soundViewModel.setAmbientEnabled(it) },
                        ambientIntensity = ambientIntensity,
                        onAmbientIntensityChange = { soundViewModel.setAmbientIntensity(it) },
                        ambientColorPalette = ambientColorPalette,
                        onAmbientColorPaletteSelect = { soundViewModel.setAmbientColorPalette(it) },
                        defaultVibrate = defaultVibrate,
                        onDefaultVibrateToggle = { soundViewModel.setDefaultVibrate(it) },
                        enableHapticOnToggle = enableHapticOnToggle,
                        onEnableHapticOnToggleToggle = { soundViewModel.setEnableHapticOnToggle(it) },
                        onUnifiedVibrationMasterToggle = { soundViewModel.setUnifiedVibrationMaster(it) },
                        defaultVolume = defaultVolume,
                        onDefaultVolumeChange = { soundViewModel.setDefaultVolume(it) },
                        rememberGroupTimeoutMinutes = rememberGroupTimeoutMinutes,
                        onRememberGroupTimeoutChange = { soundViewModel.setRememberGroupTimeoutMinutes(it) },
                        enableTempSaveSettings = enableTempSaveSettings,
                        onEnableTempSaveSettingsToggle = { soundViewModel.setEnableTempSaveSettings(it) },
                        playbackLoggingEnabled = playbackLoggingEnabled,
                        onPlaybackLoggingToggle = { soundViewModel.setPlaybackLoggingEnabled(it) },
                        logCategoryStates = logCategoryStates,
                        onLogCategoryToggle = { cat, enabled -> soundViewModel.setLogCategoryEnabled(cat, enabled) },
                        onLogCategoryGroupToggle = { grp, enabled -> soundViewModel.setLogCategoryGroupEnabled(grp, enabled) },
                        onAllLogCategoriesToggle = { enabled -> soundViewModel.setAllLogCategoriesEnabled(enabled) },
                        playbackLoggingAppend = playbackLoggingAppend,
                        onPlaybackLoggingAppendToggle = { soundViewModel.setPlaybackLoggingAppend(it) },
                        isLoggingActive = isLoggingActive,
                        onLoggingActiveToggle = { soundViewModel.setLoggingActive(it) },
                        activationFailureMessage = activationFailureMessage,
                        developerModeEnabled = developerModeEnabled,
                        onDeveloperModeToggle = { soundViewModel.setDeveloperModeEnabled(it) },
                        autoSelectAmPmInEditor = autoSelectAmPmInEditor,
                        onAutoSelectAmPmInEditorToggle = { soundViewModel.setAutoSelectAmPmInEditor(it) },
                        showBtMacInEditor = showBtMacInEditor,
                        onShowBtMacInEditorToggle = { soundViewModel.setShowBtMacInEditor(it) },
                        testGroupPositionMode = testGroupPositionMode,
                        onTestGroupPositionModeChange = { soundViewModel.setTestGroupPositionMode(it) },
                        onCreateTestGroup = { soundViewModel.createTestGroup() },
                        allGroups = groups,
                        onDeleteAllTestGroups = { soundViewModel.deleteAllTestGroups() },
                        onDeleteSelectedTestGroups = { soundViewModel.deleteSelectedTestGroups(it) },
                        globalSearchEnabled = globalSearchEnabled,
                        onGlobalSearchToggle = { soundViewModel.setGlobalSearchEnabled(it) },
                        gestureSearchEnabled = gestureSearchEnabled,
                        onGestureSearchToggle = { soundViewModel.setGestureSearchEnabled(it) },
                        progressAllDisplayMode = progressAllDisplayMode,
                        onProgressAllDisplayModeChange = { soundViewModel.setProgressAllDisplayMode(it) },
                        progressPrimaryFirstType = progressPrimaryFirstType,
                        onProgressPrimaryFirstTypeChange = { soundViewModel.setProgressPrimaryFirstType(it) },
                        blockNotificationSettingsRedirect = blockNotificationSettingsRedirect,
                        onBlockNotificationSettingsRedirectToggle = { soundViewModel.setBlockNotificationSettingsRedirect(it) },
                        liveNotificationsEnabled = liveNotificationsEnabled,
                        onLiveNotificationsToggle = { soundViewModel.setLiveNotificationsEnabled(it) },
                        devDisableLiveNotifications = devDisableLiveNotifications,
                        onDevDisableLiveNotificationsToggle = { soundViewModel.setDevDisableLiveNotifications(it) },
                        isTestingSound = isTestingSound,
                        testingSoundUri = testingSoundUri,
                        onTestPlaySound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                        onStopTestSound = { soundViewModel.stopTestSound() },
                        audioStreamUsageMode = audioStreamUsageMode,
                        onAudioStreamUsageModeChange = { soundViewModel.setAudioStreamUsageMode(it) }
                    )

                    if (showRestoreSelectionDialog && pendingRestoreUri != null) {
                        RestoreSelectionDialog(
                            uri = pendingRestoreUri!!,
                            onConfirm = { selectedDomains, selectedItemKeysByDomain, options ->
                                showRestoreSelectionDialog = false
                                pendingRestoreUri?.let { uri ->
                                    soundViewModel.restoreFromPreview(
                                        context = localCtx,
                                        uri = uri,
                                        selectedDomains = selectedDomains,
                                        selectedItemKeysByDomain = selectedItemKeysByDomain,
                                        options = options
                                    ) { success ->
                                        Toast.makeText(
                                            localCtx,
                                            if (success) localCtx.tr("복원 성공!", "Restore succeeded!")
                                            else localCtx.tr("복원 실패", "Restore failed"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                pendingRestoreUri = null
                            },
                            onDismiss = {
                                val toRelease = pendingRestoreUri
                                showRestoreSelectionDialog = false
                                pendingRestoreUri = null
                                restoreStagingScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    com.example.data.backup.BackupZip.releaseStagedIncomingUri(localCtx, toRelease)
                                }
                            }
                        )
                    }

                    backupProgress?.let { progressState ->
                        com.example.ui.components.BackupProgressDialog(
                            state = progressState,
                            onDismiss = { soundViewModel.dismissBackupProgress() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        val dest = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_ALL_SERVICES_DESTINATION)
        if (!dest.isNullOrBlank()) {
            allServicesViewModel.setDestinationKey(dest)
        }
        val scrollIdx = sourceIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_SETTINGS_SCROLL_INDEX, -1)
        if (scrollIdx >= 0) {
            allServicesViewModel.setPendingScrollIndex(scrollIdx)
        }
    }
}
