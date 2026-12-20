package com.example.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.local.AppContainer
import com.example.domain.alarm.StudySessionState
import com.example.domain.alarm.StudySessionStatus
import com.example.domain.alarm.TimerCoordinator
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.EntryIntents
import com.example.ui.FeatureEntry
import com.example.ui.screens.AllServicesDestination
import com.example.ui.screens.LearningManagementItemId
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import com.example.utils.trSys
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private object TimerNotificationReflectionCache {
    var progressStyleClass: Class<*>? = null
    var segmentClass: Class<*>? = null
    var segmentConstructor: java.lang.reflect.Constructor<*>? = null
    var setColorMethod: java.lang.reflect.Method? = null

    var setProgressMethod: java.lang.reflect.Method? = null
    var setStyledByProgressMethod: java.lang.reflect.Method? = null
    var setProgressIndeterminateMethod: java.lang.reflect.Method? = null
    var setProgressTrackerIconMethod: java.lang.reflect.Method? = null
    var setProgressSegmentsMethod: java.lang.reflect.Method? = null
    var setStyleMethod: java.lang.reflect.Method? = null

    var setShortCriticalTextMethod: java.lang.reflect.Method? = null
    var setRequestPromotedOngoingMethod: java.lang.reflect.Method? = null

    @Volatile
    private var isInitialized = false

    fun initialize() {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            try {
                progressStyleClass = Class.forName("android.app.Notification\$ProgressStyle")
                try {
                    segmentClass = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
                    segmentConstructor = segmentClass?.getConstructor(Int::class.javaPrimitiveType)
                    setColorMethod = segmentClass?.getMethod("setColor", Int::class.javaPrimitiveType)
                } catch (_: Throwable) {
                }
                setProgressMethod = progressStyleClass?.getMethod("setProgress", Int::class.javaPrimitiveType)
                try {
                    setStyledByProgressMethod = progressStyleClass?.getMethod("setStyledByProgress", Boolean::class.javaPrimitiveType)
                } catch (_: Throwable) {
                }
                try {
                    setProgressIndeterminateMethod = progressStyleClass?.getMethod("setProgressIndeterminate", Boolean::class.javaPrimitiveType)
                } catch (_: Throwable) {
                }
                setProgressTrackerIconMethod = progressStyleClass?.getMethod("setProgressTrackerIcon", Icon::class.java)
                setProgressSegmentsMethod = progressStyleClass?.getMethod("setProgressSegments", List::class.java)
                setStyleMethod = Notification.Builder::class.java.getMethod("setStyle", Notification.Style::class.java)
            } catch (_: Throwable) {
            }

            try {
                setShortCriticalTextMethod = Notification.Builder::class.java.getMethod("setShortCriticalText", String::class.java)
            } catch (_: Throwable) {
                try {
                    setShortCriticalTextMethod = Notification.Builder::class.java.getMethod("setShortCriticalText", CharSequence::class.java)
                } catch (_: Throwable) {
                }
            }

            try {
                setRequestPromotedOngoingMethod = Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            } catch (_: Throwable) {
            }

            isInitialized = true
        }
    }
}

/**
 * 수능 타종 타이머 실시간 알림(Android 16/17 Live Update · Promoted Ongoing) 및
 * 전체화면/화면 켜짐 유지(WakeLock) 포그라운드 서비스.
 */
class TimerWakeLockService : Service() {

    companion object {
        const val CHANNEL_ID = "csat_timer_live_update_channel_v2"
        private const val LEGACY_CHANNEL_ID = "csat_timer_wakelock_channel"
        const val NOTIFICATION_ID = 41029
        private const val WAKELOCK_TAG = "CsatTimer:FullscreenStudyWakeLock"
        private const val MAX_SESSION_TIMEOUT_MS = 12L * 60L * 60L * 1000L
        private const val MIN_PERIODIC_NOTIFY_INTERVAL_MS = 15_000L

        const val ACTION_SYNC = "com.example.alarm.action.TIMER_LIVE_SYNC"
        const val ACTION_ACQUIRE = "com.example.alarm.action.TIMER_WAKELOCK_ACQUIRE"
        const val ACTION_UPDATE = "com.example.alarm.action.TIMER_WAKELOCK_UPDATE"
        const val ACTION_RELEASE = "com.example.alarm.action.TIMER_WAKELOCK_RELEASE"
        const val ACTION_NOTIF_TOGGLE_PAUSE = "com.example.alarm.action.TIMER_NOTIF_TOGGLE_PAUSE"
        const val ACTION_NOTIF_CANCEL = "com.example.alarm.action.TIMER_NOTIF_CANCEL"
        const val ACTION_NOTIF_DISMISSED = "com.example.alarm.action.TIMER_NOTIF_DISMISSED"
        const val ACTION_START_BACKGROUND_BELL = "com.example.alarm.action.TIMER_START_BACKGROUND_BELL"

        const val ACTION_STUDY_SYNC = "com.example.alarm.action.STUDY_LIVE_SYNC"
        const val ACTION_STUDY_START = "com.example.alarm.action.STUDY_LIVE_START"
        const val ACTION_STUDY_TOGGLE_PAUSE = "com.example.alarm.action.STUDY_LIVE_TOGGLE_PAUSE"
        const val ACTION_STUDY_CANCEL_PREP = "com.example.alarm.action.STUDY_LIVE_CANCEL_PREP"
        const val ACTION_STUDY_FINISH = "com.example.alarm.action.STUDY_LIVE_FINISH"

        const val EXTRA_BELL_SCHEDULE_ID = "extra_bell_schedule_id"
        const val EXTRA_BELL_TITLE = "extra_bell_title"
        const val EXTRA_BELL_CONFIG_JSON = "extra_bell_config_json"
        const val EXTRA_BELL_START_NODE_ID = "extra_bell_start_node_id"
        const val EXTRA_BELL_VOLUME = "extra_bell_volume"
        const val EXTRA_BELL_VIBRATE = "extra_bell_vibrate"

        const val EXTRA_STAGE_LABEL = "extra_stage_label"
        const val EXTRA_REMAINING_TEXT = "extra_remaining_text"
        const val EXTRA_SUB_TEXT = "extra_sub_text"
        const val EXTRA_HOLD_WAKELOCK = "extra_hold_wakelock"
        const val EXTRA_KEEP_CPU_WAKELOCK = "extra_keep_cpu_wakelock"
        const val EXTRA_IS_TIMER_ACTIVE = "extra_is_timer_active"
        const val EXTRA_IS_PAUSED = "extra_is_paused"
        const val EXTRA_IS_FINISHED = "extra_is_finished"
        const val EXTRA_TARGET_END_EPOCH_MS = "extra_target_end_epoch_ms"
        const val EXTRA_REMAINING_STEP_MS = "extra_remaining_step_ms"
        const val EXTRA_REMAINING_TOTAL_MS = "extra_remaining_total_ms"
        const val EXTRA_PROGRESS_PERCENT = "extra_progress_percent"
        const val EXTRA_PROGRESS_CURRENT = "extra_progress_current"
        const val EXTRA_PROGRESS_MAX = "extra_progress_max"
        const val EXTRA_PROGRESS_SEGMENT_LENGTHS = "extra_progress_segment_lengths"
        const val EXTRA_PROGRESS_SEGMENT_COLORS = "extra_progress_segment_colors"
        const val EXTRA_ACCENT_COLOR = "extra_accent_color"
        const val EXTRA_IS_SEC_MODE = "extra_is_sec_mode"
        const val EXTRA_IS_STOPWATCH_MODE = "extra_is_stopwatch_mode"
        const val EXTRA_IS_STUDY_MODE = "extra_is_study_mode"
        const val EXTRA_STUDY_STATUS = "extra_study_status"
        const val EXTRA_STUDY_ACTION = "extra_study_action"
        const val STUDY_ACTION_FINISH = "FINISH"
        const val STUDY_ACTION_CANCEL_PREP = "CANCEL_PREP"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_FORCE_RELEASE = "extra_force_release"

        const val EXTRA_OPEN_TAB = "extra_open_tab"

        @Volatile
        private var activeInstance: TimerWakeLockService? = null

        @Volatile
        var lastVerifiedTimerNotification: Notification? = null

        @Volatile
        var lastTimerReadinessIssues: List<String> = emptyList()

        fun isCurrentlyPromotedOngoing(context: Context): Boolean {
            if (!LiveUpdateSupport.canRequestPromotion) return false
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            return runCatching {
                nm.activeNotifications.any { sbn ->
                    sbn.id == NOTIFICATION_ID &&
                        LiveUpdateSupport.isPromotedOngoingFlagSet(sbn.notification)
                }
            }.getOrDefault(false)
        }

        fun startBackgroundBellReservation(
            context: Context,
            trigger: com.example.domain.alarm.BellReservationTrigger
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, TimerWakeLockService::class.java).apply {
                action = ACTION_START_BACKGROUND_BELL
                putExtra(EXTRA_BELL_SCHEDULE_ID, trigger.scheduleId)
                putExtra(EXTRA_BELL_TITLE, trigger.title)
                putExtra(EXTRA_BELL_CONFIG_JSON, trigger.sequenceConfigJson)
                putExtra(EXTRA_BELL_START_NODE_ID, trigger.startNodeId)
                putExtra(EXTRA_BELL_VOLUME, trigger.volume)
                putExtra(EXTRA_BELL_VIBRATE, trigger.vibrate)
            }
            startForegroundCompat(appCtx, intent)
        }

        fun syncTimerLiveState(
            context: Context,
            sessionId: Long,
            holdScreenWakeLock: Boolean,
            keepCpuWakeLock: Boolean,
            isTimerActive: Boolean,
            isPaused: Boolean,
            isFinished: Boolean,
            stageTitle: String,
            contentText: String,
            subText: String,
            targetEndEpochMs: Long,
            remainingStepMs: Long,
            remainingTotalMs: Long,
            progressPercent: Int,
            isSecMode: Boolean,
            isStopwatchMode: Boolean = false,
            asUpdateOnly: Boolean = false,
            progressCurrent: Int = -1,
            progressMax: Int = 0,
            progressSegmentLengths: IntArray? = null,
            progressSegmentColors: IntArray? = null,
            accentColor: Int? = null
        ) {
            val clampedProgress = progressPercent.coerceIn(0, 100)
            val runningService = activeInstance
            if (asUpdateOnly && runningService != null && runningService.isForegroundStarted) {
                runningService.enqueueDirectLiveUpdate(
                    sessionId = sessionId,
                    holdScreenWakeLock = holdScreenWakeLock,
                    keepCpuWakeLock = keepCpuWakeLock,
                    isTimerActive = isTimerActive,
                    isPaused = isPaused,
                    isFinished = isFinished,
                    stageTitle = stageTitle,
                    contentText = contentText,
                    subText = subText,
                    targetEndEpochMs = targetEndEpochMs,
                    remainingStepMs = remainingStepMs,
                    remainingTotalMs = remainingTotalMs,
                    progressPercent = clampedProgress,
                    progressCurrent = if (progressCurrent >= 0) progressCurrent else null,
                    progressMax = if (progressMax > 0) progressMax else null,
                    progressSegmentLengths = progressSegmentLengths,
                    progressSegmentColors = progressSegmentColors,
                    accentColor = accentColor,
                    isSecMode = isSecMode,
                    isStopwatchMode = isStopwatchMode
                )
                return
            }

            val appCtx = context.applicationContext
            val intent = Intent(appCtx, TimerWakeLockService::class.java).apply {
                action = if (asUpdateOnly) ACTION_UPDATE else ACTION_SYNC
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_HOLD_WAKELOCK, holdScreenWakeLock)
                putExtra(EXTRA_KEEP_CPU_WAKELOCK, keepCpuWakeLock)
                putExtra(EXTRA_IS_TIMER_ACTIVE, isTimerActive)
                putExtra(EXTRA_IS_PAUSED, isPaused)
                putExtra(EXTRA_IS_FINISHED, isFinished)
                putExtra(EXTRA_STAGE_LABEL, stageTitle)
                putExtra(EXTRA_REMAINING_TEXT, contentText)
                putExtra(EXTRA_SUB_TEXT, subText)
                putExtra(EXTRA_TARGET_END_EPOCH_MS, targetEndEpochMs)
                putExtra(EXTRA_REMAINING_STEP_MS, remainingStepMs)
                putExtra(EXTRA_REMAINING_TOTAL_MS, remainingTotalMs)
                putExtra(EXTRA_PROGRESS_PERCENT, clampedProgress)
                if (progressCurrent >= 0) putExtra(EXTRA_PROGRESS_CURRENT, progressCurrent)
                if (progressMax > 0) putExtra(EXTRA_PROGRESS_MAX, progressMax)
                if (progressSegmentLengths != null && progressSegmentLengths.isNotEmpty()) {
                    putExtra(EXTRA_PROGRESS_SEGMENT_LENGTHS, progressSegmentLengths)
                }
                if (progressSegmentColors != null && progressSegmentColors.isNotEmpty()) {
                    putExtra(EXTRA_PROGRESS_SEGMENT_COLORS, progressSegmentColors)
                }
                if (accentColor != null) {
                    putExtra(EXTRA_ACCENT_COLOR, accentColor)
                }
                putExtra(EXTRA_IS_SEC_MODE, isSecMode)
                putExtra(EXTRA_IS_STOPWATCH_MODE, isStopwatchMode)
            }
            if (asUpdateOnly) {
                runCatching { appCtx.startService(intent) }
                    .onFailure {
                        startForegroundCompat(appCtx, intent)
                    }
            } else {
                startForegroundCompat(appCtx, intent)
            }
        }

        fun syncStudySessionLiveState(
            context: Context,
            sessionState: StudySessionState
        ) {
            val appCtx = context.applicationContext
            if (!sessionState.isLiveUpdateVisible) {
                val runningService = activeInstance
                if (runningService != null && runningService.currentIsStudyMode && !TimerCoordinator.hasAnyActiveSession()) {
                    release(appCtx, force = true)
                }
                return
            }

            val isKo = appCtx.isKoreanLocale()
            val ambientPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(appCtx)
            val progressSpec = CsatLiveUpdateBuilder.buildGoalProgressSpec(
                elapsedSeconds = sessionState.totalElapsedSeconds,
                targetSeconds = sessionState.targetSeconds,
                ambientPalette = ambientPalette
            )
            val texts = CsatLiveUpdateBuilder.buildStudyLiveTexts(
                label = sessionState.label,
                status = sessionState.status,
                totalElapsedSeconds = sessionState.totalElapsedSeconds,
                targetSeconds = sessionState.targetSeconds,
                isKorean = isKo
            )
            val isRunning = sessionState.status == StudySessionStatus.RUNNING
            val isPaused = sessionState.status == StudySessionStatus.PAUSED
            val targetBaseMs = if (isRunning) {
                System.currentTimeMillis() - (sessionState.totalElapsedSeconds * 1000L)
            } else {
                0L
            }
            val progressPct = ((progressSpec.progressCurrent * 100L) / progressSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100)
            val numericSessionId = (sessionState.sessionId?.hashCode()?.toLong() ?: 1L).let {
                if (it == 0L) 1L else abs(it)
            }

            val intent = Intent(appCtx, TimerWakeLockService::class.java).apply {
                action = ACTION_STUDY_SYNC
                putExtra(EXTRA_SESSION_ID, numericSessionId)
                putExtra(EXTRA_IS_STUDY_MODE, true)
                putExtra(EXTRA_STUDY_STATUS, sessionState.status.name)
                putExtra(EXTRA_HOLD_WAKELOCK, false)
                putExtra(EXTRA_KEEP_CPU_WAKELOCK, isRunning)
                putExtra(EXTRA_IS_TIMER_ACTIVE, true)
                putExtra(EXTRA_IS_PAUSED, isPaused)
                putExtra(EXTRA_IS_FINISHED, false)
                putExtra(EXTRA_STAGE_LABEL, texts.title)
                putExtra(EXTRA_REMAINING_TEXT, texts.contentText)
                putExtra(EXTRA_SUB_TEXT, texts.subText)
                putExtra(EXTRA_TARGET_END_EPOCH_MS, targetBaseMs)
                putExtra(EXTRA_REMAINING_STEP_MS, sessionState.totalElapsedSeconds * 1000L)
                putExtra(EXTRA_REMAINING_TOTAL_MS, sessionState.targetSeconds * 1000L)
                putExtra(EXTRA_PROGRESS_PERCENT, progressPct)
                putExtra(EXTRA_PROGRESS_CURRENT, progressSpec.progressCurrent)
                putExtra(EXTRA_PROGRESS_MAX, progressSpec.progressMax)
                putExtra(EXTRA_PROGRESS_SEGMENT_LENGTHS, progressSpec.segmentLengths)
                putExtra(EXTRA_PROGRESS_SEGMENT_COLORS, progressSpec.segmentColors)
                putExtra(EXTRA_ACCENT_COLOR, progressSpec.accentColor)
                putExtra(EXTRA_IS_SEC_MODE, true)
                putExtra(EXTRA_IS_STOPWATCH_MODE, false)
            }
            startForegroundCompat(appCtx, intent)
        }

        private fun startForegroundCompat(appCtx: Context, intent: Intent) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            }.onFailure {
                runCatching { appCtx.startService(intent) }
            }
        }

        fun acquireOrUpdate(
            context: Context,
            stageLabel: String = context.tr("수능 타종 타이머 진행 중", "CSAT Bell Timer Running"),
            remainingText: String = context.tr("전체화면 절전 방지 활성", "Fullscreen wake lock active")
        ) {
            syncTimerLiveState(
                context = context,
                sessionId = 0L,
                holdScreenWakeLock = true,
                keepCpuWakeLock = true,
                isTimerActive = false,
                isPaused = false,
                isFinished = false,
                stageTitle = stageLabel,
                contentText = remainingText,
                subText = context.tr("절전 방지 활성", "Wake lock active"),
                targetEndEpochMs = 0L,
                remainingStepMs = 0L,
                remainingTotalMs = 0L,
                progressPercent = 0,
                isSecMode = false,
                isStopwatchMode = false,
                asUpdateOnly = false
            )
        }

        fun updateStatus(
            context: Context,
            stageLabel: String,
            remainingText: String
        ) {
            syncTimerLiveState(
                context = context,
                sessionId = 0L,
                holdScreenWakeLock = true,
                keepCpuWakeLock = true,
                isTimerActive = false,
                isPaused = false,
                isFinished = false,
                stageTitle = stageLabel,
                contentText = remainingText,
                subText = context.tr("절전 방지 활성", "Wake lock active"),
                targetEndEpochMs = 0L,
                remainingStepMs = 0L,
                remainingTotalMs = 0L,
                progressPercent = 0,
                isSecMode = false,
                isStopwatchMode = false,
                asUpdateOnly = true
            )
        }

        fun release(context: Context, force: Boolean = false) {
            if (!force && TimerCoordinator.hasAnyActiveSession()) {
                return
            }
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, TimerWakeLockService::class.java).apply {
                action = ACTION_RELEASE
                putExtra(EXTRA_FORCE_RELEASE, force)
            }
            runCatching {
                appCtx.stopService(intent)
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var notificationManager: NotificationManager? = null
    private var cachedPendingOpenBell: PendingIntent? = null
    private var cachedPendingOpenStopwatch: PendingIntent? = null
    private var cachedPendingOpenStudyRecord: PendingIntent? = null
    private var cachedPendingTogglePause: PendingIntent? = null
    private var cachedPendingCancel: PendingIntent? = null
    private var cachedPendingDismissed: PendingIntent? = null
    private var cachedPendingStudyStart: PendingIntent? = null
    private var cachedPendingStudyTogglePause: PendingIntent? = null
    private var cachedPendingStudyCancelPrep: PendingIntent? = null
    private var cachedPendingStudyFinish: PendingIntent? = null
    private var cachedIconNotification: Icon? = null
    private var cachedTrackerAlarmIcon: Icon? = null
    private var cachedIconPlay: Icon? = null
    private var cachedIconPause: Icon? = null
    private var cachedIconCancel: Icon? = null

    private var screenWakeLock: PowerManager.WakeLock? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var isForegroundStarted: Boolean = false

    private var currentSessionId: Long = 0L
    private var userDismissedSession: Boolean = false
    private var currentHoldScreenWakeLock: Boolean = false
    private var currentKeepCpuWakeLock: Boolean = false
    private var currentIsTimerActive: Boolean = false
    private var currentIsPaused: Boolean = false
    private var currentIsFinished: Boolean = false
    private var currentStageLabel: String = trSys("수능 타종 타이머", "CSAT Bell Timer")
    private var currentContentText: String = trSys("타이머 대기 중", "Timer Standby")
    private var currentSubText: String = trSys("수능 타종 타이머", "CSAT Bell Timer")
    private var currentTargetEndEpochMs: Long = 0L
    private var currentRemainingStepMs: Long = 0L
    private var currentRemainingTotalMs: Long = 0L
    private var currentProgressPercent: Int = 0
    private var currentProgressCurrent: Int = 0
    private var currentProgressMax: Int = 60
    private var currentAccentColor: Int = 0xFF8B5CF6.toInt()
    private var currentSegmentLengths: IntArray = intArrayOf(60)
    private var currentSegmentColors: IntArray = intArrayOf(0xFF8B5CF6.toInt())
    private var currentSegmentFingerprint: String = "60:60@${0xFF8B5CF6.toInt()}"
    private var currentIsSecMode: Boolean = false
    private var currentIsStopwatchMode: Boolean = false
    @Volatile
    private var currentIsStudyMode: Boolean = false
    @Volatile
    private var currentStudyStatus: StudySessionStatus = StudySessionStatus.IDLE
    private var lastStudySyncSec: Long = -1L
    private var lastStudySyncStatus: StudySessionStatus = StudySessionStatus.IDLE
    private var anchoredChronometerBaseMs: Long = 0L
    private var lastRenderedNotificationKey: String = ""
    private var lastScreenOffMajorStateKey: String = ""
    private var lastMajorNotificationStateKey: String = ""
    private var lastPeriodicNotifyRealtimeMs: Long = 0L

    private var lastLoggedPromotedStateKey: String = ""
    private var lastAppliedLiveStyleName: String = "None"

    private val backgroundScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
    )
    private var backgroundAudioController: com.example.ui.screens.timer.CsatAudioController? = null
    private var backgroundBellJob: kotlinx.coroutines.Job? = null
    private val backgroundGson = com.google.gson.Gson()

    private fun stopStandaloneBackgroundBellSequence(stopAudio: Boolean) {
        backgroundBellJob?.cancel()
        backgroundBellJob = null
        if (stopAudio) {
            backgroundAudioController?.stopAll()
            TimerCoordinator.updateBackgroundBellSnapshot(null)
            if (!TimerCoordinator.hasRuntimeSessionActive.value) {
                TimerCoordinator.setCsatTimerActive(false)
            }
        }
    }

    private fun startStandaloneBackgroundBellSequence(intent: Intent) {
        stopStandaloneBackgroundBellSequence(stopAudio = true)
        val scheduleId = intent.getLongExtra(EXTRA_BELL_SCHEDULE_ID, -1L)
        val title = intent.getStringExtra(EXTRA_BELL_TITLE) ?: tr("타종 예약", "Bell Schedule")
        val configJson = intent.getStringExtra(EXTRA_BELL_CONFIG_JSON)
        val startNodeId = intent.getStringExtra(EXTRA_BELL_START_NODE_ID)?.takeIf { it.isNotBlank() }
        val volume = intent.getFloatExtra(EXTRA_BELL_VOLUME, 0.8f).coerceIn(0f, 1f)
        val vibrate = intent.getBooleanExtra(EXTRA_BELL_VIBRATE, true)

        val prefs = getSharedPreferences(com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        val rawCfg = configJson?.takeIf { it.isNotBlank() } ?: prefs.getString("customConfig", null)
        val parsedCfg = runCatching {
            if (!rawCfg.isNullOrBlank()) {
                backgroundGson.fromJson(rawCfg, com.example.ui.screens.timer.CsatSequenceConfig::class.java)
            } else null
        }.getOrNull()
        val validCfg = com.example.ui.screens.timer.CsatSequenceEngine.validateConfig(parsedCfg)

        prefs.edit()
            .putInt("bellSchemaVersion", com.example.ui.screens.timer.CsatTimerViewModel.BELL_SCHEMA_VERSION)
            .putString("customConfig", backgroundGson.toJson(validCfg))
            .putFloat("bellVolume", volume)
            .apply()

        val plan = if (startNodeId != null) {
            com.example.ui.screens.timer.CsatSequenceEngine.resolveTimetableStartPlan(validCfg, startNodeId)
                ?: com.example.ui.screens.timer.CsatSequenceEngine.resolveSequenceRowStartPlan(validCfg, 0)
        } else {
            com.example.ui.screens.timer.CsatSequenceEngine.resolveSequenceRowStartPlan(validCfg, 0)
        }
        val preset = plan?.preset ?: com.example.ui.screens.timer.CsatSequenceEngine.buildCustomSequencePreset(validCfg)
        val initialStepIdx = plan?.stepIndex ?: 0
        val initialOffsetSec = plan?.elapsedSec ?: 0.0

        val audioCtrl = backgroundAudioController ?: com.example.ui.screens.timer.CsatAudioController(
            applicationContext,
            backgroundScope
        ).also { backgroundAudioController = it }
        audioCtrl.setBellVolume(volume)

        val firedSteps = mutableSetOf<Int>()
        com.example.ui.screens.timer.CsatSequenceEngine.markPriorStepsFired(
            preset = preset,
            targetElapsedSec = initialOffsetSec,
            targetStepIndex = initialStepIdx,
            includeTargetStep = false,
            firedStepIndices = firedSteps
        )

        val startedRealtimeMs = android.os.SystemClock.elapsedRealtime()
        val sessionId = System.currentTimeMillis()
        val trigger = com.example.domain.alarm.BellReservationTrigger(
            scheduleId = scheduleId,
            title = title,
            sequenceConfigJson = backgroundGson.toJson(validCfg),
            startNodeId = startNodeId,
            volume = volume,
            vibrate = vibrate,
            triggerRealtimeMs = startedRealtimeMs,
            triggerEpochMs = sessionId
        )

        TimerCoordinator.setCsatTimerActive(true)
        // Fire the initial step's bell immediately
        val initialDecision = com.example.ui.screens.timer.CsatSequenceEngine.evaluateDueCues(
            preset = preset,
            elapsedSec = initialOffsetSec,
            firedStepIndices = firedSteps,
            preferredStepIndex = initialStepIdx
        )
        if (initialDecision?.bellCodeToPlay != null) {
            audioCtrl.playBell(initialDecision.bellCodeToPlay)
        }

        TimerCoordinator.updateBackgroundBellSnapshot(
            com.example.domain.alarm.BackgroundBellRuntimeSnapshot(
                trigger = trigger,
                initialElapsedSec = initialOffsetSec,
                initialStepIndex = initialStepIdx,
                startedAtRealtimeMs = startedRealtimeMs,
                firedStepIndices = firedSteps.toSet()
            )
        )

        val isKo = isKoreanLocale()
        val initialWindow = com.example.ui.screens.timer.CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps = preset.steps,
            currentStepIndex = initialStepIdx,
            presetStartSec = preset.startSec,
            presetEndSec = preset.endSec
        )
        val initialClockSec = preset.startSec + initialOffsetSec
        val initialRemStepMs = (kotlin.math.max(0.0, initialWindow.endClockSec - initialClockSec) * 1000.0).toLong().coerceAtLeast(0L)
        val initialRemTotalMs = ((preset.totalSec - initialOffsetSec) * 1000.0).toLong().coerceAtLeast(0L)
        val initialAmbientPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(this)
        val initialProgressSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = initialStepIdx,
            currentClockSec = initialClockSec,
            isFinished = false,
            displayWindow = initialWindow,
            ambientPalette = initialAmbientPalette
        )
        val initialTexts = CsatLiveUpdateBuilder.buildDisplayTexts(
            preset = preset,
            currentStepIndex = initialStepIdx,
            isPaused = false,
            isFinished = false,
            displayWindow = initialWindow,
            isKorean = isKo
        )
        applyStateValues(
            incomingSessionId = sessionId,
            holdScreenWakeLock = false,
            keepCpuWakeLock = true,
            isTimerActive = true,
            isPaused = false,
            isFinished = false,
            stageTitle = initialTexts.title,
            contentText = initialTexts.contentText,
            subText = initialTexts.subText,
            targetEndEpochMs = if (initialRemStepMs > 0L) System.currentTimeMillis() + initialRemStepMs else 0L,
            remainingStepMs = initialRemStepMs,
            remainingTotalMs = initialRemTotalMs,
            progressPercent = ((initialProgressSpec.progressCurrent * 100L) / initialProgressSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100),
            progressCurrent = initialProgressSpec.progressCurrent,
            progressMax = initialProgressSpec.progressMax,
            progressSegmentLengths = initialProgressSpec.segmentLengths,
            progressSegmentColors = initialProgressSpec.segmentColors,
            accentColor = initialProgressSpec.accentColor,
            isSecMode = initialRemStepMs in 1L..60_000L,
            isStopwatchMode = false
        )
        syncWakeLocks()
        postOrStartNotification(forcePost = true)

        backgroundBellJob = backgroundScope.launch {
            var pauseStartedRealtimeMs = 0L
            var totalPausedMs = 0L
            var lastSnapshotSec = -1L
            var lastBgStepIdx = initialStepIdx
            var lastBgProgressSyncSec = kotlin.math.max(0L, (preset.totalSec - initialOffsetSec).toLong())
            var wasPausedInLoop = false
            while (isActive) {
                if (TimerCoordinator.isCsatViewModelAttached.value) {
                    // CsatTimerViewModel has attached and will adopt the running session
                    backgroundBellJob = null
                    break
                }
                val nowRealtime = SystemClock.elapsedRealtime()
                if (currentIsPaused) {
                    if (pauseStartedRealtimeMs == 0L) {
                        pauseStartedRealtimeMs = nowRealtime
                        wasPausedInLoop = true
                        audioCtrl.pauseAllRunningAudio()
                    }
                    delay(800L)
                    continue
                } else if (pauseStartedRealtimeMs > 0L) {
                    totalPausedMs += (nowRealtime - pauseStartedRealtimeMs).coerceAtLeast(0L)
                    pauseStartedRealtimeMs = 0L
                    audioCtrl.resumeAllRunningAudio()
                }

                val activeElapsedMs = (nowRealtime - startedRealtimeMs - totalPausedMs).coerceAtLeast(0L)
                var elapsedSec = initialOffsetSec + (activeElapsedMs / 1000.0)
                var finished = false
                if (elapsedSec >= preset.totalSec.toDouble()) {
                    elapsedSec = preset.totalSec.toDouble()
                    finished = true
                }

                val decision = com.example.ui.screens.timer.CsatSequenceEngine.evaluateDueCues(
                    preset = preset,
                    elapsedSec = elapsedSec,
                    firedStepIndices = firedSteps
                )
                val playedBellNow = decision?.bellCodeToPlay != null
                if (playedBellNow) {
                    audioCtrl.playBell(decision!!.bellCodeToPlay)
                }

                val remTotalSec = if (finished) 0L else kotlin.math.max(0L, (preset.totalSec - elapsedSec).toLong())
                if (remTotalSec != lastSnapshotSec || playedBellNow || finished || wasPausedInLoop) {
                    lastSnapshotSec = remTotalSec
                    val effectiveStartedRealtime = nowRealtime - activeElapsedMs
                    TimerCoordinator.updateBackgroundBellSnapshot(
                        com.example.domain.alarm.BackgroundBellRuntimeSnapshot(
                            trigger = trigger,
                            initialElapsedSec = initialOffsetSec,
                            initialStepIndex = initialStepIdx,
                            startedAtRealtimeMs = effectiveStartedRealtime,
                            firedStepIndices = firedSteps.toSet(),
                            isPaused = currentIsPaused,
                            pausedElapsedSec = elapsedSec
                        )
                    )

                    val stepIdx = com.example.ui.screens.timer.CsatSequenceEngine.findActiveStepIndex(preset, elapsedSec)
                    val displayWindow = com.example.ui.screens.timer.CsatSequenceEngine.resolveRemainingDisplayWindow(
                        steps = preset.steps,
                        currentStepIndex = stepIdx,
                        presetStartSec = preset.startSec,
                        presetEndSec = preset.endSec
                    )
                    val activeStep = displayWindow.activeStep
                    val stepEndSec = displayWindow.endClockSec
                    val currentClockSec = preset.startSec + elapsedSec
                    val remStepSec = if (finished) 0.0 else kotlin.math.max(0.0, stepEndSec - currentClockSec)
                    val remStepMs = (remStepSec * 1000.0).toLong().coerceAtLeast(0L)
                    val remTotalMs = remTotalSec * 1000L

                    TimerCoordinator.updateSnapshot(
                        isRunning = !finished,
                        isPaused = false,
                        totalSeconds = preset.totalSec.toLong(),
                        remainingSeconds = remTotalSec,
                        label = activeStep?.subject ?: preset.subject
                    )

                    val stepChanged = stepIdx != lastBgStepIdx
                    val bgAmbientPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(this@TimerWakeLockService)
                    val progressSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
                        preset = preset,
                        currentStepIndex = stepIdx,
                        currentClockSec = currentClockSec,
                        isFinished = finished,
                        displayWindow = displayWindow,
                        ambientPalette = bgAmbientPalette
                    )
                    val shouldRefreshNotification = playedBellNow ||
                        stepChanged ||
                        finished ||
                        wasPausedInLoop ||
                        lastBgProgressSyncSec < 0L ||
                        abs(lastBgProgressSyncSec - remTotalSec) >= progressSpec.syncIntervalSec

                    if (shouldRefreshNotification) {
                        lastBgStepIdx = stepIdx
                        lastBgProgressSyncSec = remTotalSec
                        val resumedNow = wasPausedInLoop
                        wasPausedInLoop = false

                        val isKoTick = isKoreanLocale()
                        val displayTexts = CsatLiveUpdateBuilder.buildDisplayTexts(
                            preset = preset,
                            currentStepIndex = stepIdx,
                            isPaused = false,
                            isFinished = finished,
                            displayWindow = displayWindow,
                            isKorean = isKoTick
                        )
                        val progressPct = if (finished) {
                            100
                        } else {
                            ((progressSpec.progressCurrent * 100L) / progressSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                        }
                        applyStateValues(
                            incomingSessionId = sessionId,
                            holdScreenWakeLock = false,
                            keepCpuWakeLock = !finished,
                            isTimerActive = true,
                            isPaused = false,
                            isFinished = finished,
                            stageTitle = displayTexts.title,
                            contentText = displayTexts.contentText,
                            subText = displayTexts.subText,
                            targetEndEpochMs = if (!finished && remStepMs > 0L) System.currentTimeMillis() + remStepMs else 0L,
                            remainingStepMs = remStepMs,
                            remainingTotalMs = remTotalMs,
                            progressPercent = progressPct,
                            progressCurrent = progressSpec.progressCurrent,
                            progressMax = progressSpec.progressMax,
                            progressSegmentLengths = progressSpec.segmentLengths,
                            progressSegmentColors = progressSpec.segmentColors,
                            accentColor = progressSpec.accentColor,
                            isSecMode = remStepSec in 0.01..60.0,
                            isStopwatchMode = false
                        )
                        syncWakeLocks()
                        postOrStartNotification(forcePost = finished || playedBellNow || stepChanged || resumedNow)
                    }
                }

                if (finished) {
                    TimerCoordinator.updateBackgroundBellSnapshot(null)
                    break
                }
                val msToNextWholeSec = (1000L - (activeElapsedMs % 1000L)).coerceIn(140L, 1000L)
                delay(msToNextWholeSec)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val initialPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(this)
        currentAccentColor = initialPalette.accentColor
        currentSegmentColors = intArrayOf(initialPalette.accentColor)
        initNotificationResourceCache()
        ensureNotificationChannel()
        observeStudySessionFlows()
    }

    private fun observeStudySessionFlows() {
        val controller = AppContainer.get(applicationContext).studySessionController
        backgroundScope.launch {
            controller.state.collectLatest { sessionState ->
                if (!currentIsStudyMode) return@collectLatest
                if (!sessionState.isLiveUpdateVisible) {
                    if (!TimerCoordinator.hasAnyActiveSession()) {
                        mainHandler.post {
                            if (currentIsStudyMode && !TimerCoordinator.hasAnyActiveSession()) {
                                stopStudyForegroundAndSelf()
                            }
                        }
                    }
                    return@collectLatest
                }
                val totalSec = sessionState.totalElapsedSeconds
                val statusChanged = sessionState.status != lastStudySyncStatus
                val overtimeCrossed = totalSec == sessionState.targetSeconds
                val periodicDue = lastStudySyncSec < 0L || abs(totalSec - lastStudySyncSec) >= CsatLiveUpdateBuilder.MIN_PERIODIC_SYNC_SEC
                if (statusChanged || overtimeCrossed || periodicDue) {
                    lastStudySyncStatus = sessionState.status
                    lastStudySyncSec = totalSec
                    mainHandler.post {
                        if (currentIsStudyMode) {
                            applyStudySessionStateAndPost(sessionState, forcePost = statusChanged || overtimeCrossed)
                        }
                    }
                }
            }
        }
        backgroundScope.launch {
            controller.goalReachedEvents.collect { reachedState ->
                handleGoalReachedAlert(reachedState)
            }
        }
    }

    private fun handleGoalReachedAlert(reachedState: StudySessionState) {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        when (am?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> {
                runCatching {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    RingtoneManager.getRingtone(applicationContext, uri)?.play()
                }
                vibrateOnceForGoal()
            }
            AudioManager.RINGER_MODE_VIBRATE -> {
                vibrateOnceForGoal()
            }
            else -> {
                // 무음 모드(RINGER_MODE_SILENT): 소리/진동 없이 알림만 조용히 1회 갱신
            }
        }
        mainHandler.post {
            if (currentIsStudyMode && reachedState.isLiveUpdateVisible) {
                applyStudySessionStateAndPost(reachedState, forcePost = true)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateOnceForGoal() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(280L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(280L)
            }
        }
    }

    private fun applyStudySessionStateAndPost(
        sessionState: StudySessionState,
        forcePost: Boolean
    ) {
        if (!sessionState.isLiveUpdateVisible) {
            if (!TimerCoordinator.hasAnyActiveSession()) {
                stopStudyForegroundAndSelf()
            }
            return
        }
        currentIsStudyMode = true
        currentStudyStatus = sessionState.status
        val isKo = isKoreanLocale()
        val ambientPalette = CsatLiveUpdateBuilder.resolveAmbientPalette(this)
        val progressSpec = CsatLiveUpdateBuilder.buildGoalProgressSpec(
            elapsedSeconds = sessionState.totalElapsedSeconds,
            targetSeconds = sessionState.targetSeconds,
            ambientPalette = ambientPalette
        )
        val texts = CsatLiveUpdateBuilder.buildStudyLiveTexts(
            label = sessionState.label,
            status = sessionState.status,
            totalElapsedSeconds = sessionState.totalElapsedSeconds,
            targetSeconds = sessionState.targetSeconds,
            isKorean = isKo
        )
        val isRunning = sessionState.status == StudySessionStatus.RUNNING
        val isPaused = sessionState.status == StudySessionStatus.PAUSED
        val targetBaseMs = if (isRunning) {
            System.currentTimeMillis() - (sessionState.totalElapsedSeconds * 1000L)
        } else {
            0L
        }
        val progressPct = ((progressSpec.progressCurrent * 100L) / progressSpec.progressMax.coerceAtLeast(1)).toInt().coerceIn(0, 100)
        val numericSessionId = (sessionState.sessionId?.hashCode()?.toLong() ?: 1L).let {
            if (it == 0L) 1L else abs(it)
        }
        applyStateValues(
            incomingSessionId = numericSessionId,
            holdScreenWakeLock = false,
            keepCpuWakeLock = isRunning,
            isTimerActive = true,
            isPaused = isPaused,
            isFinished = false,
            stageTitle = texts.title,
            contentText = texts.contentText,
            subText = texts.subText,
            targetEndEpochMs = targetBaseMs,
            remainingStepMs = sessionState.totalElapsedSeconds * 1000L,
            remainingTotalMs = sessionState.targetSeconds * 1000L,
            progressPercent = progressPct,
            progressCurrent = progressSpec.progressCurrent,
            progressMax = progressSpec.progressMax,
            progressSegmentLengths = progressSpec.segmentLengths,
            progressSegmentColors = progressSpec.segmentColors,
            accentColor = progressSpec.accentColor,
            isSecMode = true,
            isStopwatchMode = false
        )
        lastStudySyncStatus = sessionState.status
        lastStudySyncSec = sessionState.totalElapsedSeconds
        syncWakeLocks()
        postOrStartNotification(forcePost = forcePost)
    }

    private fun studyRecordMainDestinationIntent(studyAction: String? = null): Intent {
        val destKey = AllServicesDestination.Learning(LearningManagementItemId.STUDY_RECORD).serialize()
        return AllServicesActivityLauncher.mainAllServicesDestinationIntent(this, destKey).apply {
            if (!studyAction.isNullOrBlank()) {
                putExtra(EXTRA_STUDY_ACTION, studyAction)
            }
        }
    }

    private fun openStudyRecordScreen() {
        runCatching {
            startActivity(studyRecordMainDestinationIntent())
        }
    }

    private fun stopStudyForegroundAndSelf() {
        currentIsStudyMode = false
        currentStudyStatus = StudySessionStatus.IDLE
        lastStudySyncSec = -1L
        lastStudySyncStatus = StudySessionStatus.IDLE
        releaseAllWakeLocks()
        stopForegroundCompat()
        stopSelf()
    }

    private fun initNotificationResourceCache() {
        cachedPendingOpenBell = EntryIntents.pending(
            context = this,
            entry = FeatureEntry.BELL,
            requestCode = 41030
        )
        cachedPendingOpenStopwatch = EntryIntents.pending(
            context = this,
            entry = FeatureEntry.STOPWATCH,
            requestCode = 41034
        )
        cachedPendingOpenStudyRecord = PendingIntent.getActivity(
            this,
            41035,
            studyRecordMainDestinationIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingTogglePause = PendingIntent.getService(
            this,
            41031,
            Intent(this, TimerWakeLockService::class.java).apply {
                action = ACTION_NOTIF_TOGGLE_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingCancel = PendingIntent.getService(
            this,
            41032,
            Intent(this, TimerWakeLockService::class.java).apply {
                action = ACTION_NOTIF_CANCEL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingDismissed = PendingIntent.getService(
            this,
            41033,
            Intent(this, TimerWakeLockService::class.java).apply {
                action = ACTION_NOTIF_DISMISSED
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingStudyStart = PendingIntent.getService(
            this,
            41036,
            Intent(this, TimerWakeLockService::class.java).apply {
                action = ACTION_STUDY_START
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingStudyTogglePause = PendingIntent.getService(
            this,
            41037,
            Intent(this, TimerWakeLockService::class.java).apply {
                action = ACTION_STUDY_TOGGLE_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingStudyCancelPrep = PendingIntent.getActivity(
            this,
            41038,
            studyRecordMainDestinationIntent(STUDY_ACTION_CANCEL_PREP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedPendingStudyFinish = PendingIntent.getActivity(
            this,
            41039,
            studyRecordMainDestinationIntent(STUDY_ACTION_FINISH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        cachedIconNotification = Icon.createWithResource(this, R.drawable.ic_notification)
        cachedTrackerAlarmIcon = Icon.createWithResource(this, R.drawable.ic_live_tracker_alarm)
        cachedIconPlay = Icon.createWithResource(this, android.R.drawable.ic_media_play)
        cachedIconPause = Icon.createWithResource(this, android.R.drawable.ic_media_pause)
        cachedIconCancel = Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel)
    }

    private fun enqueueDirectLiveUpdate(
        sessionId: Long,
        holdScreenWakeLock: Boolean,
        keepCpuWakeLock: Boolean,
        isTimerActive: Boolean,
        isPaused: Boolean,
        isFinished: Boolean,
        stageTitle: String,
        contentText: String,
        subText: String,
        targetEndEpochMs: Long,
        remainingStepMs: Long,
        remainingTotalMs: Long,
        progressPercent: Int,
        progressCurrent: Int?,
        progressMax: Int?,
        progressSegmentLengths: IntArray?,
        progressSegmentColors: IntArray?,
        accentColor: Int?,
        isSecMode: Boolean,
        isStopwatchMode: Boolean
    ) {
        val applyBlock = {
            if (activeInstance === this) {
                stopStandaloneBackgroundBellSequence(stopAudio = false)
                val wakeLockChanged =
                    holdScreenWakeLock != currentHoldScreenWakeLock ||
                        keepCpuWakeLock != currentKeepCpuWakeLock
                applyStateValues(
                    incomingSessionId = sessionId,
                    holdScreenWakeLock = holdScreenWakeLock,
                    keepCpuWakeLock = keepCpuWakeLock,
                    isTimerActive = isTimerActive,
                    isPaused = isPaused,
                    isFinished = isFinished,
                    stageTitle = stageTitle,
                    contentText = contentText,
                    subText = subText,
                    targetEndEpochMs = targetEndEpochMs,
                    remainingStepMs = remainingStepMs,
                    remainingTotalMs = remainingTotalMs,
                    progressPercent = progressPercent,
                    progressCurrent = progressCurrent,
                    progressMax = progressMax,
                    progressSegmentLengths = progressSegmentLengths,
                    progressSegmentColors = progressSegmentColors,
                    accentColor = accentColor,
                    isSecMode = isSecMode,
                    isStopwatchMode = isStopwatchMode
                )
                if (wakeLockChanged) {
                    syncWakeLocks()
                }
                if (!currentHoldScreenWakeLock && !currentKeepCpuWakeLock && (!currentIsTimerActive || userDismissedSession)) {
                    releaseAllWakeLocks()
                    stopForegroundCompat()
                    stopSelf()
                } else {
                    postOrStartNotification(forcePost = false)
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyBlock()
        } else {
            mainHandler.post(applyBlock)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (TimerCoordinator.hasAnyActiveSession()) {
                syncWakeLocks()
                postOrStartNotification(forcePost = false)
                return START_STICKY
            }
            stopStandaloneBackgroundBellSequence(stopAudio = true)
            releaseAllWakeLocks()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_START_BACKGROUND_BELL -> {
                startStandaloneBackgroundBellSequence(intent)
                return START_STICKY
            }

            ACTION_RELEASE -> {
                val forceRelease = intent.getBooleanExtra(EXTRA_FORCE_RELEASE, false)
                if (!forceRelease && TimerCoordinator.hasAnyActiveSession()) {
                    postOrStartNotification(forcePost = false)
                    return START_STICKY
                }
                stopStandaloneBackgroundBellSequence(stopAudio = true)
                releaseAllWakeLocks()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_NOTIF_CANCEL -> {
                stopStandaloneBackgroundBellSequence(stopAudio = true)
                if (currentIsStopwatchMode) {
                    runCatching {
                        val container = com.example.data.local.AppContainer.get(applicationContext)
                        container.ensureAsync(com.example.data.local.AppContainer.Need.TIMER_SESSION)
                        container.timerRuntimeController.launchCancelStopwatch()
                    }
                }
                TimerCoordinator.setCsatTimerActive(false)
                TimerCoordinator.dispatchCsatTimerCommand(this, "CANCEL", currentStageLabel)
                releaseAllWakeLocks()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_NOTIF_TOGGLE_PAUSE -> {
                if (currentIsTimerActive && !currentIsFinished) {
                    val nextPaused = !currentIsPaused
                    currentIsPaused = nextPaused
                    if (!nextPaused) {
                        currentTargetEndEpochMs = if (currentIsStopwatchMode) {
                            System.currentTimeMillis() - currentRemainingStepMs.coerceAtLeast(0L)
                        } else if (currentRemainingStepMs > 0L) {
                            System.currentTimeMillis() + currentRemainingStepMs
                        } else {
                            0L
                        }
                        anchoredChronometerBaseMs = currentTargetEndEpochMs
                        currentContentText = currentContentText
                            .removeSuffix(" · 일시정지")
                            .removeSuffix(" · Paused")
                    } else {
                        anchoredChronometerBaseMs = 0L
                        val pausedSuffix = tr(" · 일시정지", " · Paused")
                        if (!currentContentText.endsWith(pausedSuffix)) {
                            currentContentText += pausedSuffix
                        }
                        currentSubText = tr("일시정지됨", "Paused")
                    }
                    TimerCoordinator.dispatchCsatTimerCommand(this, "TOGGLE_PAUSE", currentStageLabel)
                    syncWakeLocks()
                    postOrStartNotification(forcePost = true)
                }
                return START_STICKY
            }

            ACTION_STUDY_SYNC -> {
                stopStandaloneBackgroundBellSequence(stopAudio = false)
                currentIsStudyMode = true
                val statusName = intent.getStringExtra(EXTRA_STUDY_STATUS)
                currentStudyStatus = runCatching { StudySessionStatus.valueOf(statusName.orEmpty()) }
                    .getOrDefault(StudySessionStatus.PREPARED)
                applyIntentState(intent)
                val latestState = AppContainer.get(applicationContext).studySessionController.state.value
                if (latestState.isLiveUpdateVisible) {
                    applyStudySessionStateAndPost(latestState, forcePost = true)
                } else {
                    syncWakeLocks()
                    postOrStartNotification(forcePost = true)
                }
                return START_STICKY
            }

            ACTION_STUDY_START -> {
                backgroundScope.launch {
                    val controller = AppContainer.get(applicationContext).studySessionController
                    val updated = controller.startPreparedSession()
                    if (updated != null) {
                        mainHandler.post { applyStudySessionStateAndPost(updated, forcePost = true) }
                    }
                }
                return START_STICKY
            }

            ACTION_STUDY_TOGGLE_PAUSE -> {
                backgroundScope.launch {
                    val controller = AppContainer.get(applicationContext).studySessionController
                    val updated = controller.togglePauseResume()
                    if (updated != null) {
                        mainHandler.post { applyStudySessionStateAndPost(updated, forcePost = true) }
                    }
                }
                return START_STICKY
            }

            ACTION_STUDY_CANCEL_PREP -> {
                backgroundScope.launch {
                    val controller = AppContainer.get(applicationContext).studySessionController
                    controller.cancelPreparedSession()
                    mainHandler.post {
                        openStudyRecordScreen()
                        stopStudyForegroundAndSelf()
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_STUDY_FINISH -> {
                backgroundScope.launch {
                    val controller = AppContainer.get(applicationContext).studySessionController
                    controller.finishSessionToPendingResult()
                    mainHandler.post {
                        openStudyRecordScreen()
                        stopStudyForegroundAndSelf()
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_NOTIF_DISMISSED -> {
                val studyVisible = currentIsStudyMode &&
                    AppContainer.get(applicationContext).studySessionController.state.value.isLiveUpdateVisible
                if (studyVisible) {
                    userDismissedSession = false
                    postOrStartNotification(forcePost = true)
                    return START_STICKY
                }
                userDismissedSession = true
                if (!currentHoldScreenWakeLock && !currentKeepCpuWakeLock) {
                    releaseAllWakeLocks()
                    stopForegroundCompat()
                    stopSelf()
                    return START_NOT_STICKY
                }
                postOrStartNotification(forcePost = true)
                return START_STICKY
            }

            ACTION_SYNC, ACTION_ACQUIRE, ACTION_UPDATE -> {
                currentIsStudyMode = false
                currentStudyStatus = StudySessionStatus.IDLE
                stopStandaloneBackgroundBellSequence(stopAudio = false)
                applyIntentState(intent)
                syncWakeLocks()
                if (!currentHoldScreenWakeLock && !currentKeepCpuWakeLock && (!currentIsTimerActive || userDismissedSession)) {
                    releaseAllWakeLocks()
                    stopForegroundCompat()
                    stopSelf()
                    return START_NOT_STICKY
                }
                postOrStartNotification(forcePost = intent.action != ACTION_UPDATE)
                return START_STICKY
            }

            else -> {
                applyIntentState(intent)
                syncWakeLocks()
                postOrStartNotification(forcePost = true)
                return START_STICKY
            }
        }
    }

    private fun applyStateValues(
        incomingSessionId: Long,
        holdScreenWakeLock: Boolean,
        keepCpuWakeLock: Boolean,
        isTimerActive: Boolean,
        isPaused: Boolean,
        isFinished: Boolean,
        stageTitle: String?,
        contentText: String?,
        subText: String?,
        targetEndEpochMs: Long?,
        remainingStepMs: Long?,
        remainingTotalMs: Long?,
        progressPercent: Int?,
        progressCurrent: Int? = null,
        progressMax: Int? = null,
        progressSegmentLengths: IntArray? = null,
        progressSegmentColors: IntArray? = null,
        accentColor: Int? = null,
        isSecMode: Boolean?,
        isStopwatchMode: Boolean?
    ) {
        var resetChronometerAnchor = false
        if (incomingSessionId != 0L && incomingSessionId != currentSessionId) {
            currentSessionId = incomingSessionId
            userDismissedSession = false
            resetChronometerAnchor = true
        }

        val prevPaused = currentIsPaused
        val prevFinished = currentIsFinished
        val prevStopwatch = currentIsStopwatchMode
        val prevStage = currentStageLabel

        currentHoldScreenWakeLock = holdScreenWakeLock
        currentKeepCpuWakeLock = keepCpuWakeLock
        currentIsTimerActive = isTimerActive
        currentIsPaused = isPaused
        currentIsFinished = isFinished

        if (stageTitle != null) currentStageLabel = stageTitle
        if (contentText != null) currentContentText = contentText
        if (subText != null) currentSubText = subText
        if (targetEndEpochMs != null) currentTargetEndEpochMs = targetEndEpochMs
        if (remainingStepMs != null) currentRemainingStepMs = remainingStepMs
        if (remainingTotalMs != null) currentRemainingTotalMs = remainingTotalMs
        if (progressPercent != null) currentProgressPercent = progressPercent.coerceIn(0, 100)
        if (accentColor != null) currentAccentColor = accentColor

        if (progressSegmentLengths != null &&
            progressSegmentColors != null &&
            progressSegmentLengths.isNotEmpty() &&
            progressSegmentLengths.size == progressSegmentColors.size
        ) {
            currentSegmentLengths = progressSegmentLengths
            currentSegmentColors = progressSegmentColors
            val segSum = progressSegmentLengths.sum().coerceAtLeast(1)
            currentProgressMax = (progressMax ?: segSum).coerceAtLeast(segSum)
            currentSegmentFingerprint = buildString(64) {
                append(currentProgressMax).append(':')
                for (i in progressSegmentLengths.indices) {
                    if (i > 0) append(',')
                    append(progressSegmentLengths[i]).append('@').append(progressSegmentColors[i])
                }
            }
        } else if (progressMax != null && progressMax > 0) {
            currentProgressMax = progressMax
        }

        if (progressCurrent != null && progressCurrent >= 0) {
            currentProgressCurrent = progressCurrent.coerceIn(0, currentProgressMax.coerceAtLeast(1))
        } else if (progressPercent != null && currentProgressMax > 0) {
            currentProgressCurrent = ((currentProgressPercent.toLong() * currentProgressMax.toLong()) / 100L)
                .toInt()
                .coerceIn(0, currentProgressMax)
        }

        if (isSecMode != null) currentIsSecMode = isSecMode
        if (isStopwatchMode != null) currentIsStopwatchMode = isStopwatchMode

        if (prevPaused != currentIsPaused ||
            prevFinished != currentIsFinished ||
            prevStopwatch != currentIsStopwatchMode ||
            prevStage != currentStageLabel
        ) {
            resetChronometerAnchor = true
        }

        if (currentTargetEndEpochMs <= 0L || currentIsPaused || currentIsFinished) {
            anchoredChronometerBaseMs = 0L
        } else if (resetChronometerAnchor || anchoredChronometerBaseMs <= 0L || abs(currentTargetEndEpochMs - anchoredChronometerBaseMs) > 1200L) {
            anchoredChronometerBaseMs = currentTargetEndEpochMs
        }
    }

    private fun applyIntentState(intent: Intent) {
        applyStateValues(
            incomingSessionId = intent.getLongExtra(EXTRA_SESSION_ID, currentSessionId),
            holdScreenWakeLock = intent.getBooleanExtra(EXTRA_HOLD_WAKELOCK, currentHoldScreenWakeLock),
            keepCpuWakeLock = intent.getBooleanExtra(EXTRA_KEEP_CPU_WAKELOCK, currentKeepCpuWakeLock),
            isTimerActive = intent.getBooleanExtra(EXTRA_IS_TIMER_ACTIVE, currentIsTimerActive),
            isPaused = intent.getBooleanExtra(EXTRA_IS_PAUSED, currentIsPaused),
            isFinished = intent.getBooleanExtra(EXTRA_IS_FINISHED, currentIsFinished),
            stageTitle = intent.getStringExtra(EXTRA_STAGE_LABEL),
            contentText = intent.getStringExtra(EXTRA_REMAINING_TEXT),
            subText = intent.getStringExtra(EXTRA_SUB_TEXT),
            targetEndEpochMs = if (intent.hasExtra(EXTRA_TARGET_END_EPOCH_MS)) intent.getLongExtra(EXTRA_TARGET_END_EPOCH_MS, 0L) else null,
            remainingStepMs = if (intent.hasExtra(EXTRA_REMAINING_STEP_MS)) intent.getLongExtra(EXTRA_REMAINING_STEP_MS, 0L) else null,
            remainingTotalMs = if (intent.hasExtra(EXTRA_REMAINING_TOTAL_MS)) intent.getLongExtra(EXTRA_REMAINING_TOTAL_MS, 0L) else null,
            progressPercent = if (intent.hasExtra(EXTRA_PROGRESS_PERCENT)) intent.getIntExtra(EXTRA_PROGRESS_PERCENT, 0) else null,
            progressCurrent = if (intent.hasExtra(EXTRA_PROGRESS_CURRENT)) intent.getIntExtra(EXTRA_PROGRESS_CURRENT, 0) else null,
            progressMax = if (intent.hasExtra(EXTRA_PROGRESS_MAX)) intent.getIntExtra(EXTRA_PROGRESS_MAX, 0) else null,
            progressSegmentLengths = intent.getIntArrayExtra(EXTRA_PROGRESS_SEGMENT_LENGTHS),
            progressSegmentColors = intent.getIntArrayExtra(EXTRA_PROGRESS_SEGMENT_COLORS),
            accentColor = if (intent.hasExtra(EXTRA_ACCENT_COLOR)) intent.getIntExtra(EXTRA_ACCENT_COLOR, currentAccentColor) else null,
            isSecMode = if (intent.hasExtra(EXTRA_IS_SEC_MODE)) intent.getBooleanExtra(EXTRA_IS_SEC_MODE, false) else null,
            isStopwatchMode = if (intent.hasExtra(EXTRA_IS_STOPWATCH_MODE)) intent.getBooleanExtra(EXTRA_IS_STOPWATCH_MODE, false) else null
        )
    }

    override fun onDestroy() {
        stopStandaloneBackgroundBellSequence(stopAudio = true)
        backgroundAudioController?.release()
        backgroundAudioController = null
        if (activeInstance === this) {
            activeInstance = null
        }
        mainHandler.removeCallbacksAndMessages(null)
        releaseAllWakeLocks()
        isForegroundStarted = false
        lastRenderedNotificationKey = ""
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (backgroundBellJob?.isActive == true) {
            super.onTaskRemoved(rootIntent)
            return
        }
        releaseAllWakeLocks()
        stopForegroundCompat()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    @Suppress("DEPRECATION")
    private fun syncWakeLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return

        if (currentHoldScreenWakeLock) {
            try {
                val sLock = screenWakeLock ?: pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE,
                    "$WAKELOCK_TAG:Screen"
                ).apply {
                    setReferenceCounted(false)
                    screenWakeLock = this
                }
                if (!sLock.isHeld) {
                    sLock.acquire(MAX_SESSION_TIMEOUT_MS)
                }
            } catch (_: Throwable) {
            }
        } else {
            releaseScreenWakeLock()
        }

        if (currentHoldScreenWakeLock || currentKeepCpuWakeLock) {
            try {
                val cLock = cpuWakeLock ?: pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "$WAKELOCK_TAG:Cpu"
                ).apply {
                    setReferenceCounted(false)
                    cpuWakeLock = this
                }
                if (!cLock.isHeld) {
                    cLock.acquire(MAX_SESSION_TIMEOUT_MS)
                }
            } catch (_: Throwable) {
            }
        } else {
            releaseCpuWakeLock()
        }
    }

    private fun releaseScreenWakeLock() {
        try {
            screenWakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Throwable) {
        } finally {
            screenWakeLock = null
        }
    }

    private fun releaseCpuWakeLock() {
        try {
            cpuWakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Throwable) {
        } finally {
            cpuWakeLock = null
        }
    }

    private fun releaseAllWakeLocks() {
        releaseScreenWakeLock()
        releaseCpuWakeLock()
    }

    private fun postOrStartNotification(forcePost: Boolean = false) {
        val safeTitle = currentStageLabel.ifBlank { if (currentIsStopwatchMode) tr("스톱워치", "Stopwatch") else tr("수능 타종 타이머", "CSAT Bell Timer") }
        val safeContent = currentContentText.ifBlank { tr("진행 중", "Running") }
        val safeSub = currentSubText.ifBlank { if (currentIsStopwatchMode) tr("스톱워치", "Stopwatch") else tr("수능 타종 타이머", "CSAT Bell Timer") }
        val liveEnabled = isLiveNotificationsEnabled()
        // SDK 36.0 / 36.1 / 37+ 통일 Live Update 경로 적용; SDK 35 이하만 일반 알림으로 분류
        val applyLiveUpdate = LiveUpdateSupport.isLiveUpdateSupported &&
            liveEnabled &&
            currentIsTimerActive &&
            !userDismissedSession
        val chronometerAnchor = anchoredChronometerBaseMs
        val activeChronometerRunning = currentIsTimerActive &&
            !userDismissedSession &&
            !currentIsPaused &&
            !currentIsFinished &&
            chronometerAnchor > 0L &&
            (currentIsStopwatchMode || currentIsStudyMode || currentRemainingStepMs > 0L)
        val chipText = if (activeChronometerRunning) "" else computeChipText()

        val majorStateKey = "${applyLiveUpdate}|${currentIsTimerActive}|${currentIsPaused}|${currentIsFinished}|${currentIsStopwatchMode}|${currentIsStudyMode}|${currentStudyStatus}|${safeTitle}|${safeContent}|${safeSub}|${currentAccentColor}"
        val isMajorChange = majorStateKey != lastMajorNotificationStateKey
        val nowRt = SystemClock.elapsedRealtime()

        // Android 16 Live Update 스팸 방지(Anti-throttling):
        // 주요 상태(단계/일시정지/종료/앰비언트 테마) 변화가 없는 일반 진행률 갱신은 최소 15초 간격을 강제해 승격 강등을 차단합니다.
        if (!forcePost && isForegroundStarted && !isMajorChange) {
            val elapsedSinceLastNotify = nowRt - lastPeriodicNotifyRealtimeMs
            if (elapsedSinceLastNotify in 0L until MIN_PERIODIC_NOTIFY_INTERVAL_MS) {
                return
            }
        }

        val isScreenOn = AppStateManager.isScreenInteractiveNow()
        if (!isScreenOn && !forcePost && isForegroundStarted && majorStateKey == lastScreenOffMajorStateKey) {
            return
        }

        val renderKey = buildString(180) {
            append(applyLiveUpdate).append('|')
            append(currentIsTimerActive).append('|')
            append(currentIsPaused).append('|')
            append(currentIsFinished).append('|')
            append(currentIsStopwatchMode).append('|')
            append(currentIsStudyMode).append('|')
            append(currentStudyStatus).append('|')
            append(safeTitle).append('|')
            append(safeContent).append('|')
            append(safeSub).append('|')
            append(chipText).append('|')
            append(currentAccentColor).append('|')
            append(currentProgressCurrent).append('/').append(currentProgressMax).append('|')
            append(currentSegmentFingerprint).append('|')
            append(chronometerAnchor)
        }

        if (!forcePost && isForegroundStarted && renderKey == lastRenderedNotificationKey) {
            return
        }
        lastRenderedNotificationKey = renderKey
        lastScreenOffMajorStateKey = majorStateKey
        lastMajorNotificationStateKey = majorStateKey
        lastPeriodicNotifyRealtimeMs = nowRt

        val notification = buildNotification(
            safeTitle = safeTitle,
            safeContent = safeContent,
            safeSub = safeSub,
            applyLiveUpdate = applyLiveUpdate,
            activeChronometerRunning = activeChronometerRunning,
            chipText = chipText,
            chronometerBaseMs = chronometerAnchor
        )
        val nm = notificationManager ?: (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.also {
            notificationManager = it
        }
        if (!isForegroundStarted) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isForegroundStarted = true
            }.onFailure {
                runCatching { nm?.notify(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching {
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }

        if (applyLiveUpdate && Build.VERSION.SDK_INT >= 36) {
            val stateKey = "${applyLiveUpdate}|${currentIsTimerActive}|${currentIsPaused}|${currentIsFinished}|${currentIsStopwatchMode}|${currentSessionId}|${safeTitle}"
            if (stateKey != lastLoggedPromotedStateKey) {
                lastLoggedPromotedStateKey = stateKey
                logRuntimePromotionStatus(notification)
            }
        }
    }

    private fun logRuntimePromotionStatus(notification: Notification) {
        if (!LiveUpdateSupport.canRequestPromotion) {
            return
        }
        val nm = notificationManager ?: getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val canPostPromoted = LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
        val hasPromotableChars = LiveUpdateSupport.hasPromotableCharacteristicsSafely(notification)
        val isFlagPromoted = isCurrentlyPromotedOngoing(this)
        val activeChannelId = if (currentIsStopwatchMode || currentIsStudyMode) {
            NotificationSpec.CHANNEL_STOPWATCH_LIVE
        } else {
            CHANNEL_ID
        }
        val issues = AlarmExecutionService.verifyLiveUpdateReadiness(this, notification, activeChannelId)
        lastTimerReadinessIssues = issues
        val summary = if (issues.isEmpty()) "PASS" else "FAIL(${issues.size}: ${issues.joinToString(", ")})"
        val deviceProfile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(this)
        PlaybackLogger.logEventIfEnabled(
            this,
            "TIMER_LIVE_UPDATE_CHECK",
            "LiveUpdate 점검=$summary | style=$lastAppliedLiveStyleName | canPostPromoted=$canPostPromoted | hasPromotableCharacteristics=$hasPromotableChars | FLAG_PROMOTED_ONGOING(T0)=$isFlagPromoted | progress=$currentProgressCurrent/$currentProgressMax | DEVICE=[${deviceProfile.toLogSummary()}]"
        )
        LiveUpdateLogcatInspector.scheduleDelayedPromotionVerification(
            context = this,
            notificationId = NOTIFICATION_ID,
            channelId = activeChannelId,
            sourceTag = "TimerWakeLockService",
            postedNotification = notification,
            initialFlagPromoted = isFlagPromoted,
            readinessSummary = summary
        )
    }

    private fun stopForegroundCompat() {
        isForegroundStarted = false
        lastRenderedNotificationKey = ""
        lastScreenOffMajorStateKey = ""
        lastMajorNotificationStateKey = ""
        lastPeriodicNotifyRealtimeMs = 0L
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        val nm = notificationManager ?: getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        runCatching { nm?.cancel(NOTIFICATION_ID) }
    }

    private fun ensureNotificationChannel() {
        NotificationChannels.ensureAll(this)
    }

    private fun isLiveNotificationsEnabled(): Boolean {
        val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val userEnabled = prefs.getBoolean("live_notifications_enabled", true)
        val devDisabled = prefs.getBoolean("dev_disable_live_notifications", false)
        return userEnabled && !devDisabled
    }

    private fun computeChipText(): String {
        val rawChipText = if (currentIsStudyMode) {
            when (currentStudyStatus) {
                StudySessionStatus.PREPARED -> tr("준비", "Ready")
                StudySessionStatus.PAUSED -> tr("일시정지", "Paused")
                else -> tr("학습", "Study")
            }
        } else {
            when {
                currentIsFinished -> tr("완료", "Done")
                currentIsPaused -> tr("일시정지", "Paused")
                else -> tr("타이머", "Timer")
            }
        }
        return rawChipText.take(7)
    }

    private fun buildNotification(
        safeTitle: String,
        safeContent: String,
        safeSub: String,
        applyLiveUpdate: Boolean,
        activeChronometerRunning: Boolean,
        chipText: String,
        chronometerBaseMs: Long
    ): Notification {
        if (cachedPendingOpenBell == null) {
            initNotificationResourceCache()
        }
        val pendingOpen = when {
            currentIsStudyMode -> cachedPendingOpenStudyRecord
            currentIsStopwatchMode -> cachedPendingOpenStopwatch
            else -> cachedPendingOpenBell
        }
        val pendingTogglePause = cachedPendingTogglePause
        val pendingCancel = cachedPendingCancel
        val pendingDismissed = cachedPendingDismissed
        val trackerIcon = cachedTrackerAlarmIcon
            ?: cachedIconNotification
            ?: Icon.createWithResource(this, R.drawable.ic_live_tracker_alarm)
        val iconPlay = cachedIconPlay ?: Icon.createWithResource(this, android.R.drawable.ic_media_play)
        val iconPause = cachedIconPause ?: Icon.createWithResource(this, android.R.drawable.ic_media_pause)
        val iconCancel = cachedIconCancel ?: Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel)

        val activeChannelId = if (currentIsStopwatchMode || currentIsStudyMode) {
            NotificationSpec.CHANNEL_STOPWATCH_LIVE
        } else {
            CHANNEL_ID
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val formattedTitle = CsatLiveUpdateBuilder.formatTitleWithChronometerSeparation(
                title = safeTitle,
                isLiveUpdate = applyLiveUpdate && Build.VERSION.SDK_INT >= 36,
                isChronometerShown = activeChronometerRunning
            )
            val builder = Notification.Builder(this, activeChannelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(formattedTitle)
                .setContentText(safeContent)
                .setSubText(safeSub)
                .setOngoing(true)
                .setGroupSummary(false)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setColor(currentAccentColor)
                .setColorized(false)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(pendingOpen)
                .setDeleteIntent(pendingDismissed)

            if (activeChronometerRunning) {
                // OS 네이티브 Chronometer가 상태바 칩과 상단 헤더의 실시간 카운트다운/경과를 초 단위로 자동 갱신합니다.
                builder.setWhen(chronometerBaseMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(!currentIsStopwatchMode && !currentIsStudyMode)
            } else {
                builder.setShowWhen(false)
                    .setUsesChronometer(false)
            }

            if (currentIsTimerActive) {
                if (currentIsStudyMode) {
                    when (currentStudyStatus) {
                        StudySessionStatus.PREPARED -> {
                            cachedPendingStudyStart?.let { pStart ->
                                builder.addAction(
                                    Notification.Action.Builder(iconPlay, tr("시작", "Start"), pStart).build()
                                )
                            }
                            cachedPendingStudyCancelPrep?.let { pCancel ->
                                builder.addAction(
                                    Notification.Action.Builder(iconCancel, tr("종료", "End"), pCancel).build()
                                )
                            }
                        }
                        StudySessionStatus.RUNNING -> {
                            cachedPendingStudyTogglePause?.let { pPause ->
                                builder.addAction(
                                    Notification.Action.Builder(iconPause, tr("일시 정지", "Pause"), pPause).build()
                                )
                            }
                            cachedPendingStudyFinish?.let { pFinish ->
                                builder.addAction(
                                    Notification.Action.Builder(iconCancel, tr("종료", "End"), pFinish).build()
                                )
                            }
                        }
                        StudySessionStatus.PAUSED -> {
                            cachedPendingStudyTogglePause?.let { pResume ->
                                builder.addAction(
                                    Notification.Action.Builder(iconPlay, tr("계속", "Resume"), pResume).build()
                                )
                            }
                            cachedPendingStudyFinish?.let { pFinish ->
                                builder.addAction(
                                    Notification.Action.Builder(iconCancel, tr("종료", "End"), pFinish).build()
                                )
                            }
                        }
                        else -> {}
                    }
                } else {
                    if (!currentIsFinished && pendingTogglePause != null) {
                        val toggleIcon = if (currentIsPaused) iconPlay else iconPause
                        val toggleLabel = if (currentIsPaused) tr("재개", "Resume") else tr("일시정지", "Pause")
                        builder.addAction(
                            Notification.Action.Builder(
                                toggleIcon,
                                toggleLabel,
                                pendingTogglePause
                            ).build()
                        )
                    }
                    if (pendingCancel != null) {
                        builder.addAction(
                            Notification.Action.Builder(
                                iconCancel,
                                tr("취소", "Cancel"),
                                pendingCancel
                            ).build()
                        )
                    }
                }
            }

            var styleApplied = false

            if (applyLiveUpdate && Build.VERSION.SDK_INT >= 36) {
                TimerNotificationReflectionCache.initialize()

                // 실행 중(Chronometer 활성)에는 setShortCriticalText를 비워 두어 OS 칩에 실시간 타이머가 자동 표시되게 합니다.
                if (!activeChronometerRunning && chipText.isNotBlank()) {
                    LiveUpdateSupport.applyShortCriticalTextSafely(builder, chipText)
                }
                LiveUpdateSupport.applyRequestPromotedOngoingSafely(builder, true)

                builder.addExtras(
                    Bundle().apply {
                        putBoolean("android.requestPromotedOngoing", true)
                        if (!activeChronometerRunning && chipText.isNotBlank()) {
                            putCharSequence("android.shortCriticalText", chipText)
                        }
                    }
                )

                val effectiveMax = currentProgressMax.coerceAtLeast(1)
                val effectiveProgress = currentProgressCurrent.coerceIn(0, effectiveMax)

                // Android 16 (SDK 36.0 & 36.1 동일 확장) 및 Android 17 (SDK 37+) 통일:
                // Notification.ProgressStyle 프로그레스 바 적용
                // - 학습 기록 모드: 단일 연속 구간 + setStyledByProgress(true)로 OS 최소 구간 폭 왜곡(3초/1시간 -> 1/10)을 원천 차단
                try {
                    val style = Notification.ProgressStyle()
                    val segments = if (currentIsStudyMode) {
                        listOf(
                            Notification.ProgressStyle.Segment(effectiveMax)
                                .setColor(currentAccentColor)
                        )
                    } else {
                        buildAndroid16ProgressSegments()
                    }
                    val maxFromSegments = segments.sumOf { it.length }.coerceAtLeast(1)
                    val clampedProgress = effectiveProgress.coerceIn(0, maxFromSegments)
                    runCatching { style.setStyledByProgress(currentIsStudyMode) }
                    runCatching { style.setProgressIndeterminate(false) }
                    if (segments.isNotEmpty()) {
                        runCatching { style.setProgressSegments(segments) }
                    }
                    style.setProgress(clampedProgress)
                    runCatching { style.setProgressTrackerIcon(trackerIcon) }
                    builder.setStyle(style)
                    styleApplied = true
                    lastAppliedLiveStyleName = "ProgressStyle"
                } catch (t: Throwable) {
                    Log.w("TimerWakeLockService", "Android 16+ ProgressStyle 적용 실패: ${t.message}")
                }

                if (!styleApplied) {
                    val progressClass = TimerNotificationReflectionCache.progressStyleClass
                    val setProgress = TimerNotificationReflectionCache.setProgressMethod
                    if (progressClass != null && setProgress != null) {
                        try {
                            val styleObj = progressClass.getDeclaredConstructor().newInstance() as Notification.Style
                            TimerNotificationReflectionCache.setStyledByProgressMethod?.let {
                                runCatching { it.invoke(styleObj, currentIsStudyMode) }
                            }
                            TimerNotificationReflectionCache.setProgressIndeterminateMethod?.let {
                                runCatching { it.invoke(styleObj, false) }
                            }
                            TimerNotificationReflectionCache.setProgressSegmentsMethod?.let {
                                val segments = if (currentIsStudyMode) {
                                    listOfNotNull(createSegment(effectiveMax, currentAccentColor))
                                } else {
                                    buildReflectiveProgressSegments()
                                }
                                if (segments.isNotEmpty()) {
                                    runCatching { it.invoke(styleObj, segments) }
                                }
                            }
                            setProgress.invoke(styleObj, effectiveProgress)
                            TimerNotificationReflectionCache.setProgressTrackerIconMethod?.let {
                                runCatching { it.invoke(styleObj, trackerIcon) }
                            }
                            TimerNotificationReflectionCache.setStyleMethod?.invoke(builder, styleObj)
                            styleApplied = true
                            lastAppliedLiveStyleName = "ProgressStyle(Reflect)"
                        } catch (_: Throwable) {
                        }
                    }
                }
            }

            // SDK 35 이하 일반 알림 또는 ProgressStyle 미적용 시 표준 프로그레스 바 표시
            if (!styleApplied && currentIsTimerActive) {
                val maxP = currentProgressMax.coerceAtLeast(1)
                val curP = currentProgressCurrent.coerceIn(0, maxP)
                builder.setProgress(maxP, curP, false)
            }

            val notification = builder.build()
            if (applyLiveUpdate && Build.VERSION.SDK_INT >= 36) {
                lastVerifiedTimerNotification = notification
            }
            return notification
        }

        // Android 13 이하 하위 호환 알림
        val compat = NotificationCompat.Builder(this, activeChannelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(safeTitle)
            .setContentText(safeContent)
            .setSubText(safeSub)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setColor(currentAccentColor)
            .setColorized(false)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingOpen)
            .setDeleteIntent(pendingDismissed)

        if (activeChronometerRunning) {
            compat.setWhen(chronometerBaseMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(!currentIsStopwatchMode && !currentIsStudyMode)
        } else {
            compat.setShowWhen(false)
        }

        if (currentIsTimerActive) {
            if (currentIsStudyMode) {
                when (currentStudyStatus) {
                    StudySessionStatus.PREPARED -> {
                        cachedPendingStudyStart?.let {
                            compat.addAction(android.R.drawable.ic_media_play, tr("시작", "Start"), it)
                        }
                        cachedPendingStudyCancelPrep?.let {
                            compat.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("종료", "End"), it)
                        }
                    }
                    StudySessionStatus.RUNNING -> {
                        cachedPendingStudyTogglePause?.let {
                            compat.addAction(android.R.drawable.ic_media_pause, tr("일시 정지", "Pause"), it)
                        }
                        cachedPendingStudyFinish?.let {
                            compat.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("종료", "End"), it)
                        }
                    }
                    StudySessionStatus.PAUSED -> {
                        cachedPendingStudyTogglePause?.let {
                            compat.addAction(android.R.drawable.ic_media_play, tr("계속", "Resume"), it)
                        }
                        cachedPendingStudyFinish?.let {
                            compat.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("종료", "End"), it)
                        }
                    }
                    else -> {}
                }
            } else {
                if (!currentIsFinished && pendingTogglePause != null) {
                    val toggleIcon = if (currentIsPaused) {
                        android.R.drawable.ic_media_play
                    } else {
                        android.R.drawable.ic_media_pause
                    }
                    val toggleLabel = if (currentIsPaused) tr("재개", "Resume") else tr("일시정지", "Pause")
                    compat.addAction(toggleIcon, toggleLabel, pendingTogglePause)
                }
                if (pendingCancel != null) {
                    compat.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("취소", "Cancel"), pendingCancel)
                }
            }
        }

        if (currentIsTimerActive) {
            val maxP = currentProgressMax.coerceAtLeast(1)
            val curP = currentProgressCurrent.coerceIn(0, maxP)
            compat.setProgress(maxP, curP, false)
        }

        return compat.build()
    }

    private fun buildAndroid16ProgressSegments(): List<Notification.ProgressStyle.Segment> {
        val lengths = currentSegmentLengths
        val colors = currentSegmentColors
        if (lengths.isEmpty() || lengths.size != colors.size) {
            return listOf(
                Notification.ProgressStyle.Segment(currentProgressMax.coerceAtLeast(60))
                    .setColor(currentAccentColor)
            )
        }
        val list = ArrayList<Notification.ProgressStyle.Segment>(lengths.size)
        for (i in lengths.indices) {
            val len = lengths[i].coerceAtLeast(1)
            list.add(Notification.ProgressStyle.Segment(len).setColor(colors[i]))
        }
        return list
    }

    private fun buildReflectiveProgressSegments(): List<Any> {
        val lengths = currentSegmentLengths
        val colors = currentSegmentColors
        val list = ArrayList<Any>(lengths.size.coerceAtLeast(1))
        if (lengths.isEmpty() || lengths.size != colors.size) {
            createSegment(currentProgressMax.coerceAtLeast(60), currentAccentColor)?.let { list.add(it) }
            return list
        }
        for (i in lengths.indices) {
            createSegment(lengths[i].coerceAtLeast(1), colors[i])?.let { list.add(it) }
        }
        return list
    }

    private fun createSegment(length: Int, color: Int): Any? {
        val segmentConstructor = TimerNotificationReflectionCache.segmentConstructor ?: return null
        val setColor = TimerNotificationReflectionCache.setColorMethod
        return try {
            val segment = segmentConstructor.newInstance(length)
            setColor?.invoke(segment, color)
            segment
        } catch (_: Exception) {
            null
        }
    }
}
