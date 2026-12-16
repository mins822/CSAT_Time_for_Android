package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import com.example.alarm.PlaybackLogger
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import java.io.File
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import com.example.data.local.AppDatabase
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.repository.SoundRepository
import com.example.alarm.AlarmScheduler
import com.example.alarm.AlarmExecutionService
import com.example.alarm.AudioDeviceResolver
import com.example.alarm.LogCategory
import com.example.alarm.LogCategoryGroup
import com.example.alarm.TemporaryTimeManager
import com.example.alarm.AppStateManager
import com.example.alarm.AppExecutionState
import com.example.data.local.AppStorageManager

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import com.example.ui.components.GroupCardSummary
import com.example.ui.components.PreparedGroupBuckets
import com.example.ui.components.buildPreparedGroupBucketsFromGrouped
import com.example.ui.components.groupSchedulesByGroupId
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ScrollPerfTrace
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.utils.AppLocale
import com.example.utils.tr
import com.example.utils.trSys
import java.util.Calendar
import java.util.concurrent.atomic.AtomicLong

data class BackupProgressState(
    val isProcessing: Boolean = true,
    val title: String = trSys("데이터 백업 / 복구 중", "Backing Up / Restoring Data"),
    val statusText: String = "",
    val progress: Float? = null,
    val logs: List<String> = emptyList()
)

data class BulkEditParams(
    val enableState: Boolean? = null,
    val changeTime: Boolean = false,
    val hour: Int = 8,
    val minute: Int = 0,
    val changeSound: Boolean = false,
    val soundTitle: String = "기본 알람음",
    val soundUri: String? = null,
    val soundVolume: Int? = null,
    val changeRepeatDays: Boolean = false,
    val repeatDays: Set<Int> = emptySet(),
    val changeGroup: Boolean = false,
    val targetGroupId: Long? = null
)

data class ActivePlaybackData(val title: String, val soundTitle: String)

/**
 * 사운드 탭 초기 데이터 준비 완료 상태를 세대 번호(dataRevision) 기반으로 추적합니다.
 * 0개 중간 상태와 실제 데이터 도착 상태가 분리되어 레이아웃이 2회 이상 재계산되는 현상을 방지합니다.
 */
data class SoundTabReadyState(
    val dataRevision: Long = 0L,
    val preparedRevision: Long = 0L,
    val snapshotReady: Boolean = false,
    val groupsReady: Boolean = false,
    val schedulesLoaded: Boolean = false
) {
    val isReady: Boolean
        get() = snapshotReady && groupsReady && dataRevision > 0L && dataRevision == preparedRevision

    companion object {
        val INITIAL = SoundTabReadyState()
    }
}

/**
 * 사운드 탭 목록의 단일 패스 사전 준비 스냅샷.
 * ViewModel의 Dispatchers.Default(mapLatest)에서 필터링·정렬·총개수를
 * 한 번에 계산하며, 매분 시간 갱신과는 완전히 분리되어 불필요한 재정렬을 방지합니다.
 */
data class ScheduleListSnapshot(
    val dataRevision: Long = 0L,
    val filterGroupId: Long? = null,
    val sortOptionName: String = "TIME_ASC",
    val sortedSchedules: List<SoundSchedule> = emptyList(),
    val totalCount: Int = 0
) {
    companion object {
        val EMPTY = ScheduleListSnapshot()
    }
}

private data class RevisionedSchedules(
    val revision: Long,
    val schedules: List<SoundSchedule>
)

private data class GroupedSoundData(
    val revision: Long,
    val schedulesByGroup: Map<Long?, List<SoundSchedule>>
)

class SoundViewModel(
    private val application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val repository: SoundRepository
    private var testMediaPlayer: MediaPlayer? = null
    private var testToneGenerator: ToneGenerator? = null

    val allSchedules: StateFlow<List<SoundSchedule>>
    val allGroups: StateFlow<List<SoundGroup>>
    val allCustomSounds: StateFlow<List<CustomSound>>
    val preparedSoundGroupBuckets: StateFlow<PreparedGroupBuckets>
    val sqlGroupSummaries: StateFlow<Map<Long?, GroupCardSummary>>
    val filteredScheduleCount: StateFlow<Int>
    val scheduleListSnapshot: StateFlow<ScheduleListSnapshot>
    val soundTabReadyState: StateFlow<SoundTabReadyState>
    val pagedSchedules: Flow<PagingData<SoundSchedule>>

    private val dataRevisionGenerator = AtomicLong(0L)
    private val _latestDataRevision = MutableStateFlow(0L)
    private val _schedulesLoaded = MutableStateFlow(false)
    private val _groupsReady = MutableStateFlow(false)

    private val _isInitialDataLoaded = MutableStateFlow(false)
    val isInitialDataLoaded: StateFlow<Boolean> = _isInitialDataLoaded.asStateFlow()

    private val hasSyncedBundledCsatBells = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _selectedGroupFilter = MutableStateFlow<Long?>(null) // null = ungrouped
    val selectedGroupFilter: StateFlow<Long?> = _selectedGroupFilter.asStateFlow()

    private val prefs = application.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    private val _selectedSortOptionName = MutableStateFlow(
        prefs.getString("schedule_sort_group_-1", "TIME_ASC") ?: "TIME_ASC"
    )
    val selectedSortOptionName: StateFlow<String> = _selectedSortOptionName.asStateFlow()

    val selectedTab: StateFlow<Int> = savedStateHandle.getStateFlow("selected_tab_index", 1)

    private val _externalTabNavigationEvent = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val externalTabNavigationEvent: SharedFlow<Int> = _externalTabNavigationEvent.asSharedFlow()

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    fun setSelectionMode(enabled: Boolean) {
        _isSelectionMode.value = enabled
    }

    private val _activePlayback = MutableStateFlow<ActivePlaybackData?>(null)
    val activePlayback: StateFlow<ActivePlaybackData?> = _activePlayback.asStateFlow()

    private val _isTestingSound = MutableStateFlow(false)
    val isTestingSound: StateFlow<Boolean> = _isTestingSound.asStateFlow()

    private val _testingSoundUri = MutableStateFlow<String?>(null)
    val testingSoundUri: StateFlow<String?> = _testingSoundUri.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getInt("themeMode", 0)) // 0: System Default, 1: Light Mode, 2: Dark Mode
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(prefs.getBoolean("dynamicColorEnabled", true))
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    private val _defaultVibrate = MutableStateFlow(prefs.getBoolean("defaultVibrate", true))
    val defaultVibrate: StateFlow<Boolean> = _defaultVibrate.asStateFlow()

    private val _defaultVolume = MutableStateFlow(prefs.getFloat("defaultVolume", 0.8f))
    val defaultVolume: StateFlow<Float> = _defaultVolume.asStateFlow()

    private val _rememberGroupTimeoutMinutes = MutableStateFlow(prefs.getInt("rememberGroupTimeoutMinutes", 5)) // Default 5 minutes
    val rememberGroupTimeoutMinutes: StateFlow<Int> = _rememberGroupTimeoutMinutes.asStateFlow()

    private val _enableTempSaveSettings = MutableStateFlow(prefs.getBoolean("enableTempSaveSettings", true))
    val enableTempSaveSettings: StateFlow<Boolean> = _enableTempSaveSettings.asStateFlow()

    private val _playbackLoggingEnabled = MutableStateFlow(prefs.getBoolean("playback_logging_enabled", false))
    val playbackLoggingEnabled: StateFlow<Boolean> = _playbackLoggingEnabled.asStateFlow()

    private fun loadLogCategoryStatesFromPrefs(): Map<LogCategory, Boolean> {
        return LogCategory.entries.associateWith { category ->
            runCatching { prefs.getBoolean(category.prefKey, category.defaultEnabled) }
                .getOrDefault(category.defaultEnabled)
        }
    }

    private val _logCategoryStates = MutableStateFlow(loadLogCategoryStatesFromPrefs())
    val logCategoryStates: StateFlow<Map<LogCategory, Boolean>> = _logCategoryStates.asStateFlow()

    val logCategoryAlarmEdit: StateFlow<Boolean> = _logCategoryStates
        .map { it[LogCategory.ALARM_EDIT] ?: true }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            _logCategoryStates.value[LogCategory.ALARM_EDIT] ?: true
        )

    private val _managedStorageSnapshot = MutableStateFlow(AppStorageManager.ManagedStorageSnapshot())
    val managedStorageSnapshot: StateFlow<AppStorageManager.ManagedStorageSnapshot> = _managedStorageSnapshot.asStateFlow()

    private val _playbackLoggingAppend = MutableStateFlow(prefs.getBoolean("playback_logging_append", false))
    val playbackLoggingAppend: StateFlow<Boolean> = _playbackLoggingAppend.asStateFlow()

    private val _developerModeEnabled = MutableStateFlow(prefs.getBoolean("developer_mode_enabled", false))
    val developerModeEnabled: StateFlow<Boolean> = _developerModeEnabled.asStateFlow()

    private val _blockNotificationSettingsRedirect = MutableStateFlow(prefs.getBoolean("block_notification_settings_redirect", false))
    val blockNotificationSettingsRedirect: StateFlow<Boolean> = _blockNotificationSettingsRedirect.asStateFlow()

    private val _liveNotificationsEnabled = MutableStateFlow(prefs.getBoolean("live_notifications_enabled", true))
    val liveNotificationsEnabled: StateFlow<Boolean> = _liveNotificationsEnabled.asStateFlow()

    private val _devDisableLiveNotifications = MutableStateFlow(prefs.getBoolean("dev_disable_live_notifications", false))
    val devDisableLiveNotifications: StateFlow<Boolean> = _devDisableLiveNotifications.asStateFlow()

    private val _autoSelectAmPmInEditor = MutableStateFlow(prefs.getBoolean("auto_select_am_pm_in_editor", false))
    val autoSelectAmPmInEditor: StateFlow<Boolean> = _autoSelectAmPmInEditor.asStateFlow()

    private val _showBtMacInEditor = MutableStateFlow(prefs.getBoolean("show_bt_mac_in_editor", true))
    val showBtMacInEditor: StateFlow<Boolean> = _showBtMacInEditor.asStateFlow()

    private val _audioStreamUsageMode = MutableStateFlow(AudioDeviceResolver.getAudioStreamUsageMode(application))
    val audioStreamUsageMode: StateFlow<String> = _audioStreamUsageMode.asStateFlow()

    fun setAudioStreamUsageMode(mode: String) {
        AudioDeviceResolver.setAudioStreamUsageMode(application, mode)
        _audioStreamUsageMode.value = AudioDeviceResolver.getAudioStreamUsageMode(application)
    }

    private val _testGroupPositionMode = MutableStateFlow(prefs.getString("test_group_position_mode", "BOTTOM") ?: "BOTTOM")
    val testGroupPositionMode: StateFlow<String> = _testGroupPositionMode.asStateFlow()

    private val _activationFailureMessage = MutableStateFlow<String?>(null)
    val activationFailureMessage: StateFlow<Boolean> = _activationFailureMessage.map { it != null }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val currentActivationFailureMessage: StateFlow<String?> = _activationFailureMessage.asStateFlow()

    private val _isLoggingActive = MutableStateFlow(prefs.getBoolean("playback_logging_active", false))
    val isLoggingActive: StateFlow<Boolean> = _isLoggingActive.asStateFlow()

    private val _enableHapticOnToggle = MutableStateFlow(prefs.getBoolean("enableHapticOnToggle", true))
    val enableHapticOnToggle: StateFlow<Boolean> = _enableHapticOnToggle.asStateFlow()

    private val _globalSearchEnabled = MutableStateFlow(prefs.getBoolean("globalSearchEnabled", false))
    val globalSearchEnabled: StateFlow<Boolean> = _globalSearchEnabled.asStateFlow()

    private val _gestureSearchEnabled = MutableStateFlow(prefs.getBoolean("gestureSearchEnabled", true))
    val gestureSearchEnabled: StateFlow<Boolean> = _gestureSearchEnabled.asStateFlow()

    private val _progressAllDisplayMode = MutableStateFlow(
        com.example.data.model.progress.ProgressAllDisplayMode.fromKey(
            prefs.getString("progressAllDisplayMode", com.example.data.model.progress.ProgressAllDisplayMode.SIDE_BY_SIDE.name)
        )
    )
    val progressAllDisplayMode: StateFlow<com.example.data.model.progress.ProgressAllDisplayMode> =
        _progressAllDisplayMode.asStateFlow()

    private val _progressPrimaryFirstType = MutableStateFlow(
        runCatching {
            com.example.data.model.progress.MaterialType.valueOf(
                prefs.getString("progressPrimaryFirstType", com.example.data.model.progress.MaterialType.COURSE.name)
                    ?: com.example.data.model.progress.MaterialType.COURSE.name
            )
        }.getOrDefault(com.example.data.model.progress.MaterialType.COURSE)
    )
    val progressPrimaryFirstType: StateFlow<com.example.data.model.progress.MaterialType> =
        _progressPrimaryFirstType.asStateFlow()

    private val _ambientEnabled = MutableStateFlow(prefs.getBoolean("ambientEnabled", true))
    val ambientEnabled: StateFlow<Boolean> = _ambientEnabled.asStateFlow()

    private val _ambientIntensity = MutableStateFlow(prefs.getFloat("ambientIntensity", 1.0f))
    val ambientIntensity: StateFlow<Float> = _ambientIntensity.asStateFlow()

    private val _ambientColorPalette = MutableStateFlow(prefs.getInt("ambientColorPalette", 0))
    val ambientColorPalette: StateFlow<Int> = _ambientColorPalette.asStateFlow()

    private fun loadAllServicesExpandedCategories(): String {
        val raw = runCatching { prefs.getString(KEY_ALL_SERVICES_EXPANDED_CATEGORIES, null) }.getOrNull()
        return com.example.ui.screens.ServiceCategoryId.normalizeExpandedEncoded(raw)
    }

    private val _allServicesExpandedCategories = MutableStateFlow(loadAllServicesExpandedCategories())
    val allServicesExpandedCategories: StateFlow<String> = _allServicesExpandedCategories.asStateFlow()

    fun toggleAllServicesCategoryExpanded(categoryName: String) {
        val updated = com.example.ui.screens.ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = _allServicesExpandedCategories.value,
            categoryName = categoryName
        )
        _allServicesExpandedCategories.value = updated
        prefs.edit().putString(KEY_ALL_SERVICES_EXPANDED_CATEGORIES, updated).apply()
    }

    private val _gestureScaleState = MutableStateFlow(com.example.ui.utils.GestureScaleState.NORMAL)
    val gestureScaleState: StateFlow<com.example.ui.utils.GestureScaleState> = _gestureScaleState.asStateFlow()

    fun setGestureScaleState(state: com.example.ui.utils.GestureScaleState) {
        _gestureScaleState.value = state
    }

    private val _pendingSettingsScrollIndex = MutableStateFlow<Int?>(null)
    val pendingSettingsScrollIndex: StateFlow<Int?> = _pendingSettingsScrollIndex.asStateFlow()

    private val _isSidebarExpanded = MutableStateFlow(prefs.getBoolean("isSidebarExpanded", false))
    val isSidebarExpanded: StateFlow<Boolean> = _isSidebarExpanded.asStateFlow()
    
    private val _backupExportPath = MutableStateFlow(prefs.getString("backupExportPath", null))
    val backupExportPath: StateFlow<String?> = _backupExportPath.asStateFlow()

    private val _backupProgress = MutableStateFlow<BackupProgressState?>(null)
    val backupProgress: StateFlow<BackupProgressState?> = _backupProgress.asStateFlow()

    private var lastSavedGroupId: Long? = null
    private var lastSavedActiveDays: List<Int>? = null
    private var lastSavedSoundUri: String = "builtin_chime"
    private var lastSavedSoundTitle: String = "Chime Alert"
    private var lastSavedVolume: Float = 0.8f
    private var lastSavedVibrate: Boolean = true
    private var lastSavedAudioDevice: String = "DEFAULT"
    private var lastSavedRepeatCount: Int = 1
    private var lastSavedHour: Int = 8
    private var lastSavedMinute: Int = 0
    private var lastSavedReservationType: String = "SOUND"
    private var lastSavedGroupTimestamp: Long = 0L

    val nextScheduledSoundText: StateFlow<String>

    private val _isSnoozing = MutableStateFlow(false)
    val isSnoozing: StateFlow<Boolean> = _isSnoozing.asStateFlow()

    private val _snoozeEndTime = MutableStateFlow(0L)
    val snoozeEndTime: StateFlow<Long> = _snoozeEndTime.asStateFlow()

    // --- Realtime Timer & Stopwatch State ---
    private val _timerTotalSeconds = MutableStateFlow(0L)
    val timerTotalSeconds: StateFlow<Long> = _timerTotalSeconds.asStateFlow()

    private val _timerRemainingSeconds = MutableStateFlow(0L)
    val timerRemainingSeconds: StateFlow<Long> = _timerRemainingSeconds.asStateFlow()

    private val _isTimerRunning = MutableStateFlow(false)
    val isTimerRunning: StateFlow<Boolean> = _isTimerRunning.asStateFlow()

    private val _isTimerPaused = MutableStateFlow(false)
    val isTimerPaused: StateFlow<Boolean> = _isTimerPaused.asStateFlow()

    private val _timerLabel = MutableStateFlow(application.tr("타이머", "Timer"))
    val timerLabel: StateFlow<String> = _timerLabel.asStateFlow()

    private val _stopwatchElapsedMillis = MutableStateFlow(0L)
    val stopwatchElapsedMillis: StateFlow<Long> = _stopwatchElapsedMillis.asStateFlow()

    private val _isStopwatchRunning = MutableStateFlow(false)
    val isStopwatchRunning: StateFlow<Boolean> = _isStopwatchRunning.asStateFlow()

    private var timerTargetEndTimeMs: Long = 0L
    private var stopwatchBaseStartTimeMs: Long = 0L

    private var timerJob: kotlinx.coroutines.Job? = null
    private var stopwatchJob: kotlinx.coroutines.Job? = null

    init {
        val initStartTime = System.nanoTime()
        PlaybackLogger.logEventIfEnabled(application, "APP_VIEWMODEL_INIT", "SoundViewModel 초기화 시작 (DB, Repository, Scheduler 바인딩)")
        val db = AppDatabase.getDatabase(application)
        val dao = db.soundDao()
        val scheduler = AlarmScheduler(application)
        repository = SoundRepository(db, dao, scheduler, application)

        // P0-2: 테이블별 단일 공유 Room 원본 Flow (중복 Room Flow 구독·중복 쿼리 제거)
        // 실제 DB 최초 방출 여부(_schedulesLoaded, _groupsReady)와 세대 번호(dataRevision)를 원자적으로 추적합니다.
        val sharedRevisionedSchedulesFlow: SharedFlow<RevisionedSchedules> = repository.allSchedules
            .map { schedules ->
                val rev = dataRevisionGenerator.incrementAndGet()
                _latestDataRevision.value = rev
                if (!_schedulesLoaded.value) {
                    _schedulesLoaded.value = true
                    if (_playbackLoggingEnabled.value) {
                        val durationMs = (System.nanoTime() - initStartTime) / 1_000_000.0
                        PlaybackLogger.logEventIfEnabled(
                            application,
                            "THREAD_LAUNCH_DB_SCHEDULES_LOAD_COMPLETE",
                            "알람 일정 목록 DB 최초 로딩 완료 (총 ${schedules.size}개, rev=$rev, 초기화 시작 후 경과: ${String.format("%.3f", durationMs)} ms)"
                        )
                    }
                }
                RevisionedSchedules(rev, schedules)
            }
            .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

        val sharedGroupsFlow: SharedFlow<List<SoundGroup>> = repository.allGroups
            .onEach { groups ->
                if (!_groupsReady.value) {
                    _groupsReady.value = true
                    if (_playbackLoggingEnabled.value) {
                        val durationMs = (System.nanoTime() - initStartTime) / 1_000_000.0
                        PlaybackLogger.logEventIfEnabled(
                            application,
                            "THREAD_LAUNCH_DB_GROUPS_LOAD_COMPLETE",
                            "알람 그룹 목록 DB 최초 로딩 완료 (총 ${groups.size}개, 초기화 시작 후 경과: ${String.format("%.3f", durationMs)} ms)"
                        )
                    }
                }
            }
            .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

        allSchedules = sharedRevisionedSchedulesFlow
            .map { it.schedules }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

        allGroups = combine(sharedGroupsFlow, _testGroupPositionMode) { groups, positionMode ->
            when (positionMode) {
                "TOP_PINNED" -> groups.sortedByDescending { isTestGroup(it) }
                "BOTTOM" -> groups.sortedBy { isTestGroup(it) }
                else -> groups
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

        // P1-1: 커스텀 음원 목록은 초기 사운드 알람 탭 진입 시 즉시 조회하지 않고(SharingStarted.Lazily),
        // 사운드 라이브러리/편집창/검색 진입 시 최초 1회 구독 후 ViewModel에 캐시해 재사용합니다.
        var initialCustomSoundsLogged = false
        allCustomSounds = repository.allCustomSounds
            .onEach { sounds ->
                if (_playbackLoggingEnabled.value) {
                    if (!initialCustomSoundsLogged) {
                        initialCustomSoundsLogged = true
                        PlaybackLogger.logEventIfEnabled(
                            application,
                            "THREAD_LAUNCH_CUSTOM_SOUNDS_LOAD_COMPLETE",
                            "사용자 음원 목록 지연 최초 로딩 완료 (총 ${sounds.size}개)"
                        )
                    }
                    if (PlaybackLogger.isCategoryLoggingActive(LogCategory.DATA_SIZE) && sounds.isNotEmpty()) {
                        val totalSize = sounds.sumOf { PlaybackLogger.calculateEstimatedRamUsage(it) }
                        PlaybackLogger.logEventIfEnabled(application, "DATA_SIZE: 음원 데이터 목록 로드 완료 (총 ${sounds.size}개, 추정 용량: $totalSize Bytes)")
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        // P1: 1단계 — 단일 공유 Flow에서 일정 변경 시에만 그룹별 버킷을 1회 계산 (매분 시간 갱신과 완전 분리)
        val groupedSoundDataFlow: StateFlow<GroupedSoundData> = sharedRevisionedSchedulesFlow
            .map { revData ->
                val schedules = revData.schedules
                val soundOnly = ArrayList<SoundSchedule>(schedules.size)
                for (i in 0 until schedules.size) {
                    val item = schedules[i]
                    if (item.category == "SOUND") soundOnly.add(item)
                }
                GroupedSoundData(
                    revision = revData.revision,
                    schedulesByGroup = groupSchedulesByGroupId(soundOnly)
                )
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, GroupedSoundData(0L, emptyMap()))

        // P1: 2단계 — 포그라운드 분 경계 갱신 시에는 경량 시간 요약만 갱신
        val currentMinuteTickFlow = flow {
            while (true) {
                val cal = Calendar.getInstance()
                val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                emit(nowMinutes)
                val sec = cal.get(Calendar.SECOND)
                val ms = cal.get(Calendar.MILLISECOND)
                val delayMs = ((60 - sec) * 1000L - ms + 50L).coerceIn(1_000L, 60_050L)
                delay(delayMs)
                if (AppStateManager.executionState.value != AppExecutionState.FOREGROUND) {
                    AppStateManager.executionState.first { it == AppExecutionState.FOREGROUND }
                }
            }
        }.distinctUntilChanged()

        // P1-2: SQLite 집계 쿼리 기반 그룹 통계 요약 (전체 SoundSchedule 객체 역직렬화 없이 즉시 그룹 카드 렌더링 지원)
        @OptIn(ExperimentalCoroutinesApi::class)
        sqlGroupSummaries = currentMinuteTickFlow
            .flatMapLatest { nowMin ->
                repository.getGroupScheduleAggregates(nowMin)
            }
            .map { rows ->
                val map = HashMap<Long?, GroupCardSummary>(rows.size * 2)
                for (i in 0 until rows.size) {
                    val r = rows[i]
                    val nextMin: Int?
                    val isTomorrow: Boolean
                    if (r.enabledCount == 0) {
                        nextMin = null
                        isTomorrow = false
                    } else if (r.nextTodayMinutes != null) {
                        nextMin = r.nextTodayMinutes
                        isTomorrow = false
                    } else {
                        nextMin = r.earliestEnabledMinutes
                        isTomorrow = r.earliestEnabledMinutes != null
                    }
                    map[r.groupId] = GroupCardSummary(
                        totalCount = r.totalCount,
                        enabledCount = r.enabledCount,
                        firstAlarmMinutes = r.firstAlarmMinutes,
                        lastAlarmMinutes = r.lastAlarmMinutes,
                        nextAlarmMinutes = nextMin,
                        nextAlarmIsTomorrow = isTomorrow
                    )
                }
                map as Map<Long?, GroupCardSummary>
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())

        // P1-2: 선택된 그룹 필터의 알람 총 개수 SQL COUNT(*)
        @OptIn(ExperimentalCoroutinesApi::class)
        filteredScheduleCount = _selectedGroupFilter
            .flatMapLatest { filterId ->
                repository.getFilteredScheduleCount(filterId)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

        preparedSoundGroupBuckets = combine(groupedSoundDataFlow, currentMinuteTickFlow) { grouped, nowMinutes ->
            buildPreparedGroupBucketsFromGrouped(grouped.schedulesByGroup, nowMinutes)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, PreparedGroupBuckets.EMPTY)

        // P1: 3단계 — ScheduleListSnapshot은 groupedSoundDataFlow + 필터 + 정렬에만 의존 (매분 재정렬 0건)
        @OptIn(ExperimentalCoroutinesApi::class)
        scheduleListSnapshot = combine(
            groupedSoundDataFlow,
            _selectedGroupFilter,
            _selectedSortOptionName
        ) { grouped, groupId, sortName ->
            Triple(grouped, groupId, sortName)
        }
            .mapLatest { (grouped, groupId, sortName) ->
                currentCoroutineContext().ensureActive()
                ScrollPerfTrace.section(PerfettoTraceCategories.SNAPSHOT_PREPARE) {
                    val bucketKey = if (groupId == null || groupId == -1L) null else groupId
                    val filtered = grouped.schedulesByGroup[bucketKey] ?: emptyList()
                    currentCoroutineContext().ensureActive()
                    val sorted = sortSoundSchedulesByName(filtered, sortName)
                    currentCoroutineContext().ensureActive()
                    ScheduleListSnapshot(
                        dataRevision = grouped.revision,
                        filterGroupId = groupId,
                        sortOptionName = sortName,
                        sortedSchedules = sorted,
                        totalCount = filtered.size
                    )
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, ScheduleListSnapshot.EMPTY)

        // P0: 데이터 세대 번호(dataRevision == preparedRevision)와 그룹 준비 완료가 모두 일치할 때만 준비 완료 판정
        soundTabReadyState = combine(
            _latestDataRevision,
            scheduleListSnapshot,
            _groupsReady,
            _schedulesLoaded
        ) { latestRev, snapshot, groupsReady, schedulesLoaded ->
            SoundTabReadyState(
                dataRevision = latestRev,
                preparedRevision = snapshot.dataRevision,
                snapshotReady = snapshot.dataRevision > 0L,
                groupsReady = groupsReady,
                schedulesLoaded = schedulesLoaded
            )
        }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.Eagerly, SoundTabReadyState.INITIAL)

        @OptIn(ExperimentalCoroutinesApi::class)
        pagedSchedules = combine(_selectedGroupFilter, _selectedSortOptionName) { filter, sortName ->
            filter to sortName
        }
            .distinctUntilChanged()
            .flatMapLatest { (filter, sortName) ->
                repository.getPagedSchedules(pageSize = 30, filterGroupId = filter, sortOptionName = sortName)
            }
            .cachedIn(viewModelScope)

        // 공유 원본 Flow 기반 세대 일치 완료 시점에 초기 데이터 준비 플래그 전환 (중복 repository.allGroups.first() 제거)
        viewModelScope.launch(Dispatchers.Default) {
            soundTabReadyState.first { it.isReady }
            ScrollPerfTrace.instant(PerfettoTraceCategories.SOUND_TAB_READY_TRANSITION)
            _isInitialDataLoaded.value = true
        }

        // UI 데이터 방출 완료 후 유휴 백그라운드(Dispatchers.Default)에서 비동기로 용량 및 시스템 메모리 로깅 처리
        // 내장 수능 타종 37개 음원 DB 등록은 첫 프레임 표시 후 warmUpAfterFirstFrame()에서 1회 실행
        viewModelScope.launch(Dispatchers.Default) {
            _isInitialDataLoaded.first { it }
            launch(Dispatchers.IO) {
                runCatching {
                    repository.cleanupOrphanedStorageFiles(minAgeMs = 30_000L)
                    _managedStorageSnapshot.value = repository.inspectManagedStorage()
                }
            }
            launch {
                allSchedules.collect { list ->
                    if (PlaybackLogger.isCategoryLoggingActive(LogCategory.DATA_SIZE) && list.isNotEmpty()) {
                        val totalSize = list.sumOf { PlaybackLogger.calculateEstimatedRamUsage(it) }
                        PlaybackLogger.logEventIfEnabled(application, "DATA_SIZE: 알람 데이터 목록 로드 완료 (총 ${list.size}개, 추정 용량: $totalSize Bytes)")
                        logSystemUsage("알람 데이터 목록 로드")
                    }
                }
            }
            launch {
                allGroups.collect { list ->
                    if (PlaybackLogger.isCategoryLoggingActive(LogCategory.DATA_SIZE) && list.isNotEmpty()) {
                        val totalSize = list.sumOf { PlaybackLogger.calculateEstimatedRamUsage(it) }
                        PlaybackLogger.logEventIfEnabled(application, "DATA_SIZE: 그룹 데이터 목록 로드 완료 (총 ${list.size}개, 추정 용량: $totalSize Bytes)")
                        logSystemUsage("그룹 데이터 목록 로드")
                    }
                }
            }
        }

        nextScheduledSoundText = combine(allSchedules, allGroups) { schedules, groups ->
            calculateNextAlarmText(schedules, groups)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.Lazily,
            application.tr("켜진 예약이 없습니다", "No active schedules")
        )

        viewModelScope.launch {
            com.example.alarm.AlarmExecutionService.playbackState.collect { state ->
                _activePlayback.value = if (state.isPlaying) {
                    ActivePlaybackData(
                        title = state.title.orEmpty(),
                        soundTitle = state.soundTitle.orEmpty()
                    )
                } else {
                    null
                }
                _isSnoozing.value = state.isSnoozing
                _snoozeEndTime.value = state.snoozeEndTime
            }
        }

        // Observe AppExecutionState: When moving to BACKGROUND / SCREEN_OFF, pause active UI ticker coroutines (remove update cause)
        // When moving back to FOREGROUND, accurately recalculate elapsed/remaining time and resume tickers.
        viewModelScope.launch {
            AppStateManager.executionState.collect { state ->
                when (state) {
                    AppExecutionState.BACKGROUND, AppExecutionState.SCREEN_OFF -> {
                        // Suspend high-frequency UI tickers
                        if (_isStopwatchRunning.value) {
                            stopwatchJob?.cancel()
                        }
                        // Note: timerJob is NOT cancelled here because it must continue evaluating every second 
                        // even in the background, so it can trigger the alarm when it reaches 0.
                    }
                    AppExecutionState.FOREGROUND -> {
                        // Resume stopwatch ticker with true wall-clock time if it was running
                        if (_isStopwatchRunning.value) {
                            startStopwatchTicker()
                        }
                    }
                }
            }
        }

        // Observe TimerCoordinator commands
        viewModelScope.launch {
            com.example.domain.alarm.TimerCoordinator.pendingTimerCommand.collect { cmd ->
                if (cmd != null) {
                    val csatActive = com.example.domain.alarm.TimerCoordinator.isCsatTimerActive.value
                    val isControlAction = cmd.action in setOf("PAUSE", "RESUME", "RESET", "STOP", "TOGGLE_PAUSE")
                    if (!(csatActive && isControlAction)) {
                        when (cmd.action) {
                            "START" -> startTimer(cmd.durationSeconds.coerceAtLeast(1L), cmd.label)
                            "PAUSE" -> pauseTimer()
                            "RESUME" -> resumeTimer()
                            "RESET", "STOP" -> resetTimer()
                        }
                        com.example.domain.alarm.TimerCoordinator.consumeTimerCommand()
                    }
                }
            }
        }
        viewModelScope.launch {
            com.example.domain.alarm.TimerCoordinator.pendingStopwatchCommand.collect { cmd ->
                if (cmd != null) {
                    when (cmd.action) {
                        "START" -> startStopwatch()
                        "PAUSE" -> pauseStopwatch()
                        "RESET", "STOP" -> resetStopwatch()
                    }
                    com.example.domain.alarm.TimerCoordinator.consumeStopwatchCommand()
                }
            }
        }
    }

    fun warmUpAfterFirstFrame() {
        // 3단계(유휴 시간) 작업: 내장 수능 타종 DB 동기화를 첫 프레임 이후 Dispatchers.IO에서 1회 수행
        if (hasSyncedBundledCsatBells.compareAndSet(false, true)) {
            viewModelScope.launch(Dispatchers.IO) {
                ensureBundledCsatBellsRegistered()
            }
        }
        // 진단 전용 작업: 중복 Room Flow 구독이나 allCustomSounds 강제 구독 없이
        // 이미 공유 Flow에 로드된 메모리 상태만 읽어 RAM 추정치를 기록합니다.
        if (!_playbackLoggingEnabled.value) return
        viewModelScope.launch(Dispatchers.Default) {
            _isInitialDataLoaded.first { it }
            val initialSchedules = allSchedules.value
            val initialGroups = allGroups.value
            val initialCustomSounds = allCustomSounds.value

            var totalSchedulesRam = 0L
            initialSchedules.forEach {
                totalSchedulesRam += PlaybackLogger.calculateEstimatedRamUsage(it)
            }
            var totalGroupsRam = 0L
            initialGroups.forEach {
                totalGroupsRam += PlaybackLogger.calculateEstimatedRamUsage(it)
            }
            var totalCustomSoundsRam = 0L
            initialCustomSounds.forEach {
                totalCustomSoundsRam += PlaybackLogger.calculateEstimatedRamUsage(it)
            }

            PlaybackLogger.logEventIfEnabled(
                getApplication(),
                "RAM_USAGE_LOAD",
                "알람 리스트 RAM 사용량: ${totalSchedulesRam} bytes, 그룹 리스트 RAM 사용량: ${totalGroupsRam} bytes, 커스텀 사운드 리스트 RAM 사용량: ${totalCustomSoundsRam} bytes"
            )
        }
    }

    private suspend fun scanSystemAlarms() {
        val systemAlarmsDir = File("/system/media/audio/alarms/")
        if (!systemAlarmsDir.exists() || !systemAlarmsDir.isDirectory) return

        val existingPaths = allCustomSounds.value
            .asSequence()
            .map { it.uriPath }
            .toHashSet()

        val newSounds = mutableListOf<CustomSound>()
        systemAlarmsDir.listFiles()
            ?.asSequence()
            ?.filter { file ->
                file.name.endsWith(".mp3", true) ||
                file.name.endsWith(".m4a", true) ||
                file.name.endsWith(".wav", true) ||
                file.name.endsWith(".ogg", true) ||
                file.name.endsWith(".flac", true)
            }
            ?.forEach { file ->
                if (file.absolutePath !in existingPaths) {
                    newSounds.add(
                        CustomSound(
                            name = file.nameWithoutExtension,
                            uriPath = file.absolutePath,
                            isBuiltIn = true
                        )
                    )
                }
            }
            
        if (newSounds.isNotEmpty()) {
            repository.insertCustomSounds(newSounds)
        }
    }

    private suspend fun ensureBundledCsatBellsRegistered() {
        val currentSounds = runCatching { repository.allCustomSounds.first() }.getOrDefault(emptyList())
        // 중복 삽입된 기본 내장 음원(동일 uriPath) 자동 정리
        val duplicateBuiltIns = currentSounds
            .filter { it.isBuiltIn }
            .groupBy { it.uriPath }
            .values
            .flatMap { sameUriList ->
                if (sameUriList.size > 1) sameUriList.sortedBy { it.id }.drop(1) else emptyList()
            }
        duplicateBuiltIns.forEach { dup ->
            runCatching { repository.deleteCustomSound(dup) }
        }

        val existingUris = currentSounds.asSequence().map { it.uriPath }.toHashSet()
        val missingCsatBells = com.example.ui.screens.timer.CsatEmbeddedData.BELLS.mapNotNull { bell ->
            val assetUri = "asset:///csat_bells/${bell.file}"
            if (assetUri in existingUris) {
                null
            } else {
                CustomSound(
                    name = bell.file.substringBeforeLast('.'),
                    uriPath = assetUri,
                    isBuiltIn = true,
                    durationSeconds = kotlin.math.max(1, kotlin.math.round(bell.durSec).toInt())
                )
            }
        }
        if (missingCsatBells.isNotEmpty()) {
            repository.insertCustomSounds(missingCsatBells)
        }
    }

    fun selectTab(index: Int) {
        val sanitized = if (index in 0..5) index else 1
        onNavigationTabChanged(sanitized)
        _externalTabNavigationEvent.tryEmit(sanitized)
    }

    fun onNavigationTabChanged(index: Int) {
        val sanitized = if (index in 0..5) index else 1
        savedStateHandle["selected_tab_index"] = sanitized
        _isSelectionMode.value = false
        if (sanitized == 4) { // Sound Library Tab
            triggerSystemAlarmScan()
        }
    }

    private var hasScannedSystemAlarms = false
    fun triggerSystemAlarmScan() {
        if (hasScannedSystemAlarms) return
        hasScannedSystemAlarms = true
        viewModelScope.launch(Dispatchers.IO) {
            val taskStart = System.nanoTime()
            PlaybackLogger.logEventIfEnabled(getApplication(), "THREAD_LAUNCH_SYSTEM_ALARM_SCAN_START", "시스템 음원 스캔 백그라운드 코루틴 작업 시작 (Dispatchers.IO)")
            scanSystemAlarms()
            val durationMs = (System.nanoTime() - taskStart) / 1_000_000.0
            PlaybackLogger.logEventIfEnabled(
                getApplication(),
                "THREAD_LAUNCH_SYSTEM_ALARM_SCAN_COMPLETE",
                "시스템 음원 스캔 백그라운드 코루틴 작업 완료 (소요 시간: ${String.format("%.3f", durationMs)} ms)"
            )
        }
    }

    fun setThemeMode(mode: Int) {
        _themeMode.value = mode
        prefs.edit().putInt("themeMode", mode).apply()
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _dynamicColorEnabled.value = enabled
        prefs.edit().putBoolean("dynamicColorEnabled", enabled).apply()
    }

    fun setDefaultVibrate(enabled: Boolean) {
        _defaultVibrate.value = enabled
        val editor = prefs.edit().putBoolean("defaultVibrate", enabled)
        if (enabled || _enableHapticOnToggle.value) {
            editor.putBoolean("last_active_default_vibrate", enabled)
            editor.putBoolean("last_active_enable_haptic", _enableHapticOnToggle.value)
        }
        editor.apply()
    }

    fun setUnifiedVibrationMaster(enabled: Boolean) {
        if (!enabled) {
            val currentDefaultVib = _defaultVibrate.value
            val currentHaptic = _enableHapticOnToggle.value
            val editor = prefs.edit()
            if (currentDefaultVib || currentHaptic) {
                editor.putBoolean("last_active_default_vibrate", currentDefaultVib)
                editor.putBoolean("last_active_enable_haptic", currentHaptic)
            }
            _defaultVibrate.value = false
            _enableHapticOnToggle.value = false
            editor.putBoolean("defaultVibrate", false)
                .putBoolean("enableHapticOnToggle", false)
                .apply()
        } else {
            var restoreDefaultVib = prefs.getBoolean("last_active_default_vibrate", true)
            var restoreHaptic = prefs.getBoolean("last_active_enable_haptic", true)
            if (!restoreDefaultVib && !restoreHaptic) {
                restoreDefaultVib = true
                restoreHaptic = true
            }
            _defaultVibrate.value = restoreDefaultVib
            _enableHapticOnToggle.value = restoreHaptic
            prefs.edit()
                .putBoolean("defaultVibrate", restoreDefaultVib)
                .putBoolean("enableHapticOnToggle", restoreHaptic)
                .apply()
        }
    }

    fun setDefaultVolume(volume: Float) {
        _defaultVolume.value = volume
        prefs.edit().putFloat("defaultVolume", volume).apply()
    }

    fun setRememberGroupTimeoutMinutes(minutes: Int) {
        _rememberGroupTimeoutMinutes.value = minutes
        prefs.edit().putInt("rememberGroupTimeoutMinutes", minutes).apply()
    }

    fun setEnableTempSaveSettings(enabled: Boolean) {
        _enableTempSaveSettings.value = enabled
        prefs.edit().putBoolean("enableTempSaveSettings", enabled).apply()
    }

    fun setPlaybackLoggingEnabled(enabled: Boolean) {
        _playbackLoggingEnabled.value = enabled
        prefs.edit().putBoolean("playback_logging_enabled", enabled).apply()
        
        // Disable active logging if the feature toggle is turned off
        if (!enabled && _isLoggingActive.value) {
            setLoggingActive(false)
        }
    }

    fun setLogCategoryEnabled(category: LogCategory, enabled: Boolean) {
        val updated = _logCategoryStates.value.toMutableMap()
        updated[category] = enabled
        _logCategoryStates.value = updated
        prefs.edit().putBoolean(category.prefKey, enabled).apply()
    }

    fun setLogCategoryGroupEnabled(group: LogCategoryGroup, enabled: Boolean) {
        val categories = LogCategory.groupedCategories[group].orEmpty()
        if (categories.isEmpty()) return
        val updated = _logCategoryStates.value.toMutableMap()
        val editor = prefs.edit()
        for (cat in categories) {
            updated[cat] = enabled
            editor.putBoolean(cat.prefKey, enabled)
        }
        _logCategoryStates.value = updated
        editor.apply()
    }

    fun setAllLogCategoriesEnabled(enabled: Boolean) {
        val updated = LogCategory.entries.associateWith { enabled }
        val editor = prefs.edit()
        for (cat in LogCategory.entries) {
            editor.putBoolean(cat.prefKey, enabled)
        }
        _logCategoryStates.value = updated
        editor.apply()
    }

    fun refreshManagedStorageSnapshot() {
        viewModelScope.launch(Dispatchers.IO) {
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun cleanupOrphanedStorageFiles(onResult: (AppStorageManager.CleanupResult) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.cleanupOrphanedStorageFiles(minAgeMs = 0L)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
            withContext(Dispatchers.Main) {
                onResult(result)
            }
        }
    }

    private fun getAppVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        } catch (e: Exception) {
            "1.0.0"
        }
    }

    fun setLoggingActive(active: Boolean) {
        _isLoggingActive.value = active
        prefs.edit().putBoolean("playback_logging_active", active).apply()
        val context = getApplication<Application>()
        val currentVersion = getAppVersionName(context)
        if (active) {
            val fileName = PlaybackLogger.startLoggingSession(context)
            PlaybackLogger.logEvent(context, "재생 로그 기록 활성화 (기록 시작) [앱 버전: $currentVersion]")
            val publicPath = PlaybackLogger.exportLogToPublicDownloads(context)
            android.widget.Toast.makeText(
                context,
                context.tr(
                    "🔔 재생 로그 기록 시작됨! (버전: $currentVersion) 저장 위치: $publicPath",
                    "🔔 Playback logging started! (v$currentVersion) Saved to: $publicPath"
                ),
                android.widget.Toast.LENGTH_LONG
            ).show()
        } else {
            PlaybackLogger.logEvent(context, "재생 로그 기록 비활성화 (저장 완료) [앱 버전: $currentVersion]")
            val publicPath = PlaybackLogger.exportLogToPublicDownloads(context)
            android.widget.Toast.makeText(
                context,
                context.tr(
                    "🔔 재생 로그 기록 종료 및 저장 완료! (버전: $currentVersion) 저장 위치: $publicPath",
                    "🔔 Playback logging stopped and saved! (v$currentVersion) Saved to: $publicPath"
                ),
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    fun setPlaybackLoggingAppend(enabled: Boolean) {
        _playbackLoggingAppend.value = enabled
        prefs.edit().putBoolean("playback_logging_append", enabled).apply()
    }

    fun setDeveloperModeEnabled(enabled: Boolean) {
        _developerModeEnabled.value = enabled
        prefs.edit().putBoolean("developer_mode_enabled", enabled).apply()
        if (enabled) {
            _activationFailureMessage.value = null
        } else {
            // Auto stop logging when developer mode is turned off
            if (_isLoggingActive.value) {
                setLoggingActive(false)
            }
        }
    }

    fun setBlockNotificationSettingsRedirect(enabled: Boolean) {
        _blockNotificationSettingsRedirect.value = enabled
        prefs.edit().putBoolean("block_notification_settings_redirect", enabled).apply()
        PlaybackLogger.logEventIfEnabled(getApplication(), "SETTINGS_CHANGE", "알림 설정으로의 리디렉션 차단: $enabled")
    }

    fun setLiveNotificationsEnabled(enabled: Boolean) {
        _liveNotificationsEnabled.value = enabled
        prefs.edit().putBoolean("live_notifications_enabled", enabled).apply()
        val msg = if (enabled) {
            "[LIVE_NOTIFICATIONS_ENABLED] Android 16 & 17 라이브 액티비티(실시간 알림) 활성화"
        } else {
            "[LIVE_NOTIFICATIONS_DISABLED] Android 16 & 17 라이브 액티비티(실시간 알림) 사용자 비활성화"
        }
        PlaybackLogger.logEventIfEnabled(getApplication(), "LIVE_NOTIFICATION_LOG", msg)
    }

    fun setDevDisableLiveNotifications(enabled: Boolean) {
        _devDisableLiveNotifications.value = enabled
        prefs.edit().putBoolean("dev_disable_live_notifications", enabled).apply()
        val msg = if (enabled) {
            "[LIVE_NOTIFICATION_DEV_DISABLED] 개발자 옵션에 의해 실시간 알림이 비활성화되었습니다."
        } else {
            "[LIVE_NOTIFICATION_DEV_ENABLED] 개발자 옵션에 의한 실시간 알림 비활성화가 해제되었습니다."
        }
        PlaybackLogger.logEventIfEnabled(getApplication(), "LIVE_NOTIFICATION_LOG", msg)
    }

    fun checkLiveNotificationStatusAndLog() {
        val context = getApplication<Application>()
        val blockRedirect = _blockNotificationSettingsRedirect.value
        val devDisableLive = _devDisableLiveNotifications.value

        if (devDisableLive) {
            PlaybackLogger.logEventIfEnabled(
                context,
                "LIVE_NOTIFICATION_LOG",
                "[LIVE_NOTIFICATION_DEV_DISABLED] 개발자 옵션에서 실시간 알림이 비활성화되어 있습니다. (개발자 설정 확인 필요)"
            )
        }

        val isLiveSupportedOs = com.example.alarm.LiveUpdateSupport.isLiveUpdateSupported
        if (isLiveSupportedOs) {
            val nm = context.getSystemService(android.app.NotificationManager::class.java)
            val areNotificationsEnabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            val canPromote = com.example.alarm.LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)

            if (!areNotificationsEnabled || !canPromote || devDisableLive) {
                val logMessage = if (devDisableLive) {
                    "[LIVE_NOTIFICATION_DISABLED] 개발자 옵션에 의해 실시간 알림이 비활성화 상태입니다. 실시간 알림을 정상 수신하려면 옵션을 활성화하세요."
                } else {
                    "[LIVE_NOTIFICATION_DISABLED] 실시간 정보 지원 안드로이드 OS 환경이나 실시간 알림 옵션(또는 앱 알림 권한)이 비활성화되어 있습니다. 알림을 제대로 받으려면 실시간 알림 옵션을 활성화하세요."
                }
                PlaybackLogger.logEventIfEnabled(context, "LIVE_NOTIFICATION_LOG", logMessage)

                if (blockRedirect) {
                    PlaybackLogger.logEventIfEnabled(
                        context,
                        "NOTIFICATION_REDIRECT_BLOCKED",
                        "[NOTIFICATION_REDIRECT_BLOCKED] '알림 설정으로의 리디렉션 차단' 옵션이 켜져 있어 알림 설정 화면으로 자동 이동하지 않습니다."
                    )
                }
            }
        }
    }

    fun setAutoSelectAmPmInEditor(enabled: Boolean) {
        _autoSelectAmPmInEditor.value = enabled
        prefs.edit().putBoolean("auto_select_am_pm_in_editor", enabled).apply()
        if (_developerModeEnabled.value) {
            PlaybackLogger.logEvent(getApplication(), "AUTO_AM_PM_SETTING", "알람 편집 AM/PM 자동 설정: $enabled")
        }
    }

    fun setShowBtMacInEditor(enabled: Boolean) {
        _showBtMacInEditor.value = enabled
        prefs.edit().putBoolean("show_bt_mac_in_editor", enabled).apply()
        if (_developerModeEnabled.value) {
            PlaybackLogger.logEvent(getApplication(), "SHOW_BT_MAC_SETTING", "알람 편집 블루투스 MAC 주소 표시 설정: $enabled")
        }
    }

    private fun isTestGroup(group: SoundGroup): Boolean {
        return group.imageUri == "system_test_group_tag"
    }

    fun setTestGroupPositionMode(mode: String) {
        _testGroupPositionMode.value = mode
        prefs.edit().putString("test_group_position_mode", mode).apply()
        if (_developerModeEnabled.value) {
            PlaybackLogger.logEvent(getApplication(), "TEST_GROUP_POSITION", "Test 그룹 배치 설정 변경: $mode")
        }
    }

    fun createTestGroup(onCreated: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val testGroup = SoundGroup(
                name = "Test 그룹",
                colorHex = "#FF5722",
                isEnabled = true,
                imageUri = "system_test_group_tag"
            )
            val groupId = repository.insertGroup(testGroup)

            val cal = java.util.Calendar.getInstance()
            val curHour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val curMin = cal.get(java.util.Calendar.MINUTE)

            val h1 = (curHour + 1) % 24
            val testSchedule1 = SoundSchedule(
                title = "Test 알람 1",
                hour = h1,
                minute = curMin,
                absoluteHour = h1,
                absoluteMinute = curMin,
                groupId = groupId,
                isEnabled = true
            )
            val h2 = (curHour + 2) % 24
            val m2 = (curMin + 15) % 60
            val testSchedule2 = SoundSchedule(
                title = "Test 알람 2",
                hour = h2,
                minute = m2,
                absoluteHour = h2,
                absoluteMinute = m2,
                groupId = groupId,
                isEnabled = true
            )
            repository.insertSchedule(testSchedule1)
            repository.insertSchedule(testSchedule2)

            PlaybackLogger.logEvent(getApplication(), "TEST_GROUP_CREATE", "Test 그룹 생성 완료 (ID: $groupId)")
            onCreated?.invoke(groupId)
        }
    }

    fun deleteAllTestGroups() {
        viewModelScope.launch(Dispatchers.IO) {
            val testGroups = allGroups.value.filter { isTestGroup(it) }
            testGroups.forEach { group ->
                repository.deleteGroupAndSchedules(group)
            }
            PlaybackLogger.logEvent(getApplication(), "TEST_GROUP_DELETE_ALL", "모든 Test 그룹 일괄 삭제 완료 (${testGroups.size}개)")
        }
    }

    fun deleteSelectedTestGroups(groupsToDelete: List<SoundGroup>) {
        viewModelScope.launch(Dispatchers.IO) {
            groupsToDelete.forEach { group ->
                repository.deleteGroupAndSchedules(group)
            }
            PlaybackLogger.logEvent(getApplication(), "TEST_GROUP_DELETE_SELECTED", "선택된 Test 그룹 삭제 완료 (${groupsToDelete.size}개)")
        }
    }

    fun setActivationFailure(message: String?) {
        _activationFailureMessage.value = message
    }

    fun setEnableHapticOnToggle(enabled: Boolean) {
        _enableHapticOnToggle.value = enabled
        val editor = prefs.edit().putBoolean("enableHapticOnToggle", enabled)
        if (enabled || _defaultVibrate.value) {
            editor.putBoolean("last_active_default_vibrate", _defaultVibrate.value)
            editor.putBoolean("last_active_enable_haptic", enabled)
        }
        editor.apply()
    }

    fun setAmbientEnabled(enabled: Boolean) {
        _ambientEnabled.value = enabled
        prefs.edit().putBoolean("ambientEnabled", enabled).apply()
    }

    fun setAmbientIntensity(intensity: Float) {
        _ambientIntensity.value = intensity
        prefs.edit().putFloat("ambientIntensity", intensity).apply()
    }

    fun setAmbientColorPalette(paletteIndex: Int) {
        _ambientColorPalette.value = paletteIndex
        prefs.edit().putInt("ambientColorPalette", paletteIndex).apply()
    }
    
    fun setBackupExportPath(uriStr: String?) {
        _backupExportPath.value = uriStr
        prefs.edit().putString("backupExportPath", uriStr).apply()
    }

    fun getRememberedGroupId(): Long? {
        val timeoutMinutes = _rememberGroupTimeoutMinutes.value
        if (timeoutMinutes <= 0) return null
        val lastId = lastSavedGroupId ?: return null
        val elapsedMinutes = (System.currentTimeMillis() - lastSavedGroupTimestamp) / (1000 * 60)
        return if (elapsedMinutes < timeoutMinutes) lastId else null
    }

    fun getRememberedScheduleTemplate(): SoundSchedule? {
        if (!_enableTempSaveSettings.value) return null

        val timeoutMinutes = _rememberGroupTimeoutMinutes.value
        if (timeoutMinutes <= 0) return null
        val elapsedMinutes = (System.currentTimeMillis() - lastSavedGroupTimestamp) / (1000 * 60)
        if (elapsedMinutes >= timeoutMinutes) return null

        return SoundSchedule(
            groupId = lastSavedGroupId,
            title = "",
            hour = lastSavedHour,
            minute = lastSavedMinute,
            absoluteHour = lastSavedHour,
            absoluteMinute = lastSavedMinute,
            activeDays = lastSavedActiveDays ?: emptyList(),
            soundUri = lastSavedSoundUri,
            soundTitle = lastSavedSoundTitle,
            volume = lastSavedVolume,
            vibrate = lastSavedVibrate,
            audioOutputDevice = lastSavedAudioDevice,
            repeatCount = lastSavedRepeatCount,
            reservationType = lastSavedReservationType
        )
    }

    fun getRememberedActiveDays(): List<Int>? {
        val timeoutMinutes = _rememberGroupTimeoutMinutes.value
        if (timeoutMinutes <= 0) return null
        val lastDays = lastSavedActiveDays ?: return null
        val elapsedMinutes = (System.currentTimeMillis() - lastSavedGroupTimestamp) / (1000 * 60)
        return if (elapsedMinutes < timeoutMinutes) lastDays else null
    }

    fun setGroupFilter(groupId: Long?) {
        _selectedGroupFilter.value = groupId
        val key = "schedule_sort_group_${groupId ?: -1L}"
        val savedSort = prefs.getString(key, "TIME_ASC") ?: "TIME_ASC"
        _selectedSortOptionName.value = savedSort
    }

    fun setGroupSortOption(groupId: Long?, sortOptionName: String) {
        val key = "schedule_sort_group_${groupId ?: -1L}"
        prefs.edit().putString(key, sortOptionName).apply()
        if (groupId == _selectedGroupFilter.value) {
            _selectedSortOptionName.value = sortOptionName
        }
    }

    private fun sortSoundSchedulesByName(
        list: List<SoundSchedule>,
        sortOptionName: String
    ): List<SoundSchedule> {
        if (list.size <= 1) return list
        return when (sortOptionName) {
            "TIME_DESC" -> list.sortedWith(
                compareByDescending<SoundSchedule> { it.hour }
                    .thenByDescending { it.minute }
                    .thenBy { it.title }
                    .thenBy { it.id }
            )
            "ENABLED_FIRST" -> list.sortedWith(
                compareByDescending<SoundSchedule> { it.isEnabled }
                    .thenBy { it.hour }
                    .thenBy { it.minute }
                    .thenBy { it.id }
            )
            "NAME_ASC" -> list.sortedWith(
                compareBy<SoundSchedule> { it.title.ifBlank { "zzz" } }
                    .thenBy { it.hour }
                    .thenBy { it.minute }
                    .thenBy { it.id }
            )
            "NEWEST_FIRST" -> list.sortedWith(
                compareByDescending<SoundSchedule> { it.id }
            )
            "CUSTOM" -> list.sortedWith(
                compareBy<SoundSchedule> { it.sortOrder }
                    .thenBy { it.hour }
                    .thenBy { it.minute }
                    .thenBy { it.id }
            )
            else -> list.sortedWith(
                compareBy<SoundSchedule> { it.hour }
                    .thenBy { it.minute }
                    .thenBy { it.title }
                    .thenBy { it.id }
            )
        }
    }

    /**
     * Macrobenchmark 확장성 검증(10/50/100/300/500개) 전용 결정적 데이터셋 시더.
     * 일반 실행 경로에서는 절대 호출되지 않으며, 벤치마크 인텐트(BENCHMARK_SEED_COUNT)가
     * 명시적으로 전달된 경우에만 벤치마크 전용 그룹을 생성·선택하여 정확한 규모별 성능을 계측합니다.
     */
    fun seedBenchmarkDatasetIfRequested(targetCount: Int, selectBenchmarkGroup: Boolean = true) {
        val clampedCount = targetCount.coerceIn(10, 500)
        viewModelScope.launch(Dispatchers.IO) {
            val benchGroupName = "BENCHMARK_SCALE_$clampedCount"
            val existingGroups = repository.allGroups.first()
            val existingBenchGroup = existingGroups.firstOrNull { it.name == benchGroupName }
            val existingSchedules = if (existingBenchGroup != null) {
                repository.allSchedules.first().filter { it.groupId == existingBenchGroup.id }
            } else {
                emptyList()
            }

            val groupId = if (existingBenchGroup != null && existingSchedules.size == clampedCount) {
                existingBenchGroup.id
            } else {
                val targetGroupId = existingBenchGroup?.id ?: repository.insertGroup(
                    SoundGroup(
                        name = benchGroupName,
                        colorHex = "#3F51B5",
                        isEnabled = true,
                        sortOrder = 999
                    )
                )
                if (existingSchedules.isNotEmpty()) {
                    repository.deleteSchedules(existingSchedules)
                }
                val batch = ArrayList<SoundSchedule>(clampedCount)
                for (i in 0 until clampedCount) {
                    val totalMin = (360 + i * 2) % 1440
                    val h = totalMin / 60
                    val m = totalMin % 60
                    batch.add(
                        SoundSchedule(
                            groupId = targetGroupId,
                            title = "벤치마크 알람 ${i + 1}",
                            hour = h,
                            minute = m,
                            absoluteHour = h,
                            absoluteMinute = m,
                            activeDays = listOf(2, 3, 4, 5, 6),
                            isEnabled = (i % 4 != 0),
                            soundUri = "builtin_chime",
                            soundTitle = "Chime Alert",
                            sortOrder = i,
                            category = "SOUND"
                        )
                    )
                }
                repository.insertSchedules(batch)
                targetGroupId
            }

            if (selectBenchmarkGroup) {
                withContext(Dispatchers.Main) {
                    setGroupFilter(groupId)
                }
            }
        }
    }

    fun setGlobalSearchEnabled(enabled: Boolean) {
        _globalSearchEnabled.value = enabled
        prefs.edit().putBoolean("globalSearchEnabled", enabled).apply()
    }

    fun setGestureSearchEnabled(enabled: Boolean) {
        _gestureSearchEnabled.value = enabled
        prefs.edit().putBoolean("gestureSearchEnabled", enabled).apply()
    }

    fun setProgressAllDisplayMode(mode: com.example.data.model.progress.ProgressAllDisplayMode) {
        _progressAllDisplayMode.value = mode
        prefs.edit().putString("progressAllDisplayMode", mode.name).apply()
    }

    fun setProgressPrimaryFirstType(type: com.example.data.model.progress.MaterialType) {
        _progressPrimaryFirstType.value = type
        prefs.edit().putString("progressPrimaryFirstType", type.name).apply()
    }

    fun setPendingSettingsScrollIndex(index: Int?) {
        _pendingSettingsScrollIndex.value = index
    }

    fun setSidebarExpanded(expanded: Boolean) {
        _isSidebarExpanded.value = expanded
        prefs.edit().putBoolean("isSidebarExpanded", expanded).apply()
    }

    fun toggleSchedule(schedule: SoundSchedule, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val newState = !schedule.isEnabled
            if (!newState) {
                // Turning off: Clear relative time
                if (_developerModeEnabled.value && schedule.relativeHour != null) {
                    PlaybackLogger.logEvent(context, "알람 [${schedule.title}] 비활성화됨 -> 상대 시간 제거")
                }
                repository.resetRelativeTime(schedule.copy(isEnabled = false))
            } else {
                repository.setScheduleEnabled(schedule, true)
            }
            
            if (!newState) {
                // If the user turns off the alarm in the app while it's ringing, stop the sound.
                val intent = android.content.Intent(context, com.example.alarm.AlarmExecutionService::class.java).apply {
                    action = "com.example.alarm.ACTION_STOP"
                }
                context.startService(intent)
            }
        }
    }

    fun resetRelativeTime(schedule: SoundSchedule) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_developerModeEnabled.value && schedule.relativeHour != null) {
                PlaybackLogger.logEvent(getApplication(), "알람 [${schedule.title}] 상대 시간 리셋 -> 절대 시간 복구")
            }
            repository.resetRelativeTime(schedule)
        }
    }
    
    private fun restoreSettings(
        settings: Map<String, Any?>?,
        csatTimerSettings: Map<String, Any?>? = null
    ) {
        val normalizedAppSettings = com.example.data.local.BackupHelper.normalizeAppSettings(
            raw = settings,
            includeDeveloperSettings = true
        )
        if (!normalizedAppSettings.isNullOrEmpty()) {
            val editor = prefs.edit()
            val floatKeys = setOf("defaultVolume", "ambientIntensity")
            val intKeys = setOf("themeMode", "rememberGroupTimeoutMinutes", "ambientColorPalette")
            val longKeys = setOf<String>()

            normalizedAppSettings.forEach { (key, value) ->
                if (value == null) return@forEach
                when {
                    key in floatKeys -> (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.let {
                        editor.putFloat(key, it)
                    }
                    key in intKeys -> (value as? Number)?.toInt()?.let {
                        editor.putInt(key, it)
                    }
                    key in longKeys -> (value as? Number)?.toLong()?.let {
                        editor.putLong(key, it)
                    }
                    value is Boolean -> editor.putBoolean(key, value)
                    value is String -> editor.putString(key, value)
                    value is Int -> editor.putInt(key, value)
                    value is Float -> if (!value.isNaN()) editor.putFloat(key, value)
                    value is Long -> editor.putLong(key, value)
                    value is Double -> {
                        if (!value.isNaN()) {
                            val asLong = value.toLong()
                            if (value == asLong.toDouble() && asLong in Int.MIN_VALUE..Int.MAX_VALUE) {
                                editor.putInt(key, asLong.toInt())
                            } else {
                                editor.putFloat(key, value.toFloat())
                            }
                        }
                    }
                }
            }
            editor.apply()

            _themeMode.value = runCatching { prefs.getInt("themeMode", 0) }.getOrDefault(0).coerceIn(0, 2)
            _dynamicColorEnabled.value = runCatching { prefs.getBoolean("dynamicColorEnabled", true) }.getOrDefault(true)
            _defaultVibrate.value = runCatching { prefs.getBoolean("defaultVibrate", true) }.getOrDefault(true)
            _defaultVolume.value = runCatching { prefs.getFloat("defaultVolume", 0.8f) }.getOrDefault(0.8f).coerceIn(0f, 1f)
            _rememberGroupTimeoutMinutes.value = runCatching { prefs.getInt("rememberGroupTimeoutMinutes", 5) }.getOrDefault(5).coerceAtLeast(0)
            _enableTempSaveSettings.value = runCatching { prefs.getBoolean("enableTempSaveSettings", true) }.getOrDefault(true)
            _playbackLoggingEnabled.value = runCatching { prefs.getBoolean("playback_logging_enabled", false) }.getOrDefault(false)
            _logCategoryStates.value = loadLogCategoryStatesFromPrefs()
            _playbackLoggingAppend.value = runCatching { prefs.getBoolean("playback_logging_append", false) }.getOrDefault(false)
            _developerModeEnabled.value = runCatching { prefs.getBoolean("developer_mode_enabled", false) }.getOrDefault(false)
            _blockNotificationSettingsRedirect.value = runCatching { prefs.getBoolean("block_notification_settings_redirect", false) }.getOrDefault(false)
            _liveNotificationsEnabled.value = runCatching { prefs.getBoolean("live_notifications_enabled", true) }.getOrDefault(true)
            _devDisableLiveNotifications.value = runCatching { prefs.getBoolean("dev_disable_live_notifications", false) }.getOrDefault(false)
            _autoSelectAmPmInEditor.value = runCatching { prefs.getBoolean("auto_select_am_pm_in_editor", false) }.getOrDefault(false)
            _showBtMacInEditor.value = runCatching { prefs.getBoolean("show_bt_mac_in_editor", true) }.getOrDefault(true)
            _testGroupPositionMode.value = runCatching { prefs.getString("test_group_position_mode", "BOTTOM") }.getOrNull() ?: "BOTTOM"
            _isLoggingActive.value = runCatching { prefs.getBoolean("playback_logging_active", false) }.getOrDefault(false)
            _enableHapticOnToggle.value = runCatching { prefs.getBoolean("enableHapticOnToggle", true) }.getOrDefault(true)
            _globalSearchEnabled.value = runCatching { prefs.getBoolean("globalSearchEnabled", false) }.getOrDefault(false)
            _gestureSearchEnabled.value = runCatching { prefs.getBoolean("gestureSearchEnabled", true) }.getOrDefault(true)
            _progressAllDisplayMode.value = com.example.data.model.progress.ProgressAllDisplayMode.fromKey(
                runCatching { prefs.getString("progressAllDisplayMode", com.example.data.model.progress.ProgressAllDisplayMode.SIDE_BY_SIDE.name) }.getOrNull()
            )
            _progressPrimaryFirstType.value = runCatching {
                com.example.data.model.progress.MaterialType.valueOf(
                    prefs.getString("progressPrimaryFirstType", com.example.data.model.progress.MaterialType.COURSE.name)
                        ?: com.example.data.model.progress.MaterialType.COURSE.name
                )
            }.getOrDefault(com.example.data.model.progress.MaterialType.COURSE)
            _ambientEnabled.value = runCatching { prefs.getBoolean("ambientEnabled", true) }.getOrDefault(true)
            _ambientIntensity.value = runCatching { prefs.getFloat("ambientIntensity", 1.0f) }.getOrDefault(1.0f).coerceIn(0.1f, 2.0f)
            _ambientColorPalette.value = runCatching { prefs.getInt("ambientColorPalette", 0) }.getOrDefault(0).coerceAtLeast(0)
            _backupExportPath.value = runCatching { prefs.getString("backupExportPath", null) }.getOrNull()
            _audioStreamUsageMode.value = AudioDeviceResolver.getAudioStreamUsageMode(application)
            _allServicesExpandedCategories.value = loadAllServicesExpandedCategories()
        }

        val normalizedCsat = com.example.data.local.BackupHelper.normalizeCsatTimerSettings(csatTimerSettings)
        if (!normalizedCsat.isNullOrEmpty()) {
            val csatPrefs = application.getSharedPreferences(
                com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME,
                android.content.Context.MODE_PRIVATE
            )
            val csatEditor = csatPrefs.edit()
            normalizedCsat.forEach { (key, value) ->
                when (value) {
                    is Boolean -> csatEditor.putBoolean(key, value)
                    is Float -> if (!value.isNaN()) csatEditor.putFloat(key, value)
                    is Double -> if (!value.isNaN()) csatEditor.putFloat(key, value.toFloat())
                    is Int -> csatEditor.putInt(key, value)
                    is String -> csatEditor.putString(key, value)
                }
            }
            csatEditor.apply()
        }
    }

    private fun updateBackupProgress(
        title: String,
        statusText: String,
        progress: Float?,
        isProcessing: Boolean = true,
        extraLog: String? = null
    ) {
        val currentLogs = _backupProgress.value?.logs.orEmpty().toMutableList()
        val logToAdd = extraLog ?: statusText
        if (logToAdd.isNotEmpty() && (currentLogs.isEmpty() || currentLogs.last() != logToAdd)) {
            currentLogs.add(logToAdd)
        }
        _backupProgress.value = BackupProgressState(
            isProcessing = isProcessing,
            title = title,
            statusText = statusText,
            progress = progress,
            logs = currentLogs
        )
    }

    fun exportBackup(context: android.content.Context, schedulesToExport: List<com.example.data.model.SoundSchedule>, groupsToExport: List<com.example.data.model.SoundGroup>, customSoundsToExport: List<com.example.data.model.CustomSound>, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            _backupProgress.value = null
            val exportingTitle = context.tr("데이터 백업 중", "Exporting Backup")
            updateBackupProgress(exportingTitle, context.tr("백업 준비 중...", "Preparing backup..."), 0f)
            val result = com.example.data.local.BackupHelper.exportData(
                context = context,
                groups = groupsToExport,
                schedules = schedulesToExport,
                customSounds = customSoundsToExport,
                customUriStr = _backupExportPath.value,
                settingsMap = null,
                includeDeveloperSettings = false
            ) { status, frac ->
                updateBackupProgress(exportingTitle, status, frac)
            }
            if (result.success) {
                if (result.uriMapping.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        result.uriMapping.forEach { (oldUri, newRelativePath) ->
                            if (oldUri != newRelativePath) {
                                val matchingSound = allCustomSounds.value.find { it.uriPath == oldUri }
                                if (matchingSound != null) {
                                    repository.insertCustomSound(matchingSound.copy(uriPath = newRelativePath))
                                }
                                val matchingSchedules = allSchedules.value.filter { it.soundUri == oldUri }
                                matchingSchedules.forEach { sched ->
                                    repository.insertSchedule(sched.copy(soundUri = newRelativePath))
                                }
                            }
                        }
                    }
                }
                updateBackupProgress(exportingTitle, context.tr("백업 완료!", "Backup complete!"), 1.0f)
            } else {
                updateBackupProgress(
                    context.tr("데이터 백업 실패", "Backup Failed"),
                    context.tr("백업 처리 중 오류가 발생했습니다.", "An error occurred during backup."),
                    0f
                )
            }
            withContext(Dispatchers.Main) { onResult(result.success) }
            delay(800)
            _backupProgress.value = null
        }
    }

    fun exportBackupSelective(
        context: android.content.Context,
        selectedAlarms: List<com.example.data.model.SoundSchedule>,
        selectedGroups: List<com.example.data.model.SoundGroup>,
        selectedSounds: List<com.example.data.model.CustomSound>,
        exportSettings: Boolean,
        includeDeveloperSettings: Boolean,
        includeLearningData: Boolean = true,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            _backupProgress.value = null
            val exportingTitle = context.tr("데이터 백업 중", "Exporting Backup")
            updateBackupProgress(exportingTitle, context.tr("백업 준비 중...", "Preparing backup..."), 0f)
            val settingsMap = if (exportSettings) prefs.all else null
            val csatTimerSettingsMap = if (exportSettings) {
                application.getSharedPreferences(
                    com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME,
                    android.content.Context.MODE_PRIVATE
                ).all
            } else {
                null
            }
            val (learningBundle, writableDb) = if (includeLearningData) {
                withContext(Dispatchers.IO) {
                    val db = AppDatabase.getDatabase(application)
                    val dao = db.subjectManagementDao()
                    val bundle = com.example.data.local.LearningBackupBundle(
                        subjects = dao.getAllSubjectsOnce(),
                        chapters = dao.getAllChaptersOnce(),
                        goals = dao.getAllGoalsOnce(),
                        relations = dao.getAllRelationsOnce(),
                        chapterProgress = dao.getAllChapterProgressOnce(),
                        materials = dao.getAllLearningMaterialsOnce(),
                        records = dao.getAllLearningRecordsOnce(),
                        recordSubjects = dao.getAllRecordSubjectsOnce(),
                        studyPlans = dao.getAllStudyPlansOnce()
                    )
                    val sqlDb = runCatching { db.openHelper.writableDatabase }.getOrNull()
                    bundle to sqlDb
                }
            } else {
                null to null
            }
            val result = com.example.data.local.BackupHelper.exportData(
                context = context,
                groups = selectedGroups,
                schedules = selectedAlarms,
                customSounds = selectedSounds,
                customUriStr = _backupExportPath.value,
                settingsMap = settingsMap,
                csatTimerSettingsMap = csatTimerSettingsMap,
                includeDeveloperSettings = includeDeveloperSettings,
                learningData = learningBundle,
                writableDatabase = writableDb
            ) { status, frac ->
                updateBackupProgress(exportingTitle, status, frac)
            }
            if (result.success) {
                if (result.uriMapping.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        result.uriMapping.forEach { (oldUri, newRelativePath) ->
                            if (oldUri != newRelativePath) {
                                val matchingSound = allCustomSounds.value.find { it.uriPath == oldUri }
                                if (matchingSound != null) {
                                    repository.insertCustomSound(matchingSound.copy(uriPath = newRelativePath))
                                }
                                val matchingSchedules = allSchedules.value.filter { it.soundUri == oldUri }
                                matchingSchedules.forEach { sched ->
                                    repository.insertSchedule(sched.copy(soundUri = newRelativePath))
                                }
                            }
                        }
                    }
                }
                updateBackupProgress(exportingTitle, context.tr("백업 완료!", "Backup complete!"), 1.0f)
            } else {
                updateBackupProgress(
                    context.tr("데이터 백업 실패", "Backup Failed"),
                    context.tr("백업 중 오류가 발생했습니다.", "An error occurred during backup."),
                    0f
                )
            }
            withContext(Dispatchers.Main) { onResult(result.success) }
            delay(800)
            _backupProgress.value = null
        }
    }

    fun importBackupSelective(
        context: android.content.Context,
        uri: android.net.Uri,
        selectedAlarms: List<com.example.data.model.SoundSchedule>?,
        selectedGroups: List<com.example.data.model.SoundGroup>?,
        selectedSounds: List<com.example.data.model.CustomSound>?,
        importSettings: Boolean,
        importLearningData: Boolean = true,
        skipInvalidReferences: Boolean = true,
        learningRestoreMode: com.example.data.local.LearningRestoreMode = com.example.data.local.LearningRestoreMode.REPLACE,
        allowManifestMismatch: Boolean = false,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            _backupProgress.value = null
            val restoringTitle = context.tr("데이터 복구 중", "Restoring Data")
            updateBackupProgress(restoringTitle, context.tr("백업 파일 분석 중...", "Analyzing backup file..."), 0.05f)

            if (importLearningData) {
                withContext(Dispatchers.IO) {
                    val dao = AppDatabase.getDatabase(application).subjectManagementDao()
                    com.example.data.local.BackupHelper.savePreRestoreLearningSnapshot(application, dao)
                }
            }

            val backupData = com.example.data.local.BackupHelper.importData(
                context = context,
                uri = uri,
                selectedAlarms = selectedAlarms,
                selectedGroups = selectedGroups,
                selectedSounds = selectedSounds,
                skipInvalidReferences = skipInvalidReferences,
                allowManifestMismatch = allowManifestMismatch
            ) { status, frac ->
                updateBackupProgress(restoringTitle, status, frac)
            }
            if (backupData != null) {
                withContext(Dispatchers.IO) {
                    val updatedGroups = backupData.groups.filter { bg -> selectedGroups?.any { sg -> sg.id == bg.id } == true }
                    val updatedAlarms = backupData.schedules.filter { bs -> selectedAlarms?.any { sa -> sa.id == bs.id } == true }
                    val updatedSounds = backupData.customSounds.filter { bc -> selectedSounds?.any { ss -> ss.id == bc.id } == true }

                    val groupIdMap = mutableMapOf<Long, Long>()
                    if (updatedGroups.isNotEmpty()) {
                        updateBackupProgress(restoringTitle, context.tr("그룹 데이터 복구 진행 중...", "Restoring groups..."), 0.40f)
                        updatedGroups.forEach {
                            try {
                                val oldId = it.id
                                val newId = repository.insertGroup(it.copy(id = 0))
                                groupIdMap[oldId] = newId
                                updateBackupProgress(restoringTitle, context.tr("그룹 [${it.name}] DB 복구 완료", "Restored group [${it.name}]"), 0.45f)
                                
                                val estStorage = PlaybackLogger.calculateEstimatedRamUsage(it)
                                PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_GROUP", "그룹 [${it.name}] 스토리지 (DB) 사용량: $estStorage bytes")
                                
                                if (!it.imageUri.isNullOrEmpty() && it.imageUri.startsWith("file://")) {
                                    try {
                                        val file = java.io.File(java.net.URI.create(it.imageUri))
                                        if (file.exists()) {
                                            PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_FILE", "그룹 이미지 [${file.name}] 파일 스토리지 사용량: ${file.length()} bytes")
                                        }
                                    } catch (e: Exception) {}
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }

                    if (updatedAlarms.isNotEmpty()) {
                        updateBackupProgress(restoringTitle, context.tr("예약 데이터 복구 진행 중...", "Restoring schedules..."), 0.65f)
                        updatedAlarms.forEach {
                            try {
                                val newGroupId = it.groupId?.let { old -> groupIdMap[old] }
                                repository.insertSchedule(it.copy(id = 0, groupId = newGroupId))
                                updateBackupProgress(restoringTitle, context.tr("예약 [${it.title}] DB 복구 완료", "Restored schedule [${it.title}]"), 0.70f)
                                
                                val estStorage = PlaybackLogger.calculateEstimatedRamUsage(it)
                                PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_ALARM", "알람 [${it.title}] 스토리지 (DB) 사용량: $estStorage bytes")
                                
                                if (!it.imageUri.isNullOrEmpty() && it.imageUri.startsWith("file://")) {
                                    try {
                                        val file = java.io.File(java.net.URI.create(it.imageUri))
                                        if (file.exists()) {
                                            PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_FILE", "알람 이미지 [${file.name}] 파일 스토리지 사용량: ${file.length()} bytes")
                                        }
                                    } catch (e: Exception) {}
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }

                    if (updatedSounds.isNotEmpty()) {
                        updateBackupProgress(restoringTitle, context.tr("음원 목록 복구 진행 중...", "Restoring sound library..."), 0.85f)
                        updatedSounds.forEach {
                            try {
                                if (!it.isBuiltIn) {
                                    repository.insertCustomSound(it.copy(id = 0))
                                    updateBackupProgress(restoringTitle, context.tr("음원 [${it.name}] DB 복구 완료", "Restored sound [${it.name}]"), 0.88f)
                                    val estStorage = PlaybackLogger.calculateEstimatedRamUsage(it)
                                    PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_SOUND", "음원 [${it.name}] 스토리지 (DB) 사용량: $estStorage bytes")
                                    
                                    if (it.uriPath.startsWith("file://")) {
                                        try {
                                            val file = java.io.File(java.net.URI.create(it.uriPath))
                                            if (file.exists()) {
                                                PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_FILE", "음원 파일 [${file.name}] 파일 스토리지 사용량: ${file.length()} bytes")
                                            }
                                        } catch (e: Exception) {}
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }

                    if (importSettings && (backupData.settings != null || backupData.csatTimerSettings != null)) {
                        updateBackupProgress(restoringTitle, context.tr("설정 데이터 복구 중...", "Restoring app settings..."), 0.90f)
                        withContext(Dispatchers.Main) {
                            restoreSettings(backupData.settings, backupData.csatTimerSettings)
                        }
                        updateBackupProgress(restoringTitle, context.tr("설정 데이터 복구 완료", "App settings restored"), 0.93f)
                    }

                    val learningBundle = backupData.learningData
                    if (importLearningData && learningBundle != null) {
                        updateBackupProgress(restoringTitle, context.tr("학습 관리 데이터 복구 중...", "Restoring learning data..."), 0.96f)
                        val dao = AppDatabase.getDatabase(application).subjectManagementDao()
                        if (learningRestoreMode == com.example.data.local.LearningRestoreMode.MERGE) {
                            dao.mergeLearningDataTransactional(
                                subjects = learningBundle.subjects,
                                chapters = learningBundle.chapters,
                                goals = learningBundle.goals,
                                relations = learningBundle.relations,
                                chapterProgress = learningBundle.chapterProgress,
                                materials = learningBundle.materials,
                                records = learningBundle.records,
                                recordSubjects = learningBundle.recordSubjects,
                                studyPlans = learningBundle.studyPlans
                            )
                        } else {
                            dao.replaceAllLearningDataTransactional(
                                subjects = learningBundle.subjects,
                                chapters = learningBundle.chapters,
                                goals = learningBundle.goals,
                                relations = learningBundle.relations,
                                chapterProgress = learningBundle.chapterProgress,
                                materials = learningBundle.materials,
                                records = learningBundle.records,
                                recordSubjects = learningBundle.recordSubjects,
                                studyPlans = learningBundle.studyPlans
                            )
                        }
                        dao.upsertMigrationState(
                            com.example.data.model.subject.MigrationStateEntity(
                                key = com.example.data.local.LegacyProgressImporter.MIGRATION_KEY_PROGRESS_V2,
                                status = com.example.data.model.subject.MigrationStateStatus.COMPLETED,
                                detailsJson = """{"source":"backup_restore","mode":"$learningRestoreMode"}"""
                            )
                        )
                        application.getSharedPreferences("learning_migration_prefs", android.content.Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("progress_json_v2_migrated_to_room", true)
                            .apply()
                        com.example.data.repository.ProgressManagementRepository.getInstance(application).reloadFromStorage()
                        updateBackupProgress(
                            restoringTitle,
                            context.tr(
                                "학습 관리 복구 완료 (과목 ${learningBundle.subjects.size}, 자료 ${learningBundle.materials.size}, 기록 ${learningBundle.records.size}, 계획 ${learningBundle.studyPlans.size})",
                                "Learning data restored (${learningBundle.subjects.size} subjects, ${learningBundle.materials.size} materials, ${learningBundle.records.size} logs, ${learningBundle.studyPlans.size} plans)"
                            ),
                            0.98f
                        )
                    }
                }
                updateBackupProgress(restoringTitle, context.tr("복구 작업이 성공적으로 완료되었습니다!", "Restore completed successfully!"), 1.0f)
                delay(800)
                _backupProgress.value = null
                withContext(Dispatchers.Main) { onResult(true) }
            } else {
                updateBackupProgress(
                    context.tr("데이터 복구 실패", "Restore Failed"),
                    context.tr("백업 파일을 읽을 수 없습니다.", "Unable to read the backup file."),
                    0f
                )
                delay(800)
                _backupProgress.value = null
                withContext(Dispatchers.Main) { onResult(false) }
            }
        }
    }

    fun importBackup(context: android.content.Context, uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            _backupProgress.value = BackupProgressState(
                isProcessing = true,
                title = context.tr("데이터 복구 중", "Restoring Data"),
                statusText = context.tr("백업 파일 분석 중...", "Analyzing backup file..."),
                progress = 0.05f
            )
            val backupData = com.example.data.local.BackupHelper.importData(context, uri)
            if (backupData != null) {
                importBackupSelective(
                    context = context,
                    uri = uri,
                    selectedAlarms = backupData.schedules,
                    selectedGroups = backupData.groups,
                    selectedSounds = backupData.customSounds,
                    importSettings = true,
                    onResult = onResult
                )
            } else {
                _backupProgress.value = BackupProgressState(
                    isProcessing = true,
                    title = context.tr("데이터 복구 실패", "Restore Failed"),
                    statusText = context.tr("백업 파일을 읽을 수 없습니다.", "Unable to read the backup file."),
                    progress = 0f
                )
                delay(800)
                _backupProgress.value = null
                onResult(false)
            }
        }
    }

    fun importBackupSchedulesIntoGroup(context: android.content.Context, uri: android.net.Uri, targetGroupId: Long, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val groupRestoreTitle = context.tr("그룹 데이터 복구 중", "Restoring Group Data")
            _backupProgress.value = BackupProgressState(
                isProcessing = true,
                title = groupRestoreTitle,
                statusText = context.tr("백업 파일 분석 중...", "Analyzing backup file..."),
                progress = 0.05f
            )
            val backupData = com.example.data.local.BackupHelper.importData(context, uri) { status, frac ->
                _backupProgress.value = BackupProgressState(
                    isProcessing = true,
                    title = groupRestoreTitle,
                    statusText = status,
                    progress = frac
                )
            }
            if (backupData != null) {
                withContext(Dispatchers.IO) {
                    _backupProgress.value = BackupProgressState(
                        isProcessing = true,
                        title = groupRestoreTitle,
                        statusText = context.tr("음원 목록 및 예약 복구 중...", "Restoring sounds and schedules..."),
                        progress = 0.60f
                    )
                    backupData.customSounds.forEach {
                        if (!it.isBuiltIn) {
                            repository.insertCustomSound(it.copy(id = 0))
                            val estStorage = PlaybackLogger.calculateEstimatedRamUsage(it)
                            PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_SOUND", "음원 [${it.name}] 스토리지 (DB) 사용량: $estStorage bytes")
                            if (it.uriPath.startsWith("file://")) {
                                try {
                                    val file = java.io.File(java.net.URI.create(it.uriPath))
                                    if (file.exists()) {
                                        PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_FILE", "음원 파일 [${file.name}] 파일 스토리지 사용량: ${file.length()} bytes")
                                    }
                                } catch (e: Exception) {}
                            }
                        }
                    }
                    backupData.schedules.forEach {
                        repository.insertSchedule(it.copy(id = 0, groupId = targetGroupId))
                        val estStorage = PlaybackLogger.calculateEstimatedRamUsage(it)
                        PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_ALARM", "알람 [${it.title}] 스토리지 (DB) 사용량: $estStorage bytes")
                        if (!it.imageUri.isNullOrEmpty() && it.imageUri.startsWith("file://")) {
                            try {
                                val file = java.io.File(java.net.URI.create(it.imageUri))
                                if (file.exists()) {
                                    PlaybackLogger.logEventIfEnabled(application, "STORAGE_RESTORE_FILE", "알람 이미지 [${file.name}] 파일 스토리지 사용량: ${file.length()} bytes")
                                }
                            } catch (e: Exception) {}
                        }
                    }
                }
                _backupProgress.value = BackupProgressState(
                    isProcessing = true,
                    title = groupRestoreTitle,
                    statusText = context.tr("복구 완료!", "Restore complete!"),
                    progress = 1.0f
                )
                delay(800)
                _backupProgress.value = null
                withContext(Dispatchers.Main) { onResult(true) }
            } else {
                _backupProgress.value = BackupProgressState(
                    isProcessing = true,
                    title = context.tr("복구 실패", "Restore Failed"),
                    statusText = context.tr("백업 파일을 읽지 못했습니다.", "Unable to read the backup file."),
                    progress = 0f
                )
                delay(800)
                _backupProgress.value = null
                withContext(Dispatchers.Main) { onResult(false) }
            }
        }
    }

    fun saveSchedules(schedules: List<SoundSchedule>) {
        if (schedules.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSchedules(schedules)
        }
    }

    fun saveSchedule(schedule: SoundSchedule) {
        lastSavedActiveDays = schedule.activeDays
        lastSavedGroupId = schedule.groupId
        lastSavedSoundUri = schedule.soundUri
        lastSavedSoundTitle = schedule.soundTitle
        lastSavedVolume = schedule.volume
        lastSavedVibrate = schedule.vibrate
        lastSavedAudioDevice = schedule.audioOutputDevice
        lastSavedRepeatCount = schedule.repeatCount
        lastSavedHour = schedule.hour
        lastSavedMinute = schedule.minute
        lastSavedReservationType = schedule.normalizedReservationType()
        lastSavedGroupTimestamp = System.currentTimeMillis()

        viewModelScope.launch(Dispatchers.IO) {
            val finalSchedule = schedule.copy(
                absoluteHour = schedule.hour,
                absoluteMinute = schedule.minute,
                relativeHour = null,
                relativeMinute = null
            )
            if (finalSchedule.id == 0L) {
                if (PlaybackLogger.isCategoryLoggingActive(LogCategory.DATA_SIZE)) {
                    val dataSize = PlaybackLogger.calculateEstimatedRamUsage(finalSchedule)
                    PlaybackLogger.logEventIfEnabled(application, "DATA_SIZE: 알람 추가 완료 (추정 용량: ${dataSize} Bytes)")
                }
                if (_developerModeEnabled.value) {
                    PlaybackLogger.logEventIfEnabled(getApplication(), "ALARM_EDIT: 새 알람 생성: ${finalSchedule.title} (${finalSchedule.absoluteHour}:${finalSchedule.absoluteMinute})")
                }
                repository.insertSchedule(finalSchedule)
            } else {
                if (_developerModeEnabled.value) {
                    PlaybackLogger.logEventIfEnabled(getApplication(), "ALARM_EDIT: 알람 수정: ${finalSchedule.title} -> 절대 시간 [${finalSchedule.absoluteHour}:${finalSchedule.absoluteMinute}] 설정")
                }
                repository.updateSchedule(finalSchedule)
            }
        }
    }

    fun deleteSchedule(schedule: SoundSchedule) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSchedule(schedule)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun batchMoveSchedulesToGroup(scheduleIds: Set<Long>, targetGroupId: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = allSchedules.value.filter { it.id in scheduleIds }.map { it.copy(groupId = targetGroupId) }
            repository.updateSchedules(list)
        }
    }

    fun batchCopySchedulesToGroup(scheduleIds: Set<Long>, targetGroupId: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            val schedulesToCopy = allSchedules.value
                .filter { it.id in scheduleIds }
                .map { schedule ->
                    schedule.copy(
                        id = 0L,
                        groupId = targetGroupId
                    )
                }
            if (schedulesToCopy.isNotEmpty()) {
                repository.insertSchedules(schedulesToCopy)
            }
        }
    }

    fun batchDeleteSchedules(scheduleIds: Set<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = allSchedules.value.filter { it.id in scheduleIds }
            repository.deleteSchedules(list)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun batchShiftSchedulesTime(
        scheduleIds: Set<Long>,
        mode: com.example.ui.components.DelayMode,
        offsetMinutes: Int = 0,
        targetHour: Int = 8,
        targetMinute: Int = 0
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(getApplication())
            val currentSchedules = db.soundDao().getSchedulesByIds(scheduleIds.toList())
                .sortedBy { it.sortOrder } // Use original order if possible, or just default
            if (currentSchedules.isEmpty()) return@launch

            val context = getApplication<Application>()
            
            val updatedSchedules = when (mode) {
                com.example.ui.components.DelayMode.RELATIVE_ALARM_TIME -> {
                    // 각 알람 시각 미루기: 현재 각 알람의 설정/활성 시각(relativeHour/Minute 우선, 없으면 hour/minute)에서 offsetMinutes 만큼 이동
                    currentSchedules.map { schedule ->
                        val baseH = schedule.relativeHour ?: schedule.hour
                        val baseM = schedule.relativeMinute ?: schedule.minute
                        val totalMins = (baseH * 60 + baseM + offsetMinutes) % (24 * 60)
                        val positiveMins = if (totalMins < 0) totalMins + 24 * 60 else totalMins
                        val nh = positiveMins / 60
                        val nm = positiveMins % 60
                        
                        if (_developerModeEnabled.value) {
                            PlaybackLogger.logEvent(context, "알람 [${schedule.title}] 상대 시간 설정: 각 알람 기준 (${baseH}:${baseM} +${offsetMinutes}분) -> $nh:$nm")
                        }
                        
                        schedule.copy(
                            hour = nh,
                            minute = nm,
                            relativeHour = nh,
                            relativeMinute = nm,
                            isEnabled = true
                        )
                    }
                }
                com.example.ui.components.DelayMode.ABSOLUTE_TIME -> {
                    val keepInterval = prefs.getBoolean("delay_absolute_keep_interval", true)
                    val safeTargetHour = targetHour.coerceIn(0, 23)
                    val safeTargetMinute = targetMinute.coerceIn(0, 59)
                    
                    if (keepInterval) {
                        // 시간 기준 미루기 (기본값: 간격 유지)
                        // 현재 시각 기준 선택한 알람들 중 가장 먼저 울릴 알람 찾기
                        val cal = java.util.Calendar.getInstance()
                        val curTotalMins = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
                        
                        val earliestSchedule = currentSchedules.minByOrNull { schedule ->
                            val activeH = schedule.relativeHour ?: schedule.hour
                            val activeM = schedule.relativeMinute ?: schedule.minute
                            val alarmMins = activeH * 60 + activeM
                            (alarmMins - curTotalMins + 1440) % 1440
                        } ?: currentSchedules.first()

                        val earliestH = earliestSchedule.relativeHour ?: earliestSchedule.hour
                        val earliestM = earliestSchedule.relativeMinute ?: earliestSchedule.minute
                        val earliestAlarmMins = earliestH * 60 + earliestM
                        val targetMins = safeTargetHour * 60 + safeTargetMinute
                        val diffMinutes = (targetMins - earliestAlarmMins + 1440) % 1440

                        currentSchedules.map { schedule ->
                            val activeH = schedule.relativeHour ?: schedule.hour
                            val activeM = schedule.relativeMinute ?: schedule.minute
                            val alarmMins = activeH * 60 + activeM
                            
                            val totalMins = (alarmMins + diffMinutes) % 1440
                            val nh = totalMins / 60
                            val nm = totalMins % 60
                            
                            if (_developerModeEnabled.value) {
                                PlaybackLogger.logEvent(context, "알람 [${schedule.title}] 상대 시간 설정: 시간 기준 (간격 유지, 목표 ${safeTargetHour}:${safeTargetMinute}, 차이 +${diffMinutes}분) -> $nh:$nm")
                            }
                            
                            schedule.copy(
                                hour = nh,
                                minute = nm,
                                relativeHour = nh,
                                relativeMinute = nm,
                                isEnabled = true
                            )
                        }
                    } else {
                        // 시간 기준 미루기 (옵션: 선택한 알람 모두 동일 시각으로 변경, 예: 23:59)
                        currentSchedules.map { schedule ->
                            if (_developerModeEnabled.value) {
                                PlaybackLogger.logEvent(context, "알람 [${schedule.title}] 상대 시간 설정: 시간 기준 (동일 시각 일괄 변경) -> $safeTargetHour:$safeTargetMinute")
                            }
                            
                            schedule.copy(
                                hour = safeTargetHour,
                                minute = safeTargetMinute,
                                relativeHour = safeTargetHour,
                                relativeMinute = safeTargetMinute,
                                isEnabled = true
                            )
                        }
                    }
                }
                com.example.ui.components.DelayMode.RELATIVE_CURRENT_TIME -> {
                    // 현재 시각 기준 (퀵 프리셋에서 사용될 수 있음): 현재 시각에서 offsetMinutes 만큼 이동
                    val calendar = java.util.Calendar.getInstance()
                    val curH = calendar.get(java.util.Calendar.HOUR_OF_DAY)
                    val curM = calendar.get(java.util.Calendar.MINUTE)
                    
                    currentSchedules.map { schedule ->
                        val totalMins = (curH * 60 + curM + offsetMinutes) % (24 * 60)
                        val positiveMins = if (totalMins < 0) totalMins + 24 * 60 else totalMins
                        val nh = positiveMins / 60
                        val nm = positiveMins % 60
                        
                        if (_developerModeEnabled.value) {
                            PlaybackLogger.logEvent(context, "알람 [${schedule.title}] 상대 시간 설정: 현재 시각 기준 +${offsetMinutes}분 -> $nh:$nm")
                        }
                        
                        schedule.copy(
                            hour = nh,
                            minute = nm,
                            relativeHour = nh,
                            relativeMinute = nm,
                            isEnabled = true
                        )
                    }
                }
            }
            
            // 미루기 적용 시 등록되어 있던 임시 오버라이드 시간 초기화
            updatedSchedules.forEach { s ->
                TemporaryTimeManager.clearTemporaryTime(context, s.id)
            }
            
            repository.updateSchedules(updatedSchedules)
        }
    }

    fun batchUpdateSchedules(scheduleIds: Set<Long>, params: BulkEditParams) {
        viewModelScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(getApplication())
            val schedulesToUpdate = db.soundDao().getSchedulesByIds(scheduleIds.toList())
            if (schedulesToUpdate.isEmpty()) return@launch

            val updatedList = schedulesToUpdate.map { sched ->
                var updated = sched
                if (params.enableState != null) {
                    updated = updated.copy(isEnabled = params.enableState)
                }
                if (params.changeTime) {
                    updated = updated.copy(hour = params.hour, minute = params.minute, relativeHour = params.hour, relativeMinute = params.minute, absoluteHour = params.hour, absoluteMinute = params.minute)
                }
                if (params.changeSound) {
                    updated = updated.copy(soundTitle = params.soundTitle, soundUri = params.soundUri ?: "builtin_chime")
                }
                if (params.soundVolume != null) {
                    updated = updated.copy(volume = params.soundVolume / 100f)
                }
                if (params.changeRepeatDays) {
                    updated = updated.copy(activeDays = params.repeatDays.toList())
                }
                if (params.changeGroup) {
                    updated = updated.copy(groupId = params.targetGroupId)
                }
                updated
            }
            repository.updateSchedules(updatedList)
        }
    }

    fun reorderGroups(groups: List<SoundGroup>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateGroupOrder(groups)
        }
    }

    fun reorderSchedules(reorderedList: List<SoundSchedule>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.reorderSchedules(reorderedList)
        }
    }

    fun toggleGroup(group: SoundGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setGroupEnabled(group, !group.isEnabled)
        }
    }

    fun saveGroup(group: SoundGroup, schedulesToSyncImage: List<SoundSchedule> = emptyList()) {
        viewModelScope.launch(Dispatchers.IO) {
            if (group.id == 0L) {
                repository.insertGroup(group)
            } else {
                repository.updateGroup(group)
            }
            if (schedulesToSyncImage.isNotEmpty()) {
                val updatedSchedules = schedulesToSyncImage.map { schedule ->
                    schedule.copy(imageUri = group.imageUri)
                }
                repository.updateSchedules(updatedSchedules)
            }
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun deleteGroupOnly(group: SoundGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGroupOnly(group)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun deleteGroupAndSchedules(group: SoundGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGroupAndSchedules(group)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun shiftGroupAlarms(groupId: Long, offsetMinutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.shiftGroupAlarms(groupId, offsetMinutes)
        }
    }

    fun deleteGroup(group: SoundGroup) {
        deleteGroupOnly(group)
    }

    fun addSoundsFromFolder(context: android.content.Context, treeUri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val tree = DocumentFile.fromTreeUri(context, treeUri)
            if (tree != null && tree.isDirectory) {
                val importedSounds = mutableListOf<CustomSound>()
                tree.listFiles().forEach { file ->
                    if (file.isFile) {
                        val mimeType = file.type
                        val name = file.name ?: "Unknown"
                        if (mimeType?.startsWith("audio/") == true ||
                            name.endsWith(".mp3", true) ||
                            name.endsWith(".wav", true) ||
                            name.endsWith(".ogg", true) ||
                            name.endsWith(".flac", true) ||
                            name.endsWith(".m4a", true)
                        ) {
                            val importRes = AppStorageManager.importAudioToManagedStorage(
                                context = appCtx,
                                displayName = name,
                                uriPath = file.uri.toString()
                            )
                            if (importRes.reusedExisting) {
                                PlaybackLogger.logEventIfEnabled(
                                    appCtx,
                                    "STORAGE_DEDUP_AUDIO: 동일 음원 파일 재사용 ($name -> ${importRes.storedPath}, ${AppStorageManager.formatBytes(importRes.byteSize)})"
                                )
                            }
                            importedSounds.add(
                                CustomSound(
                                    name = name,
                                    uriPath = importRes.storedPath,
                                    isBuiltIn = false
                                )
                            )
                        }
                    }
                }
                if (importedSounds.isNotEmpty()) {
                    repository.insertCustomSounds(importedSounds)
                    _managedStorageSnapshot.value = repository.inspectManagedStorage()
                }
            }
        }
    }

    fun addCustomSound(name: String, uriPath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val importResult = AppStorageManager.importAudioToManagedStorage(
                context = context,
                displayName = name,
                uriPath = uriPath
            )
            if (importResult.reusedExisting) {
                PlaybackLogger.logEventIfEnabled(
                    context,
                    "STORAGE_DEDUP_AUDIO: 동일 음원 파일 중복 저장 생략 ($name -> ${importResult.storedPath}, ${AppStorageManager.formatBytes(importResult.byteSize)})"
                )
            }
            val newSound = CustomSound(
                name = name,
                uriPath = importResult.storedPath,
                isBuiltIn = false
            )
            if (PlaybackLogger.isCategoryLoggingActive(LogCategory.DATA_SIZE)) {
                val dataSize = PlaybackLogger.calculateEstimatedRamUsage(newSound)
                PlaybackLogger.logEventIfEnabled(
                    application,
                    "DATA_SIZE: 음원 추가 완료 (추정 메타데이터: ${dataSize} Bytes, 오디오 파일: ${AppStorageManager.formatBytes(importResult.byteSize)})"
                )
            }
            repository.insertCustomSound(newSound)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    fun deleteCustomSound(customSound: CustomSound) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val activeTestingUri = _testingSoundUri.value
            if (_isTestingSound.value && activeTestingUri != null &&
                AppStorageManager.isSameAudioTarget(context, activeTestingUri, customSound.uriPath)
            ) {
                withContext(Dispatchers.Main) {
                    stopTestSound()
                }
            }
            repository.deleteCustomSound(customSound)
            _managedStorageSnapshot.value = repository.inspectManagedStorage()
        }
    }

    private var testToneJob: kotlinx.coroutines.Job? = null

    private fun setSafeDataSource(context: Context, player: MediaPlayer, soundUriStr: String): Boolean {
        val playerHash = player.hashCode()
        PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_START", "URI: $soundUriStr, PlayerHash: $playerHash")

        if (soundUriStr.startsWith("asset:///") || soundUriStr.startsWith("file:///android_asset/")) {
            val opened = com.example.ui.screens.timer.CsatAudioController.openAssetPathIntoPlayer(context, player, soundUriStr)
            if (opened) {
                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "asset_uri_opened [PlayerHash: $playerHash]")
            } else {
                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "asset_uri_failed: $soundUriStr")
            }
            return opened
        }
        
        if (soundUriStr.startsWith("content://")) {
            val uri = Uri.parse(soundUriStr)
            var opened = false
            
            // 1. Try safe player.setDataSource(context, uri) first as it keeps the file descriptor open properly under the hood.
            try {
                player.setDataSource(context, uri)
                opened = true
                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "content_uri_direct [PlayerHash: $playerHash]")
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName
                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_WARNING", "content_uri_direct_failed: $errName - ${e.message}")
            }
            
            // 2. Fallback to openFileDescriptor
            if (!opened) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        player.setDataSource(pfd.fileDescriptor)
                        opened = true
                        PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "content_fd_opened_fallback [PlayerHash: $playerHash]")
                    }
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "content_fd_error: $errName - ${e.message}")
                }
            }
            return opened
        } else {
            val file: File? = when {
                soundUriStr.startsWith("file://") -> {
                    val parsed = Uri.parse(soundUriStr)
                    if (!parsed.path.isNullOrBlank()) File(parsed.path!!) else null
                }
                soundUriStr.startsWith("/") -> File(soundUriStr)
                else -> {
                    val targetDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                    File(targetDir, soundUriStr)
                }
            }

            var opened = false
            
            if (file != null) {
                val exists = file.exists()
                val canRead = if (exists) file.canRead() else false
                val size = if (exists) file.length() else 0L
                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_PREFLIGHT_CHECK", "Path: ${file.absolutePath}, Exists: $exists, CanRead: $canRead, Size: $size bytes")
                
                if (exists && canRead && size > 0) {
                    // 1. Try safe player.setDataSource(file.absolutePath) first
                    try {
                        player.setDataSource(file.absolutePath)
                        opened = true
                        PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "file_path_direct [PlayerHash: $playerHash]")
                    } catch (e: Exception) {
                        val errName = e.javaClass.simpleName
                        PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_WARNING", "file_path_direct_failed: $errName - ${e.message}")
                    }

                    // 2. Fallback to Uri
                    if (!opened) {
                        try {
                            player.setDataSource(context, Uri.fromFile(file))
                            opened = true
                            PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "file_uri_direct [PlayerHash: $playerHash]")
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_WARNING", "file_uri_direct_failed: $errName - ${e.message}")
                        }
                    }

                    // 3. Fallback to file descriptor
                    if (!opened) {
                        try {
                            val fis = java.io.FileInputStream(file)
                            try {
                                player.setDataSource(fis.fd, 0, file.length())
                                opened = true
                                PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "file_fd_opened_fallback [PlayerHash: $playerHash]")
                            } finally {
                                try { fis.close() } catch (e: Exception) {}
                            }
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "file_fd_error: $errName - ${e.message}")
                        }
                    }
                } else if (!exists) {
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "file_does_not_exist: Path=${file.absolutePath}")
                } else {
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "file_invalid_state: Path=${file.absolutePath}, CanRead=$canRead, Size=$size")
                }
            }

            // Fallback to Uri parser if file helper not matched or failed
            if (!opened) {
                val uri = if (soundUriStr.startsWith("file://") || soundUriStr.startsWith("content://")) {
                    Uri.parse(soundUriStr)
                } else {
                    Uri.fromFile(file ?: File(soundUriStr))
                }
                try {
                    player.setDataSource(context, uri)
                    opened = true
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "file_uri_fallback [PlayerHash: $playerHash]")
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "file_uri_fallback_error: $errName - ${e.message}")
                }
            }

            // Secondary directory fallback
            if (!opened && file != null) {
                try {
                    val targetDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                    val fallbackFile = File(targetDir, file.name)
                    if (fallbackFile.exists() && fallbackFile.canonicalPath != file.canonicalPath) {
                        val fallbackExists = fallbackFile.exists()
                        val fallbackCanRead = if (fallbackExists) fallbackFile.canRead() else false
                        val fallbackSize = if (fallbackExists) fallbackFile.length() else 0L
                        
                        PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_FALLBACK_PREFLIGHT", "Path: ${fallbackFile.absolutePath}, Exists: $fallbackExists, CanRead: $fallbackCanRead, Size: $fallbackSize bytes")
                        
                        try {
                            player.setDataSource(fallbackFile.absolutePath)
                            opened = true
                            PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_SUCCESS", "sound_alarm_sounds_fallback_path_opened [PlayerHash: $playerHash]")
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_WARNING", "sound_alarm_sounds_fallback_path_failed: $errName - ${e.message}")
                        }
                    }
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "TEST_SOUND_DATASOURCE_FAILED", "sound_alarm_sounds_fallback_error: $errName - ${e.message}")
                }
            }

            return opened
        }
    }

    private fun releaseTestSoundResourcesInternal() {
        testToneJob?.cancel()
        testToneJob = null
        val oldPlayer = testMediaPlayer
        testMediaPlayer = null
        if (oldPlayer != null) {
            try {
                oldPlayer.setOnErrorListener(null)
                oldPlayer.setOnPreparedListener(null)
                oldPlayer.setOnCompletionListener(null)
                if (oldPlayer.isPlaying) {
                    try {
                        oldPlayer.stop()
                    } catch (_: Exception) {}
                }
                oldPlayer.reset()
                oldPlayer.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        try {
            testToneGenerator?.release()
            testToneGenerator = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun testPlaySound(soundUri: String, volume: Float, audioDevice: String = "DEFAULT") {
        val audioManager = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val focusRequest = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                .build()
            audioManager.requestAudioFocus(focusRequest)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }

        // 동일한 음원이 이미 재생 중일 때만 볼륨/출력 기기를 실시간 반영하고, 다른 음원이 선택되면 즉시 기존 재생을 중단 후 새 음원을 재생합니다.
        val currentPlayer = testMediaPlayer
        if (currentPlayer != null && soundUri == _testingSoundUri.value && !soundUri.startsWith("builtin_")) {
            try {
                if (currentPlayer.isPlaying) {
                    currentPlayer.setVolume(volume, volume)
                    AudioDeviceResolver.resolveAndApplyDevice(getApplication(), currentPlayer, audioDevice)
                    return
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        releaseTestSoundResourcesInternal()
        _testingSoundUri.value = soundUri
        _isTestingSound.value = true
        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_REQUESTED", soundUri)

        val mediaAudioAttributes = AudioDeviceResolver.buildAudioAttributes(getApplication())
        try {
            if (soundUri.startsWith("builtin_")) {
                PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_BUILTIN_FALLBACK", soundUri)
                // Fallback to system ringtone if built-in uri doesn't exist
                val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                    ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)

                val tempPlayer = MediaPlayer()
                tempPlayer.setAudioAttributes(mediaAudioAttributes)
                val success = setSafeDataSource(getApplication(), tempPlayer, uri.toString())
                if (!success) {
                    PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_DATASOURCE_CRITICAL_FAILURE", soundUri)
                    try { tempPlayer.release() } catch (e: Exception) {}
                    if (testMediaPlayer == null && _testingSoundUri.value == soundUri) {
                        _isTestingSound.value = false
                        _testingSoundUri.value = null
                    }
                    return
                }
                testMediaPlayer = tempPlayer.apply {
                    setVolume(volume, volume)
                    setOnCompletionListener { player ->
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_COMPLETED", soundUri)
                        if (testMediaPlayer === player) {
                            stopTestSound()
                        }
                    }
                    setOnPreparedListener { player ->
                        if (testMediaPlayer !== player) {
                            try { player.release() } catch (_: Exception) {}
                            return@setOnPreparedListener
                        }
                        AudioDeviceResolver.resolveAndApplyDevice(getApplication(), player, audioDevice)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_PREPARED", soundUri)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_STARTING", soundUri)
                        player.start()
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_STARTED", soundUri)
                    }
                    setOnErrorListener { player, what, extra ->
                        val errStr = PlaybackLogger.formatMediaPlayerError(what, extra)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_ERROR: $errStr", soundUri)
                        try {
                            player.setOnErrorListener(null)
                            player.setOnPreparedListener(null)
                            player.setOnCompletionListener(null)
                            player.reset()
                            player.release()
                        } catch (e: Exception) {}
                        if (testMediaPlayer === player) {
                            testMediaPlayer = null
                            _isTestingSound.value = false
                            _testingSoundUri.value = null
                        }
                        true
                    }
                    PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_PREPARE_START", soundUri)
                    prepareAsync()
                }
            } else {
                PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_PARSED_URI", soundUri)
                val tempPlayer = MediaPlayer()
                tempPlayer.setAudioAttributes(mediaAudioAttributes)
                val success = setSafeDataSource(getApplication(), tempPlayer, soundUri)
                if (!success) {
                    PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_DATASOURCE_CRITICAL_FAILURE", soundUri)
                    try { tempPlayer.release() } catch (e: Exception) {}
                    if (testMediaPlayer == null && _testingSoundUri.value == soundUri) {
                        _isTestingSound.value = false
                        _testingSoundUri.value = null
                    }
                    return
                }
                testMediaPlayer = tempPlayer.apply {
                    setVolume(volume, volume)
                    setOnCompletionListener { player ->
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_COMPLETED", soundUri)
                        if (testMediaPlayer === player) {
                            stopTestSound()
                        }
                    }
                    setOnPreparedListener { player ->
                        if (testMediaPlayer !== player) {
                            try { player.release() } catch (_: Exception) {}
                            return@setOnPreparedListener
                        }
                        // Apply explicit routing AFTER prepare() using the common resolver
                        AudioDeviceResolver.resolveAndApplyDevice(getApplication(), player, audioDevice)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_PREPARED", soundUri)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_STARTING", soundUri)
                        player.start()
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_STARTED", soundUri)
                    }
                    setOnErrorListener { player, what, extra ->
                        val errStr = PlaybackLogger.formatMediaPlayerError(what, extra)
                        PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_ERROR: $errStr", soundUri)
                        try {
                            player.setOnErrorListener(null)
                            player.setOnPreparedListener(null)
                            player.setOnCompletionListener(null)
                            player.reset()
                            player.release()
                        } catch (e: Exception) {}
                        if (testMediaPlayer === player) {
                            testMediaPlayer = null
                            _isTestingSound.value = false
                            _testingSoundUri.value = null
                        }
                        true
                    }
                    PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_PREPARE_START", soundUri)
                    prepareAsync()
                }
            }
        } catch (e: Exception) {
            PlaybackLogger.logEventIfEnabled(getApplication(), "TEST_SOUND_EXCEPTION: ${e.message}", soundUri)
            e.printStackTrace()
            _isTestingSound.value = false
            _testingSoundUri.value = null
        }
    }

    fun stopTestSound() {
        _isTestingSound.value = false
        _testingSoundUri.value = null
        releaseTestSoundResourcesInternal()
    }

    private fun calculateNextAlarmText(
        schedules: List<SoundSchedule>,
        groups: List<SoundGroup>
    ): String {
        val groupMap = groups.associateBy { it.id }
        val enabledSchedules = schedules.filter { schedule ->
            val isScheduleOn = schedule.isEnabled
            val isGroupOn = schedule.groupId?.let { groupMap[it]?.isEnabled } ?: true
            isScheduleOn && isGroupOn
        }
        if (enabledSchedules.isEmpty()) {
            return application.tr("켜진 예약이 없습니다", "No active schedules")
        }
        
        val now = Calendar.getInstance()
        val nowTime = now.timeInMillis
        val currentDayOfWeek = now.get(Calendar.DAY_OF_WEEK)
        val calendar = Calendar.getInstance()
        
        var minDiff = Long.MAX_VALUE
        for (schedule in enabledSchedules) {
            calendar.timeInMillis = nowTime
            calendar.set(Calendar.HOUR_OF_DAY, schedule.hour)
            calendar.set(Calendar.MINUTE, schedule.minute)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            
            if (schedule.activeDays.isEmpty()) {
                if (calendar.timeInMillis < nowTime) {
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            } else {
                var daysUntilNext = 0
                if (schedule.activeDays.contains(currentDayOfWeek) && calendar.timeInMillis > nowTime) {
                    // today, future time
                } else {
                    for (i in 1..7) {
                        val nextDay = (currentDayOfWeek - 1 + i) % 7 + 1
                        if (schedule.activeDays.contains(nextDay)) {
                            daysUntilNext = i
                            break
                        }
                    }
                    if (daysUntilNext > 0) {
                        calendar.add(Calendar.DAY_OF_YEAR, daysUntilNext)
                    } else if (calendar.timeInMillis < nowTime) {
                        calendar.add(Calendar.DAY_OF_YEAR, 7)
                    }
                }
            }
            
            val diff = calendar.timeInMillis - nowTime
            if (diff in 1..<minDiff) {
                minDiff = diff
            }
        }
        if (minDiff == Long.MAX_VALUE) return application.tr("켜진 예약이 없습니다", "No active schedules")
        val hours = minDiff / (1000 * 60 * 60)
        val minutes = (minDiff % (1000 * 60 * 60)) / (1000 * 60)
        return if (hours > 0) {
            application.tr("${hours}시간 ${minutes}분 후 소리가 재생됩니다", "Plays in ${hours}h ${minutes}m")
        } else {
            application.tr("${minutes}분 후 소리가 재생됩니다", "Plays in ${minutes}m")
        }
    }

    fun stopCurrentPlayback(context: Context) {
        val stopIntent = Intent(context, AlarmExecutionService::class.java).apply {
            action = AlarmExecutionService.ACTION_STOP
        }
        context.startService(stopIntent)
    }

    private fun logSystemUsage(contextStr: String) {
        val runtime = Runtime.getRuntime()
        val usedMem = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024
        val maxMem = runtime.maxMemory() / 1024 / 1024
        PlaybackLogger.logEventIfEnabled(application, "DATA_SIZE: [$contextStr] 시스템 점유 상태 - 사용 메모리: ${usedMem}MB / 최대 메모리: ${maxMem}MB")
    }

    // --- Realtime Timer Control Functions ---
    fun startTimer(seconds: Long, label: String = "타이머") {
        if (seconds <= 0) return
        _timerTotalSeconds.value = seconds
        _timerRemainingSeconds.value = seconds
        _timerLabel.value = label
        _isTimerRunning.value = true
        _isTimerPaused.value = false
        timerTargetEndTimeMs = System.currentTimeMillis() + seconds * 1000L

        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_TIMER_START", "타이머 시작: ${seconds}초 ($label)")
        startTimerTicker()
    }

    private fun startTimerTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch(Dispatchers.IO) {
            while (_isTimerRunning.value && !_isTimerPaused.value) {
                val remainingMs = timerTargetEndTimeMs - System.currentTimeMillis()
                val remainingSec = kotlin.math.max(0L, (remainingMs + 999) / 1000L)
                _timerRemainingSeconds.value = remainingSec
                com.example.domain.alarm.TimerCoordinator.updateSnapshot(
                    isRunning = _isTimerRunning.value,
                    isPaused = _isTimerPaused.value,
                    totalSeconds = _timerTotalSeconds.value,
                    remainingSeconds = remainingSec,
                    label = _timerLabel.value
                )

                if (remainingSec <= 0L) {
                    _isTimerRunning.value = false
                    _isTimerPaused.value = false
                    com.example.domain.alarm.TimerCoordinator.updateSnapshot(false, false, _timerTotalSeconds.value, 0L, _timerLabel.value)
                    PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_TIMER_FINISH", "타이머 완료! 알람 재생")
                    withContext(Dispatchers.Main) {
                        testPlaySound("builtin_chime", 0.9f)
                    }
                    break
                }
                delay(1000L)
            }
        }
    }

    fun pauseTimer() {
        _isTimerPaused.value = true
        timerJob?.cancel()
        val remainingMs = kotlin.math.max(0L, timerTargetEndTimeMs - System.currentTimeMillis())
        _timerRemainingSeconds.value = (remainingMs + 999) / 1000L
        com.example.domain.alarm.TimerCoordinator.updateSnapshot(
            isRunning = _isTimerRunning.value,
            isPaused = true,
            totalSeconds = _timerTotalSeconds.value,
            remainingSeconds = _timerRemainingSeconds.value,
            label = _timerLabel.value
        )
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_TIMER_PAUSE", "타이머 일시정지 (${_timerRemainingSeconds.value}초 남음)")
    }

    fun resumeTimer() {
        if (!_isTimerRunning.value) return
        _isTimerPaused.value = false
        timerTargetEndTimeMs = System.currentTimeMillis() + _timerRemainingSeconds.value * 1000L
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_TIMER_RESUME", "타이머 재개 (${_timerRemainingSeconds.value}초 남음)")
        startTimerTicker()
    }

    fun resetTimer() {
        timerJob?.cancel()
        _isTimerRunning.value = false
        _isTimerPaused.value = false
        _timerRemainingSeconds.value = 0L
        _timerTotalSeconds.value = 0L
        timerTargetEndTimeMs = 0L
        com.example.domain.alarm.TimerCoordinator.updateSnapshot(false, false, 0L, 0L, _timerLabel.value)
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_TIMER_RESET", "타이머 리셋")
    }

    // --- Realtime Stopwatch Control Functions ---
    fun startStopwatch() {
        _isStopwatchRunning.value = true
        stopwatchBaseStartTimeMs = System.currentTimeMillis() - _stopwatchElapsedMillis.value
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_STOPWATCH_START", "스톱워치 측정 시작")
        startStopwatchTicker()
    }

    private fun startStopwatchTicker() {
        stopwatchJob?.cancel()
        stopwatchJob = viewModelScope.launch(Dispatchers.IO) {
            while (_isStopwatchRunning.value) {
                _stopwatchElapsedMillis.value = System.currentTimeMillis() - stopwatchBaseStartTimeMs
                delay(10L)
            }
        }
    }

    fun pauseStopwatch() {
        _isStopwatchRunning.value = false
        stopwatchJob?.cancel()
        _stopwatchElapsedMillis.value = System.currentTimeMillis() - stopwatchBaseStartTimeMs
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_STOPWATCH_PAUSE", "스톱워치 일시정지 (경과: ${_stopwatchElapsedMillis.value}ms)")
    }

    fun resetStopwatch() {
        _isStopwatchRunning.value = false
        stopwatchJob?.cancel()
        _stopwatchElapsedMillis.value = 0L
        stopwatchBaseStartTimeMs = 0L
        PlaybackLogger.logEventIfEnabled(getApplication(), "REALTIME_STOPWATCH_RESET", "스톱워치 리셋")
    }

    override fun onCleared() {
        stopTestSound()
        super.onCleared()
    }

    companion object {
        const val KEY_ALL_SERVICES_EXPANDED_CATEGORIES = "all_services_expanded_categories"
    }
}
