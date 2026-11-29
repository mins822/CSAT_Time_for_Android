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

    fun setCsatViewModelAttached(attached: Boolean) {
        _isCsatViewModelAttached.value = attached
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
        PlaybackLogger.logEventIfEnabled(
            context,
            "BELL_RESERVATION_AUTO_START",
            "타종 예약 자동 시작 트리거: id=${trigger.scheduleId}, title=${trigger.title}, startNodeId=${trigger.startNodeId ?: "처음부터"}, attached=${_isCsatViewModelAttached.value}"
        )
        requestBellTabFocus()
        if (_isCsatViewModelAttached.value) {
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
}
