package com.mins822.csattime.search

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.components.EditGroupDialog
import com.example.ui.components.EditScheduleDialog
import com.example.ui.components.SearchOverlay
import com.example.ui.features.common.StandaloneAudioUriResolver
import com.example.ui.features.common.StandaloneFeatureSurface
import com.example.ui.features.search.SearchViewModel
import com.example.ui.viewmodel.NavigationViewModel
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.tr

/**
 * 통합 검색 독립 실행 Activity.
 *
 * - 패키지 규격: `com.mins822.csattime.search`
 * - 기존 [SearchOverlay] UI를 시각적 변경 없이 재사용하며,
 *   검색 결과 선택 시 해당 기능의 독립 Activity 또는 편집 다이얼로그로 즉시 연결합니다.
 */
class SearchActivity : ComponentActivity() {
    private val searchViewModel: SearchViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            val localCtx = LocalContext.current
            val configuration = LocalConfiguration.current
            val isWideScreen = configuration.screenWidthDp >= 600

            val selectedTab by searchViewModel.selectedTab.collectAsStateWithLifecycle()
            val globalSearchEnabled by soundViewModel.globalSearchEnabled.collectAsStateWithLifecycle()
            val groups by searchViewModel.allGroups.collectAsStateWithLifecycle()
            val schedules by searchViewModel.allSchedules.collectAsStateWithLifecycle()
            val customSounds by searchViewModel.allCustomSounds.collectAsStateWithLifecycle()

            var editingSchedule by remember { mutableStateOf<SoundSchedule?>(null) }
            var showScheduleDialog by remember { mutableStateOf(false) }
            var editingGroup by remember { mutableStateOf<SoundGroup?>(null) }
            var showGroupDialog by remember { mutableStateOf(false) }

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

            FeatureActivityHost(activity = this) {
                StandaloneFeatureSurface(
                    soundViewModel = soundViewModel,
                    backButtonTestTag = "search_activity_back_button",
                    showBackButton = false,
                    onBack = { finish() }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("standalone_search_activity_root")
                    ) {
                        SearchOverlay(
                            isSearchActive = true,
                            onClose = { finish() },
                            viewModel = soundViewModel,
                            selectedTab = selectedTab,
                            globalSearchEnabled = globalSearchEnabled,
                            isWideScreen = isWideScreen,
                            onClickSchedule = { schedule ->
                                editingSchedule = schedule
                                showScheduleDialog = true
                            },
                            onClickGroup = { group ->
                                if (group.id < 0) {
                                    when ((-group.id).toInt()) {
                                        NavigationViewModel.RESERVATION_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchReservation(this@SearchActivity)
                                        NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchGroupManagement(this@SearchActivity)
                                        NavigationViewModel.SOUND_LIBRARY_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchSoundLibrary(this@SearchActivity)
                                        NavigationViewModel.ALL_SERVICES_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchAllServices(this@SearchActivity)
                                        NavigationViewModel.BELL_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchBell(this@SearchActivity)
                                        NavigationViewModel.STOPWATCH_TAB_INDEX ->
                                            AllServicesActivityLauncher.launchStopwatch(this@SearchActivity)
                                        else -> AllServicesActivityLauncher.launchNavigation(
                                            this@SearchActivity,
                                            (-group.id).toInt()
                                        )
                                    }
                                    finish()
                                } else {
                                    editingGroup = group
                                    showGroupDialog = true
                                }
                            },
                            onClickCustomSound = { sound ->
                                soundViewModel.testPlaySound(sound.uriPath, 0.8f)
                            },
                            onSelectSetting = { setting ->
                                when (setting.action) {
                                    "OPEN_RESERVATION" -> {
                                        AllServicesActivityLauncher.launchReservation(this@SearchActivity)
                                        finish()
                                    }
                                    "OPEN_BELL_BUILDER" -> {
                                        AllServicesActivityLauncher.launchBellManagement(this@SearchActivity)
                                        finish()
                                    }
                                    "OPEN_CSAT_INFO" -> {
                                        AllServicesActivityLauncher.launchBell(
                                            this@SearchActivity,
                                            infoSectionIndex = 0
                                        )
                                        finish()
                                    }
                                    "OPEN_QUICK_DISPLAY_MENU" -> {
                                        AllServicesActivityLauncher.launchBell(this@SearchActivity)
                                        finish()
                                    }
                                    "OPEN_AMBIENT" -> {
                                        AllServicesActivityLauncher.launchNavigation(
                                            this@SearchActivity,
                                            NavigationViewModel.ALL_SERVICES_TAB_INDEX
                                        )
                                        finish()
                                    }
                                    else -> {
                                        if (setting.tabIndex == NavigationViewModel.ALL_SERVICES_TAB_INDEX) {
                                            AllServicesActivityLauncher.launchAllServices(
                                                context = this@SearchActivity,
                                                destinationKey = "settings",
                                                settingsScrollIndex = setting.scrollIndex
                                            )
                                        } else {
                                            AllServicesActivityLauncher.launchNavigation(
                                                this@SearchActivity,
                                                setting.tabIndex
                                            )
                                        }
                                        finish()
                                    }
                                }
                            },
                            onDeveloperModeToggle = { enabled ->
                                soundViewModel.setDeveloperModeEnabled(enabled)
                            },
                            onActivationFailure = { msg ->
                                soundViewModel.setActivationFailure(msg)
                            }
                        )

                        if (showScheduleDialog) {
                            val isTestingSound by soundViewModel.isTestingSound.collectAsStateWithLifecycle()
                            val selectedGroupFilter by soundViewModel.selectedGroupFilter.collectAsStateWithLifecycle()
                            val defaultVibrate by soundViewModel.defaultVibrate.collectAsStateWithLifecycle()
                            val defaultVolume by soundViewModel.defaultVolume.collectAsStateWithLifecycle()
                            val autoSelectAmPmInEditor by soundViewModel.autoSelectAmPmInEditor.collectAsStateWithLifecycle()
                            val showBtMacInEditor by soundViewModel.showBtMacInEditor.collectAsStateWithLifecycle()
                            val logCategoryAlarmEdit by soundViewModel.logCategoryAlarmEdit.collectAsStateWithLifecycle()

                            EditScheduleDialog(
                                schedule = editingSchedule,
                                groups = groups,
                                customSounds = customSounds,
                                isTestingSound = isTestingSound,
                                templateSchedule = soundViewModel.getRememberedScheduleTemplate(),
                                defaultVibrate = defaultVibrate,
                                defaultVolume = defaultVolume,
                                autoSelectAmPmInEditor = autoSelectAmPmInEditor,
                                showBtMacInEditor = showBtMacInEditor,
                                logCategoryAlarmEdit = logCategoryAlarmEdit,
                                onLogEvent = { message ->
                                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_EDIT: $message")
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
        val tab = sourceIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_INITIAL_TAB, -1)
        if (tab in 0..5) {
            searchViewModel.setSelectedTab(tab)
        }
    }
}
