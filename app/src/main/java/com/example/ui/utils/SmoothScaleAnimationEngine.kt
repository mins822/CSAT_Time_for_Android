package com.example.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * 제스처 기반 화면 컨텐츠 배율 및 내비게이션 인디케이터 팽창 애니메이션을
 * 단일 거대 점탄성 물리 엔진(UnifiedViscoelasticEngine)에 명령(ViscoelasticCommand.DriveChannel)으로
 * 전달하여 제어하는 통합 어댑터.
 */
object SmoothScaleMath {
    const val MIN_SCALE: Double = 0.85
    const val FINAL_STOP_SCALE: Double = 0.87
}

@Composable
fun rememberSmoothContentScale(
    gestureScaleState: GestureScaleState,
    targetScale: Double = 0.96,
    minDragScale: Double = SmoothScaleMath.MIN_SCALE,
    holdingStopScale: Double = SmoothScaleMath.FINAL_STOP_SCALE
): State<Float> {
    var dynamicTarget by remember { mutableFloatStateOf(1.0f) }
    var currentNormalizedSpeed by remember { mutableFloatStateOf(0.0f) }

    LaunchedEffect(gestureScaleState, targetScale, minDragScale, holdingStopScale) {
        when (gestureScaleState) {
            GestureScaleState.POPUP -> {
                dynamicTarget = targetScale.toFloat()
            }
            GestureScaleState.DRAGGING -> {
                while (true) {
                    withFrameNanos {
                        val speed = (GestureDragTelemetry.getEffectiveSpeedDpPerSec() / 650.0).toFloat().coerceIn(0f, 1f)
                        currentNormalizedSpeed = speed
                        val span = (targetScale - minDragScale).toFloat().coerceAtLeast(0.02f)
                        val shrink = span * (0.45f + 0.55f * speed)
                        dynamicTarget = (targetScale.toFloat() - shrink).coerceIn(minDragScale.toFloat(), 1.0f)
                    }
                }
            }
            GestureScaleState.HOLDING -> {
                dynamicTarget = holdingStopScale.toFloat()
            }
            GestureScaleState.NORMAL -> {
                dynamicTarget = 1.0f
            }
        }
    }

    val effectiveTarget = when (gestureScaleState) {
        GestureScaleState.NORMAL -> 1.0f
        GestureScaleState.POPUP -> targetScale.toFloat()
        GestureScaleState.HOLDING -> holdingStopScale.toFloat()
        GestureScaleState.DRAGGING -> dynamicTarget
    }

    return rememberViscoelasticFloatAsState(
        targetValue = effectiveTarget,
        profile = ViscoelasticProfilePresets.GESTURE_RUBBER_SCALE,
        impulseVelocity = 0f,
        visibilityThreshold = 0.0004f,
        label = "UnifiedViscoelasticContentScale"
    )
}

@Composable
fun rememberSmoothNavIndicatorScale(
    gestureScaleState: GestureScaleState,
    popupScale: Double = 1.07,
    minDragScale: Double = SmoothScaleMath.MIN_SCALE,
    holdingStopScale: Double = SmoothScaleMath.FINAL_STOP_SCALE
): State<Float> {
    var dynamicTarget by remember { mutableFloatStateOf(1.0f) }
    var currentNormalizedSpeed by remember { mutableFloatStateOf(0.0f) }

    LaunchedEffect(gestureScaleState, popupScale, minDragScale, holdingStopScale) {
        when (gestureScaleState) {
            GestureScaleState.POPUP -> {
                dynamicTarget = popupScale.toFloat()
            }
            GestureScaleState.DRAGGING -> {
                while (true) {
                    withFrameNanos {
                        val speed = (GestureDragTelemetry.getEffectiveSpeedDpPerSec() / 650.0).toFloat().coerceIn(0f, 1f)
                        currentNormalizedSpeed = speed
                        val swell = (popupScale.toFloat() - 1.0f).coerceAtLeast(0.06f) * (1.0f + 0.45f * speed)
                        dynamicTarget = (1.0f + swell).coerceIn(1.0f, 1.38f)
                    }
                }
            }
            GestureScaleState.HOLDING -> {
                dynamicTarget = ((popupScale.toFloat() + 1.0f) * 0.52f).coerceIn(1.02f, 1.22f)
            }
            GestureScaleState.NORMAL -> {
                dynamicTarget = 1.0f
            }
        }
    }

    val effectiveTarget = when (gestureScaleState) {
        GestureScaleState.NORMAL -> 1.0f
        GestureScaleState.POPUP -> popupScale.toFloat()
        GestureScaleState.HOLDING -> ((popupScale.toFloat() + 1.0f) * 0.52f).coerceIn(1.02f, 1.22f)
        GestureScaleState.DRAGGING -> dynamicTarget
    }

    return rememberViscoelasticFloatAsState(
        targetValue = effectiveTarget,
        profile = ViscoelasticProfilePresets.NAV_INDICATOR_SLIDE,
        impulseVelocity = 0f,
        visibilityThreshold = 0.0004f,
        label = "UnifiedViscoelasticNavIndicatorScale"
    )
}
