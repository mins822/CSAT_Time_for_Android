package com.example.ui.utils

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlin.math.roundToInt

/**
 * 3아이콘 내비게이션('타종' · '그룹' · '설정') 전환 및 길게 누르기 제스처용 탭별 고유 촉각 피드백 헬퍼.
 * - 설정 > 진동 옵션의 내비게이션·터치 햅틱 설정(enabled)을 엄격히 따릅니다.
 * - 타종(1), 그룹(3), 설정(5) 각 탭의 성격을 반영한 고유 미세 진동 서명을 제공합니다.
 */
object NavHapticHelper {

    /**
     * 탭 클릭 전환 또는 슬라이드 제스처 탭 전환 시 진입 탭(targetTab)에 맞는 고유 진동 패턴을 발생시킵니다.
     *
     * @param targetTab 진입 대상 탭 인덱스 (1: 타종, 3: 그룹, 5: 설정, 그 외: 보조 탭)
     * @param isGestureStep 길게 눌러 슬라이드하며 연속 전환 중일 때 진폭을 부드럽게 감쇠합니다.
     */
    fun performNavTabSwitchHaptic(
        view: View,
        haptic: HapticFeedback,
        enabled: Boolean,
        isGestureStep: Boolean = false,
        targetTab: Int = -1
    ) {
        if (!enabled) return

        val ampScale = if (isGestureStep) 0.60f else 1.0f
        if (performDistinctTabVibration(view.context, targetTab, ampScale)) {
            return
        }

        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (isGestureStep) {
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            } else {
                HapticFeedbackConstants.SEGMENT_TICK
            }
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        val performed = view.performHapticFeedback(constant)
        if (!performed) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    /**
     * 내비게이션 바 길게 누르기 제스처 진입 시 햅틱 피드백을 발생시킵니다.
     */
    fun performNavHoldStartHaptic(
        view: View,
        haptic: HapticFeedback,
        enabled: Boolean
    ) {
        if (!enabled) return
        val performed = view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (!performed) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    private fun performDistinctTabVibration(
        context: Context,
        targetTab: Int,
        ampScale: Float
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val vibrator = resolveVibrator(context) ?: return false
        if (!runCatching { vibrator.hasVibrator() }.getOrDefault(false)) return false

        val effect: VibrationEffect = runCatching {
            buildTabSignatureEffect(vibrator, targetTab, ampScale)
        }.getOrNull() ?: return false

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                vibrator.vibrate(effect, attrs)
            } else {
                vibrator.vibrate(effect)
            }
            true
        }.getOrDefault(false)
    }

    private fun buildTabSignatureEffect(
        vibrator: Vibrator,
        targetTab: Int,
        ampScale: Float
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            when (targetTab) {
                // 1. 타종 탭: 맑은 종의 타격을 연상시키는 크리스프 더블 벨 틱 (예비 틱 + 선명한 메인 클릭 팝)
                1 -> {
                    if (vibrator.areAllPrimitivesSupported(
                            VibrationEffect.Composition.PRIMITIVE_TICK,
                            VibrationEffect.Composition.PRIMITIVE_CLICK
                        )
                    ) {
                        return VibrationEffect.startComposition()
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.46f * ampScale).coerceIn(0.15f, 1f)
                            )
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_CLICK,
                                (0.84f * ampScale).coerceIn(0.20f, 1f),
                                26
                            )
                            .compose()
                    }
                }
                // 3. 그룹 탭: 폴더 묶음이 차분하게 안착하는 소프트 로우-미드 원투 펄스
                3 -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        vibrator.areAllPrimitivesSupported(
                            VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                            VibrationEffect.Composition.PRIMITIVE_TICK
                        )
                    ) {
                        return VibrationEffect.startComposition()
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                                (0.78f * ampScale).coerceIn(0.20f, 1f)
                            )
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.52f * ampScale).coerceIn(0.15f, 1f),
                                34
                            )
                            .compose()
                    }
                    if (vibrator.areAllPrimitivesSupported(
                            VibrationEffect.Composition.PRIMITIVE_THUD,
                            VibrationEffect.Composition.PRIMITIVE_TICK
                        )
                    ) {
                        return VibrationEffect.startComposition()
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_THUD,
                                (0.56f * ampScale).coerceIn(0.18f, 1f)
                            )
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.48f * ampScale).coerceIn(0.15f, 1f),
                                32
                            )
                            .compose()
                    }
                }
                // 5. 설정 탭: 정밀한 톱니 기어가 맞물리는 듯한 촘촘한 마이크로 기어 더블 틱
                5 -> {
                    if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        return VibrationEffect.startComposition()
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.56f * ampScale).coerceIn(0.15f, 1f)
                            )
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.72f * ampScale).coerceIn(0.18f, 1f),
                                18
                            )
                            .compose()
                    }
                }
                else -> {
                    if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        return VibrationEffect.startComposition()
                            .addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                (0.62f * ampScale).coerceIn(0.15f, 1f)
                            )
                            .compose()
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hasAmpControl = runCatching { vibrator.hasAmplitudeControl() }.getOrDefault(false)
            return when (targetTab) {
                1 -> {
                    val a1 = if (hasAmpControl) (96 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    val a2 = if (hasAmpControl) (185 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    if (hasAmpControl) {
                        VibrationEffect.createWaveform(longArrayOf(0L, 8L, 24L, 12L), intArrayOf(0, a1, 0, a2), -1)
                    } else {
                        VibrationEffect.createWaveform(longArrayOf(0L, 8L, 24L, 11L), -1)
                    }
                }
                3 -> {
                    val a1 = if (hasAmpControl) (145 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    val a2 = if (hasAmpControl) (92 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    if (hasAmpControl) {
                        VibrationEffect.createWaveform(longArrayOf(0L, 14L, 30L, 9L), intArrayOf(0, a1, 0, a2), -1)
                    } else {
                        VibrationEffect.createWaveform(longArrayOf(0L, 13L, 30L, 8L), -1)
                    }
                }
                5 -> {
                    val a1 = if (hasAmpControl) (112 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    val a2 = if (hasAmpControl) (148 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    if (hasAmpControl) {
                        VibrationEffect.createWaveform(longArrayOf(0L, 7L, 16L, 8L), intArrayOf(0, a1, 0, a2), -1)
                    } else {
                        VibrationEffect.createWaveform(longArrayOf(0L, 6L, 16L, 7L), -1)
                    }
                }
                else -> {
                    val a = if (hasAmpControl) (120 * ampScale).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                    VibrationEffect.createOneShot(9L, a)
                }
            }
        }
        return null
    }
}
