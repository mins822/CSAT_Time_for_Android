package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import com.example.alarm.AppExecutionState
import com.example.alarm.AppStateManager
import kotlin.math.abs

/**
 * 기기 중력 센서 오프셋을 반환합니다.
 * - 미세 떨림 데드존(0.015f) 및 저역통과 필터(LPF)를 적용하여 정지 상태에서 불필요한 리컴포지션과 물리 채널 호출을 차단합니다.
 * - Pair<Float, Float> 박싱 할당 대신 인라인 값 클래스(Offset)를 반환하여 힙 메모리 할당을 0으로 유지합니다.
 */
@Composable
fun rememberGravityOffset(): Offset {
    val context = LocalContext.current
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val appState by AppStateManager.executionState.collectAsState()

    DisposableEffect(context, appState) {
        if (appState != AppExecutionState.FOREGROUND) {
            return@DisposableEffect onDispose {}
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var filteredX = offsetX
        var filteredY = offsetY
        val deadzone = 0.015f
        val lpfAlpha = 0.25f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val values = event?.values ?: return
                if (values.size < 2) return
                val rawX = (-values[0] / 9.8f).coerceIn(-1f, 1f)
                val rawY = (values[1] / 9.8f).coerceIn(-1f, 1f)
                filteredX += (rawX - filteredX) * lpfAlpha
                filteredY += (rawY - filteredY) * lpfAlpha

                if (abs(filteredX - offsetX) >= deadzone || abs(filteredY - offsetY) >= deadzone) {
                    offsetX = filteredX
                    offsetY = filteredY
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        gravitySensor?.let {
            sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return Offset(offsetX, offsetY)
}

