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

// BackupProgressState is replaced by com.example.data.backup.BackupProgress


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

    private val appContainer = com.example.data.local.AppContainer.get(application)
    private val appSettingsRepository = appContainer.appSettingsRepository
    private val scheduleDraftRepository = appContainer.scheduleDraftRepository
    private val timerRuntimeController by lazy { appContainer.timerRuntimeController }
    private val repository: SoundRepository by lazy { appContainer.soundRepository }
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

    private val prefs = appSettingsRepository.prefs

    private val _selectedSortOptionName = MutableStateFlow(
        appSettingsRepository.getSortOption(null)
    )
    val selectedSortOptionName: StateFlow<String> = _selectedSortOptionName.asStateFlow()

    val selectedTab: StateFlow<Int> = savedStateHandle.getStateFlow("selected_tab_index", 1)

    private val _externalTabNavigationEvent = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val externalTabNavigationEvent: SharedFlow<Int> = _externalTabNavigationEvent.asSharedFlow()

    private val _pendingAllServicesDestination = MutableStateFlow<String?>(null)
    val pendingAllServicesDestination: StateFlow<String?> = _pendingAllServicesDestination.asStateFlow()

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

    val themeMode: StateFlow<Int> = appSettingsRepository.themeMode
    val dynamicColorEnabled: StateFlow<Boolean> = appSettingsRepository.dynamicColorEnabled
    val defaultVibrate: StateFlow<Boolean> = appSettingsRepository.defaultVibrate
    val defaultVolume: StateFlow<Float> = appSettingsRepository.defaultVolume
    val rememberGroupTimeoutMinutes: StateFlow<Int> = appSettingsRepository.rememberGroupTimeoutMinutes
    val enableTempSaveSettings: StateFlow<Boolean> = appSettingsRepository.enableTempSaveSettings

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

    val developerModeEnabled: StateFlow<Boolean> = appSettingsRepository.developerModeEnabled
    val blockNotificationSettingsRedirect: StateFlow<Boolean> = appSettingsRepository.blockNotificationSettingsRedirect
    val liveNotificationsEnabled: StateFlow<Boolean> = appSettingsRepository.liveNotificationsEnabled
    val devDisableLiveNotifications: StateFlow<Boolean> = appSettingsRepository.devDisableLiveNotifications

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

    val progressAllDisplayMode: StateFlow<com.example.data.model.progress.ProgressAllDisplayMode> =
        appSettingsRepository.progressAllDisplayMode

    val progressPrimaryFirstType: StateFlow<com.example.data.model.progress.MaterialType> =
        appSettingsRepository.progressPrimaryFirstType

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

    private val _backupProgress = MutableStateFlow<com.example.data.backup.BackupProgress?>(null)
    val backupProgress: StateFlow<com.example.data.backup.BackupProgress?> = _backupProgress.asStateFlow()

    // --- Realtime Timer & Stopwatch State (Application 범위 TimerRuntimeController 위임, 지연 구독) ---
    val timerTotalSeconds: StateFlow<Long> = flow {
        timerRuntimeController.state.collect { emit(it.countdownTotalSeconds) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0L)

    val timerRemainingSeconds: StateFlow<Long> = flow {
        timerRuntimeController.state.collect { emit(it.countdownRemainingSeconds) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0L)

    val isTimerRunning: StateFlow<Boolean> = flow {
        timerRuntimeController.state.collect { emit(it.countdownRunning) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val isTimerPaused: StateFlow<Boolean> = flow {
        timerRuntimeController.state.collect { emit(it.countdownPaused) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val timerLabel: StateFlow<String> = flow {
        timerRuntimeController.state.collect { emit(it.countdownLabel) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), "타이머")

    val stopwatchElapsedMillis: StateFlow<Long> = flow {
        timerRuntimeController.state.collect { emit(it.stopwatchElapsedMs) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0L)

    val isStopwatchRunning: StateFlow<Boolean> = flow {
        timerRuntimeController.state.collect { emit(it.isStopwatchRunning) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val nextScheduledSoundText: StateFlow<String>

    private val _isSnoozing = MutableStateFlow(false)
    val isSnoozing: StateFlow<Boolean> = _isSnoozing.asStateFlow()

    private val _snoozeEndTime = MutableStateFlow(0L)
    val snoozeEndTime: StateFlow<Long> = _snoozeEndTime.asStateFlow()

    init {
        val initStartTime = System.nanoTime()
        PlaybackLogger.logEventIfEnabled(application, "APP_VIEWMODEL_INIT", "SoundViewModel 초기화 시작 (공용 Container Repository 바인딩)")

        // P0-2: 테이블별 단일 공유 Room 원본 Flow (중복 Room Flow 구독·중복 쿼리 제거)
        // 콜드 스타트 최적화: flow { emitAll(repository.*) }.flowOn(IO) + SharingStarted.Lazily로 구성하여
        // 타종 탭(1) 최초 실행 시 SoundViewModel 생성자에서 메인 스레드 Room DB 생성·쿼리가 전혀 발생하지 않습니다.
        val sharedRevisionedSchedulesFlow: SharedFlow<RevisionedSchedules> = flow {
            repository.allSchedules.collect { schedules ->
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
                emit(RevisionedSchedules(rev, schedules))
            }
        }
            .flowOn(Dispatchers.IO)
            .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

        val sharedGroupsFlow: SharedFlow<List<SoundGroup>> = flow {
            repository.allGroups.collect { groups ->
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
                emit(groups)
            }
        }
            .flowOn(Dispatchers.IO)
            .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

        allSchedules = sharedRevisionedSchedulesFlow
            .map { it.schedules }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        allGroups = combine(sharedGroupsFlow, _testGroupPositionMode) { groups, positionMode ->
            when (positionMode) {
                "TOP_PINNED" -> groups.sortedByDescending { isTestGroup(it) }
                "BOTTOM" -> groups.sortedBy { isTestGroup(it) }
                else -> groups
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        // P1-1: 커스텀 음원 목록은 초기 사운드 알람 탭 진입 시 즉시 조회하지 않고(SharingStarted.Lazily),
        // 사운드 라이브러리/편집창/검색 진입 시 최초 1회 구독 후 ViewModel에 캐시해 재사용합니다.
        var initialCustomSoundsLogged = false
        allCustomSounds = flow {
            repository.allCustomSounds.collect { sounds ->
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
                emit(sounds)
            }
        }
            .flowOn(Dispatchers.IO)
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
            .stateIn(viewModelScope, SharingStarted.Lazily, GroupedSoundData(0L, emptyMap()))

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
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), PreparedGroupBuckets.EMPTY)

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
            .stateIn(viewModelScope, SharingStarted.Lazily, ScheduleListSnapshot.EMPTY)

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
            .onEach { state ->
                if (state.isReady && !_isInitialDataLoaded.value) {
                    ScrollPerfTrace.instant(PerfettoTraceCategories.SOUND_TAB_READY_TRANSITION)
                    _isInitialDataLoaded.value = true
                }
            }
            .stateIn(viewModelScope, SharingStarted.Lazily, SoundTabReadyState.INITIAL)

        @OptIn(ExperimentalCoroutinesApi::class)
        pagedSchedules = combine(_selectedGroupFilter, _selectedSortOptionName) { filter, sortName ->
            filter to sortName
        }
            .distinctUntilChanged()
            .flatMapLatest { (filter, sortName) ->
                repository.getPagedSchedules(pageSize = 30, filterGroupId = filter, sortOptionName = sortName)
            }
            .cachedIn(viewModelScope)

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
                        timerRuntimeController.suspendUiTickerForBackground()
                    }
                    AppExecutionState.FOREGROUND -> {
                        timerRuntimeController.resumeUiTickerIfRunning()
                    }
                }
            }
        }

        // Observe countdown completion to trigger alarm chime on main thread
        viewModelScope.launch {
            timerRuntimeController.countdownCompletedEvents.collect {
                withContext(Dispatchers.Main) {
                    testPlaySound("builtin_chime", 0.9f)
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
                            "START" -> {
                                val container = com.example.data.local.AppContainer.get(getApplication())
                                if (container.studySessionController.hasActiveSession()) {
                                    container.studySessionController.saveAndFinishForConflict()
                                    com.example.alarm.TimerWakeLockService.syncStudySessionLiveState(
                                        getApplication(),
                                        container.studySessionController.state.value
                                    )
                                }
                                startTimer(cmd.durationSeconds.coerceAtLeast(1L), cmd.label)
                            }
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
                if (cmd != null && !com.example.domain.alarm.TimerCoordinator.isCsatViewModelAttached.value) {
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
                // 고아 파일 정리 및 저장공간 스캔은 시작 직후가 아니라 충분한 유휴 시간 이후 실행
                delay(10_000L)
                runCatching {
                    repository.cleanupOrphanedStorageFiles(minAgeMs = 30_000L)
                    _managedStorageSnapshot.value = repository.inspectManagedStorage()
                }
            }
        }
        // 진단 전용 작업: 로깅이 켜져 있을 때만 현재 로드된 메모리 상태의 RAM 추정치를 기록합니다.
        if (!PlaybackLogger.isAnyLoggingActive()) return
        viewModelScope.launch(Dispatchers.Default) {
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

    fun requestAllServicesDestination(destinationKey: String?) {
        _pendingAllServicesDestination.value = destinationKey
        selectTab(com.example.ui.viewmodel.NavigationViewModel.ALL_SERVICES_TAB_INDEX)
    }

    fun consumePendingAllServicesDestination(): String? {
        val current = _pendingAllServicesDestination.value
        _pendingAllServicesDestination.value = null
        return current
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
        appSettingsRepository.setThemeMode(mode)
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        appSettingsRepository.setDynamicColorEnabled(enabled)
    }

    fun setDefaultVibrate(enabled: Boolean) {
        appSettingsRepository.setDefaultVibrate(enabled)
        val editor = prefs.edit()
        if (enabled || _enableHapticOnToggle.value) {
            editor.putBoolean("last_active_default_vibrate", enabled)
            editor.putBoolean("last_active_enable_haptic", _enableHapticOnToggle.value)
        }
        editor.apply()
    }

    fun setUnifiedVibrationMaster(enabled: Boolean) {
        if (!enabled) {
            val currentDefaultVib = defaultVibrate.value
            val currentHaptic = _enableHapticOnToggle.value
            val editor = prefs.edit()
            if (currentDefaultVib || currentHaptic) {
                editor.putBoolean("last_active_default_vibrate", currentDefaultVib)
                editor.putBoolean("last_active_enable_haptic", currentHaptic)
            }
            appSettingsRepository.setDefaultVibrate(false)
            _enableHapticOnToggle.value = false
            editor.putBoolean("enableHapticOnToggle", false).apply()
        } else {
            var restoreDefaultVib = prefs.getBoolean("last_active_default_vibrate", true)
            var restoreHaptic = prefs.getBoolean("last_active_enable_haptic", true)
            if (!restoreDefaultVib && !restoreHaptic) {
                restoreDefaultVib = true
                restoreHaptic = true
            }
            appSettingsRepository.setDefaultVibrate(restoreDefaultVib)
            _enableHapticOnToggle.value = restoreHaptic
            prefs.edit()
                .putBoolean("enableHapticOnToggle", restoreHaptic)
                .apply()
        }
    }

    fun setDefaultVolume(volume: Float) {
        appSettingsRepository.setDefaultVolume(volume)
    }

    fun setRememberGroupTimeoutMinutes(minutes: Int) {
        appSettingsRepository.setRememberGroupTimeoutMinutes(minutes)
    }

    fun setEnableTempSaveSettings(enabled: Boolean) {
        appSettingsRepository.setEnableTempSaveSettings(enabled)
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
        appSettingsRepository.setDeveloperModeEnabled(enabled)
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
        appSettingsRepository.setBlockNotificationSettingsRedirect(enabled)
        PlaybackLogger.logEventIfEnabled(getApplication(), "SETTINGS_CHANGE", "알림 설정으로의 리디렉션 차단: $enabled")
    }

    fun setLiveNotificationsEnabled(enabled: Boolean) {
        appSettingsRepository.setLiveNotificationsEnabled(enabled)
        val msg = if (enabled) {
            "[LIVE_NOTIFICATIONS_ENABLED] Android 16 & 17 라이브 액티비티(실시간 알림) 활성화"
        } else {
            "[LIVE_NOTIFICATIONS_DISABLED] Android 16 & 17 라이브 액티비티(실시간 알림) 사용자 비활성화"
        }
        PlaybackLogger.logEventIfEnabled(getApplication(), "LIVE_NOTIFICATION_LOG", msg)
    }

    fun setDevDisableLiveNotifications(enabled: Boolean) {
        appSettingsRepository.setDevDisableLiveNotifications(enabled)
        val msg = if (enabled) {
            "[LIVE_NOTIFICATION_DEV_DISABLED] 개발자 옵션에 의해 실시간 알림이 비활성화되었습니다."
        } else {
            "[LIVE_NOTIFICATION_DEV_ENABLED] 개발자 옵션에 의한 실시간 알림 비활성화가 해제되었습니다."
        }
        PlaybackLogger.logEventIfEnabled(getApplication(), "LIVE_NOTIFICATION_LOG", msg)
    }

    fun checkLiveNotificationStatusAndLog() {
        val context = getApplication<Application>()
        val blockRedirect = blockNotificationSettingsRedirect.value
        val devDisableLive = devDisableLiveNotifications.value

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
        if (developerModeEnabled.value) {
            PlaybackLogger.logEvent(getApplication(), "AUTO_AM_PM_SETTING", "알람 편집 AM/PM 자동 설정: $enabled")
        }
    }

    fun setShowBtMacInEditor(enabled: Boolean) {
        _showBtMacInEditor.value = enabled
        prefs.edit().putBoolean("show_bt_mac_in_editor", enabled).apply()
        if (developerModeEnabled.value) {
            PlaybackLogger.logEvent(getApplication(), "SHOW_BT_MAC_SETTING", "알람 편집 블루투스 MAC 주소 표시 설정: $enabled")
        }
    }

    private fun isTestGroup(group: SoundGroup): Boolean {
        return group.imageUri == "system_test_group_tag"
    }

    fun setTestGroupPositionMode(mode: String) {
        _testGroupPositionMode.value = mode
        prefs.edit().putString("test_group_position_mode", mode).apply()
        if (developerModeEnabled.value) {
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
        if (enabled || defaultVibrate.value) {
            editor.putBoolean("last_active_default_vibrate", defaultVibrate.value)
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
        return scheduleDraftRepository.getActiveDraft(rememberGroupTimeoutMinutes.value)?.groupId
    }

    fun getRememberedScheduleTemplate(): SoundSchedule? {
        if (!enableTempSaveSettings.value) return null
        return scheduleDraftRepository.getActiveDraft(rememberGroupTimeoutMinutes.value)?.toTemplateSchedule()
    }

    fun getRememberedActiveDays(): List<Int>? {
        return scheduleDraftRepository.getActiveDraft(rememberGroupTimeoutMinutes.value)?.activeDays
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
        appSettingsRepository.setProgressAllDisplayMode(mode)
    }

    fun setProgressPrimaryFirstType(type: com.example.data.model.progress.MaterialType) {
        appSettingsRepository.setProgressPrimaryFirstType(type)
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
                if (developerModeEnabled.value && schedule.relativeHour != null) {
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
            if (developerModeEnabled.value && schedule.relativeHour != null) {
                PlaybackLogger.logEvent(getApplication(), "알람 [${schedule.title}] 상대 시간 리셋 -> 절대 시간 복구")
            }
            repository.resetRelativeTime(schedule)
        }
    }
    
    private fun refreshSettingsStatesAfterRestore() {
        appSettingsRepository.refreshAll()
        _playbackLoggingEnabled.value = runCatching { prefs.getBoolean("playback_logging_enabled", false) }.getOrDefault(false)
        _logCategoryStates.value = loadLogCategoryStatesFromPrefs()
        _playbackLoggingAppend.value = runCatching { prefs.getBoolean("playback_logging_append", false) }.getOrDefault(false)
        _autoSelectAmPmInEditor.value = runCatching { prefs.getBoolean("auto_select_am_pm_in_editor", false) }.getOrDefault(false)
        _showBtMacInEditor.value = runCatching { prefs.getBoolean("show_bt_mac_in_editor", true) }.getOrDefault(true)
        _testGroupPositionMode.value = runCatching { prefs.getString("test_group_position_mode", "BOTTOM") }.getOrNull() ?: "BOTTOM"
        _isLoggingActive.value = runCatching { prefs.getBoolean("playback_logging_active", false) }.getOrDefault(false)
        _enableHapticOnToggle.value = runCatching { prefs.getBoolean("enableHapticOnToggle", true) }.getOrDefault(true)
        _globalSearchEnabled.value = runCatching { prefs.getBoolean("globalSearchEnabled", false) }.getOrDefault(false)
        _gestureSearchEnabled.value = runCatching { prefs.getBoolean("gestureSearchEnabled", true) }.getOrDefault(true)
        _ambientEnabled.value = runCatching { prefs.getBoolean("ambientEnabled", true) }.getOrDefault(true)
        _ambientIntensity.value = runCatching { prefs.getFloat("ambientIntensity", 1.0f) }.getOrDefault(1.0f).coerceIn(0.1f, 2.0f)
        _ambientColorPalette.value = runCatching { prefs.getInt("ambientColorPalette", 0) }.getOrDefault(0).coerceAtLeast(0)
        _backupExportPath.value = runCatching { prefs.getString("backupExportPath", null) }.getOrNull()
        _audioStreamUsageMode.value = AudioDeviceResolver.getAudioStreamUsageMode(application)
        _allServicesExpandedCategories.value = loadAllServicesExpandedCategories()
    }

    fun dismissBackupProgress() {
        _backupProgress.value = null
    }

    private fun appendBackupLog(title: String, statusText: String, progress: Float?) {
        val currentLogs = _backupProgress.value?.logs.orEmpty().toMutableList()
        if (statusText.isNotBlank() && (currentLogs.isEmpty() || currentLogs.last() != statusText)) {
            currentLogs.add(statusText)
        }
        _backupProgress.value = com.example.data.backup.BackupProgress(
            title = title,
            statusText = statusText,
            progress = progress,
            logs = currentLogs,
            isFinished = false
        )
    }

    fun exportBackupDomains(
        context: android.content.Context,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        onResult: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val exportingTitle = context.tr("데이터 백업 중", "Exporting Backup")
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = exportingTitle,
                statusText = context.tr("백업 준비 중...", "Preparing backup..."),
                progress = null,
                logs = emptyList(),
                isFinished = false
            )
            val db = AppDatabase.getDatabase(application)
            val result = com.example.data.backup.BackupExporter.exportToDestination(
                context = context,
                db = db,
                customTreeUriStr = _backupExportPath.value,
                selectedDomains = selectedDomains,
                selectedItemKeysByDomain = selectedItemKeysByDomain
            ) { msg ->
                appendBackupLog(exportingTitle, msg, null)
            }
            val finishedTitle = when (result.status) {
                com.example.data.backup.BackupOperationStatus.SUCCESS -> context.tr("백업 완료", "Backup Complete")
                com.example.data.backup.BackupOperationStatus.SUCCESS_WITH_WARNINGS -> context.tr("백업 완료 (경고 있음)", "Backup Complete (Warnings)")
                com.example.data.backup.BackupOperationStatus.FAILED -> context.tr("백업 실패", "Backup Failed")
            }
            val logs = _backupProgress.value?.logs.orEmpty()
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = finishedTitle,
                statusText = result.errorMessage ?: finishedTitle,
                progress = if (result.isSuccess) 1f else 0f,
                logs = logs,
                isFinished = true,
                result = result
            )
            withContext(Dispatchers.Main) { onResult(result.isSuccess) }
        }
    }

    private fun collectReferencedUserSoundIds(schedules: Collection<SoundSchedule>): Set<String> {
        if (schedules.isEmpty()) return emptySet()
        val refUris = hashSetOf<String>()
        val refFileNames = hashSetOf<String>()
        schedules.forEach { sched ->
            if (sched.soundUri.isNotBlank()) {
                refUris.add(sched.soundUri)
                refFileNames.add(sched.soundUri.substringAfterLast('/').substringAfterLast('\\'))
            }
            sched.soundTracks.forEach { tr ->
                if (tr.soundUri.isNotBlank()) {
                    refUris.add(tr.soundUri)
                    refFileNames.add(tr.soundUri.substringAfterLast('/').substringAfterLast('\\'))
                }
            }
        }
        return allCustomSounds.value
            .filter(com.example.data.backup.domains.SoundLibraryDomain::isUserAdded)
            .filter { sound ->
                val lastSeg = sound.uriPath.substringAfterLast('/').substringAfterLast('\\')
                sound.uriPath in refUris || (lastSeg.isNotBlank() && lastSeg in refFileNames)
            }
            .mapTo(linkedSetOf()) { it.id.toString() }
    }

    fun exportSchedulesByIds(
        context: android.content.Context,
        scheduleIds: Set<Long>,
        onResult: (Boolean) -> Unit = {}
    ) {
        if (scheduleIds.isEmpty()) {
            onResult(false)
            return
        }
        val targetSchedules = allSchedules.value.filter { it.id in scheduleIds }
        val referencedSoundKeys = collectReferencedUserSoundIds(targetSchedules)
        val keys = scheduleIds.mapTo(linkedSetOf()) { it.toString() }
        val domains = buildSet {
            if (referencedSoundKeys.isNotEmpty()) {
                add(com.example.data.backup.domains.SoundLibraryDomain.ID)
            }
            add(com.example.data.backup.domains.ReservationsDomain.ID)
        }
        val itemKeys = buildMap<String, Set<String>?> {
            if (referencedSoundKeys.isNotEmpty()) {
                put(com.example.data.backup.domains.SoundLibraryDomain.ID, referencedSoundKeys)
            }
            put(com.example.data.backup.domains.ReservationsDomain.ID, keys)
        }
        exportBackupDomains(
            context = context,
            selectedDomains = domains,
            selectedItemKeysByDomain = itemKeys,
            onResult = onResult
        )
    }

    fun exportGroupWithSchedules(
        context: android.content.Context,
        groupId: Long,
        onResult: (Boolean) -> Unit = {}
    ) {
        val groupSchedules = allSchedules.value.filter { it.groupId == groupId }
        val scheduleKeys = groupSchedules.mapTo(linkedSetOf()) { it.id.toString() }
        val referencedSoundKeys = collectReferencedUserSoundIds(groupSchedules)
        val domains = buildSet {
            if (referencedSoundKeys.isNotEmpty()) {
                add(com.example.data.backup.domains.SoundLibraryDomain.ID)
            }
            add(com.example.data.backup.domains.ReservationGroupsDomain.ID)
            if (scheduleKeys.isNotEmpty()) {
                add(com.example.data.backup.domains.ReservationsDomain.ID)
            }
        }
        val itemKeys = buildMap<String, Set<String>?> {
            if (referencedSoundKeys.isNotEmpty()) {
                put(com.example.data.backup.domains.SoundLibraryDomain.ID, referencedSoundKeys)
            }
            put(com.example.data.backup.domains.ReservationGroupsDomain.ID, setOf(groupId.toString()))
            if (scheduleKeys.isNotEmpty()) {
                put(com.example.data.backup.domains.ReservationsDomain.ID, scheduleKeys)
            }
        }
        exportBackupDomains(
            context = context,
            selectedDomains = domains,
            selectedItemKeysByDomain = itemKeys,
            onResult = onResult
        )
    }

    fun exportUserCustomSounds(
        context: android.content.Context,
        onResult: (Boolean) -> Unit = {}
    ) {
        exportBackupDomains(
            context = context,
            selectedDomains = setOf(com.example.data.backup.domains.SoundLibraryDomain.ID),
            selectedItemKeysByDomain = emptyMap(),
            onResult = onResult
        )
    }

    fun restoreFromPreview(
        context: android.content.Context,
        uri: android.net.Uri,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        options: com.example.data.backup.RestoreOptions = com.example.data.backup.RestoreOptions(),
        onResult: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val restoringTitle = context.tr("데이터 복원 중", "Restoring Data")
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = restoringTitle,
                statusText = context.tr("백업 파일 준비 중...", "Preparing restore..."),
                progress = null,
                logs = emptyList(),
                isFinished = false
            )
            val db = AppDatabase.getDatabase(application)
            val result = try {
                com.example.data.backup.BackupRestorer.restore(
                    context = context,
                    db = db,
                    uri = uri,
                    selectedDomains = selectedDomains,
                    selectedItemKeysByDomain = selectedItemKeysByDomain,
                    options = options
                ) { msg ->
                    appendBackupLog(restoringTitle, msg, null)
                }
            } finally {
                withContext(Dispatchers.IO) {
                    com.example.data.backup.BackupZip.releaseStagedIncomingUri(context, uri)
                }
            }
            if (result.isSuccess) {
                if (com.example.data.backup.domains.AppSettingsDomain.ID in result.restoredDomains ||
                    com.example.data.backup.domains.TimerSettingsDomain.ID in result.restoredDomains
                ) {
                    refreshSettingsStatesAfterRestore()
                }
                withContext(Dispatchers.IO) {
                    _managedStorageSnapshot.value = repository.inspectManagedStorage()
                }
            }
            val finishedTitle = when (result.status) {
                com.example.data.backup.BackupOperationStatus.SUCCESS -> context.tr("복원 완료", "Restore Complete")
                com.example.data.backup.BackupOperationStatus.SUCCESS_WITH_WARNINGS -> context.tr("복원 완료 (경고 있음)", "Restore Complete (Warnings)")
                com.example.data.backup.BackupOperationStatus.FAILED -> context.tr("복원 실패", "Restore Failed")
            }
            val logs = _backupProgress.value?.logs.orEmpty()
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = finishedTitle,
                statusText = result.errorMessage ?: finishedTitle,
                progress = if (result.isSuccess) 1f else 0f,
                logs = logs,
                isFinished = true,
                result = result
            )
            withContext(Dispatchers.Main) { onResult(result.isSuccess) }
        }
    }

    fun importBackupSchedulesIntoGroup(
        context: android.content.Context,
        uri: android.net.Uri,
        targetGroupId: Long,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val title = context.tr("그룹에 예약 불러오기", "Importing Schedules into Group")
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = title,
                statusText = context.tr("백업 파일 분석 중...", "Analyzing backup file..."),
                progress = null,
                logs = emptyList(),
                isFinished = false
            )
            val result = withContext(Dispatchers.IO) {
                val stagedUri = com.example.data.backup.BackupZip.stageIncomingUri(context, uri)
                try {
                    val handle = com.example.data.backup.BackupZip.ArchiveHandle.open(context, stagedUri)
                        ?: return@withContext com.example.data.backup.BackupOperationResult(
                            isExport = false,
                            status = com.example.data.backup.BackupOperationStatus.FAILED,
                            errorMessage = context.tr("백업 파일을 열 수 없습니다.", "Unable to open backup file.")
                        )
                    handle.use { h ->
                        val manifestBytes = h.readEntryBytes(com.example.data.backup.BackupFormatConstants.MANIFEST_ENTRY)
                        val v4 = manifestBytes?.let { com.example.data.backup.JsonDataCodec.decodeManifest(it) }
                        val legacy = if (v4 == null) com.example.data.backup.legacy.LegacyBackupReader.read(h) else null
                        val schedEnvelope = when {
                            v4 != null -> {
                                val entry = v4.domains[com.example.data.backup.domains.ReservationsDomain.ID]
                                entry?.let { e -> h.readEntryBytes(e.file)?.let { com.example.data.backup.JsonDataCodec.decodeEnvelope(it) } }
                            }
                            legacy != null -> legacy.envelopes[com.example.data.backup.domains.ReservationsDomain.ID]
                            else -> h.readEntryBytes("domains/reservations.json")
                                ?.let { com.example.data.backup.JsonDataCodec.decodeEnvelope(it) }
                        } ?: return@use com.example.data.backup.BackupOperationResult(
                            isExport = false,
                            status = com.example.data.backup.BackupOperationStatus.FAILED,
                            errorMessage = context.tr("백업 파일에 예약 항목이 없습니다.", "No reservations found in this backup.")
                        )

                        val schedules = com.example.data.backup.domains.DomainRowParsers.parseTypedList(
                            schedEnvelope.data,
                            com.example.data.backup.domains.DomainRowParsers::parseSoundSchedule
                        )
                        if (schedules.isEmpty()) {
                            return@use com.example.data.backup.BackupOperationResult(
                                isExport = false,
                                status = com.example.data.backup.BackupOperationStatus.FAILED,
                                errorMessage = context.tr("불러올 예약 항목이 없습니다.", "No valid schedules to import.")
                            )
                        }

                        // 백업 내 포함된 커스텀 음원 파일 추출 및 매핑 (예약 음원 누락 방지)
                        val audioDir = com.example.data.local.AppStorageManager.getManagedAudioDir(context)
                        val db = AppDatabase.getDatabase(application)
                        val existingCustomPaths = db.soundDao().getAllCustomSoundsSync().mapTo(hashSetOf()) { it.uriPath }
                        val audioMap = linkedMapOf<String, String>()
                        val candidateEntries: Map<String, String> = if (legacy != null) {
                            legacy.audioEntryMap
                        } else {
                            h.entryNames.filter {
                                it.startsWith(com.example.data.backup.BackupFormatConstants.FILES_AUDIO_DIR) &&
                                    !it.endsWith(".json", ignoreCase = true)
                            }.associateWith { it }
                        }

                        suspend fun resolveImportedAudioUri(rawUri: String, soundTitle: String): String {
                            if (rawUri.isBlank() || com.example.data.local.AppStorageManager.isBuiltInOrAssetPath(rawUri)) {
                                return rawUri
                            }
                            audioMap[rawUri]?.let { return it }
                            val cleanName = rawUri.substringAfterLast('/').substringAfterLast('\\')
                            audioMap[cleanName]?.let { return it }
                            val localExisting = java.io.File(audioDir, cleanName)
                            if (localExisting.exists() && localExisting.isFile) {
                                return localExisting.name
                            }
                            val cleanTitle = com.example.data.backup.BackupZip.sanitizeFileName(soundTitle, fallback = "")
                            val matchedEntry = candidateEntries.entries.firstOrNull { (vPath, _) ->
                                val fn = vPath.substringAfterLast('/')
                                fn.equals(cleanName, ignoreCase = true) ||
                                    (cleanTitle.isNotBlank() && (
                                        fn.equals(cleanTitle, ignoreCase = true) ||
                                            com.example.data.backup.BackupZip.splitFileName(fn).first.equals(cleanTitle, ignoreCase = true)
                                        ))
                            }
                            if (matchedEntry != null) {
                                val dest = com.example.data.backup.BackupZip.allocateUniqueDiskFile(
                                    audioDir,
                                    matchedEntry.key.substringAfterLast('/')
                                )
                                val copied = h.copyEntryToFileAndHash(matchedEntry.value, dest)
                                if (copied != null && dest.exists()) {
                                    audioMap[rawUri] = dest.name
                                    audioMap[cleanName] = dest.name
                                    if (dest.name !in existingCustomPaths) {
                                        existingCustomPaths.add(dest.name)
                                        db.soundDao().insertCustomSound(
                                            CustomSound(
                                                name = soundTitle.ifBlank { com.example.data.backup.BackupZip.splitFileName(dest.name).first },
                                                uriPath = dest.name,
                                                isBuiltIn = false
                                            )
                                        )
                                    }
                                    return dest.name
                                }
                            }
                            return com.example.data.backup.domains.ReservationsDomain.DEFAULT_SOUND_URI
                        }

                        schedules.forEach { s ->
                            val mappedUri = resolveImportedAudioUri(s.soundUri, s.soundTitle)
                            val mappedTitle = if (mappedUri == com.example.data.backup.domains.ReservationsDomain.DEFAULT_SOUND_URI &&
                                !com.example.data.local.AppStorageManager.isBuiltInOrAssetPath(s.soundUri)
                            ) {
                                com.example.data.backup.domains.ReservationsDomain.DEFAULT_SOUND_TITLE
                            } else {
                                s.soundTitle
                            }
                            val mappedTracks = s.soundTracks.map { tr ->
                                val trUri = resolveImportedAudioUri(tr.soundUri, tr.soundTitle)
                                tr.copy(soundUri = trUri)
                            }
                            repository.insertSchedule(
                                s.copy(
                                    id = 0L,
                                    groupId = targetGroupId,
                                    soundUri = mappedUri,
                                    soundTitle = mappedTitle,
                                    soundTracks = mappedTracks,
                                    imageUri = null
                                )
                            )
                        }
                        _managedStorageSnapshot.value = repository.inspectManagedStorage()
                        com.example.data.backup.BackupOperationResult(
                            isExport = false,
                            status = com.example.data.backup.BackupOperationStatus.SUCCESS,
                            restoredDomains = listOf(com.example.data.backup.domains.ReservationsDomain.ID)
                        )
                    }
                } finally {
                    com.example.data.backup.BackupZip.releaseStagedIncomingUri(context, stagedUri)
                }
            }
            val finishedTitle = if (result.isSuccess) {
                context.tr("예약 불러오기 완료", "Import Complete")
            } else {
                context.tr("예약 불러오기 실패", "Import Failed")
            }
            _backupProgress.value = com.example.data.backup.BackupProgress(
                title = finishedTitle,
                statusText = result.errorMessage ?: finishedTitle,
                progress = if (result.isSuccess) 1f else 0f,
                logs = listOf(result.errorMessage ?: finishedTitle),
                isFinished = true,
                result = result
            )
            withContext(Dispatchers.Main) { onResult(result.isSuccess) }
        }
    }


    fun saveSchedules(schedules: List<SoundSchedule>) {
        if (schedules.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSchedules(schedules)
        }
    }

    fun saveSchedule(schedule: SoundSchedule) {
        scheduleDraftRepository.saveFromSchedule(schedule)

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
                if (developerModeEnabled.value) {
                    PlaybackLogger.logEventIfEnabled(getApplication(), "ALARM_EDIT: 새 알람 생성: ${finalSchedule.title} (${finalSchedule.absoluteHour}:${finalSchedule.absoluteMinute})")
                }
                repository.insertSchedule(finalSchedule)
            } else {
                if (developerModeEnabled.value) {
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
                        
                        if (developerModeEnabled.value) {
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
                            
                            if (developerModeEnabled.value) {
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
                            if (developerModeEnabled.value) {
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
                        
                        if (developerModeEnabled.value) {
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
        timerRuntimeController.startCountdown(seconds, label)
    }

    fun pauseTimer() {
        timerRuntimeController.pauseCountdown()
    }

    fun resumeTimer() {
        timerRuntimeController.resumeCountdown()
    }

    fun resetTimer() {
        timerRuntimeController.resetCountdown()
    }

    // --- Realtime Stopwatch Control Functions ---
    fun startStopwatch() {
        timerRuntimeController.launchStartStopwatch()
    }

    fun pauseStopwatch() {
        timerRuntimeController.launchPauseStopwatch()
    }

    fun resetStopwatch() {
        timerRuntimeController.launchCancelStopwatch()
    }

    override fun onCleared() {
        stopTestSound()
        super.onCleared()
    }

    companion object {
        const val KEY_ALL_SERVICES_EXPANDED_CATEGORIES = "all_services_expanded_categories"
    }
}
