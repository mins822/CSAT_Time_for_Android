package com.example.ui.utils

import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

enum class GestureScaleState {
    NORMAL,
    POPUP,
    DRAGGING,
    HOLDING
}

/**
 * 사이드바 및 하단 네비게이션 바 롱프레스-드래그 제스처의 실시간 속도·진행률·창 전환 시점을
 * 리컴포지션 없이 애니메이션 프레임 루프(withFrameNanos)에 전달하는 텔레메트리 객체
 */
object GestureDragTelemetry {
    @Volatile
    var popupStartUptimeMs: Long = 0L
        private set

    @Volatile
    var lastMoveUptimeMs: Long = 0L
        private set

    @Volatile
    var smoothedSpeedDpPerSec: Double = 0.0
        private set

    @Volatile
    var peakStrokeSpeedDpPerSec: Double = 0.0
        private set

    @Volatile
    var progressToNextTab: Double = 0.0
        private set

    @Volatile
    var tabSwitchCount: Int = 0
        private set

    @Volatile
    var lastTabSwitchUptimeMs: Long = 0L
        private set

    fun onGesturePopupStarted() {
        val now = SystemClock.uptimeMillis()
        popupStartUptimeMs = now
        lastMoveUptimeMs = now
        smoothedSpeedDpPerSec = 0.0
        peakStrokeSpeedDpPerSec = 0.0
        progressToNextTab = 0.0
        tabSwitchCount = 0
        lastTabSwitchUptimeMs = 0L
    }

    fun onDragMove(deltaDp: Float, progressFractionToSwitch: Float) {
        val now = SystemClock.uptimeMillis()
        val dtMs = (now - lastMoveUptimeMs).coerceIn(1L, 250L)
        lastMoveUptimeMs = now

        val instantSpeedDpPerSec = (abs(deltaDp).toDouble() / dtMs.toDouble()) * 1000.0
        // 지수 이동 평균으로 노이즈를 억제하되 급가속에는 즉각 반응
        val alpha = if (instantSpeedDpPerSec > smoothedSpeedDpPerSec) 0.55 else 0.30
        smoothedSpeedDpPerSec = smoothedSpeedDpPerSec * (1.0 - alpha) + instantSpeedDpPerSec * alpha
        peakStrokeSpeedDpPerSec = max(peakStrokeSpeedDpPerSec, smoothedSpeedDpPerSec)
        progressToNextTab = progressFractionToSwitch.toDouble().coerceIn(0.0, 1.0)
    }

    fun onTabSwitchedDuringGesture() {
        val now = SystemClock.uptimeMillis()
        tabSwitchCount += 1
        lastTabSwitchUptimeMs = now
        progressToNextTab = 0.0
    }

    fun onGestureEnded() {
        smoothedSpeedDpPerSec = 0.0
        peakStrokeSpeedDpPerSec = 0.0
        progressToNextTab = 0.0
    }

    /**
     * 현재 프레임 시점 기준 유효 드래그 속도(dp/s) 반환
     * (포인터 이벤트가 잠시 멈추면 시간에 따라 자연스럽게 감쇠)
     */
    fun getEffectiveSpeedDpPerSec(): Double {
        val now = SystemClock.uptimeMillis()
        val idleMs = (now - lastMoveUptimeMs).coerceAtLeast(0L)
        if (idleMs > 300L) return 0.0
        val decay = exp(-idleMs.toDouble() / 90.0)
        return smoothedSpeedDpPerSec * decay
    }
}
