package com.example.ui.screens.timer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.alarm.CsatLiveNotificationTexts
import com.example.alarm.CsatLiveUpdateBuilder
import com.example.alarm.TimerWakeLockService
import com.example.data.model.CustomSound
import com.example.domain.alarm.TimerCoordinator
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class CsatDeletedBookmarkUndo(
    val bookmark: CsatBookmark,
    val expiresAtMs: Long
)

data class CsatStopwatchSplit(
    val index: Int,
    val splitElapsedSec: Double,
    val totalElapsedSec: Double,
    val recordedEpochMs: Long
)

data class CsatTimerUiState(
    // Core sequence & preset
    val customConfig: CsatSequenceConfig = CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG,
    val activePreset: CsatPreset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG),
    val startFromRowIndex: Int? = null, // Temporary start point override inside customConfig
    val isTemporaryStartPoint: Boolean = false, // True when activePreset is a temporary slice (never overwrites customConfig)

    // Runtime phase & animation
    val phase: CsatTimerPhase = CsatTimerPhase.IDLE,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val isDraggingHand: Boolean = false,
    val clothLiftH: Float = 0f,
    val kTicks: Float = 0f,
    val kHands: Float = 0f,
    val kLabels: Float = 0f,
    val elapsedSec: Double = 0.0,
    val currentClockSec: Double = 29100.0,
    val currentStepIndex: Int = 0,
    val glowBoost: Float = 0f,

    // Stopwatch mode (타종 UI 기반 스톱워치)
    val isStopwatchMode: Boolean = false,
    val stopwatchStartEpochMs: Long? = null,
    val stopwatchEndEpochMs: Long? = null,
    val stopwatchSplits: List<CsatStopwatchSplit> = emptyList(),

    // Preferences
    val themePref: CsatThemePref = CsatThemePref.AUTO,
    val keepScreenOn: Boolean = true,
    val mainBellBlurAnim: Boolean = true,
    val prepBellBlurAnim: Boolean = true,
    val bellVolume: Float = 1.0f,
    val englishVolume: Float = 1.0f,
    val englishAudioName: String? = null,
    val isFullscreen: Boolean = false,

    // Scheduled start
    val scheduledStartHm: String = "08:05",
    val scheduledStartActive: Boolean = false,

    // Menus / Panels / Modals
    val isMenuOpen: Boolean = false,
    val activeMenuCategory: String? = null, // null | "bell" | "ui" | "data"
    val isBookmarkDrawerExpanded: Boolean = false,
    val isTimetableOpen: Boolean = false,
    val timetableMode: CsatTimetableMode = CsatTimetableMode.ALL,
    val timetableOptionsCollapsed: Boolean = false,
    val isPlaybackSettingsOpen: Boolean = false,
    val isRunAuxVisible: Boolean = false,
    val isInfoModalOpen: Boolean = false,

    // Builder Modal
    val isBuilderOpen: Boolean = false,
    val builderStep: Int = 1, // 1 | 2 | 3
    val builderDraft: CsatSequenceConfig = CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG,
    val canUndoDraft: Boolean = false,
    val canRedoDraft: Boolean = false,
    val showRunningSaveConfirm: Boolean = false,

    // Bookmarks & Folders
    val bookmarks: List<CsatBookmark> = emptyList(),
    val bookmarkFolders: List<CsatBookmarkFolder> = emptyList(),
    val activeBookmarkFolderId: String = "ALL",
    val deletedBookmarkUndo: CsatDeletedBookmarkUndo? = null,

    // Exam Hall Mode (시험장 모드)
    val examHallSettings: CsatExamHallSettings = CsatExamHallSettings(),
    val examHallRuntime: CsatExamHallRuntimeState = CsatExamHallRuntimeState(),
    val examHallSchedule: CsatExamHallSchedule = CsatExamHallSchedule.EMPTY,

    // Audio preview & Toast
    val previewState: CsatPreviewState = CsatPreviewState(),
    val toastMessage: String? = null
)

class CsatTimerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val PREFS_NAME = "csat_timer_custom_settings_v2"
        const val KEY_EXAM_HALL_ENABLED = "examHallEnabled"
        const val BELL_SCHEMA_VERSION = 3
        private const val RISE_MS = com.example.ui.theme.ClothMotion.RISE_MS
        private const val APPEAR_T0_MS = com.example.ui.theme.ClothMotion.APPEAR_T0_MS
        private const val STAGE_IN_MS = com.example.ui.theme.ClothMotion.STAGE_IN_MS
        private const val STAGE_OUT_MS = com.example.ui.theme.ClothMotion.STAGE_OUT_MS
        private const val DROP_MS = com.example.ui.theme.ClothMotion.DROP_MS
        private const val MAX_DRAFT_HISTORY = 25
    }

    private fun activeFrameDelayMs(): Long {
        val hz = com.example.ui.graphics.VulkanRenderEngine.currentTargetRefreshRateHz
        return if (hz >= 90f) 8L else 16L
    }

    private fun tr(ko: String, en: String): String =
        getApplication<Application>().tr(ko, en)

    private fun isKorean(): Boolean =
        getApplication<Application>().isKoreanLocale()

    private fun fullscreenExitToast(): String =
        tr("Cancel을 눌러 전체화면 나가기", "Tap Cancel to exit fullscreen")

    private fun stopwatchFullscreenExitToast(): String =
        tr("일시정지 후 Cancel을 눌러 전체화면 나가기", "Pause then tap Cancel to exit fullscreen")

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val appPrefs = application.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val ownerToken: String = "csat_vm_${java.util.UUID.randomUUID()}"
    private val appContainer = com.example.data.local.AppContainer.get(application)
    private val timerRuntimeController = appContainer.timerRuntimeController
    private val mockExamTracker = appContainer.mockExamBellSessionTracker
    val timerRuntimeState: StateFlow<com.example.domain.alarm.TimerRuntimeState> = timerRuntimeController.state
    @Volatile
    private var bookmarksLoaded: Boolean = false
    private val bookmarksLoadLock = Any()
    private val warmUpStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    val audioController = CsatAudioController(application.applicationContext, viewModelScope)
    val examHallAudioEngine = CsatExamHallAudioEngine(
        context = application.applicationContext,
        scope = viewModelScope,
        onSeatTriggered = ::onExamHallSeatTriggered
    )

    private val _uiState = MutableStateFlow(loadInitialState(loadBookmarksAndSchedule = false))
    val uiState: StateFlow<CsatTimerUiState> = _uiState.asStateFlow()

    private val firedStepIndices = mutableSetOf<Int>()
    private var lastFiredStepIndex: Int = -1
    private var lastBellFiredAtMs: Long = -1L
    private var lastBellPeakBoost: Float = 0f

    private var phaseStartMs: Long = 0L
    private var lastTickMs: Long = 0L
    private var timerLoopJob: Job? = null
    private var runAuxHideJob: Job? = null
    private var toastJob: Job? = null
    private var undoExpireJob: Job? = null
    private var scheduleWatcherJob: Job? = null
    private var lastSnapshotWholeSec: Long = -1L
    private var lastWakeLockNotifSec: Long = -1L
    private var lastSyncedStepIndex: Int = -1
    private var lastSyncedFinished: Boolean = false
    private var liveSessionId: Long = 0L

    // Exam Hall runtime loop & timer-sync cursor state
    private var examHallStandaloneJob: Job? = null
    private var standaloneStartUptimeMs: Long = 0L
    private var standaloneBaseElapsedSec: Double = 0.0
    private var standaloneEventIdx: Int = 0
    private var syncActiveIdentity: String = ""
    private var syncEventIdx: Int = 0
    private var syncLastElapsedSec: Double = -999.0
    private var syncPrepareEvents: List<CsatExamHallEvent> = emptyList()
    private val seatPulseJobs = mutableMapOf<Int, Job>()

    private var isSelfPersisting: Boolean = false
    private var pendingPrefsReloadJob: Job? = null

    private val appPrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "live_notifications_enabled", "dev_disable_live_notifications" -> {
                syncWakeLockService(asUpdateOnly = true)
            }
            "ambientColorPalette" -> {
                syncWakeLockService(asUpdateOnly = false)
            }
        }
    }

    private val csatPrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (!isSelfPersisting) {
            pendingPrefsReloadJob?.cancel()
            pendingPrefsReloadJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                reloadPersistedSettings()
            }
        }
    }

    private val draftHistory = ArrayDeque<CsatSequenceConfig>()
    private val draftRedoStack = ArrayDeque<CsatSequenceConfig>()

    init {
        audioController.setBellVolume(_uiState.value.bellVolume)
        audioController.setEnglishVolume(_uiState.value.englishVolume)
        examHallAudioEngine.setVolume(_uiState.value.examHallSettings.volume)
        examHallAudioEngine.setMySeat(
            _uiState.value.examHallSettings.mySeatCol,
            _uiState.value.examHallSettings.mySeatRow
        )
        // 시험장 오디오 디코딩(MediaCodec)은 첫 프레임 표시 후 warmUpAfterFirstFrame()에서 수행합니다.
        appPrefs.registerOnSharedPreferenceChangeListener(appPrefsListener)
        prefs.registerOnSharedPreferenceChangeListener(csatPrefsListener)

        viewModelScope.launch {
            audioController.previewState.collect { preview ->
                _uiState.update { it.copy(previewState = preview) }
            }
        }
        viewModelScope.launch {
            TimerCoordinator.pendingCsatTimerCommand.collect { cmd ->
                if (cmd != null && TimerCoordinator.canHandleSessionCommand(ownerToken)) {
                    handleCoordinatorCommand(cmd.action)
                    TimerCoordinator.consumeCsatTimerCommand()
                }
            }
        }
        viewModelScope.launch {
            TimerCoordinator.pendingStopwatchCommand.collect { cmd ->
                if (cmd != null && TimerCoordinator.canHandleSessionCommand(ownerToken)) {
                    handleStopwatchCoordinatorCommand(cmd.action)
                    TimerCoordinator.consumeStopwatchCommand()
                }
            }
        }
        viewModelScope.launch {
            TimerCoordinator.pendingTimerCommand.collect { cmd ->
                if (cmd != null &&
                    TimerCoordinator.isCsatTimerActive.value &&
                    TimerCoordinator.canHandleSessionCommand(ownerToken)
                ) {
                    when (cmd.action) {
                        "PAUSE", "RESUME", "RESET", "STOP", "TOGGLE_PAUSE" -> {
                            handleCoordinatorCommand(cmd.action)
                            TimerCoordinator.consumeTimerCommand()
                        }
                    }
                }
            }
        }
        TimerCoordinator.attachViewModel(ownerToken)
        viewModelScope.launch {
            timerRuntimeController.state.collect { rt ->
                val cur = _uiState.value
                if (!cur.isStopwatchMode) return@collect
                if (rt.isStopwatchActive) {
                    val splitsChanged = rt.stopwatchSplits.size != cur.stopwatchSplits.size
                    val pauseChanged = cur.isPaused != rt.isStopwatchPaused
                    val phaseIdleOrDrop = cur.phase == CsatTimerPhase.IDLE || cur.phase == CsatTimerPhase.DROP
                    if (phaseIdleOrDrop) {
                        adoptRuntimeStopwatchSnapshot(rt)
                    } else if (pauseChanged || splitsChanged) {
                        val elapsedSec = computeRuntimeStopwatchElapsedSec(rt)
                        _uiState.update {
                            it.copy(
                                isPaused = rt.isStopwatchPaused,
                                elapsedSec = elapsedSec,
                                currentClockSec = elapsedSec,
                                stopwatchSplits = rt.stopwatchSplits.map { sp ->
                                    CsatStopwatchSplit(
                                        index = sp.index,
                                        splitElapsedSec = sp.splitElapsedMs / 1000.0,
                                        totalElapsedSec = sp.totalElapsedMs / 1000.0,
                                        recordedEpochMs = sp.recordedEpochMs
                                    )
                                }
                            )
                        }
                    }
                } else if (cur.phase == CsatTimerPhase.HOLD && cur.isStopwatchMode && cur.stopwatchStartEpochMs != null) {
                    // 다른 Activity나 알림에서 스톱워치가 취소/저장 종료된 경우 즉시 IDLE로 반영
                    timerLoopJob?.cancel()
                    _uiState.update {
                        it.copy(
                            phase = CsatTimerPhase.IDLE,
                            isPaused = false,
                            isFinished = false,
                            isFullscreen = false,
                            clothLiftH = 0f,
                            kTicks = 0f,
                            kHands = 0f,
                            kLabels = 0f,
                            elapsedSec = 0.0,
                            currentClockSec = 0.0,
                            stopwatchStartEpochMs = null,
                            stopwatchEndEpochMs = null,
                            stopwatchSplits = emptyList()
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            TimerCoordinator.consumeBackgroundBellSnapshot()?.let { bgSnapshot ->
                adoptBackgroundBellSnapshot(bgSnapshot)
            }
            TimerCoordinator.bellReservationFlow.collect { trigger ->
                startBellReservation(trigger)
            }
        }
        viewModelScope.launch {
            com.example.alarm.AppStateManager.executionState.collect { execState ->
                val s = _uiState.value
                val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
                if (isRunning || s.isFullscreen) {
                    // 포그라운드/백그라운드/화면꺼짐 전환 시 화면 WakeLock(SCREEN_BRIGHT_WAKE_LOCK) 즉시 동기화
                    syncWakeLockService(asUpdateOnly = true)
                }
            }
        }
        if (_uiState.value.scheduledStartActive) {
            startScheduleWatcher()
        }
    }

    /**
     * 타종 예약(BELL) 시각 도래 시 예약에 저장된 타종 구성과 시작 시점(startNodeId)으로 즉시 타종 타이머를 시작합니다.
     */
    fun startBellReservation(trigger: com.example.domain.alarm.BellReservationTrigger) {
        TimerCoordinator.claimSessionOwner(ownerToken)
        val rawJson = trigger.sequenceConfigJson
        val parsedCfg = runCatching {
            if (!rawJson.isNullOrBlank()) gson.fromJson(rawJson, CsatSequenceConfig::class.java) else null
        }.getOrNull()
        val validCfg = CsatSequenceEngine.validateConfig(parsedCfg ?: _uiState.value.customConfig)
        val clampedVol = trigger.volume.coerceIn(0f, 1f)

        audioController.stopBell()
        audioController.stopEnglish()
        stopExamHallTimerSync()
        timerLoopJob?.cancel()

        setBellVolume(clampedVol)
        if (_uiState.value.isStopwatchMode) {
            setStopwatchMode(false)
        }
        applyConfigImmediately(validCfg, persist = true)
        _uiState.update {
            it.copy(
                builderDraft = validCfg,
                isBuilderOpen = false,
                startFromRowIndex = null,
                isTemporaryStartPoint = false,
                phase = CsatTimerPhase.IDLE,
                isPaused = false,
                isFinished = false
            )
        }

        val startNodeId = trigger.startNodeId?.takeIf { it.isNotBlank() }
        if (startNodeId != null) {
            val rowIdx = _uiState.value.activePreset.steps.indexOfFirst { it.nodeId == startNodeId }
            if (rowIdx >= 0) {
                startFromSequenceRowIndex(rowIdx)
            } else {
                startFromTimetableNodeId(startNodeId)
            }
        } else {
            startTimer()
        }
        showToast(
            tr(
                "타종 예약(${trigger.title}) 시각이 되어 타종을 자동 시작합니다.",
                "Starting bell schedule (${trigger.title}) automatically."
            )
        )
    }

    /**
     * 앱이 백그라운드에서 콜드 스타트되어 TimerWakeLockService가 단독으로 타종을 진행 중일 때,
     * 사용자가 앱을 열면 현재 경과 시각과 발화 완료 단계를 끊김 없이 이어받습니다.
     */
    private fun adoptBackgroundBellSnapshot(snapshot: com.example.domain.alarm.BackgroundBellRuntimeSnapshot) {
        TimerCoordinator.claimSessionOwner(ownerToken)
        val rawJson = snapshot.trigger.sequenceConfigJson
        val parsedCfg = runCatching {
            if (!rawJson.isNullOrBlank()) gson.fromJson(rawJson, CsatSequenceConfig::class.java) else null
        }.getOrNull()
        val validCfg = CsatSequenceEngine.validateConfig(parsedCfg ?: _uiState.value.customConfig)
        val clampedVol = snapshot.trigger.volume.coerceIn(0f, 1f)
        setBellVolume(clampedVol)
        if (_uiState.value.isStopwatchMode) {
            setStopwatchMode(false)
        }

        val startNodeId = snapshot.trigger.startNodeId?.takeIf { it.isNotBlank() }
        val plan = if (startNodeId != null) {
            CsatSequenceEngine.resolveTimetableStartPlan(validCfg, startNodeId)
                ?: CsatSequenceEngine.resolveSequenceRowStartPlan(validCfg, 0)
        } else {
            CsatSequenceEngine.resolveSequenceRowStartPlan(validCfg, 0)
        }
        val preset = plan?.preset ?: CsatSequenceEngine.buildCustomSequencePreset(validCfg)
        val nowRealtime = SystemClock.elapsedRealtime()
        val currentElapsedSec = if (snapshot.isPaused) {
            snapshot.pausedElapsedSec.coerceIn(0.0, preset.totalSec.toDouble())
        } else {
            val deltaSec = ((nowRealtime - snapshot.startedAtRealtimeMs).coerceAtLeast(0L)) / 1000.0
            (snapshot.initialElapsedSec + deltaSec).coerceIn(0.0, preset.totalSec.toDouble())
        }
        val currentStepIdx = CsatSequenceEngine.findActiveStepIndex(preset, currentElapsedSec)

        firedStepIndices.clear()
        firedStepIndices.addAll(snapshot.firedStepIndices)
        CsatSequenceEngine.markPriorStepsFired(
            preset = preset,
            targetElapsedSec = currentElapsedSec,
            targetStepIndex = currentStepIdx,
            includeTargetStep = true,
            firedStepIndices = firedStepIndices
        )

        val nowUptime = SystemClock.uptimeMillis()
        phaseStartMs = nowUptime
        lastTickMs = nowUptime
        liveSessionId = snapshot.trigger.triggerEpochMs
        lastSyncedStepIndex = -1
        lastSyncedFinished = false
        lastWakeLockNotifSec = -1L

        val startSubjKey = CsatExamHallSimulation.resolveSubjectKey(preset.steps.getOrNull(currentStepIdx), preset)
        _uiState.update {
            it.copy(
                customConfig = validCfg,
                builderDraft = validCfg,
                activePreset = preset,
                startFromRowIndex = plan?.startFromRowIndex,
                isTemporaryStartPoint = plan?.isTemporaryStartPoint ?: false,
                phase = CsatTimerPhase.HOLD,
                isPaused = snapshot.isPaused,
                isFinished = currentElapsedSec >= preset.totalSec.toDouble(),
                elapsedSec = currentElapsedSec,
                currentClockSec = preset.startSec + currentElapsedSec,
                currentStepIndex = currentStepIdx,
                clothLiftH = 1f,
                kTicks = 1f,
                kHands = 1f,
                kLabels = 1f,
                isFullscreen = true,
                examHallRuntime = it.examHallRuntime.copy(subjectKey = startSubjKey),
                examHallSchedule = CsatExamHallSimulation.buildMainSchedule(startSubjKey, it.examHallSettings)
            )
        }
        persistSettings()
        syncExamHallWithRunningTimer()
        syncWakeLockService()
        startFrameLoop()
    }

    private fun handleStopwatchCoordinatorCommand(action: String) {
        val s = _uiState.value
        if (!s.isStopwatchMode) return
        val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
        when (action.uppercase()) {
            "START" -> {
                if (!isRunning) startTimer()
                else if (s.isPaused) togglePauseResume()
            }
            "TOGGLE" -> {
                if (!isRunning) startTimer() else togglePauseResume()
            }
            "PAUSE" -> if (isRunning && !s.isPaused) togglePauseResume()
            "RESUME" -> if (isRunning && s.isPaused) togglePauseResume()
            "RESET", "STOP", "CANCEL" -> cancelTimer()
        }
    }

    private fun computeRuntimeStopwatchElapsedSec(
        rt: com.example.domain.alarm.TimerRuntimeState
    ): Double {
        if (rt.stopwatchStatus != com.example.domain.alarm.TimerSessionStatus.RUNNING) {
            return rt.stopwatchAccumulatedMs.coerceAtLeast(0L) / 1000.0
        }
        val deltaMs = (SystemClock.elapsedRealtime() - rt.stopwatchStartedAtElapsedMs).coerceAtLeast(0L)
        return (rt.stopwatchAccumulatedMs + deltaMs).coerceAtLeast(0L) / 1000.0
    }

    private fun adoptRuntimeStopwatchSnapshot(rt: com.example.domain.alarm.TimerRuntimeState) {
        TimerCoordinator.claimSessionOwner(ownerToken)
        val elapsedSec = computeRuntimeStopwatchElapsedSec(rt)
        val nowUptime = SystemClock.uptimeMillis()
        phaseStartMs = nowUptime
        lastTickMs = nowUptime
        liveSessionId = rt.stopwatchStartedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        lastSyncedStepIndex = -1
        lastSyncedFinished = false
        lastWakeLockNotifSec = -1L
        _uiState.update {
            it.copy(
                isStopwatchMode = true,
                phase = CsatTimerPhase.HOLD,
                isPaused = rt.isStopwatchPaused,
                isFinished = false,
                isDraggingHand = false,
                clothLiftH = 1f,
                kTicks = 1f,
                kHands = 1f,
                kLabels = 1f,
                elapsedSec = elapsedSec,
                currentClockSec = elapsedSec,
                glowBoost = 0f,
                stopwatchStartEpochMs = rt.stopwatchStartedAtEpochMs.takeIf { ts -> ts > 0L },
                stopwatchEndEpochMs = null,
                stopwatchSplits = rt.stopwatchSplits.map { sp ->
                    CsatStopwatchSplit(
                        index = sp.index,
                        splitElapsedSec = sp.splitElapsedMs / 1000.0,
                        totalElapsedSec = sp.totalElapsedMs / 1000.0,
                        recordedEpochMs = sp.recordedEpochMs
                    )
                }
            )
        }
        syncWakeLockService(asUpdateOnly = true)
        startFrameLoop()
    }

    fun attachStopwatchPlanContext(
        planId: String?,
        planItemId: String?,
        subjectId: String?,
        materialId: String?,
        chapterId: String?,
        label: String = ""
    ) {
        timerRuntimeController.attachPlanContext(
            planId = planId,
            planItemId = planItemId,
            subjectId = subjectId,
            materialId = materialId,
            chapterId = chapterId,
            label = label
        )
    }

    fun finishStopwatchSessionAndSaveRecord(
        memo: String? = null,
        amountStudied: Int = 0,
        explicitTitle: String? = null,
        onSaved: ((com.example.data.model.subject.LearningRecordEntity?) -> Unit)? = null
    ) {
        val s = _uiState.value
        if (!s.isStopwatchMode) {
            onSaved?.invoke(null)
            return
        }
        viewModelScope.launch {
            val saved = timerRuntimeController.finishStopwatchAndSaveRecord(
                memo = memo,
                amountStudied = amountStudied,
                explicitTitle = explicitTitle
            )
            timerLoopJob?.cancel()
            audioController.stopBell()
            audioController.stopEnglish()
            stopExamHallTimerSync()
            runAuxHideJob?.cancel()
            _uiState.update {
                it.copy(
                    phase = CsatTimerPhase.IDLE,
                    isPaused = false,
                    isFinished = false,
                    isDraggingHand = false,
                    isRunAuxVisible = false,
                    isFullscreen = false,
                    clothLiftH = 0f,
                    kTicks = 0f,
                    kHands = 0f,
                    kLabels = 0f,
                    elapsedSec = 0.0,
                    currentClockSec = 0.0,
                    glowBoost = 0f,
                    stopwatchStartEpochMs = null,
                    stopwatchEndEpochMs = null,
                    stopwatchSplits = emptyList()
                )
            }
            TimerCoordinator.setCsatTimerActive(false)
            TimerCoordinator.updateSnapshot(false, false, 0L, 0L, tr("스톱워치", "Stopwatch"))
            syncWakeLockService()
            if (saved != null) {
                showToast(tr("학습 기록이 저장되었습니다.", "Study record saved."))
            }
            onSaved?.invoke(saved)
        }
    }

    fun setStopwatchMode(enabled: Boolean) {
        val cur = _uiState.value
        if (cur.isStopwatchMode == enabled) return
        val wasActive = cur.phase != CsatTimerPhase.IDLE
        if (wasActive && !cur.isStopwatchMode) {
            audioController.stopBell()
            audioController.stopEnglish()
            stopExamHallTimerSync()
            timerLoopJob?.cancel()
            TimerCoordinator.setCsatTimerActive(false)
        }
        val rt = timerRuntimeController.state.value
        if (enabled && rt.isStopwatchActive) {
            adoptRuntimeStopwatchSnapshot(rt)
            return
        }
        _uiState.update { state ->
            state.copy(
                isStopwatchMode = enabled,
                phase = CsatTimerPhase.IDLE,
                isPaused = false,
                isFinished = false,
                isDraggingHand = false,
                clothLiftH = 0f,
                kTicks = 0f,
                kHands = 0f,
                kLabels = 0f,
                elapsedSec = 0.0,
                currentClockSec = if (enabled) 0.0 else state.activePreset.startSec.toDouble(),
                currentStepIndex = 0,
                glowBoost = 0f,
                isFullscreen = false,
                isTimetableOpen = false,
                isRunAuxVisible = false,
                stopwatchStartEpochMs = null,
                stopwatchEndEpochMs = null,
                stopwatchSplits = emptyList()
            )
        }
        if (wasActive && !cur.isStopwatchMode) {
            syncWakeLockService()
        }
    }

    fun recordStopwatchSplit() {
        val s = _uiState.value
        if (!s.isStopwatchMode) return
        if (s.phase != CsatTimerPhase.RISE && s.phase != CsatTimerPhase.HOLD) return
        timerRuntimeController.recordStopwatchLap()
        val rtSplits = timerRuntimeController.state.value.stopwatchSplits
        if (rtSplits.isNotEmpty()) {
            _uiState.update { cur ->
                cur.copy(
                    stopwatchSplits = rtSplits.map { sp ->
                        CsatStopwatchSplit(
                            index = sp.index,
                            splitElapsedSec = sp.splitElapsedMs / 1000.0,
                            totalElapsedSec = sp.totalElapsedMs / 1000.0,
                            recordedEpochMs = sp.recordedEpochMs
                        )
                    }
                )
            }
            return
        }
        val totalElapsed = s.elapsedSec.coerceAtLeast(0.0)
        val prevTotal = s.stopwatchSplits.lastOrNull()?.totalElapsedSec ?: 0.0
        val splitDelta = (totalElapsed - prevTotal).coerceAtLeast(0.0)
        val entry = CsatStopwatchSplit(
            index = s.stopwatchSplits.size + 1,
            splitElapsedSec = splitDelta,
            totalElapsedSec = totalElapsed,
            recordedEpochMs = System.currentTimeMillis()
        )
        _uiState.update { cur ->
            cur.copy(stopwatchSplits = cur.stopwatchSplits + entry)
        }
    }

    private fun reloadPersistedSettings() {
        val reloaded = loadInitialState(loadBookmarksAndSchedule = true)
        audioController.setBellVolume(reloaded.bellVolume)
        audioController.setEnglishVolume(reloaded.englishVolume)
        examHallAudioEngine.setVolume(reloaded.examHallSettings.volume)
        examHallAudioEngine.setMySeat(
            reloaded.examHallSettings.mySeatCol,
            reloaded.examHallSettings.mySeatRow
        )
        _uiState.update { cur ->
            val isRunning = cur.phase == CsatTimerPhase.RISE || cur.phase == CsatTimerPhase.HOLD
            cur.copy(
                customConfig = reloaded.customConfig,
                activePreset = if (isRunning) cur.activePreset else reloaded.activePreset,
                currentClockSec = if (!isRunning && !cur.isStopwatchMode) reloaded.activePreset.startSec.toDouble() else cur.currentClockSec,
                themePref = reloaded.themePref,
                keepScreenOn = reloaded.keepScreenOn,
                mainBellBlurAnim = reloaded.mainBellBlurAnim,
                prepBellBlurAnim = reloaded.prepBellBlurAnim,
                bellVolume = reloaded.bellVolume,
                englishVolume = reloaded.englishVolume,
                scheduledStartHm = reloaded.scheduledStartHm,
                scheduledStartActive = reloaded.scheduledStartActive,
                timetableMode = reloaded.timetableMode,
                timetableOptionsCollapsed = reloaded.timetableOptionsCollapsed,
                builderDraft = if (cur.isBuilderOpen) cur.builderDraft else reloaded.customConfig,
                bookmarks = reloaded.bookmarks,
                bookmarkFolders = reloaded.bookmarkFolders,
                examHallSettings = reloaded.examHallSettings,
                examHallSchedule = CsatExamHallSimulation.buildMainSchedule(
                    cur.examHallRuntime.subjectKey,
                    reloaded.examHallSettings
                )
            )
        }
        if (_uiState.value.scheduledStartActive) {
            if (scheduleWatcherJob?.isActive != true) {
                startScheduleWatcher()
            }
        } else {
            scheduleWatcherJob?.cancel()
            scheduleWatcherJob = null
        }
    }

    /**
     * 설정 전용 화면에서 생성된 ViewModel이 백그라운드 타종 트리거를 가로채지 않도록
     * 실행 가능 여부를 명시적으로 설정합니다.
     */
    fun setExecutionCapable(capable: Boolean) {
        TimerCoordinator.setViewModelExecutionCapable(ownerToken, capable)
    }

    private fun handleCoordinatorCommand(action: String) {
        val s = _uiState.value
        when (action.uppercase()) {
            "TOGGLE_PAUSE" -> togglePauseResume()
            "PAUSE" -> if (!s.isPaused && (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD)) {
                togglePauseResume()
            }
            "RESUME" -> if (s.isPaused && (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD)) {
                togglePauseResume()
            }
            "CANCEL", "RESET", "STOP" -> cancelTimer()
        }
    }

    fun syncCustomSounds(sounds: List<CustomSound>) {
        audioController.updateCustomSounds(sounds)
    }

    private fun parseBookmarksAndFolders(): Pair<List<CsatBookmark>, List<CsatBookmarkFolder>> {
        val rawBookmarks = prefs.getString("bookmarks", null)
        val validatedBookmarks: List<CsatBookmark> = if (!rawBookmarks.isNullOrBlank() && rawBookmarks != "[]") {
            val parsedBookmarks = runCatching {
                val type = object : TypeToken<List<CsatBookmark>>() {}.type
                gson.fromJson<List<CsatBookmark>>(rawBookmarks, type) ?: emptyList()
            }.getOrDefault(emptyList())
            parsedBookmarks.map { bm ->
                bm.copy(config = CsatSequenceEngine.validateConfig(bm.config))
            }
        } else {
            emptyList()
        }

        val rawFolders = prefs.getString("bookmarkFolders", null)
        val folders: List<CsatBookmarkFolder> = if (!rawFolders.isNullOrBlank() && rawFolders != "[]") {
            runCatching {
                val type = object : TypeToken<List<CsatBookmarkFolder>>() {}.type
                gson.fromJson<List<CsatBookmarkFolder>>(rawFolders, type) ?: emptyList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return validatedBookmarks to folders
    }

    private fun ensureBookmarksLoaded() {
        if (bookmarksLoaded) return
        synchronized(bookmarksLoadLock) {
            if (bookmarksLoaded) return
            val (loadedBookmarks, loadedFolders) = parseBookmarksAndFolders()
            bookmarksLoaded = true
            _uiState.update { it.copy(bookmarks = loadedBookmarks, bookmarkFolders = loadedFolders) }
        }
    }

    fun warmUpAfterFirstFrame() {
        if (!warmUpStarted.compareAndSet(false, true)) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            if (!bookmarksLoaded) {
                val (loadedBookmarks, loadedFolders) = parseBookmarksAndFolders()
                synchronized(bookmarksLoadLock) {
                    if (!bookmarksLoaded) {
                        bookmarksLoaded = true
                        _uiState.update {
                            it.copy(bookmarks = loadedBookmarks, bookmarkFolders = loadedFolders)
                        }
                    }
                }
            }
            val cur = _uiState.value
            if (cur.examHallSettings.enabled) {
                examHallAudioEngine.unlockAudioAsync()
            }
            if (cur.examHallSchedule.subjectKey.isEmpty()) {
                val subjKey = cur.examHallRuntime.subjectKey.ifEmpty { "kor" }
                val sched = CsatExamHallSimulation.buildMainSchedule(subjKey, cur.examHallSettings)
                _uiState.update { state ->
                    if (state.examHallSchedule.subjectKey.isEmpty() && state.examHallRuntime.subjectKey == subjKey) {
                        state.copy(examHallSchedule = sched)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun loadInitialState(loadBookmarksAndSchedule: Boolean = true): CsatTimerUiState {
        val savedSchema = prefs.getInt("bellSchemaVersion", 1)
        val rawCfg = prefs.getString("customConfig", null)
        val parsedCfg = runCatching {
            if (rawCfg != null) gson.fromJson(rawCfg, CsatSequenceConfig::class.java) else null
        }.getOrNull()

        val validCfg: CsatSequenceConfig
        val bookmarks: List<CsatBookmark>
        val folders: List<CsatBookmarkFolder>
        if (savedSchema < BELL_SCHEMA_VERSION) {
            val rawBookmarks = prefs.getString("bookmarks", null)
            val parsedBookmarks: List<CsatBookmark> = runCatching {
                if (rawBookmarks != null) {
                    val type = object : TypeToken<List<CsatBookmark>>() {}.type
                    gson.fromJson<List<CsatBookmark>>(rawBookmarks, type) ?: emptyList()
                } else emptyList()
            }.getOrDefault(emptyList())
            validCfg = CsatSequenceEngine.migrateLegacyV2Config(parsedCfg)
            bookmarks = parsedBookmarks.map { bm ->
                bm.copy(config = CsatSequenceEngine.migrateLegacyV2Config(bm.config))
            }
            val rawFolders = prefs.getString("bookmarkFolders", null)
            folders = runCatching {
                if (rawFolders != null) {
                    val type = object : TypeToken<List<CsatBookmarkFolder>>() {}.type
                    gson.fromJson<List<CsatBookmarkFolder>>(rawFolders, type) ?: emptyList()
                } else emptyList()
            }.getOrDefault(emptyList())
            bookmarksLoaded = true
            prefs.edit()
                .putInt("bellSchemaVersion", BELL_SCHEMA_VERSION)
                .putString("customConfig", gson.toJson(validCfg))
                .putString("bookmarks", gson.toJson(bookmarks))
                .apply()
        } else {
            validCfg = CsatSequenceEngine.validateConfig(parsedCfg)
            if (loadBookmarksAndSchedule) {
                val (loadedBookmarks, loadedFolders) = parseBookmarksAndFolders()
                bookmarks = loadedBookmarks
                folders = loadedFolders
                bookmarksLoaded = true
            } else {
                bookmarks = emptyList()
                folders = emptyList()
            }
        }

        val rawExamHall = prefs.getString("examHallSettings", null)
        val parsedBaseExamHall = runCatching {
            if (rawExamHall != null) gson.fromJson(rawExamHall, CsatExamHallSettings::class.java) else null
        }.getOrNull()?.normalized() ?: CsatExamHallSettings()
        val parsedExamHall = if (prefs.contains(KEY_EXAM_HALL_ENABLED)) {
            parsedBaseExamHall.copy(enabled = prefs.getBoolean(KEY_EXAM_HALL_ENABLED, parsedBaseExamHall.enabled))
        } else {
            parsedBaseExamHall
        }

        val preset = CsatSequenceEngine.buildCustomSequencePreset(validCfg)
        val initSubjKey = CsatExamHallSimulation.resolveSubjectKey(preset.steps.firstOrNull(), preset)
        val initSchedule = if (loadBookmarksAndSchedule) {
            CsatExamHallSimulation.buildMainSchedule(initSubjKey, parsedExamHall)
        } else {
            CsatExamHallSchedule.EMPTY
        }
        return CsatTimerUiState(
            customConfig = validCfg,
            activePreset = preset,
            currentClockSec = preset.startSec.toDouble(),
            themePref = CsatThemePref.fromKey(prefs.getString("themePref", "auto")),
            keepScreenOn = prefs.getBoolean("keepScreenOn", true),
            mainBellBlurAnim = prefs.getBoolean("mainBellBlurAnim", true),
            prepBellBlurAnim = prefs.getBoolean("prepBellBlurAnim", true),
            bellVolume = prefs.getFloat("bellVolume", 1.0f).coerceIn(0f, 1f),
            englishVolume = prefs.getFloat("englishVolume", 1.0f).coerceIn(0f, 1f),
            scheduledStartHm = prefs.getString("scheduledStartHm", "08:05") ?: "08:05",
            scheduledStartActive = prefs.getBoolean("scheduledStartActive", false),
            timetableMode = CsatTimetableMode.fromKey(prefs.getString("timetableMode", "all")),
            timetableOptionsCollapsed = prefs.getBoolean("timetableOptCollapsed", false),
            builderDraft = validCfg,
            bookmarks = bookmarks,
            bookmarkFolders = folders,
            examHallSettings = parsedExamHall,
            examHallRuntime = CsatExamHallRuntimeState(subjectKey = initSubjKey),
            examHallSchedule = initSchedule
        )
    }

    private fun persistSettings() {
        val s = _uiState.value
        isSelfPersisting = true
        try {
            val editor = prefs.edit()
                .putInt("bellSchemaVersion", BELL_SCHEMA_VERSION)
                .putString("customConfig", gson.toJson(s.customConfig))
                .putString("themePref", s.themePref.key)
                .putBoolean("keepScreenOn", s.keepScreenOn)
                .putBoolean("mainBellBlurAnim", s.mainBellBlurAnim)
                .putBoolean("prepBellBlurAnim", s.prepBellBlurAnim)
                .putFloat("bellVolume", s.bellVolume)
                .putFloat("englishVolume", s.englishVolume)
                .putString("scheduledStartHm", s.scheduledStartHm)
                .putBoolean("scheduledStartActive", s.scheduledStartActive)
                .putString("timetableMode", s.timetableMode.key)
                .putBoolean("timetableOptCollapsed", s.timetableOptionsCollapsed)
                .putString("examHallSettings", gson.toJson(s.examHallSettings))
                .putBoolean(KEY_EXAM_HALL_ENABLED, s.examHallSettings.enabled)
            if (bookmarksLoaded) {
                editor
                    .putString("bookmarks", gson.toJson(s.bookmarks))
                    .putString("bookmarkFolders", gson.toJson(s.bookmarkFolders))
            }
            editor.apply()
        } finally {
            isSelfPersisting = false
        }
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    // ---------- Timer Control ----------

    fun startTimer(fromElapsedSec: Double? = null, fromStepIndex: Int? = null) {
        val s = _uiState.value
        if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) return

        TimerCoordinator.claimSessionOwner(ownerToken)

        if (s.isStopwatchMode) {
            audioController.stopPreview()
            audioController.stopBell()
            audioController.stopEnglish()

            val now = SystemClock.uptimeMillis()
            val startEpochMs = System.currentTimeMillis()
            phaseStartMs = now
            lastTickMs = now
            liveSessionId = startEpochMs
            lastSyncedStepIndex = -1
            lastSyncedFinished = false
            lastWakeLockNotifSec = -1L

            if (s.examHallRuntime.standaloneRunning) {
                stopExamHallStandalone()
            }
            syncActiveIdentity = ""
            syncLastElapsedSec = -999.0

            timerRuntimeController.launchStartStopwatch()

            val enteredFullscreen = !s.isFullscreen
            _uiState.update {
                it.copy(
                    phase = CsatTimerPhase.RISE,
                    isPaused = false,
                    isFinished = false,
                    isDraggingHand = false,
                    elapsedSec = 0.0,
                    currentClockSec = 0.0,
                    clothLiftH = 0f,
                    kTicks = 0f,
                    kHands = 0f,
                    kLabels = 0f,
                    glowBoost = 0f,
                    isFullscreen = true,
                    isMenuOpen = false,
                    activeMenuCategory = null,
                    isPlaybackSettingsOpen = false,
                    stopwatchStartEpochMs = startEpochMs,
                    stopwatchEndEpochMs = null,
                    stopwatchSplits = emptyList()
                )
            }
            if (_uiState.value.examHallSettings.enabled) {
                examHallAudioEngine.unlockAudioAsync()
            }
            syncExamHallWithRunningTimer()
            syncWakeLockService()
            if (enteredFullscreen) {
                showToast(stopwatchFullscreenExitToast())
            }
            startFrameLoop()
            return
        }

        val preset = s.activePreset
        val resolvedStepIdx = when {
            fromStepIndex != null && fromStepIndex in preset.steps.indices -> fromStepIndex
            fromElapsedSec == null && s.startFromRowIndex != null && s.startFromRowIndex in preset.steps.indices -> s.startFromRowIndex
            else -> null
        }
        val startOffset = when {
            fromElapsedSec != null -> fromElapsedSec.coerceIn(0.0, preset.totalSec.toDouble())
            resolvedStepIdx != null -> preset.steps[resolvedStepIdx].offsetSec
            else -> 0.0
        }
        val initialStepIdx = resolvedStepIdx ?: findActiveStepIndex(preset, startOffset)

        audioController.stopPreview()
        audioController.stopBell()
        val initialStep = preset.steps.getOrNull(initialStepIdx)
        if (initialStep == null || initialStep.period != "3교시" || initialStep.stageType in setOf("entry", "prelim", "prep", "end")) {
            audioController.stopEnglish()
        }

        firedStepIndices.clear()
        lastFiredStepIndex = -1
        lastBellFiredAtMs = -1L
        lastBellPeakBoost = 0f

        CsatSequenceEngine.markPriorStepsFired(
            preset = preset,
            targetElapsedSec = startOffset,
            targetStepIndex = initialStepIdx,
            includeTargetStep = false,
            firedStepIndices = firedStepIndices
        )

        val now = SystemClock.uptimeMillis()
        phaseStartMs = now
        lastTickMs = now
        liveSessionId = System.currentTimeMillis()
        lastSyncedStepIndex = -1
        lastSyncedFinished = false
        lastWakeLockNotifSec = -1L

        if (s.examHallRuntime.standaloneRunning) {
            stopExamHallStandalone()
        }
        syncActiveIdentity = ""
        syncLastElapsedSec = -999.0

        val enteredFullscreen = !s.isFullscreen
        val startSubjKey = CsatExamHallSimulation.resolveSubjectKey(initialStep, preset)
        _uiState.update {
            val nextSched = if (it.examHallSchedule.subjectKey != startSubjKey) {
                CsatExamHallSimulation.buildMainSchedule(startSubjKey, it.examHallSettings)
            } else {
                it.examHallSchedule
            }
            it.copy(
                phase = CsatTimerPhase.RISE,
                isPaused = false,
                isFinished = false,
                isDraggingHand = false,
                elapsedSec = startOffset,
                currentClockSec = preset.startSec + startOffset,
                currentStepIndex = initialStepIdx,
                clothLiftH = 0f,
                kTicks = 0f,
                kHands = 0f,
                kLabels = 0f,
                glowBoost = 0f,
                isFullscreen = true,
                isMenuOpen = false,
                activeMenuCategory = null,
                isPlaybackSettingsOpen = false,
                scheduledStartActive = false,
                examHallRuntime = it.examHallRuntime.copy(subjectKey = startSubjKey),
                examHallSchedule = nextSched
            )
        }
        persistSettings()
        if (_uiState.value.examHallSettings.enabled) {
            examHallAudioEngine.unlockAudioAsync()
        }
        // Trigger the selected starting stage's bell/cue immediately upon starting
        checkAndFireCues(preset, startOffset, now, preferredStepIndex = initialStepIdx)
        syncExamHallWithRunningTimer()
        syncWakeLockService()
        if (enteredFullscreen) {
            showToast(fullscreenExitToast())
        }
        revealRunAuxBriefly()
        startFrameLoop()
    }

    fun togglePauseResume() {
        val s = _uiState.value
        if (s.phase != CsatTimerPhase.HOLD && s.phase != CsatTimerPhase.RISE) return
        if (s.isFinished && !s.isStopwatchMode) {
            cancelTimer()
            return
        }
        val nextPaused = !s.isPaused
        if (nextPaused) {
            audioController.pauseAllRunningAudio()
            examHallAudioEngine.cancelScheduledDiscrete()
            examHallAudioEngine.setAmbientPlaying(false)
        } else {
            lastTickMs = SystemClock.uptimeMillis()
            audioController.resumeAllRunningAudio()
        }
        val nextEndEpochMs = if (s.isStopwatchMode) {
            if (nextPaused) {
                timerRuntimeController.launchPauseStopwatch()
                System.currentTimeMillis()
            } else {
                timerRuntimeController.launchResumeStopwatch()
                null
            }
        } else {
            s.stopwatchEndEpochMs
        }
        // Pause/Resume keeps current fullscreen state unchanged
        _uiState.update {
            it.copy(
                isPaused = nextPaused,
                stopwatchEndEpochMs = nextEndEpochMs
            )
        }
        syncExamHallWithRunningTimer()
        syncWakeLockService(asUpdateOnly = true)
    }

    fun cancelTimer() {
        mockExamTracker.clear()
        val s = _uiState.value
        if (s.isStopwatchMode) {
            timerRuntimeController.launchCancelStopwatch()
        }
        if (s.phase == CsatTimerPhase.IDLE || s.phase == CsatTimerPhase.DROP) {
            if (s.isFullscreen) {
                _uiState.update { it.copy(isFullscreen = false) }
            }
            stopExamHallTimerSync()
            TimerCoordinator.setCsatTimerActive(false)
            syncWakeLockService()
            return
        }
        audioController.stopBell()
        audioController.stopEnglish()
        stopExamHallTimerSync()
        runAuxHideJob?.cancel()
        phaseStartMs = SystemClock.uptimeMillis()
        _uiState.update {
            it.copy(
                phase = CsatTimerPhase.DROP,
                isPaused = false,
                isFinished = false,
                isDraggingHand = false,
                isRunAuxVisible = false,
                isFullscreen = false,
                glowBoost = 0f,
                stopwatchSplits = if (it.isStopwatchMode) emptyList() else it.stopwatchSplits
            )
        }
        TimerCoordinator.setCsatTimerActive(false)
        syncWakeLockService()
        TimerCoordinator.updateSnapshot(
            false,
            false,
            0L,
            0L,
            if (s.isStopwatchMode) tr("스톱워치", "Stopwatch") else tr("수능 타종 타이머", "CSAT Bell Timer")
        )
    }

    fun startFromSequenceRowIndex(rowIndex: Int) {
        val s = _uiState.value
        val plan = CsatSequenceEngine.resolveSequenceRowStartPlan(s.customConfig, rowIndex) ?: return
        val isRunning = s.phase == CsatTimerPhase.HOLD || s.phase == CsatTimerPhase.RISE
        refreshExamHallSubjectForPreset(plan.preset, plan.stepIndex)
        _uiState.update {
            it.copy(
                activePreset = plan.preset,
                startFromRowIndex = plan.startFromRowIndex,
                isTemporaryStartPoint = plan.isTemporaryStartPoint
            )
        }
        if (isRunning) {
            seekToElapsed(plan.elapsedSec, triggerCueAtTarget = true, targetStepIndex = plan.stepIndex)
        } else {
            startTimer(fromElapsedSec = plan.elapsedSec, fromStepIndex = plan.stepIndex)
        }
    }

    fun startFromTimetableNodeId(nodeId: String) {
        val s = _uiState.value
        val wasFullscreen = s.isFullscreen
        val isRunning = s.phase == CsatTimerPhase.HOLD || s.phase == CsatTimerPhase.RISE
        val node = CsatEmbeddedData.CUE_NODE_BY_ID[nodeId] ?: return
        val plan = CsatSequenceEngine.resolveTimetableStartPlan(s.customConfig, nodeId) ?: return

        refreshExamHallSubjectForPreset(plan.preset, plan.stepIndex)
        _uiState.update {
            it.copy(
                activePreset = plan.preset,
                startFromRowIndex = plan.startFromRowIndex,
                isTemporaryStartPoint = plan.isTemporaryStartPoint
            )
        }
        if (isRunning) {
            seekToElapsed(plan.elapsedSec, triggerCueAtTarget = true, targetStepIndex = plan.stepIndex)
        } else {
            startTimer(fromElapsedSec = plan.elapsedSec, fromStepIndex = plan.stepIndex)
        }
        if (wasFullscreen) {
            val localizedTitle = AppLocale.localizeCsatText(node.title, isKorean())
            val msg = if (plan.isTemporaryStartPoint) {
                tr("선택한 단계(${node.title})부터 임시 시작으로 전환합니다.", "Switching to temporary start from $localizedTitle.")
            } else {
                tr("선택한 단계(${node.title})부터 시작합니다.", "Starting from $localizedTitle.")
            }
            showToast(msg)
        }
    }

    fun startFromTimetableBellCode(bellCode: String) {
        val nodeId = CsatEmbeddedData.CUE_NODES.firstOrNull { it.bellCode == bellCode }?.id ?: return
        startFromTimetableNodeId(nodeId)
    }

    fun resetTemporaryStartPoint() {
        val restored = CsatSequenceEngine.validateConfig(_uiState.value.customConfig)
        val preset = CsatSequenceEngine.buildCustomSequencePreset(restored)
        _uiState.update {
            it.copy(
                customConfig = restored,
                activePreset = preset,
                currentClockSec = if (it.phase == CsatTimerPhase.IDLE) preset.startSec.toDouble() else it.currentClockSec,
                startFromRowIndex = null,
                isTemporaryStartPoint = false
            )
        }
        refreshExamHallSubjectForPreset(preset, 0)
        showToast(tr("내 선택 구성의 처음 단계로 복귀했습니다.", "Returned to the first step of your sequence."))
    }

    fun jumpToStepDelta(delta: Int) {
        val s = _uiState.value
        if (s.phase != CsatTimerPhase.HOLD && s.phase != CsatTimerPhase.RISE) return
        val steps = s.activePreset.steps
        if (steps.isEmpty()) return
        val targetIdx = (s.currentStepIndex + delta).coerceIn(0, steps.lastIndex)
        seekToElapsed(steps[targetIdx].offsetSec, triggerCueAtTarget = true, targetStepIndex = targetIdx)
        revealRunAuxBriefly()
    }

    fun replayLastBell() {
        val s = _uiState.value
        val steps = s.activePreset.steps
        val idx = when {
            lastFiredStepIndex in steps.indices -> lastFiredStepIndex
            s.currentStepIndex in steps.indices -> s.currentStepIndex
            else -> return
        }
        val step = steps[idx]
        if (step.isListening) {
            if (!audioController.playEnglishListening()) {
                showToast(tr("영어 듣기 음원이 선택되지 않았습니다.", "No English listening audio selected."))
            } else {
                showToast(tr("영어 듣기 음원을 다시 재생합니다.", "Replaying English listening audio."))
            }
        } else if (step.bellCode != null) {
            audioController.playBell(step.bellCode)
            showToast(tr("다시 재생: ${step.name}", "Replaying: ${AppLocale.localizeCsatText(step.name, isKorean())}"))
        }
        revealRunAuxBriefly()
    }

    fun onStageTapped() {
        val s = _uiState.value
        if (s.isMenuOpen) closeMenu()
        if (s.isPlaybackSettingsOpen) closePlaybackSettings()
        val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
        if (isRunning && !s.isStopwatchMode) {
            revealRunAuxBriefly()
        }
    }

    fun revealRunAuxBriefly() {
        runAuxHideJob?.cancel()
        _uiState.update { it.copy(isRunAuxVisible = true) }
        runAuxHideJob = viewModelScope.launch {
            delay(3000L)
            _uiState.update { it.copy(isRunAuxVisible = false) }
        }
    }

    // ---------- Interactive Clock Hand Drag Scrubbing ----------

    fun onHandDragStart() {
        val s = _uiState.value
        if (s.phase != CsatTimerPhase.HOLD || s.isFinished) return
        audioController.pauseAllRunningAudio()
        examHallAudioEngine.cancelScheduledDiscrete()
        examHallAudioEngine.setAmbientPlaying(false)
        _uiState.update { it.copy(isDraggingHand = true) }
    }

    fun onHandDragDeltaSeconds(deltaSec: Double) {
        val s = _uiState.value
        if (!s.isDraggingHand) return
        val total = s.activePreset.totalSec.toDouble()
        val nextElapsed = (s.elapsedSec + deltaSec).coerceIn(0.0, total)
        val stepIdx = findActiveStepIndex(s.activePreset, nextElapsed)
        _uiState.update {
            it.copy(
                elapsedSec = nextElapsed,
                currentClockSec = s.activePreset.startSec + nextElapsed,
                currentStepIndex = stepIdx
            )
        }
    }

    fun onHandDragEnd() {
        val s = _uiState.value
        if (!s.isDraggingHand) return
        seekToElapsed(s.elapsedSec, triggerCueAtTarget = false)
        lastTickMs = SystemClock.uptimeMillis()
        _uiState.update { it.copy(isDraggingHand = false) }
        if (!s.isPaused) {
            audioController.resumeAllRunningAudio()
        }
        syncExamHallWithRunningTimer()
    }

    private fun seekToElapsed(
        targetElapsed: Double,
        triggerCueAtTarget: Boolean,
        targetStepIndex: Int? = null
    ) {
        val s = _uiState.value
        val preset = s.activePreset
        val clamped = targetElapsed.coerceIn(0.0, preset.totalSec.toDouble())
        val stepIdx = targetStepIndex?.coerceIn(0, (preset.steps.size - 1).coerceAtLeast(0))
            ?: findActiveStepIndex(preset, clamped)
        val targetStep = preset.steps.getOrNull(stepIdx)

        audioController.stopBell()
        if (targetStep == null || targetStep.period != "3교시" || targetStep.stageType in setOf("entry", "prelim", "prep", "end")) {
            audioController.stopEnglish()
        }

        CsatSequenceEngine.markPriorStepsFired(
            preset = preset,
            targetElapsedSec = clamped,
            targetStepIndex = stepIdx,
            includeTargetStep = !triggerCueAtTarget,
            firedStepIndices = firedStepIndices
        )
        val isAtEnd = preset.totalSec > 0 && clamped >= preset.totalSec.toDouble() - 0.01 &&
            (targetStepIndex == null || preset.steps.getOrNull(stepIdx)?.durSec == 0.0)
        lastTickMs = SystemClock.uptimeMillis()
        syncLastElapsedSec = -999.0
        _uiState.update {
            it.copy(
                elapsedSec = clamped,
                currentClockSec = preset.startSec + clamped,
                currentStepIndex = stepIdx,
                isFinished = isAtEnd
            )
        }
        if (triggerCueAtTarget) {
            checkAndFireCues(preset, clamped, SystemClock.uptimeMillis(), preferredStepIndex = stepIdx)
        }
        syncExamHallWithRunningTimer()
        syncWakeLockService(asUpdateOnly = true)
    }

    // ---------- Adaptive Frame Loop (Foreground ~60fps / Background & Paused Power-Save) ----------

    private fun startFrameLoop() {
        timerLoopJob?.cancel()
        timerLoopJob = viewModelScope.launch {
            while (isActive) {
                val now = SystemClock.uptimeMillis()
                val s = _uiState.value
                val uiActive = com.example.alarm.AppStateManager.isUiRenderingActive()

                when (s.phase) {
                    CsatTimerPhase.IDLE -> {
                        break
                    }

                    CsatTimerPhase.RISE -> {
                        val dtPhase = (now - phaseStartMs).coerceAtLeast(0L)
                        // 백그라운드/화면꺼짐 상태에서는 보이지 않는 60fps 상승 애니메이션을 즉시 건너뛰고 HOLD로 진입
                        val doneAll = !uiActive || dtPhase >= max(RISE_MS, APPEAR_T0_MS + STAGE_IN_MS * 3)
                        if (doneAll) {
                            lastTickMs = now
                            _uiState.update {
                                it.copy(
                                    phase = CsatTimerPhase.HOLD,
                                    clothLiftH = 1f,
                                    kTicks = 1f,
                                    kHands = 1f,
                                    kLabels = 1f
                                )
                            }
                            if (!s.isStopwatchMode) {
                                checkAndFireCues(s.activePreset, s.elapsedSec, now)
                            }
                        } else {
                            val riseFrac = (dtPhase.toDouble() / RISE_MS).coerceIn(0.0, 1.0)
                            val h = (0.5 - 0.5 * kotlin.math.cos(PI * riseFrac)).toFloat()
                            val kT = stageRamp(dtPhase, APPEAR_T0_MS, STAGE_IN_MS)
                            val kH = stageRamp(dtPhase, APPEAR_T0_MS + STAGE_IN_MS, STAGE_IN_MS)
                            val kX = stageRamp(dtPhase, APPEAR_T0_MS + STAGE_IN_MS * 2, STAGE_IN_MS)
                            _uiState.update {
                                it.copy(
                                    clothLiftH = h,
                                    kTicks = kT,
                                    kHands = kH,
                                    kLabels = kX
                                )
                            }
                        }
                        syncExamHallWithRunningTimer()
                        delay(if (uiActive) activeFrameDelayMs() else 250L)
                    }

                    CsatTimerPhase.HOLD -> {
                        // 일시정지 또는 완료 대기 중에는 불필요한 60fps StateFlow 방출 및 연산을 전면 중단하여 CPU 0% 유지
                        if ((s.isPaused || s.isFinished) && !s.isDraggingHand) {
                            lastTickMs = now
                            delay(if (uiActive) 200L else 600L)
                            continue
                        }

                        val dtSec = ((now - lastTickMs).coerceAtLeast(0L)) / 1000.0
                        lastTickMs = now

                        if (s.isStopwatchMode) {
                            val rt = timerRuntimeController.state.value
                            val elapsed = if (rt.isStopwatchActive) {
                                computeRuntimeStopwatchElapsedSec(rt)
                            } else {
                                var fallback = s.elapsedSec
                                if (!s.isPaused) fallback += dtSec
                                fallback
                            }
                            val elapsedWholeSec = elapsed.toLong()
                            val wholeSecChanged = elapsedWholeSec != lastSnapshotWholeSec

                            if (uiActive || wholeSecChanged) {
                                if (wholeSecChanged) {
                                    lastSnapshotWholeSec = elapsedWholeSec
                                }
                                TimerCoordinator.updateSnapshot(
                                    isRunning = !s.isPaused,
                                    isPaused = s.isPaused,
                                    totalSeconds = elapsedWholeSec,
                                    remainingSeconds = elapsedWholeSec,
                                    label = tr("스톱워치", "Stopwatch")
                                )
                                _uiState.update {
                                    it.copy(
                                        elapsedSec = elapsed,
                                        currentClockSec = elapsed,
                                        isFinished = false,
                                        glowBoost = 0f
                                    )
                                }
                            }
                            syncExamHallWithRunningTimer()
                            val shouldSyncStopwatchLive = !s.isPaused && (
                                lastWakeLockNotifSec < 0L ||
                                    abs(elapsedWholeSec - lastWakeLockNotifSec) >= CsatLiveUpdateBuilder.MIN_PERIODIC_SYNC_SEC
                                )
                            if (shouldSyncStopwatchLive) {
                                lastWakeLockNotifSec = elapsedWholeSec
                                syncWakeLockService(asUpdateOnly = true)
                            }
                            if (uiActive) {
                                delay(activeFrameDelayMs())
                            } else {
                                // 백그라운드/화면꺼짐 스톱워치: 다음 정수 초 경계까지만 슬립하여 CPU 웨이크업 98% 절감
                                val fracMs = ((elapsed - elapsedWholeSec) * 1000.0).toLong().coerceIn(0L, 950L)
                                delay((1000L - fracMs).coerceIn(200L, 1000L))
                            }
                        } else {
                            var elapsed = s.elapsedSec
                            var finished = s.isFinished

                            if (!s.isPaused && !s.isDraggingHand && !finished) {
                                val dtMs = (dtSec * 1000.0).toLong().coerceAtLeast(0L)
                                elapsed += dtSec
                                if (elapsed >= s.activePreset.totalSec.toDouble()) {
                                    elapsed = s.activePreset.totalSec.toDouble()
                                    finished = true
                                }
                                val tickStepIdx = findActiveStepIndex(s.activePreset, elapsed)
                                val tickNodeId = s.activePreset.steps.getOrNull(tickStepIdx)?.nodeId
                                mockExamTracker.onActiveTick(
                                    deltaMs = dtMs,
                                    currentNodeId = tickNodeId,
                                    currentClockSec = s.activePreset.startSec + elapsed
                                )
                                if (checkAndFireCues(s.activePreset, elapsed, now)) {
                                    continue
                                }
                                if (finished && completeMockExamSessionIfActive()) {
                                    continue
                                }
                            }

                            val stepIdx = findActiveStepIndex(s.activePreset, elapsed)
                            val currentStep = s.activePreset.steps.getOrNull(stepIdx)
                            val nextStep = s.activePreset.steps.getOrNull(stepIdx + 1)
                            val remToNext = if (nextStep != null) {
                                max(0.0, nextStep.offsetSec - elapsed)
                            } else {
                                max(0.0, s.activePreset.totalSec.toDouble() - elapsed)
                            }

                            // 백그라운드/화면꺼짐 상태에서는 시각적 글로우 연산(computePreBellBoost)을 생략
                            val combinedBoost = if (!uiActive) {
                                0f
                            } else {
                                val rawBoost = if (!finished && currentStep != null) {
                                    CsatSequenceEngine.computePreBellBoost(
                                        remToNextSec = remToNext,
                                        currentStageType = currentStep.stageType,
                                        mainBellBlurAnim = s.mainBellBlurAnim,
                                        prepBellBlurAnim = s.prepBellBlurAnim
                                    )
                                } else 0f
                                val releaseBoost = if (lastBellFiredAtMs > 0L) {
                                    CsatSequenceEngine.computePreBellRelease(now - lastBellFiredAtMs, lastBellPeakBoost)
                                } else 0f
                                if (now - lastBellFiredAtMs in 0..3400 && lastBellFiredAtMs > 0L) {
                                    releaseBoost
                                } else {
                                    rawBoost
                                }
                            }

                            val remTotal = max(0L, (s.activePreset.totalSec - elapsed).toLong())
                            val stepChanged = stepIdx != lastSyncedStepIndex
                            val finishedChanged = finished != lastSyncedFinished
                            val snapshotSecChanged = !s.isPaused && remTotal != lastSnapshotWholeSec
                            val shouldUpdateSnapshot = stepChanged || finishedChanged || snapshotSecChanged

                            // 백그라운드/화면꺼짐 상태에서는 매 16ms마다 StateFlow를 방출하지 않고 초/단계 변화 시에만 갱신
                            if (uiActive || shouldUpdateSnapshot) {
                                if (snapshotSecChanged || stepChanged || finishedChanged) {
                                    lastSnapshotWholeSec = remTotal
                                }
                                TimerCoordinator.updateSnapshot(
                                    isRunning = !s.isPaused && !finished,
                                    isPaused = s.isPaused,
                                    totalSeconds = s.activePreset.totalSec.toLong(),
                                    remainingSeconds = remTotal,
                                    label = AppLocale.localizeCsatText(currentStep?.subject ?: s.activePreset.subject, isKorean())
                                )
                                _uiState.update {
                                    it.copy(
                                        elapsedSec = elapsed,
                                        currentClockSec = s.activePreset.startSec + elapsed,
                                        currentStepIndex = stepIdx,
                                        isFinished = finished,
                                        glowBoost = combinedBoost
                                    )
                                }
                            } else {
                                // 백그라운드 서브초 진행분은 내부 경과값만 가볍게 유지 (원자적 update로 동시 UI 상태 덮어쓰기 방지)
                                _uiState.update {
                                    it.copy(
                                        elapsedSec = elapsed,
                                        currentClockSec = it.activePreset.startSec + elapsed
                                    )
                                }
                            }

                            syncExamHallWithRunningTimer()
                            // Android 16 Live Update 스팸 방지: 초 단위 카운트다운은 OS Chronometer에 위임하고
                            // 단계 전환·완료 또는 15~30초 주기에서만 진행 바/상태를 동기화합니다.
                            val activeWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
                                steps = s.activePreset.steps,
                                currentStepIndex = stepIdx,
                                presetStartSec = s.activePreset.startSec,
                                presetEndSec = s.activePreset.endSec
                            )
                            val activeWindowDurSec = max(1, (activeWindow.endClockSec - activeWindow.startClockSec).toInt())
                            val syncIntervalSec = CsatLiveUpdateBuilder.computePeriodicSyncIntervalSec(activeWindowDurSec)
                            val shouldSyncLiveNotification = stepChanged ||
                                finishedChanged ||
                                (!s.isPaused && (lastWakeLockNotifSec < 0L || abs(lastWakeLockNotifSec - remTotal) >= syncIntervalSec))
                            if (shouldSyncLiveNotification) {
                                lastWakeLockNotifSec = remTotal
                                lastSyncedStepIndex = stepIdx
                                lastSyncedFinished = finished
                                syncWakeLockService(asUpdateOnly = !(stepChanged || finishedChanged))
                            }

                            if (uiActive) {
                                delay(activeFrameDelayMs())
                            } else {
                                // 백그라운드/화면꺼짐: 다음 타종 큐 시점과 다음 초 경계 중 더 빠른 시점으로 적응형 슬립
                                val msToNextCue = (remToNext * 1000.0).toLong().coerceAtLeast(80L)
                                val elapsedWhole = elapsed.toLong()
                                val msToNextSec = (1000L - ((elapsed - elapsedWhole) * 1000.0).toLong()).coerceIn(120L, 500L)
                                delay(min(msToNextCue, msToNextSec))
                            }
                        }
                    }

                    CsatTimerPhase.DROP -> {
                        val dtPhase = (now - phaseStartMs).coerceAtLeast(0L)
                        val dropStart = STAGE_OUT_MS * 3
                        if (!uiActive || dtPhase >= dropStart + DROP_MS) {
                            stopExamHallTimerSync()
                            _uiState.update {
                                it.copy(
                                    phase = CsatTimerPhase.IDLE,
                                    clothLiftH = 0f,
                                    kTicks = 0f,
                                    kHands = 0f,
                                    kLabels = 0f,
                                    elapsedSec = 0.0,
                                    currentClockSec = if (it.isStopwatchMode) 0.0 else it.activePreset.startSec.toDouble(),
                                    currentStepIndex = 0,
                                    glowBoost = 0f,
                                    stopwatchStartEpochMs = null,
                                    stopwatchEndEpochMs = null,
                                    stopwatchSplits = emptyList()
                                )
                            }
                            if (!_uiState.value.isStopwatchMode) {
                                refreshExamHallSubjectForPreset(_uiState.value.activePreset, 0)
                            }
                            break
                        } else {
                            val kX = 1f - stageRamp(dtPhase, 0L, STAGE_OUT_MS)
                            val kH = 1f - stageRamp(dtPhase, STAGE_OUT_MS, STAGE_OUT_MS)
                            val kT = 1f - stageRamp(dtPhase, STAGE_OUT_MS * 2, STAGE_OUT_MS)
                            val h = if (dtPhase < dropStart) {
                                1f
                            } else {
                                val p = ((dtPhase - dropStart).toDouble() / DROP_MS).coerceIn(0.0, 1.0)
                                (0.5 + 0.5 * kotlin.math.cos(PI * p)).toFloat()
                            }
                            _uiState.update {
                                it.copy(
                                    clothLiftH = h,
                                    kTicks = kT,
                                    kHands = kH,
                                    kLabels = kX
                                )
                            }
                        }
                        delay(activeFrameDelayMs())
                    }
                }
            }
        }
    }

    private fun stageRamp(dtMs: Long, startMs: Long, durMs: Long): Float {
        if (dtMs <= startMs) return 0f
        if (dtMs >= startMs + durMs) return 1f
        val p = (dtMs - startMs).toFloat() / durMs.toFloat()
        return p * p * (3f - 2f * p)
    }

    private fun findActiveStepIndex(preset: CsatPreset, elapsedSec: Double): Int =
        CsatSequenceEngine.findActiveStepIndex(preset, elapsedSec)

    private fun checkAndFireCues(
        preset: CsatPreset,
        elapsedSec: Double,
        nowMs: Long,
        preferredStepIndex: Int? = null
    ): Boolean {
        val currentBoost = _uiState.value.glowBoost
        val decision = CsatSequenceEngine.evaluateDueCues(
            preset = preset,
            elapsedSec = elapsedSec,
            firedStepIndices = firedStepIndices,
            preferredStepIndex = preferredStepIndex
        ) ?: return false

        lastFiredStepIndex = decision.chosenStepIndex
        lastBellFiredAtMs = nowMs
        lastBellPeakBoost = max(currentBoost, 0.35f)

        mockExamTracker.markMainBellReachedIfMatched(decision.chosenStep.nodeId)
        if (mockExamTracker.isAreaEndBell(decision.chosenStep.nodeId) && completeMockExamSessionIfActive()) {
            return true
        }

        if (decision.shouldStopEnglish) {
            audioController.stopEnglish()
        }

        if (decision.dueListeningStep != null) {
            if (!audioController.playEnglishListening()) {
                showToast(tr("13:07 영어 듣기 시점입니다 (듣기 음원 미선택)", "13:07 English Listening cue (no audio selected)"))
            }
        }

        if (decision.bellCodeToPlay != null) {
            audioController.playBell(decision.bellCodeToPlay)
        }
        return false
    }

    private fun completeMockExamSessionIfActive(): Boolean {
        val completed = mockExamTracker.completeAndConsume() ?: return false
        val appCtx = getApplication<Application>().applicationContext
        cancelTimer()
        viewModelScope.launch {
            appContainer.studySessionController.enterMockExamResultPending(
                block = completed.block,
                date = completed.date,
                subjectIds = completed.subjectIds,
                materialIds = completed.materialIds,
                baselineSeconds = completed.baselineSeconds,
                actualDurationSeconds = completed.recordedDurationSeconds,
                startedAtEpochMs = completed.startedAtEpochMs
            )
            TimerWakeLockService.syncStudySessionLiveState(appCtx, appContainer.studySessionController.state.value)
            val intent = com.example.ui.EntryIntents.intent(
                appCtx,
                com.example.ui.FeatureEntry.STUDY_RECORD
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            runCatching { appCtx.startActivity(intent) }
        }
        return true
    }

    // ---------- Scheduled Start Watcher (Demand-Driven Adaptive Sleep) ----------

    private fun startScheduleWatcher() {
        scheduleWatcherJob?.cancel()
        if (!_uiState.value.scheduledStartActive) {
            scheduleWatcherJob = null
            return
        }
        scheduleWatcherJob = viewModelScope.launch {
            while (isActive) {
                val s = _uiState.value
                if (!s.scheduledStartActive) break
                if (s.phase != CsatTimerPhase.IDLE) {
                    delay(5_000L)
                    continue
                }
                val parts = s.scheduledStartHm.split(":")
                if (parts.size < 2) {
                    delay(5_000L)
                    continue
                }
                val th = parts[0].toIntOrNull()
                val tm = parts[1].toIntOrNull()
                val ts = parts.getOrNull(2)?.toIntOrNull() ?: 0
                if (th == null || tm == null) {
                    delay(5_000L)
                    continue
                }
                val cal = Calendar.getInstance()
                val curSec = cal.get(Calendar.HOUR_OF_DAY) * 3600 + cal.get(Calendar.MINUTE) * 60 + cal.get(Calendar.SECOND)
                val targetSec = th * 3600 + tm * 60 + ts
                if (curSec in targetSec..(targetSec + 2)) {
                    if (!TimerCoordinator.canHandleSessionCommand(ownerToken)) {
                        delay(3_000L)
                        continue
                    }
                    showToast(
                        tr(
                            "예약 시각(${s.scheduledStartHm})이 되어 타이머를 자동 시작합니다.",
                            "Scheduled time (${s.scheduledStartHm}) reached. Starting timer."
                        )
                    )
                    startTimer()
                    break
                }
                val diffSec = if (targetSec > curSec) {
                    targetSec - curSec
                } else {
                    86_400 - (curSec - targetSec)
                }
                val sleepMs = when {
                    diffSec > 120 -> 30_000L
                    diffSec > 15 -> ((diffSec - 5) * 1000L).coerceIn(2_000L, 15_000L)
                    else -> 1_000L
                }
                delay(sleepMs)
            }
        }
    }

    fun setScheduledStartHm(hm: String) {
        _uiState.update { it.copy(scheduledStartHm = hm) }
        persistSettings()
        if (_uiState.value.scheduledStartActive) {
            startScheduleWatcher()
        }
    }

    fun toggleScheduledStart(active: Boolean) {
        _uiState.update { it.copy(scheduledStartActive = active) }
        persistSettings()
        if (active) {
            startScheduleWatcher()
        } else {
            scheduleWatcherJob?.cancel()
            scheduleWatcherJob = null
        }
        showToast(
            if (active) tr("${_uiState.value.scheduledStartHm} 자동 시작 예약됨", "Auto-start scheduled for ${_uiState.value.scheduledStartHm}")
            else tr("예약 시작을 해제했습니다.", "Scheduled start cancelled.")
        )
    }

    // ---------- UI Toggles & Preferences ----------

    fun toggleMenu() {
        _uiState.update {
            val next = !it.isMenuOpen
            it.copy(
                isMenuOpen = next,
                activeMenuCategory = if (next) it.activeMenuCategory else null,
                isPlaybackSettingsOpen = false
            )
        }
    }

    fun closeMenu() {
        _uiState.update { it.copy(isMenuOpen = false, activeMenuCategory = null) }
    }

    fun selectMenuCategory(category: String?) {
        _uiState.update {
            val next = if (it.activeMenuCategory == category) null else category
            it.copy(activeMenuCategory = next)
        }
    }

    fun toggleBookmarkDrawerExpanded() {
        _uiState.update { it.copy(isBookmarkDrawerExpanded = !it.isBookmarkDrawerExpanded) }
    }

    fun toggleFullscreen() {
        val entering = !_uiState.value.isFullscreen
        _uiState.update { it.copy(isFullscreen = entering) }
        syncWakeLockService()
        if (entering) {
            showToast(fullscreenExitToast())
        }
    }

    fun setFullscreen(enabled: Boolean) {
        val entering = enabled && !_uiState.value.isFullscreen
        _uiState.update { it.copy(isFullscreen = enabled) }
        syncWakeLockService()
        if (entering) {
            showToast(fullscreenExitToast())
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenOn = enabled) }
        persistSettings()
        syncWakeLockService()
    }

    private fun syncWakeLockService(asUpdateOnly: Boolean = false) {
        val s = _uiState.value
        val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
        TimerCoordinator.setCsatTimerActive(isRunning)

        val isForegroundUi = com.example.alarm.AppStateManager.isUiRenderingActive()
        // 화면 밝기 유지 WakeLock(SCREEN_BRIGHT_WAKE_LOCK)은 오직 앱이 포그라운드에 표시 중일 때만 획득하여
        // 백그라운드 전환/주머니 속 화면 켜짐으로 인한 발열 및 배터리 소모를 원천 차단합니다.
        val shouldHoldScreenWakeLock = isForegroundUi && (s.isFullscreen || (isRunning && s.keepScreenOn))
        val shouldKeepCpuWakeLock = isRunning && !s.isPaused && !s.isFinished
        // 실시간 알림이 꺼져 있거나 SDK 35 이하(일반 알림 모드)라도 타이머/스톱워치가 실행 중이면
        // 앱을 나간 뒤에도 포그라운드 서비스와 일반 알림을 유지합니다.
        val shouldKeepServiceAlive = shouldHoldScreenWakeLock || isRunning
        val appCtx = getApplication<Application>().applicationContext

        if (shouldKeepServiceAlive) {
            val isKo = isKorean()
            val ambientPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(appCtx)
            if (s.isStopwatchMode) {
                val elapsedMs = (s.elapsedSec * 1000.0).toLong().coerceAtLeast(0L)
                val elapsedSec = elapsedMs / 1000L
                val elapsedReadable = CsatSequenceEngine.formatDurationReadable(elapsedSec.toInt(), isKorean = isKo)
                val stageTitle = if (s.isPaused) tr("스톱워치 · 일시정지", "Stopwatch · Paused") else tr("스톱워치 측정 중", "Stopwatch Running")
                val splitSuffix = if (s.stopwatchSplits.isNotEmpty()) {
                    tr(" · 구간 ${s.stopwatchSplits.size}개", " · ${s.stopwatchSplits.size} splits")
                } else ""
                val contentText = if (s.isPaused) {
                    tr("일시정지됨 · $elapsedReadable 경과$splitSuffix", "Paused · $elapsedReadable elapsed$splitSuffix")
                } else if (s.stopwatchSplits.isNotEmpty()) {
                    tr("구간 ${s.stopwatchSplits.size}개 기록됨", "${s.stopwatchSplits.size} split(s) recorded")
                } else {
                    tr("실시간 경과 측정 중", "Live elapsed time")
                }
                val stopwatchStartBaseMs = if (isRunning && !s.isPaused) {
                    System.currentTimeMillis() - elapsedMs
                } else {
                    0L
                }
                val swSpec = CsatLiveUpdateBuilder.buildStopwatchProgressSpec(s.elapsedSec, ambientPalette)
                val cyclicProgress = ((swSpec.progressCurrent * 100L) / swSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                TimerWakeLockService.syncTimerLiveState(
                    context = appCtx,
                    sessionId = liveSessionId,
                    holdScreenWakeLock = shouldHoldScreenWakeLock,
                    keepCpuWakeLock = shouldKeepCpuWakeLock,
                    isTimerActive = isRunning,
                    isPaused = s.isPaused,
                    isFinished = false,
                    stageTitle = stageTitle,
                    contentText = contentText,
                    subText = if (s.isPaused) tr("일시정지됨", "Paused") else tr("스톱워치", "Stopwatch"),
                    targetEndEpochMs = stopwatchStartBaseMs,
                    remainingStepMs = elapsedMs,
                    remainingTotalMs = elapsedMs,
                    progressPercent = cyclicProgress,
                    isSecMode = true,
                    isStopwatchMode = true,
                    asUpdateOnly = asUpdateOnly,
                    progressCurrent = swSpec.progressCurrent,
                    progressMax = swSpec.progressMax,
                    progressSegmentLengths = swSpec.segmentLengths,
                    progressSegmentColors = swSpec.segmentColors,
                    accentColor = swSpec.accentColor
                )
                return
            }
            val steps = s.activePreset.steps
            val displayWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
                steps = steps,
                currentStepIndex = s.currentStepIndex,
                presetStartSec = s.activePreset.startSec,
                presetEndSec = s.activePreset.endSec
            )

            val stepEndSec = displayWindow.endClockSec
            val remStepSec = if (s.isFinished) 0.0 else max(0.0, stepEndSec - s.currentClockSec)
            val remStepMs = (remStepSec * 1000.0).toLong().coerceAtLeast(0L)
            val remTotalSec = if (s.isFinished) 0L else max(0L, (s.activePreset.totalSec - s.elapsedSec).toLong())
            val remTotalMs = remTotalSec * 1000L

            val progressSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
                preset = s.activePreset,
                currentStepIndex = s.currentStepIndex,
                currentClockSec = s.currentClockSec,
                isFinished = s.isFinished,
                displayWindow = displayWindow,
                ambientPalette = ambientPalette
            )
            val progressPercent = if (s.isFinished) {
                100
            } else {
                ((progressSpec.progressCurrent * 100L) / progressSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100)
            }
            val isSecMode = remStepSec in 0.01..60.0

            val displayTexts = if (isRunning) {
                CsatLiveUpdateBuilder.buildDisplayTexts(
                    preset = s.activePreset,
                    currentStepIndex = s.currentStepIndex,
                    isPaused = s.isPaused,
                    isFinished = s.isFinished,
                    displayWindow = displayWindow,
                    isKorean = isKo
                )
            } else {
                CsatLiveNotificationTexts(
                    title = tr("수능 타종 타이머 · 전체화면", "CSAT Bell Timer · Fullscreen"),
                    contentText = tr("전체화면 절전 방지(WakeLock) 활성", "Fullscreen Keep-Awake active"),
                    subText = tr("절전 방지 활성", "Keep-Awake Active")
                )
            }

            val targetEndEpochMs = if (isRunning && !s.isPaused && !s.isFinished && remStepMs > 0L) {
                System.currentTimeMillis() + remStepMs
            } else {
                0L
            }

            TimerWakeLockService.syncTimerLiveState(
                context = appCtx,
                sessionId = liveSessionId,
                holdScreenWakeLock = shouldHoldScreenWakeLock,
                keepCpuWakeLock = shouldKeepCpuWakeLock,
                isTimerActive = isRunning,
                isPaused = s.isPaused,
                isFinished = s.isFinished,
                stageTitle = displayTexts.title,
                contentText = displayTexts.contentText,
                subText = displayTexts.subText,
                targetEndEpochMs = targetEndEpochMs,
                remainingStepMs = remStepMs,
                remainingTotalMs = remTotalMs,
                progressPercent = progressPercent,
                isSecMode = isSecMode,
                isStopwatchMode = false,
                asUpdateOnly = asUpdateOnly,
                progressCurrent = progressSpec.progressCurrent,
                progressMax = progressSpec.progressMax,
                progressSegmentLengths = progressSpec.segmentLengths,
                progressSegmentColors = progressSpec.segmentColors,
                accentColor = progressSpec.accentColor
            )
        } else {
            lastSnapshotWholeSec = -1L
            lastWakeLockNotifSec = -1L
            lastSyncedStepIndex = -1
            lastSyncedFinished = false
            TimerWakeLockService.release(appCtx)
        }
    }

    fun toggleTimetablePanel() {
        _uiState.update {
            val opening = !it.isTimetableOpen
            it.copy(
                isTimetableOpen = opening,
                isMenuOpen = false,
                activeMenuCategory = null,
                isPlaybackSettingsOpen = if (opening) false else it.isPlaybackSettingsOpen
            )
        }
    }

    fun openTimetablePanel() {
        _uiState.update {
            it.copy(
                isTimetableOpen = true,
                isMenuOpen = false,
                activeMenuCategory = null,
                isPlaybackSettingsOpen = false
            )
        }
    }

    fun closeTimetablePanel() {
        _uiState.update { it.copy(isTimetableOpen = false) }
    }

    fun setTimetableMode(mode: CsatTimetableMode) {
        _uiState.update { it.copy(timetableMode = mode) }
        persistSettings()
    }

    fun toggleTimetableOptionsCollapsed() {
        _uiState.update { it.copy(timetableOptionsCollapsed = !it.timetableOptionsCollapsed) }
        persistSettings()
    }

    fun togglePlaybackSettings() {
        val opening = !_uiState.value.isPlaybackSettingsOpen
        if (opening) {
            val s = _uiState.value
            val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
            if (!isRunning) {
                refreshExamHallSubjectForPreset(s.activePreset, s.startFromRowIndex ?: 0)
            }
        }
        _uiState.update { it.copy(isPlaybackSettingsOpen = opening, isMenuOpen = false) }
    }

    fun closePlaybackSettings() {
        _uiState.update { it.copy(isPlaybackSettingsOpen = false) }
    }

    // ---------- Exam Hall Mode (시험장 모드 · 입체음향 · 단독 재생 · 실전 타이머 연동) ----------

    private fun onExamHallSeatTriggered(seatIndex: Int, category: String, label: String) {
        // 백그라운드 또는 화면 꺼짐 상태에서는 보이지 않는 좌석 펄스 UI 상태 갱신 및 코루틴 생성을 생략
        if (!com.example.alarm.AppStateManager.isUiRenderingActive()) return
        val nowMs = SystemClock.uptimeMillis()
        _uiState.update { state ->
            val rt = state.examHallRuntime
            state.copy(
                examHallRuntime = rt.copy(
                    lastSeatFeedback = CsatExamHallSeatFeedback(
                        seatIndex = seatIndex,
                        category = category,
                        label = label,
                        triggeredAtMs = nowMs
                    ),
                    activeSeatPulses = rt.activeSeatPulses + (seatIndex to category)
                )
            )
        }
        seatPulseJobs[seatIndex]?.cancel()
        seatPulseJobs[seatIndex] = viewModelScope.launch {
            delay(420L)
            _uiState.update { state ->
                val rt = state.examHallRuntime
                if (seatIndex !in rt.activeSeatPulses) {
                    state
                } else {
                    state.copy(examHallRuntime = rt.copy(activeSeatPulses = rt.activeSeatPulses - seatIndex))
                }
            }
        }
    }

    private fun isExamHallNoiseActiveNow(s: CsatTimerUiState = _uiState.value): Boolean {
        if (s.examHallRuntime.standaloneRunning) return true
        val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
        if (!isRunning || !s.examHallSettings.enabled || s.isPaused || s.isDraggingHand || s.isFinished) {
            return false
        }
        return s.examHallRuntime.syncPhase == CsatExamHallSyncPhase.MAIN ||
            s.examHallRuntime.syncPhase == CsatExamHallSyncPhase.PREPARE
    }

    private fun refreshExamHallSubjectForPreset(preset: CsatPreset, stepIndexHint: Int = 0) {
        val step = preset.steps.getOrNull(stepIndexHint) ?: preset.steps.firstOrNull()
        val subjKey = CsatExamHallSimulation.resolveSubjectKey(step, preset)
        val cur = _uiState.value
        if (cur.examHallRuntime.subjectKey != subjKey || cur.examHallSchedule.subjectKey != subjKey) {
            val newSchedule = CsatExamHallSimulation.buildMainSchedule(subjKey, cur.examHallSettings)
            if (cur.examHallRuntime.standaloneRunning) {
                examHallAudioEngine.cancelScheduledDiscrete()
                val curEl = cur.examHallRuntime.standaloneElapsedSec
                val nextIdx = newSchedule.events.indexOfFirst { it.timeSec >= curEl }
                standaloneEventIdx = if (nextIdx >= 0) nextIdx else newSchedule.events.size
            }
            _uiState.update {
                it.copy(
                    examHallRuntime = it.examHallRuntime.copy(subjectKey = subjKey),
                    examHallSchedule = newSchedule
                )
            }
        }
    }

    private fun rebuildExamHallScheduleForSettings(
        updatedSettings: CsatExamHallSettings,
        clearFeedback: Boolean = false
    ) {
        val normalized = updatedSettings.normalized()
        val s = _uiState.value
        val subjKey = s.examHallRuntime.subjectKey
        val newSchedule = CsatExamHallSimulation.buildMainSchedule(subjKey, normalized)
        syncActiveIdentity = ""

        if (s.examHallRuntime.standaloneRunning) {
            examHallAudioEngine.cancelScheduledDiscrete()
            val curEl = s.examHallRuntime.standaloneElapsedSec
            val nextIdx = newSchedule.events.indexOfFirst { it.timeSec >= curEl }
            standaloneEventIdx = if (nextIdx >= 0) nextIdx else newSchedule.events.size
        }

        _uiState.update { state ->
            state.copy(
                examHallSettings = normalized,
                examHallSchedule = newSchedule,
                examHallRuntime = if (clearFeedback) {
                    state.examHallRuntime.copy(lastSeatFeedback = null, activeSeatPulses = emptyMap())
                } else {
                    state.examHallRuntime
                }
            )
        }
        persistSettings()
        if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) {
            syncExamHallWithRunningTimer()
        }
    }

    fun setExamHallEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(examHallSettings = it.examHallSettings.copy(enabled = enabled))
        }
        persistSettings()
        if (enabled) {
            examHallAudioEngine.unlockAudioAsync()
            val s = _uiState.value
            if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) {
                if (s.examHallRuntime.standaloneRunning) {
                    stopExamHallStandalone()
                }
                syncActiveIdentity = ""
                syncLastElapsedSec = -999.0
                syncExamHallWithRunningTimer()
            }
        } else {
            stopExamHallTimerSync()
        }
    }

    fun onExamHallPrimaryButtonClick() {
        val s = _uiState.value
        if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) {
            setExamHallEnabled(!s.examHallSettings.enabled)
        } else {
            toggleExamHallStandalone()
        }
    }

    fun toggleExamHallStandalone() {
        if (_uiState.value.examHallRuntime.standaloneRunning) {
            stopExamHallStandalone()
        } else {
            startExamHallStandalone()
        }
    }

    private fun startExamHallStandalone() {
        val initialS = _uiState.value
        if (initialS.phase == CsatTimerPhase.RISE || initialS.phase == CsatTimerPhase.HOLD) return
        if (initialS.examHallSchedule.subjectKey.isEmpty()) {
            refreshExamHallSubjectForPreset(initialS.activePreset, initialS.startFromRowIndex ?: 0)
        }
        val s = _uiState.value
        examHallStandaloneJob?.cancel()
        examHallAudioEngine.cancelScheduledDiscrete()
        examHallAudioEngine.setVolume(s.examHallSettings.volume)
        examHallAudioEngine.setMySeat(s.examHallSettings.mySeatCol, s.examHallSettings.mySeatRow)

        standaloneBaseElapsedSec = 0.0
        standaloneStartUptimeMs = SystemClock.uptimeMillis()
        standaloneEventIdx = 0

        _uiState.update {
            it.copy(
                examHallRuntime = it.examHallRuntime.copy(
                    standaloneRunning = true,
                    standaloneElapsedSec = 0.0,
                    lastSeatFeedback = null,
                    activeSeatPulses = emptyMap()
                )
            )
        }

        examHallStandaloneJob = viewModelScope.launch {
            if (!examHallAudioEngine.ensureInitialized()) {
                stopExamHallStandalone()
                showToast(tr("시험장 오디오 엔진 초기화에 실패했습니다.", "Failed to initialize Exam Hall audio engine."))
                return@launch
            }
            standaloneStartUptimeMs = SystemClock.uptimeMillis()
            examHallAudioEngine.setAmbientPlaying(_uiState.value.examHallSettings.ambientAir)

            while (isActive) {
                val cur = _uiState.value
                if (!cur.examHallRuntime.standaloneRunning) break
                val uiActive = com.example.alarm.AppStateManager.isUiRenderingActive()
                val spd = cur.examHallSettings.standaloneSpeed.coerceIn(1, 30)
                val now = SystemClock.uptimeMillis()
                val el = standaloneBaseElapsedSec + ((now - standaloneStartUptimeMs).coerceAtLeast(0L) / 1000.0) * spd
                val sched = cur.examHallSchedule
                val evs = sched.events
                val lookaheadSec = if (uiActive) 0.35 else 0.70

                while (standaloneEventIdx < evs.size && (evs[standaloneEventIdx].timeSec - el) / spd < lookaheadSec) {
                    val ev = evs[standaloneEventIdx]
                    if (ev.timeSec >= el - 0.25 * spd) {
                        val waitSec = max(0.0, (ev.timeSec - el) / spd)
                        examHallAudioEngine.playEvent(ev, waitSec)
                    }
                    standaloneEventIdx++
                }

                if (uiActive || abs(cur.examHallRuntime.standaloneElapsedSec - el) >= 1.0) {
                    _uiState.update { state ->
                        if (!state.examHallRuntime.standaloneRunning) {
                            state
                        } else {
                            state.copy(examHallRuntime = state.examHallRuntime.copy(standaloneElapsedSec = el))
                        }
                    }
                }

                if (el >= sched.durationMin * 60.0) {
                    stopExamHallStandalone()
                    break
                }
                delay(if (uiActive) 80L else 280L)
            }
        }
    }

    fun stopExamHallStandalone() {
        examHallStandaloneJob?.cancel()
        examHallStandaloneJob = null
        standaloneBaseElapsedSec = 0.0
        standaloneEventIdx = 0
        val s = _uiState.value
        val runningTimerSync = (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) && s.examHallSettings.enabled
        if (!runningTimerSync) {
            examHallAudioEngine.cancelScheduledDiscrete()
            examHallAudioEngine.setAmbientPlaying(false)
        }
        _uiState.update {
            it.copy(
                examHallRuntime = it.examHallRuntime.copy(
                    standaloneRunning = false,
                    standaloneElapsedSec = 0.0,
                    activeSeatPulses = emptyMap()
                )
            )
        }
    }

    private fun stopExamHallTimerSync() {
        syncActiveIdentity = ""
        syncEventIdx = 0
        syncLastElapsedSec = -999.0
        syncPrepareEvents = emptyList()
        if (!_uiState.value.examHallRuntime.standaloneRunning) {
            examHallAudioEngine.cancelScheduledDiscrete()
            examHallAudioEngine.setAmbientPlaying(false)
        }
        _uiState.update { state ->
            val rt = state.examHallRuntime
            if (rt.syncPhase == CsatExamHallSyncPhase.IDLE && rt.syncElapsedSec == 0.0) {
                state
            } else {
                state.copy(
                    examHallRuntime = rt.copy(
                        syncPhase = CsatExamHallSyncPhase.IDLE,
                        syncElapsedSec = 0.0,
                        prepareWindowStartSec = 0.0,
                        prepareWindowEndSec = 0.0,
                        activeSeatPulses = if (rt.standaloneRunning) rt.activeSeatPulses else emptyMap()
                    )
                )
            }
        }
    }

    private fun syncExamHallWithRunningTimer() {
        val s = _uiState.value
        val isRunning = s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD
        if (!isRunning) {
            stopExamHallTimerSync()
            return
        }

        val target = if (s.isStopwatchMode) {
            val subjKey = s.examHallRuntime.subjectKey.ifEmpty { "kor" }
            val durSec = ((CsatExamHallSimulation.SUBJECTS[subjKey]?.durationMin ?: 80) * 60.0).coerceAtLeast(60.0)
            CsatExamHallSyncTarget(
                subjectKey = subjKey,
                phase = CsatExamHallSyncPhase.MAIN,
                blockKey = "stopwatch_$subjKey",
                elapsedSec = s.elapsedSec % durSec,
                blockDurSec = durSec
            )
        } else {
            CsatExamHallSimulation.resolveRunningSyncTarget(s.activePreset, s.elapsedSec)
        }
        var currentSchedule = s.examHallSchedule
        if (target.subjectKey != s.examHallRuntime.subjectKey || currentSchedule.subjectKey != target.subjectKey) {
            currentSchedule = CsatExamHallSimulation.buildMainSchedule(target.subjectKey, s.examHallSettings)
            _uiState.update {
                it.copy(
                    examHallRuntime = it.examHallRuntime.copy(subjectKey = target.subjectKey),
                    examHallSchedule = currentSchedule
                )
            }
        }

        val cfg = s.examHallSettings
        if (!cfg.enabled) {
            if (s.examHallRuntime.syncPhase != CsatExamHallSyncPhase.IDLE || syncActiveIdentity.isNotEmpty()) {
                stopExamHallTimerSync()
            }
            return
        }

        if (s.examHallRuntime.standaloneRunning) {
            stopExamHallStandalone()
        }

        if (target.phase == CsatExamHallSyncPhase.QUIET) {
            if (syncActiveIdentity != target.blockKey || s.examHallRuntime.syncPhase != CsatExamHallSyncPhase.QUIET) {
                examHallAudioEngine.cancelScheduledDiscrete()
                examHallAudioEngine.setAmbientPlaying(false)
                syncActiveIdentity = target.blockKey
                syncEventIdx = 0
                syncPrepareEvents = emptyList()
                syncLastElapsedSec = 0.0
                _uiState.update {
                    it.copy(
                        examHallRuntime = it.examHallRuntime.copy(
                            syncPhase = CsatExamHallSyncPhase.QUIET,
                            syncElapsedSec = 0.0
                        )
                    )
                }
            }
            return
        }

        if (s.isPaused || s.isDraggingHand || s.isFinished) {
            examHallAudioEngine.cancelScheduledDiscrete()
            examHallAudioEngine.setAmbientPlaying(false)
            syncLastElapsedSec = target.elapsedSec
            if (s.examHallRuntime.syncPhase != target.phase || abs(s.examHallRuntime.syncElapsedSec - target.elapsedSec) > 0.25) {
                _uiState.update {
                    it.copy(
                        examHallRuntime = it.examHallRuntime.copy(
                            syncPhase = target.phase,
                            syncElapsedSec = target.elapsedSec
                        )
                    )
                }
            }
            return
        }

        val identity = if (target.phase == CsatExamHallSyncPhase.PREPARE) {
            "${target.blockKey}|${cfg.studentCount}|${cfg.mySeatCol},${cfg.mySeatRow}|${cfg.seed}"
        } else {
            "${target.blockKey}|${target.subjectKey}|${cfg.studentCount}|${cfg.mySeatCol},${cfg.mySeatRow}|${cfg.skillMean}|${cfg.skillStd}|${cfg.seed}"
        }

        val jumped = syncLastElapsedSec < -100.0 || abs(target.elapsedSec - syncLastElapsedSec) > 0.85
        var prepStart = _uiState.value.examHallRuntime.prepareWindowStartSec
        var prepEnd = _uiState.value.examHallRuntime.prepareWindowEndSec

        if (syncActiveIdentity != identity || jumped) {
            examHallAudioEngine.cancelScheduledDiscrete()
            syncActiveIdentity = identity
            if (target.phase == CsatExamHallSyncPhase.PREPARE) {
                val prepSched = CsatExamHallSimulation.buildPrepareSchedule(target.blockDurSec, cfg)
                syncPrepareEvents = prepSched.events
                prepStart = prepSched.windowStartSec
                prepEnd = prepSched.windowEndSec
            } else {
                syncPrepareEvents = emptyList()
            }
            val activeEvents = if (target.phase == CsatExamHallSyncPhase.PREPARE) {
                syncPrepareEvents
            } else {
                currentSchedule.events
            }
            val firstIdx = activeEvents.indexOfFirst { it.timeSec >= target.elapsedSec }
            syncEventIdx = if (firstIdx >= 0) firstIdx else activeEvents.size
        }

        syncLastElapsedSec = target.elapsedSec
        examHallAudioEngine.setAmbientPlaying(cfg.ambientAir)

        val activeEvents = if (target.phase == CsatExamHallSyncPhase.PREPARE) {
            syncPrepareEvents
        } else {
            currentSchedule.events
        }

        val uiActive = com.example.alarm.AppStateManager.isUiRenderingActive()
        val lookaheadSec = if (uiActive) 0.32 else 0.70

        while (syncEventIdx < activeEvents.size && activeEvents[syncEventIdx].timeSec - target.elapsedSec < lookaheadSec) {
            val ev = activeEvents[syncEventIdx]
            if (ev.timeSec >= target.elapsedSec - 0.12) {
                examHallAudioEngine.playEvent(ev, max(0.0, ev.timeSec - target.elapsedSec))
            }
            syncEventIdx++
        }

        val rtNow = _uiState.value.examHallRuntime
        val elapsedThreshold = if (uiActive) 0.20 else 1.0
        if (rtNow.syncPhase != target.phase ||
            abs(rtNow.syncElapsedSec - target.elapsedSec) >= elapsedThreshold ||
            rtNow.prepareWindowStartSec != prepStart ||
            rtNow.prepareWindowEndSec != prepEnd
        ) {
            _uiState.update {
                it.copy(
                    examHallRuntime = it.examHallRuntime.copy(
                        syncPhase = target.phase,
                        syncElapsedSec = target.elapsedSec,
                        prepareWindowStartSec = prepStart,
                        prepareWindowEndSec = prepEnd
                    )
                )
            }
        }
    }

    fun selectExamHallSeat(col: Int, row: Int) {
        val c = col.coerceIn(0, 3)
        val r = row.coerceIn(0, 6)
        val cur = _uiState.value.examHallSettings
        if (cur.mySeatCol == c && cur.mySeatRow == r) return
        examHallAudioEngine.setMySeat(c, r)
        rebuildExamHallScheduleForSettings(
            cur.copy(mySeatCol = c, mySeatRow = r),
            clearFeedback = true
        )
    }

    fun setExamHallVolume(volumePct: Int) {
        val v = volumePct.coerceIn(0, 100)
        examHallAudioEngine.setVolume(v)
        _uiState.update {
            it.copy(examHallSettings = it.examHallSettings.copy(volume = v))
        }
        persistSettings()
    }

    fun setExamHallStudentCount(count: Int) {
        val n = count.coerceIn(1, 28)
        val cur = _uiState.value.examHallSettings
        if (cur.studentCount == n) return
        rebuildExamHallScheduleForSettings(cur.copy(studentCount = n))
    }

    fun setExamHallSkillMean(mean: Float) {
        val clamped = ((mean.coerceIn(0f, 1f) * 100f).toInt() / 100f)
        val cur = _uiState.value.examHallSettings
        if (abs(cur.skillMean - clamped) < 0.0005f) return
        rebuildExamHallScheduleForSettings(cur.copy(skillMean = clamped))
    }

    fun setExamHallSkillStd(std: Float) {
        val clamped = ((std.coerceIn(0f, 0.35f) * 100f).toInt() / 100f)
        val cur = _uiState.value.examHallSettings
        if (abs(cur.skillStd - clamped) < 0.0005f) return
        rebuildExamHallScheduleForSettings(cur.copy(skillStd = clamped))
    }

    fun setExamHallStandaloneSpeed(speed: Int) {
        val s = _uiState.value
        if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) return
        val nextSpd = speed.coerceIn(1, 30)
        val prevSpd = s.examHallSettings.standaloneSpeed
        if (nextSpd == prevSpd) return

        if (s.examHallRuntime.standaloneRunning) {
            val now = SystemClock.uptimeMillis()
            val curEl = standaloneBaseElapsedSec + ((now - standaloneStartUptimeMs).coerceAtLeast(0L) / 1000.0) * prevSpd
            standaloneBaseElapsedSec = curEl
            standaloneStartUptimeMs = now
            examHallAudioEngine.cancelScheduledDiscrete()
            val nextIdx = s.examHallSchedule.events.indexOfFirst { it.timeSec >= curEl }
            standaloneEventIdx = if (nextIdx >= 0) nextIdx else s.examHallSchedule.events.size
            _uiState.update {
                it.copy(
                    examHallSettings = it.examHallSettings.copy(standaloneSpeed = nextSpd),
                    examHallRuntime = it.examHallRuntime.copy(standaloneElapsedSec = curEl)
                )
            }
        } else {
            _uiState.update {
                it.copy(examHallSettings = it.examHallSettings.copy(standaloneSpeed = nextSpd))
            }
        }
        persistSettings()
    }

    fun setExamHallAmbientAir(enabled: Boolean) {
        _uiState.update {
            it.copy(examHallSettings = it.examHallSettings.copy(ambientAir = enabled))
        }
        persistSettings()
        examHallAudioEngine.setAmbientPlaying(enabled && isExamHallNoiseActiveNow())
    }

    fun reseedExamHallSchedule() {
        val nextSeed = Random.nextInt(1, 1_000_000)
        val cur = _uiState.value.examHallSettings
        rebuildExamHallScheduleForSettings(
            cur.copy(seed = nextSeed),
            clearFeedback = true
        )
    }

    fun testExamHallSound() {
        val cfg = _uiState.value.examHallSettings
        examHallAudioEngine.setVolume(cfg.volume)
        examHallAudioEngine.setMySeat(cfg.mySeatCol, cfg.mySeatRow)
        examHallAudioEngine.playSoundTest()
    }

    fun setThemePref(pref: CsatThemePref) {
        _uiState.update { it.copy(themePref = pref) }
        persistSettings()
    }

    fun setMainBellBlurAnim(enabled: Boolean) {
        _uiState.update { it.copy(mainBellBlurAnim = enabled) }
        persistSettings()
    }

    fun setPrepBellBlurAnim(enabled: Boolean) {
        _uiState.update { it.copy(prepBellBlurAnim = enabled) }
        persistSettings()
    }

    fun setBellVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        audioController.setBellVolume(v)
        _uiState.update { it.copy(bellVolume = v) }
        persistSettings()
    }

    fun setEnglishVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        audioController.setEnglishVolume(v)
        _uiState.update { it.copy(englishVolume = v) }
        persistSettings()
    }

    fun setEnglishAudioFile(uri: Uri?, displayName: String?) {
        audioController.setEnglishAudioUri(uri)
        _uiState.update { it.copy(englishAudioName = displayName) }
        if (uri != null) {
            val fallbackName = tr("선택된 파일", "Selected file")
            showToast(tr("영어 듣기 음원 연결됨: ${displayName ?: fallbackName}", "English audio linked: ${displayName ?: fallbackName}"))
        } else {
            showToast(tr("영어 듣기 음원 선택을 해제했습니다.", "English listening audio cleared."))
        }
    }

    fun openInfoModal() {
        _uiState.update { it.copy(isInfoModalOpen = true, isMenuOpen = false) }
    }

    fun closeInfoModal() {
        audioController.stopPreview()
        _uiState.update { it.copy(isInfoModalOpen = false) }
    }

    // ---------- 3-Step Builder Modal & 25-Step Undo/Redo ----------

    fun openBuilder(initialStep: Int = 1) {
        ensureBookmarksLoaded()
        draftHistory.clear()
        draftRedoStack.clear()
        _uiState.update {
            it.copy(
                isBuilderOpen = true,
                builderStep = initialStep.coerceIn(1, 3),
                builderDraft = it.customConfig,
                canUndoDraft = false,
                canRedoDraft = false,
                showRunningSaveConfirm = false,
                isMenuOpen = false
            )
        }
    }

    fun closeBuilder() {
        _uiState.update { it.copy(isBuilderOpen = false, showRunningSaveConfirm = false) }
    }

    fun setBuilderStep(step: Int) {
        _uiState.update { it.copy(builderStep = step.coerceIn(1, 3)) }
    }

    fun mutateBuilderDraft(transform: (CsatSequenceConfig) -> CsatSequenceConfig) {
        val current = _uiState.value.builderDraft
        val updated = CsatSequenceEngine.validateConfig(transform(current))
        if (updated == current) return
        if (draftHistory.size >= MAX_DRAFT_HISTORY) draftHistory.removeFirst()
        draftHistory.addLast(current)
        draftRedoStack.clear()
        _uiState.update {
            it.copy(
                builderDraft = updated,
                canUndoDraft = draftHistory.isNotEmpty(),
                canRedoDraft = false
            )
        }
    }

    fun undoBuilderDraft() {
        if (draftHistory.isEmpty()) return
        val prev = draftHistory.removeLast()
        draftRedoStack.addLast(_uiState.value.builderDraft)
        _uiState.update {
            it.copy(
                builderDraft = prev,
                canUndoDraft = draftHistory.isNotEmpty(),
                canRedoDraft = draftRedoStack.isNotEmpty()
            )
        }
    }

    fun redoBuilderDraft() {
        if (draftRedoStack.isEmpty()) return
        val next = draftRedoStack.removeLast()
        draftHistory.addLast(_uiState.value.builderDraft)
        _uiState.update {
            it.copy(
                builderDraft = next,
                canUndoDraft = draftHistory.isNotEmpty(),
                canRedoDraft = draftRedoStack.isNotEmpty()
            )
        }
    }

    fun requestSaveBuilderDraft() {
        val s = _uiState.value
        if (s.phase == CsatTimerPhase.RISE || s.phase == CsatTimerPhase.HOLD) {
            _uiState.update { it.copy(showRunningSaveConfirm = true) }
        } else {
            commitBuilderDraft(stopRunningFirst = false)
        }
    }

    fun dismissRunningSaveConfirm() {
        _uiState.update { it.copy(showRunningSaveConfirm = false) }
    }

    fun confirmRunningSaveAndRestart() {
        commitBuilderDraft(stopRunningFirst = true)
    }

    private fun commitBuilderDraft(stopRunningFirst: Boolean) {
        if (stopRunningFirst) {
            audioController.stopBell()
            audioController.stopEnglish()
            stopExamHallTimerSync()
            timerLoopJob?.cancel()
        }
        val valid = CsatSequenceEngine.validateConfig(_uiState.value.builderDraft)
        applyConfigImmediately(valid, persist = true)
        _uiState.update {
            it.copy(
                isBuilderOpen = false,
                showRunningSaveConfirm = false,
                startFromRowIndex = null,
                isTemporaryStartPoint = false,
                phase = if (stopRunningFirst) CsatTimerPhase.IDLE else it.phase,
                clothLiftH = if (stopRunningFirst) 0f else it.clothLiftH,
                kTicks = if (stopRunningFirst) 0f else it.kTicks,
                kHands = if (stopRunningFirst) 0f else it.kHands,
                kLabels = if (stopRunningFirst) 0f else it.kLabels,
                elapsedSec = if (stopRunningFirst) 0.0 else it.elapsedSec,
                isFullscreen = if (stopRunningFirst) false else it.isFullscreen,
                isPaused = false,
                isFinished = false
            )
        }
        syncWakeLockService()
        showToast(tr("타종 구성이 저장되었습니다 (${valid.selectedIds.size}단계)", "Bell sequence saved (${valid.selectedIds.size} steps)"))
    }

    private fun applyConfigImmediately(config: CsatSequenceConfig, persist: Boolean) {
        val valid = CsatSequenceEngine.validateConfig(config)
        val preset = CsatSequenceEngine.buildCustomSequencePreset(valid)
        _uiState.update {
            it.copy(
                customConfig = valid,
                activePreset = preset,
                isTemporaryStartPoint = false,
                currentClockSec = if (it.phase == CsatTimerPhase.IDLE) preset.startSec.toDouble() else it.currentClockSec
            )
        }
        refreshExamHallSubjectForPreset(preset, 0)
        if (persist) persistSettings()
    }

    // ---------- Bookmarks & Folders ----------

    fun setActiveBookmarkFolder(folderId: String) {
        _uiState.update { it.copy(activeBookmarkFolderId = folderId) }
    }

    fun createBookmarkFolder(name: String) {
        ensureBookmarksLoaded()
        val clean = name.trim()
        if (clean.isEmpty()) return
        val folder = CsatBookmarkFolder(
            id = "fld_${UUID.randomUUID().toString().take(8)}",
            name = clean,
            createdAt = nowIso()
        )
        _uiState.update { it.copy(bookmarkFolders = it.bookmarkFolders + folder, activeBookmarkFolderId = folder.id) }
        persistSettings()
        showToast(tr("폴더 '$clean' 생성됨", "Folder '$clean' created"))
    }

    fun renameBookmarkFolder(folderId: String, newName: String) {
        ensureBookmarksLoaded()
        val clean = newName.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            state.copy(bookmarkFolders = state.bookmarkFolders.map { if (it.id == folderId) it.copy(name = clean) else it })
        }
        persistSettings()
    }

    fun deleteBookmarkFolder(folderId: String) {
        ensureBookmarksLoaded()
        _uiState.update { state ->
            state.copy(
                bookmarkFolders = state.bookmarkFolders.filterNot { it.id == folderId },
                bookmarks = state.bookmarks.map { if (it.folderId == folderId) it.copy(folderId = null) else it },
                activeBookmarkFolderId = if (state.activeBookmarkFolderId == folderId) "ALL" else state.activeBookmarkFolderId
            )
        }
        persistSettings()
        showToast(tr("폴더를 삭제했습니다.", "Folder deleted."))
    }

    fun saveCurrentAsBookmark(name: String, folderId: String? = null, useBuilderDraft: Boolean = false) {
        ensureBookmarksLoaded()
        val stamp = SimpleDateFormat("MM/dd HH:mm", Locale.US).format(Date())
        val clean = name.trim().ifEmpty { tr("맞춤 구성 $stamp", "Custom Preset $stamp") }
        val cfg = if (useBuilderDraft) _uiState.value.builderDraft else _uiState.value.customConfig
        val resolvedFolder = folderId ?: _uiState.value.activeBookmarkFolderId.takeIf { it != "ALL" && it != "UNFILED" }
        val bm = CsatBookmark(
            id = "bm_${UUID.randomUUID().toString().take(8)}",
            name = clean,
            folderId = resolvedFolder,
            createdAt = nowIso(),
            config = CsatSequenceEngine.validateConfig(cfg)
        )
        _uiState.update { it.copy(bookmarks = listOf(bm) + it.bookmarks) }
        persistSettings()
        showToast(tr("즐겨찾기 '$clean' 저장됨", "Saved preset '$clean'"))
    }

    fun applyBookmark(bookmark: CsatBookmark, toDraftOnly: Boolean = false) {
        ensureBookmarksLoaded()
        if (toDraftOnly) {
            mutateBuilderDraft { bookmark.config }
            showToast(tr("편집기에 '${bookmark.name}' 불러옴", "Loaded '${bookmark.name}' into editor"))
        } else {
            if (_uiState.value.phase == CsatTimerPhase.HOLD || _uiState.value.phase == CsatTimerPhase.RISE) {
                cancelTimer()
            }
            applyConfigImmediately(bookmark.config, persist = true)
            _uiState.update { it.copy(startFromRowIndex = null, isTemporaryStartPoint = false) }
            showToast(tr("즐겨찾기 '${bookmark.name}' 적용됨", "Applied preset '${bookmark.name}'"))
        }
    }

    fun renameBookmark(id: String, newName: String) {
        ensureBookmarksLoaded()
        val clean = newName.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.map { if (it.id == id) it.copy(name = clean) else it })
        }
        persistSettings()
    }

    fun overwriteBookmarkWithCurrent(id: String) {
        ensureBookmarksLoaded()
        val cfg = CsatSequenceEngine.validateConfig(_uiState.value.customConfig)
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.map { if (it.id == id) it.copy(config = cfg) else it })
        }
        persistSettings()
        showToast(tr("현재 구성으로 덮어썼습니다.", "Overwritten with current sequence."))
    }

    fun duplicateBookmark(bookmark: CsatBookmark) {
        ensureBookmarksLoaded()
        val copy = bookmark.copy(
            id = "bm_${UUID.randomUUID().toString().take(8)}",
            name = "${bookmark.name} ${tr("(복사)", "(Copy)")}",
            createdAt = nowIso()
        )
        _uiState.update { it.copy(bookmarks = listOf(copy) + it.bookmarks) }
        persistSettings()
    }

    fun moveBookmarkToFolder(bookmarkId: String, folderId: String?) {
        ensureBookmarksLoaded()
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.map { if (it.id == bookmarkId) it.copy(folderId = folderId) else it })
        }
        persistSettings()
    }

    fun deleteBookmarkWithUndo(bookmark: CsatBookmark) {
        ensureBookmarksLoaded()
        undoExpireJob?.cancel()
        _uiState.update { state ->
            state.copy(
                bookmarks = state.bookmarks.filterNot { it.id == bookmark.id },
                deletedBookmarkUndo = CsatDeletedBookmarkUndo(bookmark, System.currentTimeMillis() + 5000L)
            )
        }
        persistSettings()
        undoExpireJob = viewModelScope.launch {
            delay(5000L)
            _uiState.update { it.copy(deletedBookmarkUndo = null) }
        }
    }

    fun restoreDeletedBookmark() {
        ensureBookmarksLoaded()
        val undo = _uiState.value.deletedBookmarkUndo ?: return
        undoExpireJob?.cancel()
        _uiState.update { state ->
            state.copy(
                bookmarks = listOf(undo.bookmark) + state.bookmarks,
                deletedBookmarkUndo = null
            )
        }
        persistSettings()
        showToast(tr("'${undo.bookmark.name}' 복원됨", "Restored '${undo.bookmark.name}'"))
    }

    // ---------- JSON Export / Import ----------

    fun buildExportJson(): String {
        ensureBookmarksLoaded()
        val s = _uiState.value
        val payload = CsatExportSettingsPayload(
            exportedAt = nowIso(),
            customConfig = s.customConfig,
            bookmarks = s.bookmarks,
            bookmarkFolders = s.bookmarkFolders,
            themePref = s.themePref.key,
            bellVolume = s.bellVolume,
            englishVolume = s.englishVolume,
            keepScreenOn = s.keepScreenOn,
            mainBellBlurAnim = s.mainBellBlurAnim,
            prepBellBlurAnim = s.prepBellBlurAnim,
            examHallSettings = s.examHallSettings
        )
        return gson.toJson(payload)
    }

    fun importSettingsJson(jsonText: String): Boolean {
        return runCatching {
            val payload = gson.fromJson(jsonText, CsatExportSettingsPayload::class.java)
            requireNotNull(payload) { "Invalid JSON" }
            val rawCustomCfg: CsatSequenceConfig? = payload.customConfig
            val validCfg = CsatSequenceEngine.validateConfig(rawCustomCfg)
            val preset = CsatSequenceEngine.buildCustomSequencePreset(validCfg)
            val bv = payload.bellVolume.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 1f
            val ev = payload.englishVolume.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 1f
            audioController.setBellVolume(bv)
            audioController.setEnglishVolume(ev)
            val nextExamHall = payload.examHallSettings?.normalized() ?: _uiState.value.examHallSettings
            examHallAudioEngine.setVolume(nextExamHall.volume)
            examHallAudioEngine.setMySeat(nextExamHall.mySeatCol, nextExamHall.mySeatRow)
            val nextSubjKey = CsatExamHallSimulation.resolveSubjectKey(preset.steps.firstOrNull(), preset)
            val nextSchedule = CsatExamHallSimulation.buildMainSchedule(nextSubjKey, nextExamHall)
            val safeBookmarks = payload.bookmarks.orEmpty()
                .filterNotNull()
                .map { bm -> bm.copy(config = CsatSequenceEngine.validateConfig(bm.config)) }
            val safeFolders = payload.bookmarkFolders.orEmpty().filterNotNull()
            syncActiveIdentity = ""
            bookmarksLoaded = true
            _uiState.update {
                it.copy(
                    customConfig = validCfg,
                    activePreset = preset,
                    builderDraft = validCfg,
                    bookmarks = safeBookmarks,
                    bookmarkFolders = safeFolders,
                    themePref = CsatThemePref.fromKey(payload.themePref),
                    bellVolume = bv,
                    englishVolume = ev,
                    keepScreenOn = payload.keepScreenOn,
                    mainBellBlurAnim = payload.mainBellBlurAnim,
                    prepBellBlurAnim = payload.prepBellBlurAnim,
                    startFromRowIndex = null,
                    isTemporaryStartPoint = false,
                    examHallSettings = nextExamHall,
                    examHallRuntime = it.examHallRuntime.copy(subjectKey = nextSubjKey),
                    examHallSchedule = nextSchedule
                )
            }
            persistSettings()
            if (_uiState.value.phase == CsatTimerPhase.RISE || _uiState.value.phase == CsatTimerPhase.HOLD) {
                syncExamHallWithRunningTimer()
            }
            showToast(tr("설정을 성공적으로 불러왔습니다 (${validCfg.selectedIds.size}단계)", "Settings imported (${validCfg.selectedIds.size} steps)"))
            true
        }.getOrElse {
            showToast(tr("설정 JSON 형식이 올바르지 않습니다.", "Invalid settings JSON format."))
            false
        }
    }

    fun buildSplitTimesExportFileName(): String {
        return CsatSequenceEngine.buildStopwatchSplitsExportFileName(System.currentTimeMillis())
    }

    fun buildSplitTimesExportText(): String {
        val s = _uiState.value
        val isKo = isKorean()
        val exportedAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return CsatSequenceEngine.buildStopwatchSplitsExportText(
            splits = s.stopwatchSplits,
            startEpochMs = s.stopwatchStartEpochMs,
            endEpochMs = s.stopwatchEndEpochMs,
            currentElapsedSec = s.elapsedSec,
            exportedAtLabel = exportedAt,
            isKorean = isKo
        )
    }

    private fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())

    override fun onCleared() {
        super.onCleared()
        appPrefs.unregisterOnSharedPreferenceChangeListener(appPrefsListener)
        prefs.unregisterOnSharedPreferenceChangeListener(csatPrefsListener)
        timerLoopJob?.cancel()
        scheduleWatcherJob?.cancel()
        stopExamHallStandalone()
        stopExamHallTimerSync()
        seatPulseJobs.values.forEach { it.cancel() }
        seatPulseJobs.clear()
        examHallAudioEngine.release()
        audioController.release()

        val noneLeft = TimerCoordinator.detachViewModel(ownerToken)
        val wasOwner = TimerCoordinator.releaseSessionOwner(ownerToken)
        val hasRuntimeSession = timerRuntimeController.hasActiveSession()
        if (noneLeft && wasOwner && !hasRuntimeSession) {
            TimerCoordinator.setCsatTimerActive(false)
            TimerWakeLockService.release(getApplication<Application>().applicationContext)
        }
    }
}
