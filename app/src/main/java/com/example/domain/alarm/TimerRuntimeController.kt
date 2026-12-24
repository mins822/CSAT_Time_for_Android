package com.example.domain.alarm

import android.content.Context
import android.os.SystemClock
import com.example.alarm.PlaybackLogger
import com.example.data.local.SubjectManagementDao
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.TimerSessionEntity
import com.example.data.model.subject.formatLearningKstDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max

enum class TimerSessionType {
    STOPWATCH,
    CSAT_SEQUENCE,
    COUNTDOWN,
    STUDY_PLAN
}

enum class TimerSessionStatus {
    IDLE,
    PREPARED,
    RUNNING,
    PAUSED,
    ENDED_PENDING,
    FINISHED,
    CANCELLED
}

data class StopwatchSplitRecord(
    val index: Int,
    val splitElapsedMs: Long,
    val totalElapsedMs: Long,
    val recordedEpochMs: Long
)

data class TimerPlanContext(
    val planId: String? = null,
    val planItemId: String? = null,
    val subjectId: String? = null,
    val materialId: String? = null,
    val chapterId: String? = null,
    val label: String = ""
)

data class TimerRuntimeState(
    val stopwatchSessionId: String? = null,
    val stopwatchStatus: TimerSessionStatus = TimerSessionStatus.IDLE,
    val stopwatchElapsedMs: Long = 0L,
    val stopwatchStartedAtEpochMs: Long = 0L,
    val stopwatchStartedAtElapsedMs: Long = 0L,
    val stopwatchAccumulatedMs: Long = 0L,
    val stopwatchSplits: List<StopwatchSplitRecord> = emptyList(),
    val stopwatchContext: TimerPlanContext = TimerPlanContext(),
    val rebootTruncatedSessionId: String? = null,
    val lastSavedRecordId: String? = null,
    val countdownRunning: Boolean = false,
    val countdownPaused: Boolean = false,
    val countdownTotalSeconds: Long = 0L,
    val countdownRemainingSeconds: Long = 0L,
    val countdownLabel: String = "타이머",
    val csatBellRunning: Boolean = false
) {
    val isStopwatchActive: Boolean
        get() = stopwatchStatus == TimerSessionStatus.RUNNING || stopwatchStatus == TimerSessionStatus.PAUSED

    val isStopwatchRunning: Boolean
        get() = stopwatchStatus == TimerSessionStatus.RUNNING

    val isStopwatchPaused: Boolean
        get() = stopwatchStatus == TimerSessionStatus.PAUSED

    val hasAnyActiveSession: Boolean
        get() = isStopwatchActive || countdownRunning || csatBellRunning
}

/**
 * Application 범위 타이머/스톱워치 실행 상태 단일 소유 컨트롤러 (T3 + T4).
 *
 * - 여러 Activity / ViewModel이 동일한 실행 중 상태를 실시간으로 공유합니다.
 * - `timer_sessions` DB 저장은 시작/일시정지/재개/취소/종료 시점에만 수행하며 1초 단위 DB 쓰기를 금지합니다.
 * - 종료 시 `dao.finishTimerSessionWithRecordAtomic`을 통해 세션 `FINISHED` + `learning_records` +
 *   `record_subjects`를 한 트랜잭션에 멱등 저장합니다(`record.id = session.id`).
 */
class TimerRuntimeController(
    context: Context,
    daoProvider: () -> SubjectManagementDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val epochMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    constructor(
        context: Context,
        dao: SubjectManagementDao,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
        epochMsProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        context = context,
        daoProvider = { dao },
        ioDispatcher = ioDispatcher,
        elapsedRealtimeProvider = elapsedRealtimeProvider,
        epochMsProvider = epochMsProvider
    )

    private val dao: SubjectManagementDao by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { daoProvider() }
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val sessionMutex = Mutex()

    private val _state = MutableStateFlow(TimerRuntimeState())
    val state: StateFlow<TimerRuntimeState> = _state.asStateFlow()

    private val _countdownCompletedEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val countdownCompletedEvents: SharedFlow<String> = _countdownCompletedEvents.asSharedFlow()

    private var stopwatchTickerJob: Job? = null
    private var countdownTickerJob: Job? = null
    private var countdownTargetEndEpochMs: Long = 0L

    fun hasActiveSession(): Boolean = _state.value.hasAnyActiveSession

    fun setCsatBellRunning(running: Boolean) {
        _state.update { it.copy(csatBellRunning = running) }
        syncCoordinatorRuntimeFlag()
    }

    fun attachPlanContext(
        planId: String?,
        planItemId: String?,
        subjectId: String?,
        materialId: String?,
        chapterId: String?,
        label: String = ""
    ) {
        val nextContext = TimerPlanContext(
            planId = planId?.takeIf { it.isNotBlank() },
            planItemId = planItemId?.takeIf { it.isNotBlank() },
            subjectId = subjectId?.takeIf { it.isNotBlank() },
            materialId = materialId?.takeIf { it.isNotBlank() },
            chapterId = chapterId?.takeIf { it.isNotBlank() },
            label = label.trim()
        )
        _state.update { current ->
            if (!current.isStopwatchActive) {
                current.copy(stopwatchContext = nextContext)
            } else {
                current
            }
        }
    }

    fun launchStartStopwatch(
        planId: String? = _state.value.stopwatchContext.planId,
        planItemId: String? = _state.value.stopwatchContext.planItemId,
        subjectId: String? = _state.value.stopwatchContext.subjectId,
        materialId: String? = _state.value.stopwatchContext.materialId,
        chapterId: String? = _state.value.stopwatchContext.chapterId,
        label: String = _state.value.stopwatchContext.label
    ) {
        scope.launch {
            startStopwatch(
                planId = planId,
                planItemId = planItemId,
                subjectId = subjectId,
                materialId = materialId,
                chapterId = chapterId,
                label = label
            )
        }
    }

    suspend fun startStopwatch(
        planId: String? = _state.value.stopwatchContext.planId,
        planItemId: String? = _state.value.stopwatchContext.planItemId,
        subjectId: String? = _state.value.stopwatchContext.subjectId,
        materialId: String? = _state.value.stopwatchContext.materialId,
        chapterId: String? = _state.value.stopwatchContext.chapterId,
        label: String = _state.value.stopwatchContext.label
    ): String = sessionMutex.withLock {
        val current = _state.value
        if (current.stopwatchStatus == TimerSessionStatus.RUNNING && current.stopwatchSessionId != null) {
            return@withLock current.stopwatchSessionId
        }
        if (current.stopwatchStatus == TimerSessionStatus.PAUSED && current.stopwatchSessionId != null) {
            resumeStopwatchLocked()
            return@withLock current.stopwatchSessionId
        }

        val nowEpoch = epochMsProvider()
        val nowElapsed = elapsedRealtimeProvider()
        val sessionId = "sw_${UUID.randomUUID()}"
        val ctx = TimerPlanContext(
            planId = planId?.takeIf { it.isNotBlank() },
            planItemId = planItemId?.takeIf { it.isNotBlank() },
            subjectId = subjectId?.takeIf { it.isNotBlank() },
            materialId = materialId?.takeIf { it.isNotBlank() },
            chapterId = chapterId?.takeIf { it.isNotBlank() },
            label = label.trim()
        )
        val entity = TimerSessionEntity(
            id = sessionId,
            sessionType = TimerSessionType.STOPWATCH.name,
            status = TimerSessionStatus.RUNNING.name,
            startedAtEpochMs = nowEpoch,
            startedAtElapsedMs = nowElapsed,
            accumulatedMs = 0L,
            updatedAt = nowEpoch,
            planId = ctx.planId,
            planItemId = ctx.planItemId,
            subjectId = ctx.subjectId,
            materialId = ctx.materialId,
            chapterId = ctx.chapterId
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(entity)
        }

        _state.update {
            it.copy(
                stopwatchSessionId = sessionId,
                stopwatchStatus = TimerSessionStatus.RUNNING,
                stopwatchElapsedMs = 0L,
                stopwatchStartedAtEpochMs = nowEpoch,
                stopwatchStartedAtElapsedMs = nowElapsed,
                stopwatchAccumulatedMs = 0L,
                stopwatchSplits = emptyList(),
                stopwatchContext = ctx,
                rebootTruncatedSessionId = null
            )
        }
        syncCoordinatorRuntimeFlag()
        startStopwatchTicker()
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_STOPWATCH_START", "스톱워치 세션 시작 ($sessionId)")
        sessionId
    }

    fun launchPauseStopwatch() {
        scope.launch { pauseStopwatch() }
    }

    suspend fun pauseStopwatch() = sessionMutex.withLock {
        val current = _state.value
        if (current.stopwatchStatus != TimerSessionStatus.RUNNING || current.stopwatchSessionId == null) return@withLock
        val nowEpoch = epochMsProvider()
        val accumulated = computeStopwatchElapsedMs(current)
        stopwatchTickerJob?.cancel()

        val updatedEntity = TimerSessionEntity(
            id = current.stopwatchSessionId,
            sessionType = TimerSessionType.STOPWATCH.name,
            status = TimerSessionStatus.PAUSED.name,
            startedAtEpochMs = current.stopwatchStartedAtEpochMs,
            startedAtElapsedMs = current.stopwatchStartedAtElapsedMs,
            accumulatedMs = accumulated,
            updatedAt = nowEpoch,
            planId = current.stopwatchContext.planId,
            planItemId = current.stopwatchContext.planItemId,
            subjectId = current.stopwatchContext.subjectId,
            materialId = current.stopwatchContext.materialId,
            chapterId = current.stopwatchContext.chapterId
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updatedEntity)
        }

        _state.update {
            it.copy(
                stopwatchStatus = TimerSessionStatus.PAUSED,
                stopwatchElapsedMs = accumulated,
                stopwatchAccumulatedMs = accumulated
            )
        }
        syncCoordinatorRuntimeFlag()
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_STOPWATCH_PAUSE", "스톱워치 일시정지 (${accumulated}ms)")
    }

    fun launchResumeStopwatch() {
        scope.launch { resumeStopwatch() }
    }

    suspend fun resumeStopwatch() = sessionMutex.withLock {
        resumeStopwatchLocked()
    }

    private suspend fun resumeStopwatchLocked() {
        val current = _state.value
        val sessionId = current.stopwatchSessionId ?: return
        if (current.stopwatchStatus != TimerSessionStatus.PAUSED) return

        val nowEpoch = epochMsProvider()
        val nowElapsed = elapsedRealtimeProvider()
        val updatedEntity = TimerSessionEntity(
            id = sessionId,
            sessionType = TimerSessionType.STOPWATCH.name,
            status = TimerSessionStatus.RUNNING.name,
            startedAtEpochMs = current.stopwatchStartedAtEpochMs.takeIf { it > 0L } ?: nowEpoch,
            startedAtElapsedMs = nowElapsed,
            accumulatedMs = current.stopwatchAccumulatedMs,
            updatedAt = nowEpoch,
            planId = current.stopwatchContext.planId,
            planItemId = current.stopwatchContext.planItemId,
            subjectId = current.stopwatchContext.subjectId,
            materialId = current.stopwatchContext.materialId,
            chapterId = current.stopwatchContext.chapterId
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updatedEntity)
        }

        _state.update {
            it.copy(
                stopwatchStatus = TimerSessionStatus.RUNNING,
                stopwatchStartedAtElapsedMs = nowElapsed
            )
        }
        syncCoordinatorRuntimeFlag()
        startStopwatchTicker()
    }

    fun recordStopwatchLap() {
        val current = _state.value
        if (!current.isStopwatchActive) return
        val totalMs = computeStopwatchElapsedMs(current)
        val prevTotalMs = current.stopwatchSplits.lastOrNull()?.totalElapsedMs ?: 0L
        val splitMs = (totalMs - prevTotalMs).coerceAtLeast(0L)
        val nextRecord = StopwatchSplitRecord(
            index = current.stopwatchSplits.size + 1,
            splitElapsedMs = splitMs,
            totalElapsedMs = totalMs,
            recordedEpochMs = epochMsProvider()
        )
        _state.update {
            it.copy(stopwatchSplits = it.stopwatchSplits + nextRecord)
        }
    }

    fun launchCancelStopwatch() {
        scope.launch { cancelStopwatch() }
    }

    suspend fun cancelStopwatch() = sessionMutex.withLock {
        stopwatchTickerJob?.cancel()
        val current = _state.value
        val sessionId = current.stopwatchSessionId
        val nowEpoch = epochMsProvider()
        val finalMs = computeStopwatchElapsedMs(current)
        if (!sessionId.isNullOrBlank()) {
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = sessionId,
                    status = TimerSessionStatus.CANCELLED.name,
                    accumulatedMs = finalMs,
                    updatedAt = nowEpoch
                )
            }
        }
        _state.update {
            it.copy(
                stopwatchSessionId = null,
                stopwatchStatus = TimerSessionStatus.IDLE,
                stopwatchElapsedMs = 0L,
                stopwatchStartedAtEpochMs = 0L,
                stopwatchStartedAtElapsedMs = 0L,
                stopwatchAccumulatedMs = 0L,
                stopwatchSplits = emptyList(),
                rebootTruncatedSessionId = null
            )
        }
        syncCoordinatorRuntimeFlag()
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_STOPWATCH_RESET", "스톱워치 리셋/취소")
    }

    suspend fun cancelNonStudyTimersForStudySession() {
        if (_state.value.isStopwatchActive) {
            cancelStopwatch()
        }
        if (_state.value.countdownRunning) {
            resetCountdown()
        }
    }

    /**
     * 실행 중이거나 일시정지된 스톱워치 세션을 종료하고 `learning_records` + `record_subjects`에
     * 한 트랜잭션으로 멱등 저장합니다 (`record.id == sessionId`).
     */
    suspend fun finishStopwatchAndSaveRecord(
        memo: String? = null,
        amountStudied: Int = 0,
        explicitTitle: String? = null
    ): LearningRecordEntity? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.stopwatchSessionId ?: current.lastSavedRecordId ?: return@withLock null
        if (current.stopwatchStatus == TimerSessionStatus.IDLE) {
            return@withLock withContext(ioDispatcher) { dao.getLearningRecordById(sessionId) }
        }

        stopwatchTickerJob?.cancel()
        val nowEpoch = epochMsProvider()
        val finalElapsedMs = computeStopwatchElapsedMs(current)
        val ctx = current.stopwatchContext

        val existingRecord = withContext(ioDispatcher) { dao.getLearningRecordById(sessionId) }
        if (existingRecord != null) {
            _state.update {
                it.copy(
                    stopwatchSessionId = null,
                    stopwatchStatus = TimerSessionStatus.IDLE,
                    stopwatchElapsedMs = 0L,
                    stopwatchStartedAtEpochMs = 0L,
                    stopwatchStartedAtElapsedMs = 0L,
                    stopwatchAccumulatedMs = 0L,
                    stopwatchSplits = emptyList(),
                    lastSavedRecordId = sessionId,
                    rebootTruncatedSessionId = null
                )
            }
            syncCoordinatorRuntimeFlag()
            return@withLock existingRecord
        }

        val resolvedSubjectIds = withContext(ioDispatcher) {
            buildSet {
                ctx.subjectId?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                ctx.materialId?.let { matId ->
                    val mat = dao.getLearningMaterialById(matId)
                    if (mat != null) {
                        val domain = com.example.data.model.subject.LearningMaterialEntityCodec.toDomain(mat)
                        domain.selectedSubjectIds.forEach { sid ->
                            sid.trim().takeIf { it.isNotEmpty() }?.let(::add)
                        }
                    }
                }
            }.toList()
        }

        val resolvedTitle = withContext(ioDispatcher) {
            explicitTitle?.trim()?.takeIf { it.isNotEmpty() }
                ?: ctx.materialId?.let { dao.getLearningMaterialById(it)?.title?.takeIf { t -> t.isNotBlank() } }
                ?: ctx.planId?.let { dao.getStudyPlanById(it)?.title?.takeIf { t -> t.isNotBlank() } }
                ?: ctx.label.takeIf { it.isNotBlank() }
                ?: "스톱워치 학습"
        }

        val finishedSession = TimerSessionEntity(
            id = sessionId,
            sessionType = TimerSessionType.STOPWATCH.name,
            status = TimerSessionStatus.FINISHED.name,
            startedAtEpochMs = current.stopwatchStartedAtEpochMs.takeIf { it > 0L } ?: nowEpoch,
            startedAtElapsedMs = current.stopwatchStartedAtElapsedMs,
            accumulatedMs = finalElapsedMs,
            updatedAt = nowEpoch,
            planId = ctx.planId,
            planItemId = ctx.planItemId,
            subjectId = resolvedSubjectIds.firstOrNull() ?: ctx.subjectId,
            materialId = ctx.materialId,
            chapterId = ctx.chapterId
        )

        val resolvedMemo = memo?.trim()?.takeIf { it.isNotEmpty() }
        val durationSec = if (finalElapsedMs > 0L) (finalElapsedMs / 1000L).coerceAtLeast(1L) else 0L
        val record = LearningRecordEntity(
            id = sessionId,
            materialId = ctx.materialId,
            materialTitleSnapshot = resolvedTitle,
            subjectId = resolvedSubjectIds.firstOrNull(),
            linkedSubjectIdsCsv = resolvedSubjectIds.joinToString(","),
            chapterId = ctx.chapterId,
            startedAt = current.stopwatchStartedAtEpochMs.takeIf { it > 0L },
            completedAt = nowEpoch,
            durationSeconds = durationSec,
            amountStudied = amountStudied.coerceAtLeast(0),
            content = resolvedTitle,
            createdAt = nowEpoch,
            logDate = formatLearningKstDate(nowEpoch),
            memo = resolvedMemo,
            sourceType = if (ctx.planId != null || ctx.planItemId != null) {
                LearningRecordSourceType.STUDY_PLAN.name
            } else {
                LearningRecordSourceType.STOPWATCH.name
            },
            planId = ctx.planId,
            planItemId = ctx.planItemId
        )

        withContext(ioDispatcher) {
            dao.finishTimerSessionWithRecordAtomic(finishedSession, record)
        }

        _state.update {
            it.copy(
                stopwatchSessionId = null,
                stopwatchStatus = TimerSessionStatus.IDLE,
                stopwatchElapsedMs = 0L,
                stopwatchStartedAtEpochMs = 0L,
                stopwatchStartedAtElapsedMs = 0L,
                stopwatchAccumulatedMs = 0L,
                stopwatchSplits = emptyList(),
                lastSavedRecordId = sessionId,
                rebootTruncatedSessionId = null
            )
        }
        syncCoordinatorRuntimeFlag()
        PlaybackLogger.logEventIfEnabled(
            appContext,
            "STOPWATCH_FINISH_RECORD_SAVED",
            "스톱워치 세션 종료 및 학습 기록 저장 완료 (sessionId=$sessionId, duration=${durationSec}s)"
        )
        record
    }

    /**
     * 앱 재시작/프로세스 재생성 시 DB에 남아있는 RUNNING/PAUSED 세션을 복구합니다.
     * 재부팅 감지(`elapsedRealtime < startedAtElapsedMs`) 시 저장된 `accumulatedMs`까지만 인정하고 `PAUSED`로 복구합니다.
     */
    suspend fun restoreActiveSessionFromDb() = sessionMutex.withLock {
        val activeSessions = withContext(ioDispatcher) { dao.getActiveTimerSessionsOnce() }
        val latest = activeSessions.firstOrNull {
            it.sessionType == TimerSessionType.STOPWATCH.name
        } ?: return@withLock

        val nowElapsed = elapsedRealtimeProvider()
        val nowEpoch = epochMsProvider()
        val ctx = TimerPlanContext(
            planId = latest.planId,
            planItemId = latest.planItemId,
            subjectId = latest.subjectId,
            materialId = latest.materialId,
            chapterId = latest.chapterId
        )

        val rebootDetected = latest.status == TimerSessionStatus.RUNNING.name &&
            nowElapsed < latest.startedAtElapsedMs

        if (rebootDetected) {
            // 재부팅 후 부팅 시계 불연속 방지: 저장된 accumulatedMs까지만 보존하고 일시정지로 안전 전환
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = latest.id,
                    status = TimerSessionStatus.PAUSED.name,
                    accumulatedMs = latest.accumulatedMs,
                    updatedAt = nowEpoch
                )
            }
            _state.update {
                it.copy(
                    stopwatchSessionId = latest.id,
                    stopwatchStatus = TimerSessionStatus.PAUSED,
                    stopwatchElapsedMs = latest.accumulatedMs,
                    stopwatchStartedAtEpochMs = latest.startedAtEpochMs,
                    stopwatchStartedAtElapsedMs = 0L,
                    stopwatchAccumulatedMs = latest.accumulatedMs,
                    stopwatchContext = ctx,
                    rebootTruncatedSessionId = latest.id
                )
            }
            syncCoordinatorRuntimeFlag()
            return@withLock
        }

        if (latest.status == TimerSessionStatus.RUNNING.name) {
            val restoredElapsed = (latest.accumulatedMs + (nowElapsed - latest.startedAtElapsedMs)).coerceAtLeast(0L)
            _state.update {
                it.copy(
                    stopwatchSessionId = latest.id,
                    stopwatchStatus = TimerSessionStatus.RUNNING,
                    stopwatchElapsedMs = restoredElapsed,
                    stopwatchStartedAtEpochMs = latest.startedAtEpochMs,
                    stopwatchStartedAtElapsedMs = latest.startedAtElapsedMs,
                    stopwatchAccumulatedMs = latest.accumulatedMs,
                    stopwatchContext = ctx,
                    rebootTruncatedSessionId = null
                )
            }
            syncCoordinatorRuntimeFlag()
            startStopwatchTicker()
        } else {
            _state.update {
                it.copy(
                    stopwatchSessionId = latest.id,
                    stopwatchStatus = TimerSessionStatus.PAUSED,
                    stopwatchElapsedMs = latest.accumulatedMs,
                    stopwatchStartedAtEpochMs = latest.startedAtEpochMs,
                    stopwatchStartedAtElapsedMs = latest.startedAtElapsedMs,
                    stopwatchAccumulatedMs = latest.accumulatedMs,
                    stopwatchContext = ctx,
                    rebootTruncatedSessionId = null
                )
            }
            syncCoordinatorRuntimeFlag()
        }
    }

    // --- Shared Countdown Timer Controls ---

    fun startCountdown(seconds: Long, label: String = "타이머") {
        if (seconds <= 0L) return
        val nowEpoch = epochMsProvider()
        countdownTargetEndEpochMs = nowEpoch + seconds * 1000L
        _state.update {
            it.copy(
                countdownTotalSeconds = seconds,
                countdownRemainingSeconds = seconds,
                countdownLabel = label,
                countdownRunning = true,
                countdownPaused = false
            )
        }
        TimerCoordinator.updateSnapshot(
            isRunning = true,
            isPaused = false,
            totalSeconds = seconds,
            remainingSeconds = seconds,
            label = label
        )
        syncCoordinatorRuntimeFlag()
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_TIMER_START", "타이머 시작: ${seconds}초 ($label)")
        startCountdownTicker()
    }

    fun pauseCountdown() {
        countdownTickerJob?.cancel()
        val current = _state.value
        if (!current.countdownRunning) return
        val remainingMs = max(0L, countdownTargetEndEpochMs - epochMsProvider())
        val remainingSec = (remainingMs + 999L) / 1000L
        _state.update {
            it.copy(
                countdownPaused = true,
                countdownRemainingSeconds = remainingSec
            )
        }
        TimerCoordinator.updateSnapshot(
            isRunning = true,
            isPaused = true,
            totalSeconds = current.countdownTotalSeconds,
            remainingSeconds = remainingSec,
            label = current.countdownLabel
        )
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_TIMER_PAUSE", "타이머 일시정지 (${remainingSec}초 남음)")
    }

    fun resumeCountdown() {
        val current = _state.value
        if (!current.countdownRunning) return
        countdownTargetEndEpochMs = epochMsProvider() + current.countdownRemainingSeconds * 1000L
        _state.update { it.copy(countdownPaused = false) }
        PlaybackLogger.logEventIfEnabled(
            appContext,
            "REALTIME_TIMER_RESUME",
            "타이머 재개 (${current.countdownRemainingSeconds}초 남음)"
        )
        startCountdownTicker()
    }

    fun resetCountdown() {
        countdownTickerJob?.cancel()
        countdownTargetEndEpochMs = 0L
        val currentLabel = _state.value.countdownLabel
        _state.update {
            it.copy(
                countdownRunning = false,
                countdownPaused = false,
                countdownTotalSeconds = 0L,
                countdownRemainingSeconds = 0L
            )
        }
        TimerCoordinator.updateSnapshot(false, false, 0L, 0L, currentLabel)
        syncCoordinatorRuntimeFlag()
        PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_TIMER_RESET", "타이머 리셋")
    }

    fun suspendUiTickerForBackground() {
        stopwatchTickerJob?.cancel()
    }

    fun resumeUiTickerIfRunning() {
        if (_state.value.stopwatchStatus == TimerSessionStatus.RUNNING) {
            val current = _state.value
            _state.update { it.copy(stopwatchElapsedMs = computeStopwatchElapsedMs(current)) }
            startStopwatchTicker()
        }
    }

    private fun startCountdownTicker() {
        countdownTickerJob?.cancel()
        countdownTickerJob = scope.launch {
            while (isActive) {
                val cur = _state.value
                if (!cur.countdownRunning || cur.countdownPaused) break
                val remainingMs = countdownTargetEndEpochMs - epochMsProvider()
                val remainingSec = max(0L, (remainingMs + 999L) / 1000L)
                _state.update { it.copy(countdownRemainingSeconds = remainingSec) }
                TimerCoordinator.updateSnapshot(
                    isRunning = true,
                    isPaused = false,
                    totalSeconds = cur.countdownTotalSeconds,
                    remainingSeconds = remainingSec,
                    label = cur.countdownLabel
                )
                if (remainingSec <= 0L) {
                    _state.update {
                        it.copy(
                            countdownRunning = false,
                            countdownPaused = false,
                            countdownRemainingSeconds = 0L
                        )
                    }
                    TimerCoordinator.updateSnapshot(false, false, cur.countdownTotalSeconds, 0L, cur.countdownLabel)
                    syncCoordinatorRuntimeFlag()
                    PlaybackLogger.logEventIfEnabled(appContext, "REALTIME_TIMER_FINISH", "타이머 완료! 알람 재생")
                    _countdownCompletedEvents.trySendOrEmit(cur.countdownLabel)
                    break
                }
                delay(250L)
            }
        }
    }

    private fun startStopwatchTicker() {
        stopwatchTickerJob?.cancel()
        stopwatchTickerJob = scope.launch {
            while (isActive) {
                val current = _state.value
                if (current.stopwatchStatus != TimerSessionStatus.RUNNING) break
                val elapsed = computeStopwatchElapsedMs(current)
                _state.update { it.copy(stopwatchElapsedMs = elapsed) }
                delay(50L)
            }
        }
    }

    private fun computeStopwatchElapsedMs(state: TimerRuntimeState): Long {
        if (state.stopwatchStatus != TimerSessionStatus.RUNNING) {
            return state.stopwatchAccumulatedMs.coerceAtLeast(0L)
        }
        val delta = (elapsedRealtimeProvider() - state.stopwatchStartedAtElapsedMs).coerceAtLeast(0L)
        return (state.stopwatchAccumulatedMs + delta).coerceAtLeast(0L)
    }

    private fun syncCoordinatorRuntimeFlag() {
        TimerCoordinator.setRuntimeSessionActive(_state.value.hasAnyActiveSession)
    }

    private fun MutableSharedFlow<String>.trySendOrEmit(value: String) {
        if (!tryEmit(value)) {
            scope.launch { emit(value) }
        }
    }
}
