package com.example.domain.alarm

import android.content.Context
import android.os.SystemClock
import com.example.alarm.PlaybackLogger
import com.example.data.local.SubjectManagementDao
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.TimerSessionEntity
import com.example.data.model.subject.formatLearningKstDate
import com.example.data.repository.AppSettingsRepository
import com.example.data.repository.DailyPlanRepository
import com.example.data.repository.ProgressManagementRepository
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

enum class StudySessionStatus {
    IDLE,
    PREPARED,
    RUNNING,
    PAUSED,
    ENDED_PENDING
}

data class StudySessionState(
    val sessionId: String? = null,
    val status: StudySessionStatus = StudySessionStatus.IDLE,
    val dateKey: String = "",
    val blockId: String? = null,
    val taskId: String? = null,
    val label: String = "",
    val categoryName: String = "",
    val subjectIds: List<String> = emptyList(),
    val primaryMaterialId: String? = null,
    val linkedMaterialIds: List<String> = emptyList(),
    val baselineSeconds: Long = 0L,
    val targetSeconds: Long = 600L,
    val launchPackage: String? = null,
    val isMockExam: Boolean = false,
    val sourceType: LearningRecordSourceType = LearningRecordSourceType.STUDY_PLAN,
    val startedAtEpochMs: Long = 0L,
    val startedAtElapsedMs: Long = 0L,
    val accumulatedMs: Long = 0L,
    val currentSessionElapsedMs: Long = 0L,
    val completedAtEpochMs: Long = 0L,
    val rebootTruncatedSessionId: String? = null,
    val lastSavedRecordId: String? = null,
    val goalReachedAlertFired: Boolean = false
) {
    val isActiveForConflict: Boolean
        get() = status == StudySessionStatus.PREPARED ||
            status == StudySessionStatus.RUNNING ||
            status == StudySessionStatus.PAUSED

    val isLiveUpdateVisible: Boolean
        get() = (status == StudySessionStatus.PREPARED ||
            status == StudySessionStatus.RUNNING ||
            status == StudySessionStatus.PAUSED) && !isMockExam

    val hasPendingResult: Boolean
        get() = status == StudySessionStatus.ENDED_PENDING

    val totalElapsedSeconds: Long
        get() = baselineSeconds.coerceAtLeast(0L) + (currentSessionElapsedMs.coerceAtLeast(0L) / 1000L)

    val overtimeSeconds: Long
        get() = (totalElapsedSeconds - targetSeconds.coerceAtLeast(1L)).coerceAtLeast(0L)
}

/**
 * 학습 기록 전용 실행 세션 단일 소유 컨트롤러 (설계서 5.5 · 5.6 · 5.7 · 5.13).
 *
 * - 상태 머신: `IDLE -> PREPARED -> RUNNING <-> PAUSED -> ENDED_PENDING -> SAVED/DISCARDED`
 * - `sessionType = STUDY_PLAN`으로 `timer_sessions`에 전이 시점에만 저장하며 1초 단위 DB 쓰기를 금지합니다.
 * - 저장 시 단일 `LearningRecordEntity`(U2 다중 자료 `linkedMaterialIdsCsv` 포함)를 원자 저장하고
 *   `DailyPlanRepository.markBlockDone` 및 `ProgressManagementRepository.recordSessionStudyLogs`를 호출합니다.
 */
class StudySessionController(
    context: Context,
    private val dao: SubjectManagementDao,
    private val dailyPlanRepository: DailyPlanRepository,
    private val progressRepository: ProgressManagementRepository,
    private val appSettingsRepository: AppSettingsRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val epochMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val sessionMutex = Mutex()

    private val _state = MutableStateFlow(StudySessionState())
    val state: StateFlow<StudySessionState> = _state.asStateFlow()

    private val _goalReachedEvents = MutableSharedFlow<StudySessionState>(extraBufferCapacity = 4)
    val goalReachedEvents: SharedFlow<StudySessionState> = _goalReachedEvents.asSharedFlow()

    private var tickerJob: Job? = null

    fun hasActiveSession(): Boolean = _state.value.isActiveForConflict

    suspend fun prepareStudySession(
        block: StudyBlock,
        date: PlannerDate,
        subjectIds: List<String>,
        materialIds: List<String>,
        baselineSeconds: Long,
        targetSeconds: Long = block.targetSeconds,
        launchPackage: String? = null
    ): StudySessionState = sessionMutex.withLock {
        tickerJob?.cancel()
        val existingId = _state.value.sessionId
        if (!existingId.isNullOrBlank() && _state.value.status != StudySessionStatus.IDLE) {
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = existingId,
                    status = TimerSessionStatus.CANCELLED.name,
                    accumulatedMs = computeCurrentElapsedMs(_state.value),
                    updatedAt = epochMsProvider()
                )
            }
        }

        val nowEpoch = epochMsProvider()
        val sessionId = "study_${UUID.randomUUID()}"
        val distinctMaterials = materialIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val distinctSubjects = subjectIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val dateKey = date.toIsoString()

        val newState = StudySessionState(
            sessionId = sessionId,
            status = StudySessionStatus.PREPARED,
            dateKey = dateKey,
            blockId = block.id,
            taskId = block.taskId,
            label = block.label,
            categoryName = block.categoryName,
            subjectIds = distinctSubjects,
            primaryMaterialId = distinctMaterials.firstOrNull(),
            linkedMaterialIds = distinctMaterials,
            baselineSeconds = baselineSeconds.coerceAtLeast(0L),
            targetSeconds = targetSeconds.coerceAtLeast(60L),
            launchPackage = launchPackage?.takeIf { it.isNotBlank() },
            isMockExam = false,
            sourceType = LearningRecordSourceType.STUDY_PLAN,
            startedAtEpochMs = 0L,
            startedAtElapsedMs = 0L,
            accumulatedMs = 0L,
            currentSessionElapsedMs = 0L,
            completedAtEpochMs = 0L,
            goalReachedAlertFired = baselineSeconds >= targetSeconds.coerceAtLeast(60L)
        )

        withContext(ioDispatcher) {
            dao.upsertTimerSession(newState.toEntity(nowEpoch))
        }
        _state.value = newState
        TimerCoordinator.setStudySessionActive(true)
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_PREPARED", "학습 세션 준비 ($sessionId, ${block.label})")
        newState
    }

    suspend fun updateTargetSeconds(newTargetSeconds: Long) = sessionMutex.withLock {
        val current = _state.value
        if (current.status != StudySessionStatus.PREPARED || current.sessionId == null) return@withLock
        val safeTarget = newTargetSeconds.coerceAtLeast(60L)
        val updated = current.copy(
            targetSeconds = safeTarget,
            goalReachedAlertFired = current.totalElapsedSeconds >= safeTarget
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(epochMsProvider()))
        }
        _state.value = updated
    }

    suspend fun selectLaunchPackage(packageName: String?) = sessionMutex.withLock {
        val current = _state.value
        if (current.status != StudySessionStatus.PREPARED || current.sessionId == null) return@withLock
        val updated = current.copy(launchPackage = packageName?.takeIf { it.isNotBlank() })
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(epochMsProvider()))
        }
        _state.value = updated
    }

    suspend fun startPreparedSession(): StudySessionState? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock null
        if (current.status != StudySessionStatus.PREPARED) return@withLock current

        val nowEpoch = epochMsProvider()
        val nowElapsed = elapsedRealtimeProvider()
        val updated = current.copy(
            status = StudySessionStatus.RUNNING,
            startedAtEpochMs = nowEpoch,
            startedAtElapsedMs = nowElapsed,
            accumulatedMs = 0L,
            currentSessionElapsedMs = 0L
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(nowEpoch))
        }
        _state.value = updated
        TimerCoordinator.setStudySessionActive(true)
        startTicker()
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_START", "학습 세션 시작 ($sessionId)")
        updated
    }

    suspend fun pauseSession(): StudySessionState? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock null
        if (current.status != StudySessionStatus.RUNNING) return@withLock current

        tickerJob?.cancel()
        val nowEpoch = epochMsProvider()
        val accumulated = computeCurrentElapsedMs(current)
        val updated = current.copy(
            status = StudySessionStatus.PAUSED,
            accumulatedMs = accumulated,
            currentSessionElapsedMs = accumulated
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(nowEpoch))
        }
        _state.value = updated
        TimerCoordinator.setStudySessionActive(true)
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_PAUSE", "학습 세션 일시정지 (${accumulated}ms)")
        updated
    }

    suspend fun resumeSession(): StudySessionState? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock null
        if (current.status != StudySessionStatus.PAUSED) return@withLock current

        val nowEpoch = epochMsProvider()
        val nowElapsed = elapsedRealtimeProvider()
        val updated = current.copy(
            status = StudySessionStatus.RUNNING,
            startedAtEpochMs = current.startedAtEpochMs.takeIf { it > 0L } ?: nowEpoch,
            startedAtElapsedMs = nowElapsed
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(nowEpoch))
        }
        _state.value = updated
        TimerCoordinator.setStudySessionActive(true)
        startTicker()
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_RESUME", "학습 세션 재개 ($sessionId)")
        updated
    }

    suspend fun togglePauseResume(): StudySessionState? {
        return when (_state.value.status) {
            StudySessionStatus.RUNNING -> pauseSession()
            StudySessionStatus.PAUSED -> resumeSession()
            StudySessionStatus.PREPARED -> startPreparedSession()
            else -> _state.value
        }
    }

    /**
     * 준비 상태 Live Update에서 [종료]를 누르면 기록 없이 준비를 취소합니다.
     * 반환값은 방금 취소한 blockId입니다.
     */
    suspend fun cancelPreparedSession(): String? = sessionMutex.withLock {
        tickerJob?.cancel()
        val current = _state.value
        val cancelledBlockId = current.blockId
        val sessionId = current.sessionId
        if (!sessionId.isNullOrBlank()) {
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = sessionId,
                    status = TimerSessionStatus.CANCELLED.name,
                    accumulatedMs = 0L,
                    updatedAt = epochMsProvider()
                )
            }
        }
        _state.value = StudySessionState(lastSavedRecordId = current.lastSavedRecordId)
        TimerCoordinator.setStudySessionActive(false)
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_PREP_CANCELLED", "학습 세션 준비 취소 ($sessionId)")
        cancelledBlockId
    }

    /**
     * 진행 중 또는 일시정지 세션을 멈추고 결과 대기 상태(`ENDED_PENDING`)로 전환합니다.
     */
    suspend fun finishSessionToPendingResult(): StudySessionState? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock null
        if (current.status == StudySessionStatus.IDLE) return@withLock null
        if (current.status == StudySessionStatus.PREPARED) {
            tickerJob?.cancel()
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = sessionId,
                    status = TimerSessionStatus.CANCELLED.name,
                    accumulatedMs = 0L,
                    updatedAt = epochMsProvider()
                )
            }
            _state.value = StudySessionState(lastSavedRecordId = current.lastSavedRecordId)
            TimerCoordinator.setStudySessionActive(false)
            return@withLock null
        }
        if (current.status == StudySessionStatus.ENDED_PENDING) return@withLock current

        tickerJob?.cancel()
        val nowEpoch = epochMsProvider()
        val finalMs = computeCurrentElapsedMs(current)
        val updated = current.copy(
            status = StudySessionStatus.ENDED_PENDING,
            accumulatedMs = finalMs,
            currentSessionElapsedMs = finalMs,
            completedAtEpochMs = nowEpoch
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(updated.toEntity(nowEpoch))
        }
        _state.value = updated
        TimerCoordinator.setStudySessionActive(false)
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_ENDED_PENDING", "학습 세션 종료·결과 대기 ($sessionId, ${finalMs}ms)")
        updated
    }

    /**
     * 모의고사 타종 종료 후 결과 대기 화면(`ENDED_PENDING`, `sourceType = BELL_PRACTICE`)으로 진입합니다.
     */
    suspend fun enterMockExamResultPending(
        block: StudyBlock,
        date: PlannerDate,
        subjectIds: List<String>,
        materialIds: List<String>,
        baselineSeconds: Long,
        actualDurationSeconds: Long,
        startedAtEpochMs: Long,
        completedAtEpochMs: Long = epochMsProvider()
    ): StudySessionState = sessionMutex.withLock {
        tickerJob?.cancel()
        val sessionId = "bell_${UUID.randomUUID()}"
        val distinctMaterials = materialIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val distinctSubjects = subjectIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val durationMs = actualDurationSeconds.coerceAtLeast(0L) * 1000L

        val pendingState = StudySessionState(
            sessionId = sessionId,
            status = StudySessionStatus.ENDED_PENDING,
            dateKey = date.toIsoString(),
            blockId = block.id,
            taskId = block.taskId,
            label = block.label,
            categoryName = block.categoryName,
            subjectIds = distinctSubjects,
            primaryMaterialId = distinctMaterials.firstOrNull(),
            linkedMaterialIds = distinctMaterials,
            baselineSeconds = baselineSeconds.coerceAtLeast(0L),
            targetSeconds = block.targetSeconds.coerceAtLeast(60L),
            launchPackage = null,
            isMockExam = true,
            sourceType = LearningRecordSourceType.BELL_PRACTICE,
            startedAtEpochMs = startedAtEpochMs,
            startedAtElapsedMs = 0L,
            accumulatedMs = durationMs,
            currentSessionElapsedMs = durationMs,
            completedAtEpochMs = completedAtEpochMs
        )
        withContext(ioDispatcher) {
            dao.upsertTimerSession(pendingState.toEntity(completedAtEpochMs))
        }
        _state.value = pendingState
        TimerCoordinator.setStudySessionActive(false)
        pendingState
    }

    /**
     * U2/5.7/5.13: 결과 화면에서 [저장]을 눌렀을 때 단일 학습 기록 저장 + 블록 완수 처리 +
     * 연결된 강좌·교재 진도 관리 학습 로그에 시간만 기록합니다.
     */
    suspend fun savePendingResult(memo: String? = null): LearningRecordEntity? = sessionMutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock null
        if (current.status != StudySessionStatus.ENDED_PENDING) return@withLock null

        val existingRecord = withContext(ioDispatcher) { dao.getLearningRecordById(sessionId) }
        if (existingRecord != null) {
            _state.value = StudySessionState(lastSavedRecordId = sessionId)
            TimerCoordinator.setStudySessionActive(false)
            return@withLock existingRecord
        }

        val nowEpoch = epochMsProvider()
        val completedEpoch = current.completedAtEpochMs.takeIf { it > 0L } ?: nowEpoch
        val elapsedMs = current.currentSessionElapsedMs.coerceAtLeast(0L)
        val durationSec = if (elapsedMs > 0L) (elapsedMs / 1000L).coerceAtLeast(1L) else 0L

        val resolvedSubjectIds = withContext(ioDispatcher) {
            buildSet {
                current.subjectIds.forEach { sid -> sid.trim().takeIf { it.isNotEmpty() }?.let(::add) }
                current.linkedMaterialIds.forEach { matId ->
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

        val distinctMaterials = current.linkedMaterialIds.distinct()
        val primaryMaterialId = current.primaryMaterialId ?: distinctMaterials.firstOrNull()
        val resolvedTitle = current.label.trim().ifEmpty { "학습 플랜" }
        val resolvedMemo = memo?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedLogDate = current.dateKey.trim().ifEmpty { formatLearningKstDate(completedEpoch) }

        val finishedSession = current.copy(
            accumulatedMs = elapsedMs,
            currentSessionElapsedMs = elapsedMs
        ).toEntity(nowEpoch).copy(status = TimerSessionStatus.FINISHED.name)

        val record = LearningRecordEntity(
            id = sessionId,
            materialId = primaryMaterialId,
            materialTitleSnapshot = resolvedTitle,
            subjectId = resolvedSubjectIds.firstOrNull(),
            linkedSubjectIdsCsv = resolvedSubjectIds.joinToString(","),
            chapterId = null,
            startedAt = current.startedAtEpochMs.takeIf { it > 0L },
            completedAt = completedEpoch,
            durationSeconds = durationSec,
            amountStudied = 0,
            content = resolvedTitle,
            createdAt = completedEpoch,
            logDate = resolvedLogDate,
            memo = resolvedMemo,
            sourceType = current.sourceType.name,
            planId = "daily:$resolvedLogDate",
            planItemId = current.blockId,
            linkedMaterialIdsCsv = distinctMaterials.joinToString(",")
        )

        withContext(ioDispatcher) {
            dao.finishTimerSessionWithRecordAtomic(finishedSession, record)
            val blockId = current.blockId
            val parsedDate = parsePlannerDateOrNull(resolvedLogDate)
            if (!blockId.isNullOrBlank() && parsedDate != null) {
                runCatching { dailyPlanRepository.markBlockDone(parsedDate, blockId, true) }
            }
        }

        // U2 · 5.13: 연결된 강좌·교재 모두에 시간 전용 학습 로그 동기화 (중복 learning_records 생성 금지)
        if (distinctMaterials.isNotEmpty()) {
            val durationMinutes = (durationSec / 60L).toInt()
            progressRepository.recordSessionStudyLogs(
                materialIds = distinctMaterials,
                durationMinutes = durationMinutes,
                content = resolvedTitle,
                memo = resolvedMemo.orEmpty(),
                createdAt = completedEpoch,
                recordId = sessionId,
                logDate = resolvedLogDate
            )
        }

        _state.value = StudySessionState(lastSavedRecordId = sessionId)
        TimerCoordinator.setStudySessionActive(false)
        PlaybackLogger.logEventIfEnabled(
            appContext,
            "STUDY_SESSION_SAVED",
            "학습 기록 저장 완료 ($sessionId, duration=${durationSec}s, materials=${distinctMaterials.size})"
        )
        record
    }

    suspend fun discardPendingResult() = sessionMutex.withLock {
        tickerJob?.cancel()
        val current = _state.value
        val sessionId = current.sessionId
        if (!sessionId.isNullOrBlank()) {
            withContext(ioDispatcher) {
                dao.updateTimerSessionStatus(
                    sessionId = sessionId,
                    status = TimerSessionStatus.CANCELLED.name,
                    accumulatedMs = current.accumulatedMs,
                    updatedAt = epochMsProvider()
                )
            }
        }
        _state.value = StudySessionState(lastSavedRecordId = current.lastSavedRecordId)
        TimerCoordinator.setStudySessionActive(false)
        PlaybackLogger.logEventIfEnabled(appContext, "STUDY_SESSION_DISCARDED", "학습 기록 결과 폐기 ($sessionId)")
    }

    /**
     * U7 반대 방향 충돌: 다른 기능(타종·스톱워치·카운트다운) 시작 시 활성 학습 세션을 저장 후 종료합니다.
     */
    suspend fun saveAndFinishForConflict(memo: String? = null): LearningRecordEntity? {
        val currentStatus = _state.value.status
        return when (currentStatus) {
            StudySessionStatus.PREPARED -> {
                cancelPreparedSession()
                null
            }
            StudySessionStatus.RUNNING,
            StudySessionStatus.PAUSED -> {
                finishSessionToPendingResult()
                savePendingResult(memo)
            }
            StudySessionStatus.ENDED_PENDING -> savePendingResult(memo)
            StudySessionStatus.IDLE -> null
        }
    }

    /**
     * 앱 재시작/프로세스 재생성 시 DB에 남아있는 STUDY_PLAN 세션(PREPARED/RUNNING/PAUSED/ENDED_PENDING)을 복원합니다.
     */
    suspend fun restoreActiveSessionFromDb() = sessionMutex.withLock {
        val sessions = withContext(ioDispatcher) { dao.getActiveStudyPlanSessionsOnce() }
        val latest = sessions.firstOrNull() ?: return@withLock

        val nowElapsed = elapsedRealtimeProvider()
        val nowEpoch = epochMsProvider()
        val materials = latest.linkedMaterialIdsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: listOfNotNull(latest.materialId?.takeIf { it.isNotBlank() })
        val subjects = latest.linkedSubjectIdsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: listOfNotNull(latest.subjectId?.takeIf { it.isNotBlank() })

        val resolvedDateKey = latest.dateKey?.takeIf { it.isNotBlank() }
            ?: latest.planId?.removePrefix("daily:")?.takeIf { it.isNotBlank() }
            ?: formatLearningKstDate(latest.updatedAt.takeIf { it > 0L } ?: nowEpoch)
        val resolvedTarget = (latest.targetSeconds ?: 600L).coerceAtLeast(60L)
        val resolvedBaseline = (latest.baselineSeconds ?: 0L).coerceAtLeast(0L)
        val resolvedSourceType = if (latest.isMockExam) {
            LearningRecordSourceType.BELL_PRACTICE
        } else {
            LearningRecordSourceType.STUDY_PLAN
        }

        val parsedStatus = runCatching { StudySessionStatus.valueOf(latest.status) }.getOrNull() ?: return@withLock
        val rebootDetected = parsedStatus == StudySessionStatus.RUNNING && nowElapsed < latest.startedAtElapsedMs

        when {
            rebootDetected -> {
                withContext(ioDispatcher) {
                    dao.updateTimerSessionStatus(
                        sessionId = latest.id,
                        status = StudySessionStatus.PAUSED.name,
                        accumulatedMs = latest.accumulatedMs,
                        updatedAt = nowEpoch
                    )
                }
                _state.value = StudySessionState(
                    sessionId = latest.id,
                    status = StudySessionStatus.PAUSED,
                    dateKey = resolvedDateKey,
                    blockId = latest.planItemId,
                    label = latest.label.orEmpty(),
                    subjectIds = subjects,
                    primaryMaterialId = latest.materialId ?: materials.firstOrNull(),
                    linkedMaterialIds = materials,
                    baselineSeconds = resolvedBaseline,
                    targetSeconds = resolvedTarget,
                    launchPackage = latest.launchPackage,
                    isMockExam = latest.isMockExam,
                    sourceType = resolvedSourceType,
                    startedAtEpochMs = latest.startedAtEpochMs,
                    startedAtElapsedMs = 0L,
                    accumulatedMs = latest.accumulatedMs,
                    currentSessionElapsedMs = latest.accumulatedMs,
                    rebootTruncatedSessionId = latest.id,
                    goalReachedAlertFired = (resolvedBaseline + latest.accumulatedMs / 1000L) >= resolvedTarget
                )
                TimerCoordinator.setStudySessionActive(true)
            }
            parsedStatus == StudySessionStatus.RUNNING -> {
                val restoredElapsed = (latest.accumulatedMs + (nowElapsed - latest.startedAtElapsedMs)).coerceAtLeast(0L)
                _state.value = StudySessionState(
                    sessionId = latest.id,
                    status = StudySessionStatus.RUNNING,
                    dateKey = resolvedDateKey,
                    blockId = latest.planItemId,
                    label = latest.label.orEmpty(),
                    subjectIds = subjects,
                    primaryMaterialId = latest.materialId ?: materials.firstOrNull(),
                    linkedMaterialIds = materials,
                    baselineSeconds = resolvedBaseline,
                    targetSeconds = resolvedTarget,
                    launchPackage = latest.launchPackage,
                    isMockExam = latest.isMockExam,
                    sourceType = resolvedSourceType,
                    startedAtEpochMs = latest.startedAtEpochMs,
                    startedAtElapsedMs = latest.startedAtElapsedMs,
                    accumulatedMs = latest.accumulatedMs,
                    currentSessionElapsedMs = restoredElapsed,
                    goalReachedAlertFired = (resolvedBaseline + restoredElapsed / 1000L) >= resolvedTarget
                )
                TimerCoordinator.setStudySessionActive(true)
                startTicker()
            }
            parsedStatus == StudySessionStatus.PAUSED || parsedStatus == StudySessionStatus.PREPARED -> {
                _state.value = StudySessionState(
                    sessionId = latest.id,
                    status = parsedStatus,
                    dateKey = resolvedDateKey,
                    blockId = latest.planItemId,
                    label = latest.label.orEmpty(),
                    subjectIds = subjects,
                    primaryMaterialId = latest.materialId ?: materials.firstOrNull(),
                    linkedMaterialIds = materials,
                    baselineSeconds = resolvedBaseline,
                    targetSeconds = resolvedTarget,
                    launchPackage = latest.launchPackage,
                    isMockExam = latest.isMockExam,
                    sourceType = resolvedSourceType,
                    startedAtEpochMs = latest.startedAtEpochMs,
                    startedAtElapsedMs = latest.startedAtElapsedMs,
                    accumulatedMs = latest.accumulatedMs,
                    currentSessionElapsedMs = latest.accumulatedMs,
                    goalReachedAlertFired = (resolvedBaseline + latest.accumulatedMs / 1000L) >= resolvedTarget
                )
                TimerCoordinator.setStudySessionActive(true)
            }
            parsedStatus == StudySessionStatus.ENDED_PENDING -> {
                _state.value = StudySessionState(
                    sessionId = latest.id,
                    status = StudySessionStatus.ENDED_PENDING,
                    dateKey = resolvedDateKey,
                    blockId = latest.planItemId,
                    label = latest.label.orEmpty(),
                    subjectIds = subjects,
                    primaryMaterialId = latest.materialId ?: materials.firstOrNull(),
                    linkedMaterialIds = materials,
                    baselineSeconds = resolvedBaseline,
                    targetSeconds = resolvedTarget,
                    launchPackage = latest.launchPackage,
                    isMockExam = latest.isMockExam,
                    sourceType = resolvedSourceType,
                    startedAtEpochMs = latest.startedAtEpochMs,
                    startedAtElapsedMs = latest.startedAtElapsedMs,
                    accumulatedMs = latest.accumulatedMs,
                    currentSessionElapsedMs = latest.accumulatedMs,
                    completedAtEpochMs = latest.updatedAt
                )
                TimerCoordinator.setStudySessionActive(false)
            }
        }
    }

    fun suspendUiTickerForBackground() {
        tickerJob?.cancel()
    }

    fun resumeUiTickerIfRunning() {
        val current = _state.value
        if (current.status == StudySessionStatus.RUNNING) {
            _state.update { it.copy(currentSessionElapsedMs = computeCurrentElapsedMs(current)) }
            startTicker()
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val current = _state.value
                if (current.status != StudySessionStatus.RUNNING) break
                val elapsed = computeCurrentElapsedMs(current)
                val totalSec = current.baselineSeconds + (elapsed / 1000L)
                val reachedNow = !current.goalReachedAlertFired && totalSec >= current.targetSeconds
                val next = current.copy(
                    currentSessionElapsedMs = elapsed,
                    goalReachedAlertFired = current.goalReachedAlertFired || reachedNow
                )
                _state.value = next
                if (reachedNow && appSettingsRepository?.studyGoalReachedAlertEnabled?.value == true) {
                    _goalReachedEvents.tryEmit(next)
                }
                delay(200L)
            }
        }
    }

    private fun computeCurrentElapsedMs(state: StudySessionState): Long {
        if (state.status != StudySessionStatus.RUNNING) {
            return state.accumulatedMs.coerceAtLeast(0L)
        }
        val delta = (elapsedRealtimeProvider() - state.startedAtElapsedMs).coerceAtLeast(0L)
        return (state.accumulatedMs + delta).coerceAtLeast(0L)
    }

    private fun StudySessionState.toEntity(updatedAt: Long): TimerSessionEntity =
        TimerSessionEntity(
            id = sessionId ?: "",
            sessionType = TimerSessionType.STUDY_PLAN.name,
            status = status.name,
            startedAtEpochMs = startedAtEpochMs,
            startedAtElapsedMs = startedAtElapsedMs,
            accumulatedMs = accumulatedMs,
            updatedAt = updatedAt,
            planId = "daily:$dateKey",
            planItemId = blockId,
            subjectId = subjectIds.firstOrNull(),
            materialId = primaryMaterialId ?: linkedMaterialIds.firstOrNull(),
            chapterId = null,
            targetSeconds = targetSeconds,
            baselineSeconds = baselineSeconds,
            launchPackage = launchPackage,
            label = label,
            linkedMaterialIdsCsv = linkedMaterialIds.joinToString(","),
            linkedSubjectIdsCsv = subjectIds.joinToString(","),
            dateKey = dateKey,
            isMockExam = isMockExam
        )

    private fun parsePlannerDateOrNull(iso: String): PlannerDate? {
        val parts = iso.trim().split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        return runCatching { PlannerDate(y, m, d) }.getOrNull()
    }
}
