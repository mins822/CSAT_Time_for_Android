package com.example.domain.alarm

import android.content.Context
import com.example.alarm.PlaybackLogger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

data class ExternalTimerCommand(
    val action: String, // "START", "PAUSE", "RESUME", "RESET", "ADD_TIME"
    val durationSeconds: Long = 0L,
    val label: String = "타이머",
    val timestampMs: Long = System.currentTimeMillis()
)

data class ExternalStopwatchCommand(
    val action: String, // "START", "PAUSE", "RESET", "LAP"
    val timestampMs: Long = System.currentTimeMillis()
)

data class TimerSnapshot(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val totalSeconds: Long = 0L,
    val remainingSeconds: Long = 0L,
    val label: String = "타이머"
)

data class BellReservationTrigger(
    val scheduleId: Long,
    val title: String,
    val sequenceConfigJson: String?,
    val startNodeId: String?,
    val volume: Float = 0.8f,
    val vibrate: Boolean = true,
    val triggerRealtimeMs: Long = android.os.SystemClock.elapsedRealtime(),
    val triggerEpochMs: Long = System.currentTimeMillis()
)

data class BackgroundBellRuntimeSnapshot(
    val trigger: BellReservationTrigger,
    val initialElapsedSec: Double,
    val initialStepIndex: Int,
    val startedAtRealtimeMs: Long,
    val firedStepIndices: Set<Int>,
    val isPaused: Boolean = false,
    val pausedElapsedSec: Double = 0.0
)

object TimerCoordinator {
    private val _pendingTimerCommand = MutableStateFlow<ExternalTimerCommand?>(null)
    val pendingTimerCommand: StateFlow<ExternalTimerCommand?> = _pendingTimerCommand.asStateFlow()

    private val _pendingCsatTimerCommand = MutableStateFlow<ExternalTimerCommand?>(null)
    val pendingCsatTimerCommand: StateFlow<ExternalTimerCommand?> = _pendingCsatTimerCommand.asStateFlow()

    private val _isCsatTimerActive = MutableStateFlow(false)
    val isCsatTimerActive: StateFlow<Boolean> = _isCsatTimerActive.asStateFlow()

    private val _isCsatViewModelAttached = MutableStateFlow(false)
    val isCsatViewModelAttached: StateFlow<Boolean> = _isCsatViewModelAttached.asStateFlow()

    private val _hasRuntimeSessionActive = MutableStateFlow(false)
    val hasRuntimeSessionActive: StateFlow<Boolean> = _hasRuntimeSessionActive.asStateFlow()

    private val _hasStudySessionActive = MutableStateFlow(false)
    val hasStudySessionActive: StateFlow<Boolean> = _hasStudySessionActive.asStateFlow()

    private val ownerLock = Any()
    private val attachedViewModelTokens = linkedSetOf<String>()
    private val executionCapableTokens = linkedSetOf<String>()

    @Volatile
    private var activeSessionOwnerToken: String? = null

    private val _bellReservationChannel = Channel<BellReservationTrigger>(capacity = 8)
    val bellReservationFlow: Flow<BellReservationTrigger> = _bellReservationChannel.receiveAsFlow()

    private val _bellTabFocusEvents = Channel<Long>(capacity = 8)
    val bellTabFocusFlow: Flow<Long> = _bellTabFocusEvents.receiveAsFlow()

    private val _activeBackgroundBellSnapshot = MutableStateFlow<BackgroundBellRuntimeSnapshot?>(null)
    val activeBackgroundBellSnapshot: StateFlow<BackgroundBellRuntimeSnapshot?> = _activeBackgroundBellSnapshot.asStateFlow()

    private val _pendingStopwatchCommand = MutableStateFlow<ExternalStopwatchCommand?>(null)
    val pendingStopwatchCommand: StateFlow<ExternalStopwatchCommand?> = _pendingStopwatchCommand.asStateFlow()

    private val _timerSnapshot = MutableStateFlow(TimerSnapshot())
    val timerSnapshot: StateFlow<TimerSnapshot> = _timerSnapshot.asStateFlow()

    fun setCsatTimerActive(active: Boolean) {
        _isCsatTimerActive.value = active
    }

    fun setRuntimeSessionActive(active: Boolean) {
        _hasRuntimeSessionActive.value = active
    }

    fun setStudySessionActive(active: Boolean) {
        _hasStudySessionActive.value = active
    }

    fun hasAnyActiveSession(): Boolean =
        _isCsatTimerActive.value || _hasRuntimeSessionActive.value || _hasStudySessionActive.value

    fun attachViewModel(ownerToken: String, canExecuteSession: Boolean = true) {
        synchronized(ownerLock) {
            attachedViewModelTokens.add(ownerToken)
            if (canExecuteSession) {
                executionCapableTokens.add(ownerToken)
            } else {
                executionCapableTokens.remove(ownerToken)
            }
            _isCsatViewModelAttached.value = attachedViewModelTokens.isNotEmpty()
        }
    }

    fun setViewModelExecutionCapable(ownerToken: String, canExecuteSession: Boolean) {
        synchronized(ownerLock) {
            if (canExecuteSession) {
                if (attachedViewModelTokens.contains(ownerToken)) {
                    executionCapableTokens.add(ownerToken)
                }
            } else {
                executionCapableTokens.remove(ownerToken)
                if (activeSessionOwnerToken == ownerToken) {
                    activeSessionOwnerToken = executionCapableTokens.lastOrNull()
                }
            }
        }
    }

    /**
     * Activity ViewModel 해제 시 소유자 토큰과 부착 수를 기준으로 안전하게 정리합니다.
     * 반환값: 남아 있는 ViewModel이 없으면 true.
     */
    fun detachViewModel(ownerToken: String): Boolean = synchronized(ownerLock) {
        attachedViewModelTokens.remove(ownerToken)
        executionCapableTokens.remove(ownerToken)
        if (activeSessionOwnerToken == ownerToken) {
            activeSessionOwnerToken = executionCapableTokens.lastOrNull()
        }
        val noneLeft = attachedViewModelTokens.isEmpty()
        _isCsatViewModelAttached.value = !noneLeft
        noneLeft
    }

    fun attachedViewModelCount(): Int = synchronized(ownerLock) {
        attachedViewModelTokens.size
    }

    /**
     * 타종 예약 트리거를 포그라운드에서 실행할 수 있는 소유자 ViewModel이 있는지 반환합니다.
     * 설정 전용 화면만 열려 있으면 false를 반환하여 백그라운드 서비스([com.example.alarm.TimerWakeLockService])로
     * 안전하게 위임되도록 합니다.
     */
    fun hasSessionHandler(): Boolean = synchronized(ownerLock) {
        val currentOwner = activeSessionOwnerToken
        if (currentOwner != null) {
            executionCapableTokens.contains(currentOwner)
        } else {
            executionCapableTokens.isNotEmpty()
        }
    }

    fun claimSessionOwner(ownerToken: String) {
        synchronized(ownerLock) {
            attachedViewModelTokens.add(ownerToken)
            executionCapableTokens.add(ownerToken)
            activeSessionOwnerToken = ownerToken
            _isCsatViewModelAttached.value = true
        }
    }

    /**
     * 현재 토큰이 활성 세션 소유자였거나 소유자가 없는 경우에만 true 반환.
     */
    fun releaseSessionOwner(ownerToken: String): Boolean = synchronized(ownerLock) {
        val wasOwner = activeSessionOwnerToken == null || activeSessionOwnerToken == ownerToken
        if (activeSessionOwnerToken == ownerToken) {
            activeSessionOwnerToken = null
        }
        wasOwner
    }

    fun currentOwnerToken(): String? = synchronized(ownerLock) {
        activeSessionOwnerToken
    }

    /**
     * T2: 여러 Activity의 ViewModel이 동시에 명령 Flow를 수집할 때
     * 단일 실행 가능 소유자 ViewModel만 명령을 처리·소비하도록 판별합니다.
     */
    fun canHandleSessionCommand(ownerToken: String): Boolean = synchronized(ownerLock) {
        if (attachedViewModelTokens.contains(ownerToken) && !executionCapableTokens.contains(ownerToken)) {
            return false
        }
        val currentOwner = activeSessionOwnerToken
        if (currentOwner != null) {
            currentOwner == ownerToken
        } else {
            executionCapableTokens.isEmpty() || executionCapableTokens.lastOrNull() == ownerToken
        }
    }

    fun setCsatViewModelAttached(attached: Boolean) {
        synchronized(ownerLock) {
            if (attached) {
                _isCsatViewModelAttached.value = true
            } else {
                if (attachedViewModelTokens.isEmpty()) {
                    activeSessionOwnerToken = null
                    _isCsatViewModelAttached.value = false
                }
            }
        }
    }

    fun updateBackgroundBellSnapshot(snapshot: BackgroundBellRuntimeSnapshot?) {
        _activeBackgroundBellSnapshot.value = snapshot
    }

    fun consumeBackgroundBellSnapshot(): BackgroundBellRuntimeSnapshot? {
        val current = _activeBackgroundBellSnapshot.value
        _activeBackgroundBellSnapshot.value = null
        return current
    }

    fun requestBellTabFocus() {
        _bellTabFocusEvents.trySend(System.currentTimeMillis())
    }

    fun triggerBellReservation(context: Context, trigger: BellReservationTrigger) {
        val hasHandler = hasSessionHandler()
        PlaybackLogger.logEventIfEnabled(
            context,
            "BELL_RESERVATION_AUTO_START",
            "타종 예약 자동 시작 트리거: id=${trigger.scheduleId}, title=${trigger.title}, startNodeId=${trigger.startNodeId ?: "처음부터"}, attached=${_isCsatViewModelAttached.value}, hasSessionHandler=$hasHandler"
        )
        requestBellTabFocus()
        if (hasHandler) {
            val sent = _bellReservationChannel.trySend(trigger).isSuccess
            if (sent) return
        }
        com.example.alarm.TimerWakeLockService.startBackgroundBellReservation(
            context = context.applicationContext,
            trigger = trigger
        )
    }

    fun updateSnapshot(
        isRunning: Boolean,
        isPaused: Boolean,
        totalSeconds: Long,
        remainingSeconds: Long,
        label: String
    ) {
        _timerSnapshot.value = TimerSnapshot(
            isRunning = isRunning,
            isPaused = isPaused,
            totalSeconds = totalSeconds,
            remainingSeconds = remainingSeconds,
            label = label
        )
    }

    fun dispatchTimerCommand(context: Context, action: String, durationSeconds: Long = 0L, label: String = "타이머") {
        PlaybackLogger.logEventIfEnabled(
            context,
            "TIMER_COORDINATOR_COMMAND",
            "타이머 제어 명령 수신: action=$action, duration=${durationSeconds}s, label=$label"
        )
        _pendingTimerCommand.value = ExternalTimerCommand(
            action = action.uppercase(),
            durationSeconds = durationSeconds,
            label = label
        )
    }

    fun consumeTimerCommand() {
        _pendingTimerCommand.value = null
    }

    fun dispatchCsatTimerCommand(context: Context, action: String, label: String = "수능 타종 타이머") {
        PlaybackLogger.logEventIfEnabled(
            context,
            "CSAT_TIMER_COORDINATOR_COMMAND",
            "수능 타이머 제어 명령 수신: action=$action, label=$label"
        )
        _pendingCsatTimerCommand.value = ExternalTimerCommand(
            action = action.uppercase(),
            durationSeconds = 0L,
            label = label
        )
    }

    fun consumeCsatTimerCommand() {
        _pendingCsatTimerCommand.value = null
    }

    fun dispatchStopwatchCommand(context: Context, action: String) {
        PlaybackLogger.logEventIfEnabled(
            context,
            "STOPWATCH_COORDINATOR_COMMAND",
            "스톱워치 제어 명령 수신: action=$action"
        )
        _pendingStopwatchCommand.value = ExternalStopwatchCommand(
            action = action.uppercase()
        )
    }

    fun consumeStopwatchCommand() {
        _pendingStopwatchCommand.value = null
    }

    fun resetCoordinatorStateForTesting() {
        synchronized(ownerLock) {
            attachedViewModelTokens.clear()
            executionCapableTokens.clear()
            activeSessionOwnerToken = null
        }
        _isCsatViewModelAttached.value = false
        _isCsatTimerActive.value = false
        _hasRuntimeSessionActive.value = false
        _hasStudySessionActive.value = false
        _pendingTimerCommand.value = null
        _pendingCsatTimerCommand.value = null
        _pendingStopwatchCommand.value = null
        _activeBackgroundBellSnapshot.value = null
        _timerSnapshot.value = TimerSnapshot()
    }
}
