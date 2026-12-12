package com.example.ui.utils

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.alarm.PlaybackLogger
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * =========================================================================================
 * 단일 거대 점탄성 물리 알고리즘 (Unified Grand Viscoelastic Physics Engine)
 * =========================================================================================
 *
 * 앱 내부의 모든 애니메이션(2D 알람/그룹 카드 드래그·슬롯 스왑·롱프레스 확대, 하단/사이드 내비게이션
 * 인디케이터 이동·팽창, 사이드바 폭 개폐, 메인 화면 제스처 스케일, 탭 화면 전환, FAB 스피드 다이얼,
 * 다중 선택 상단 바, 아코디언 전개, 타이머/백업 진행 게이지, 터치 리플 파동)을 단일 점탄성 지배 방정식과
 * 명령(Command) 기반 물리 파라미터 전달 구조로 통합 제어합니다.
 *
 * 지배 방정식:
 *   ρ ẍ = ∇·(σ_탄성 + σ_점성) - ρ γ v + f_손 + f_장 + f_제어
 *   - σ_탄성: Neo-Hookean 초탄성 + 비선형 변형 경화(SS) (높은 전단/체적 강성으로 단단하고 선명한 형상 유지)
 *   - σ_점성: Kelvin-Voigt 점성(2ηD + ζ tr(D) I) + 이웃 정점 속도차 완화(CS)
 *   - f_손: 재료 좌표 가우시안 패치 + 초저지연 포인터 감쇠 스프링 (빠른 집고 끌기 시 즉각 추종)
 *   - f_장: 공간의 힘의 장 a(x,t) = d · A · G(t) · φ(u) (앞쪽 SR 선행 + 뒤쪽 PQ 조기 가속 추종)
 *   - f_제어: 목표 형상/위치 복원력 ω²(x_target - x) - 2 ζ_c ω v
 */

@Immutable
data class ViscoelasticPhysicsProfile(
    val name: String,
    val mu: Double,                 // 전단 탄성 계수 (단단함의 정도)
    val lambdaFactor: Double,       // 체적 탄성 배율 (lam = mu * lambdaFactor)
    val eta: Double,                // 전단 점성 계수
    val zeta: Double,               // 체적 점성 계수
    val gamma: Double,              // 전역 속도 감쇠율
    val strainHardeningSS: Double,  // 변형 경화 계수 (급격한 끌기 시 과도한 늘어짐 방지)
    val edgeSmoothingCS: Double,    // 정점 속도차 완화 계수
    val cmdW: Double,               // 제어 고유진동수 ω (클수록 목표 추종 및 복원이 빠르고 단단함)
    val cmdZ: Double,               // 제어 감쇠비 ζ_c (0.86~0.94: 출렁거림 없는 탄력적 수렴)
    val cmdA: Double,               // 공간의 힘의 장 가속 진폭 A
    val cmdTau: Double,             // 공간의 힘의 장 펄스 피크 시간 τ (작을수록 초반 딸려나오는 시점 단축)
    val cmdPhiL: Double,            // 뒤쪽 경계(PQ) 추종 계수 φ_L (양수일수록 PQ가 지체 없이 즉시 추종)
    val scaleRate: Double,          // 배율(Scale) 수렴 속도
    val grabKG: Double = 480.0,     // 가우시안 잡기 패치 스프링 강성
    val grabCG: Double = 54.0,      // 가우시안 잡기 패치 감쇠
    val grabFMax: Double = 190.0,   // 가우시안 잡기 최대 힘
    val ptrTau: Double = 0.007,     // 포인터 저역통과 시상수 (7ms 초고속 반응)
    val ptrMaxSpeed: Double = 42.0, // 포인터 최대 속도 한계
    val speedMultiplier: Double = 1.0 // 메인 알고리즘 애니메이션 진행 속도 배율 (1.0 = 기본, < 1.0 = 완만함, > 1.0 = 가속)
) {
    // 프레임마다 sqrt 연산을 반복하지 않도록 정적 기본 CFL 시간 간격을 사전 계산
    val baseCflDt: Double = run {
        val h = 0.1
        val lam = mu * lambdaFactor
        val cP = sqrt(lam + 2.0 * mu)
        val nu = 2.0 * eta + zeta + 3.0 * edgeSmoothingCS
        min(2.4e-4, min(0.26 * h / cP, 0.20 * h * h / nu))
    }
}

/**
 * 각 UI 동작 명령에 매핑되는 표준 점탄성 물리 프로파일 프리셋
 */
object ViscoelasticProfilePresets {
    /** 2단계 롱프레스 진입 시 102% 확대 강조 (단단하고 깔끔한 대칭 팽창) */
    val CARD_HOLD_EMPHASIS = ViscoelasticPhysicsProfile(
        name = "CARD_HOLD_EMPHASIS",
        mu = 118.0,
        lambdaFactor = 12.5,
        eta = 8.6,
        zeta = 9.0,
        gamma = 2.4,
        strainHardeningSS = 28.0,
        edgeSmoothingCS = 1.65,
        cmdW = 20.5,
        cmdZ = 0.90,
        cmdA = 76.0,
        cmdTau = 0.018,
        cmdPhiL = 0.48,
        scaleRate = 20.0
    )

    /** 요소를 집고 빠르게 끌 때 지체 없이 즉각 딸려나오는 고강성·초고속 추종 프로파일 */
    val CARD_FAST_DRAG_PULL = ViscoelasticPhysicsProfile(
        name = "CARD_FAST_DRAG_PULL",
        mu = 124.0,
        lambdaFactor = 12.8,
        eta = 8.8,
        zeta = 9.4,
        gamma = 2.2,
        strainHardeningSS = 32.0,
        edgeSmoothingCS = 1.75,
        cmdW = 20.0,
        cmdZ = 0.88,
        cmdA = 118.0,
        cmdTau = 0.016,
        cmdPhiL = 0.45,
        scaleRate = 20.0,
        grabKG = 520.0,
        grabCG = 56.0,
        grabFMax = 210.0,
        ptrTau = 0.006,
        ptrMaxSpeed = 46.0
    )

    /** 알람/그룹 카드가 자리를 비켜주며 새 슬롯으로 재빠르고 단단하게 이동하는 프로파일 */
    val CARD_SLOT_SWAP = ViscoelasticPhysicsProfile(
        name = "CARD_SLOT_SWAP",
        mu = 120.0,
        lambdaFactor = 12.5,
        eta = 8.8,
        zeta = 9.2,
        gamma = 2.35,
        strainHardeningSS = 30.0,
        edgeSmoothingCS = 1.70,
        cmdW = 22.0,
        cmdZ = 0.89,
        cmdA = 142.0,
        cmdTau = 0.018,
        cmdPhiL = 0.44,
        scaleRate = 20.0
    )

    /** 드래그 종료 후 목표 슬롯으로 100% 합동 복귀하는 프로파일 */
    val CARD_RELEASE_SETTLE = ViscoelasticPhysicsProfile(
        name = "CARD_RELEASE_SETTLE",
        mu = 122.0,
        lambdaFactor = 12.5,
        eta = 9.0,
        zeta = 9.5,
        gamma = 2.5,
        strainHardeningSS = 30.0,
        edgeSmoothingCS = 1.72,
        cmdW = 22.5,
        cmdZ = 0.91,
        cmdA = 125.0,
        cmdTau = 0.018,
        cmdPhiL = 0.46,
        scaleRate = 21.0
    )

    /** 하단/사이드 내비게이션 알약(Pill) 인디케이터 이동 및 팽창 프로파일 (임계 감쇠로 진동 0%) */
    val NAV_INDICATOR_SLIDE = ViscoelasticPhysicsProfile(
        name = "NAV_INDICATOR_SLIDE",
        mu = 108.0,
        lambdaFactor = 11.5,
        eta = 9.4,
        zeta = 9.8,
        gamma = 2.8,
        strainHardeningSS = 24.0,
        edgeSmoothingCS = 1.5,
        cmdW = 19.5,
        cmdZ = 1.04,
        cmdA = 36.0,
        cmdTau = 0.022,
        cmdPhiL = 0.52,
        scaleRate = 19.0,
        speedMultiplier = 0.85
    )

    /** 화면 컨텐츠 및 내비게이션 바 드래그 제스처 스케일링 프로파일 */
    val GESTURE_RUBBER_SCALE = ViscoelasticPhysicsProfile(
        name = "GESTURE_RUBBER_SCALE",
        mu = 112.0,
        lambdaFactor = 12.0,
        eta = 9.0,
        zeta = 9.4,
        gamma = 2.6,
        strainHardeningSS = 26.0,
        edgeSmoothingCS = 1.6,
        cmdW = 19.0,
        cmdZ = 1.02,
        cmdA = 42.0,
        cmdTau = 0.019,
        cmdPhiL = 0.50,
        scaleRate = 20.0,
        speedMultiplier = 0.90
    )

    /** 태블릿/폴더블/와이드 화면 사이드바 폭 확장·축소 프로파일 (약 0.38초 내외의 부드럽고 안정적인 0.55x 속도) */
    val SIDEBAR_MORPH = ViscoelasticPhysicsProfile(
        name = "SIDEBAR_MORPH",
        mu = 115.0,
        lambdaFactor = 12.0,
        eta = 9.8,
        zeta = 10.2,
        gamma = 2.9,
        strainHardeningSS = 26.0,
        edgeSmoothingCS = 1.6,
        cmdW = 15.5,
        cmdZ = 1.05,
        cmdA = 32.0,
        cmdTau = 0.026,
        cmdPhiL = 0.56,
        scaleRate = 15.5,
        speedMultiplier = 0.55
    )

    /** FAB 스피드 다이얼, 상단 다중선택 바, 아코디언, 탭 전환, 카드 선택 강조 등 UI 전환 프로파일 */
    val SNAPPY_UI_TRANSITION = ViscoelasticPhysicsProfile(
        name = "SNAPPY_UI_TRANSITION",
        mu = 126.0,
        lambdaFactor = 12.5,
        eta = 9.2,
        zeta = 9.6,
        gamma = 2.6,
        strainHardeningSS = 30.0,
        edgeSmoothingCS = 1.75,
        cmdW = 24.5,
        cmdZ = 0.92,
        cmdA = 115.0,
        cmdTau = 0.015,
        cmdPhiL = 0.52,
        scaleRate = 22.0
    )

    /** 타이머/백업 진행률 및 터치 파동(Ripple) 연속 수렴 프로파일 */
    val SMOOTH_PROGRESS = ViscoelasticPhysicsProfile(
        name = "SMOOTH_PROGRESS",
        mu = 108.0,
        lambdaFactor = 11.8,
        eta = 8.5,
        zeta = 9.0,
        gamma = 2.5,
        strainHardeningSS = 25.0,
        edgeSmoothingCS = 1.6,
        cmdW = 17.5,
        cmdZ = 0.95,
        cmdA = 72.0,
        cmdTau = 0.022,
        cmdPhiL = 0.50,
        scaleRate = 18.0
    )
}

/**
 * 단일 거대 점탄성 엔진에 전달되는 통합 명령(Command) 정의
 */
sealed interface ViscoelasticCommand {
    /** 2D 카드 롱프레스 2단계 102% 확대 강조 및 그랩 패치 준비 명령 */
    data class ActivateHoldEmphasis(
        val bodyId: Long,
        val touchLocalX: Float,
        val touchLocalY: Float,
        val initialDesiredRootX: Float,
        val initialDesiredRootY: Float,
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_HOLD_EMPHASIS,
        val context: Context? = null,
        val cardTag: String = ""
    ) : ViscoelasticCommand

    /** 2D 카드 빠른 집고 끌기 변위 및 속도 전달 명령 */
    data class UpdateGrabDrag(
        val bodyId: Long,
        val newDesiredRootX: Float,
        val newDesiredRootY: Float,
        val deltaX: Float,
        val deltaY: Float,
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_FAST_DRAG_PULL
    ) : ViscoelasticCommand

    /** 2D 카드 슬롯 자리바꿈 이동 명령 */
    data class TriggerSlotShift(
        val bodyId: Long,
        val fromSlotDeltaPxX: Float,
        val fromSlotDeltaPxY: Float,
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_SLOT_SWAP,
        val context: Context? = null,
        val cardTag: String = ""
    ) : ViscoelasticCommand

    /** 2D 카드 그랩 해제 및 100% 원위치 수렴 명령 */
    data class ReleaseToRest(
        val bodyId: Long,
        val remainingOffsetPxX: Float,
        val remainingOffsetPxY: Float,
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE,
        val context: Context? = null,
        val cardTag: String = ""
    ) : ViscoelasticCommand

    /** 2D 카드 즉시 정지 초기화 명령 */
    data class ResetBody(val bodyId: Long) : ViscoelasticCommand

    /** 1D/스칼라 점탄성 연속체 채널 목표값 및 물리 프로파일 구동 명령 */
    data class DriveChannel(
        val channelId: Long,
        val targetValue: Float,
        val impulseVelocity: Float = 0f,
        val profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        val visibilityThreshold: Float = 0.001f,
        val speedMultiplier: Double? = null
    ) : ViscoelasticCommand

    /** 1D/스칼라 점탄성 연속체 채널 즉시 스냅 명령 */
    data class SnapChannel(
        val channelId: Long,
        val snapValue: Float
    ) : ViscoelasticCommand
}

/**
 * 2차원 연속체 유한요소(21 × 13 정점, 480개 삼각형 요소) 정적 위상 및 사전 계산 역행렬
 */
object ViscoelasticMeshTopology {
    const val NX: Int = 21
    const val NY: Int = 13
    const val N: Int = NX * NY

    const val BW: Double = 2.0
    const val BH: Double = 1.25
    const val XS: Double = 1.0
    const val YS: Double = 0.625
    const val C0_X: Double = XS + BW * 0.5
    const val C0_Y: Double = YS + BH * 0.5

    val X0 = DoubleArray(N)
    val Y0 = DoubleArray(N)
    val M = DoubleArray(N)
    val invM = DoubleArray(N)
    val totalMass: Double

    val T: Int = (NX - 1) * (NY - 1) * 2
    val tri0 = IntArray(T)
    val tri1 = IntArray(T)
    val tri2 = IntArray(T)

    val DI = DoubleArray(T * 4)
    val A0t = DoubleArray(T)

    val edgeA: IntArray
    val edgeB: IntArray
    val edgeCount: Int

    const val CORNER_P: Int = 0
    const val CORNER_S: Int = NX - 1
    const val CORNER_Q: Int = (NY - 1) * NX
    const val CORNER_R: Int = (NY - 1) * NX + (NX - 1)

    init {
        for (j in 0 until NY) {
            for (i in 0 until NX) {
                val k = j * NX + i
                X0[k] = XS + BW * i.toDouble() / (NX - 1).toDouble()
                Y0[k] = YS + BH * j.toDouble() / (NY - 1).toDouble()
            }
        }

        var tIdx = 0
        for (j in 0 until NY - 1) {
            for (i in 0 until NX - 1) {
                val a = j * NX + i
                val b = a + 1
                val c = a + NX
                val d = c + 1
                if ((i + j) % 2 == 0) {
                    tri0[tIdx] = a; tri1[tIdx] = b; tri2[tIdx] = d; tIdx++
                    tri0[tIdx] = a; tri1[tIdx] = d; tri2[tIdx] = c; tIdx++
                } else {
                    tri0[tIdx] = a; tri1[tIdx] = b; tri2[tIdx] = c; tIdx++
                    tri0[tIdx] = b; tri1[tIdx] = d; tri2[tIdx] = c; tIdx++
                }
            }
        }

        for (t in 0 until T) {
            val i0 = tri0[t]
            val i1 = tri1[t]
            val i2 = tri2[t]
            val ax = X0[i0]
            val ay = Y0[i0]
            val m00 = X0[i1] - ax
            val m10 = Y0[i1] - ay
            val m01 = X0[i2] - ax
            val m11 = Y0[i2] - ay
            val det = m00 * m11 - m01 * m10
            val area = abs(det) * 0.5
            A0t[t] = area
            val base = t * 4
            DI[base] = m11 / det
            DI[base + 1] = -m01 / det
            DI[base + 2] = -m10 / det
            DI[base + 3] = m00 / det
            val thirdArea = area / 3.0
            M[i0] += thirdArea
            M[i1] += thirdArea
            M[i2] += thirdArea
        }

        var sumM = 0.0
        for (k in 0 until N) {
            invM[k] = 1.0 / M[k]
            sumM += M[k]
        }
        totalMass = sumM

        val edgeListA = ArrayList<Int>(900)
        val edgeListB = ArrayList<Int>(900)
        for (j in 0 until NY) {
            for (i in 0 until NX) {
                val k = j * NX + i
                if (i < NX - 1) {
                    edgeListA.add(k)
                    edgeListB.add(k + 1)
                }
                if (j < NY - 1) {
                    edgeListA.add(k)
                    edgeListB.add(k + NX)
                }
                if (i < NX - 1 && j < NY - 1) {
                    edgeListA.add(k)
                    edgeListB.add(k + NX + 1)
                    edgeListA.add(k + 1)
                    edgeListB.add(k + NX)
                }
            }
        }
        edgeCount = edgeListA.size
        edgeA = edgeListA.toIntArray()
        edgeB = edgeListB.toIntArray()
    }
}

/**
 * 1차원/스칼라 점탄성 연속체 채널 노드 (ViscoelasticChannelNode)
 *
 * 앞쪽 경계(xSR)와 뒤쪽 경계(xPQ)를 갖는 1차원 점탄성 연속체 요소를 시뮬레이션합니다.
 * Neo-Hookean 비선형 탄성 + Kelvin-Voigt 점성 + 공간의 힘의 장 a(u,t) + 목표 제어력을
 * 2D 연속체와 동일한 물리 프로파일로 적분하여 앱 내 모든 스칼라/Dp/전환 애니메이션을 구동합니다.
 */
@Stable
class ViscoelasticChannelNode(initialValue: Float) : State<Float> {
    private var xSR: Double = initialValue.toDouble()
    private var xPQ: Double = initialValue.toDouble()
    private var vSR: Double = 0.0
    private var vPQ: Double = 0.0

    override var value by mutableFloatStateOf(initialValue)
        private set

    var leadingEdge by mutableFloatStateOf(initialValue)
        private set

    var trailingEdge by mutableFloatStateOf(initialValue)
        private set

    var stretchStrain by mutableFloatStateOf(0f)
        private set

    var targetValue: Double = initialValue.toDouble()
        private set

    var isActive by mutableStateOf(false)
        private set

    internal var isInActiveList: Boolean = false

    private var profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION
    private var effectiveSpeedMultiplier: Double = 1.0
    private var cmdTime: Double = 0.0
    private var fieldDir: Double = 1.0
    private var fieldAmplitude: Double = 0.0
    private var characteristicSpan: Double = 1.0
    private var visibilityThreshold: Double = 0.001

    fun applyCommand(
        newTarget: Float,
        impulseVel: Float,
        newProfile: ViscoelasticPhysicsProfile,
        threshold: Float,
        speedMultiplierOverride: Double? = null
    ) {
        profile = newProfile
        effectiveSpeedMultiplier = (speedMultiplierOverride ?: newProfile.speedMultiplier).coerceIn(0.15, 3.0)
        visibilityThreshold = threshold.toDouble().coerceAtLeast(1e-5)
        val targetD = newTarget.toDouble()
        val prevTarget = targetValue
        val currentCenter = 0.5 * (xSR + xPQ)
        val delta = targetD - currentCenter
        val targetChanged = abs(targetD - prevTarget) > visibilityThreshold * 0.25

        if (!targetChanged && abs(delta) <= visibilityThreshold && !isActive) {
            snapTo(newTarget)
            return
        }

        if (targetChanged || abs(delta) > visibilityThreshold) {
            targetValue = targetD
            fieldDir = if (delta >= 0.0) 1.0 else -1.0
            characteristicSpan = max(abs(delta), 1.0)
            val normDelta = (abs(delta) / characteristicSpan).coerceIn(0.05, 1.0)
            fieldAmplitude = newProfile.cmdA * normDelta * 0.06
            cmdTime = 0.0

            // 목표가 실제로 변경되었을 때만 이동 방향으로 부드러운 초기 점탄성 출발 속도를 부여 (오버슈트 및 제자리 진동 방지)
            if (targetChanged) {
                val kick = delta * newProfile.cmdW * 0.14
                vSR = vSR * 0.35 + kick * 1.02
                vPQ = vPQ * 0.35 + kick * newProfile.cmdPhiL.coerceIn(0.40, 0.85)
                if (abs(impulseVel) > 1e-3f) {
                    val alignedImpulse = abs(impulseVel.toDouble()) * fieldDir
                    val maxImpulse = abs(delta) * newProfile.cmdW * 0.18
                    val safeImp = alignedImpulse.coerceIn(-maxImpulse, maxImpulse)
                    vSR += safeImp
                    vPQ += safeImp * 0.78
                }
            }
            isActive = true
        }
    }

    fun snapTo(snapVal: Float) {
        val d = snapVal.toDouble()
        xSR = d
        xPQ = d
        vSR = 0.0
        vPQ = 0.0
        targetValue = d
        value = snapVal
        leadingEdge = snapVal
        trailingEdge = snapVal
        stretchStrain = 0f
        cmdTime = 0.0
        fieldAmplitude = 0.0
        isActive = false
    }

    fun advanceFrame(wallDtSeconds: Double) {
        if (!isActive) return
        val p = profile
        val scaledWallDt = (wallDtSeconds.coerceIn(0.001, 0.032) * effectiveSpeedMultiplier).coerceIn(0.0005, 0.045)
        val subSteps = 6
        val dt = scaledWallDt / subSteps.toDouble()

        val w2 = p.cmdW * p.cmdW
        // 1D UI 채널은 오버슈트나 제자리 진동이 발생하지 않도록 최소 임계 감쇠(zeta >= 1.02)를 보장
        val safeZeta = max(1.02, p.cmdZ)
        val cW = 2.0 * safeZeta * p.cmdW
        val kInternal = p.mu * 2.4
        val cInternal = (2.0 * p.eta + p.zeta + p.edgeSmoothingCS) * 1.6
        val span = characteristicSpan.coerceAtLeast(1e-4)

        for (s in 0 until subSteps) {
            cmdTime += dt
            val gPulse = (cmdTime / p.cmdTau) * exp(1.0 - cmdTime / p.cmdTau)

            val sep = (xSR - xPQ) / span
            val clampedSep = sep.coerceIn(-0.35, 0.35)
            val stretch = (1.0 + abs(clampedSep)).coerceIn(0.65, 1.65)
            val mus = kInternal * (1.0 + p.strainHardeningSS * clampedSep * clampedSep)
            val fElastic = mus * clampedSep * (1.0 + 0.5 / stretch) * span
            val fViscous = cInternal * (vSR - vPQ)
            val fInternal = fElastic + fViscous

            val remSR = (targetValue - xSR) * fieldDir
            val remPQ = (targetValue - xPQ) * fieldDir
            val fieldGateSR = if (remSR > visibilityThreshold) (remSR / span).coerceIn(0.0, 1.0) else 0.0
            val fieldGatePQ = if (remPQ > visibilityThreshold) (remPQ / span).coerceIn(0.0, 1.0) else 0.0

            val aFieldSR = fieldDir * fieldAmplitude * gPulse * fieldGateSR * span
            val aFieldPQ = fieldDir * fieldAmplitude * gPulse * p.cmdPhiL * fieldGatePQ * span

            val aSR = -fInternal - p.gamma * vSR + w2 * (targetValue - xSR) - cW * vSR + aFieldSR
            val aPQ = +fInternal - p.gamma * vPQ + w2 * (targetValue - xPQ) - cW * vPQ + aFieldPQ

            val prevSR = xSR
            val prevPQ = xPQ
            vSR += aSR * dt
            vPQ += aPQ * dt
            xSR += vSR * dt
            xPQ += vPQ * dt

            // 목표 지점을 통과(오버슈트)하려는 순간 경계값을 목표에 정밀 클램핑하여 진동을 원천 차단
            if ((prevSR - targetValue) * (xSR - targetValue) < 0.0) {
                xSR = targetValue
                vSR = 0.0
            }
            if ((prevPQ - targetValue) * (xPQ - targetValue) < 0.0) {
                xPQ = targetValue
                vPQ = 0.0
            }
        }

        val center = 0.5 * (xSR + xPQ)
        if (!center.isFinite() || abs(center - targetValue) > span * 25.0) {
            snapTo(targetValue.toFloat())
            return
        }

        value = center.toFloat()
        leadingEdge = xSR.toFloat()
        trailingEdge = xPQ.toFloat()
        stretchStrain = abs(xSR - xPQ).toFloat()

        val posErr = max(abs(xSR - targetValue), abs(xPQ - targetValue))
        val maxVel = max(abs(vSR), abs(vPQ))
        if (posErr <= visibilityThreshold && maxVel <= visibilityThreshold * 12.0) {
            snapTo(targetValue.toFloat())
        }
    }
}

/**
 * 개별 카드(알람 카드 및 그룹 카드)의 21×13 점탄성 연속체 물리 상태 및 시뮬레이터
 * 모든 물리 계수는 명령(ViscoelasticCommand)이 전달하는 ViscoelasticPhysicsProfile에 의해 제어됩니다.
 */
@Stable
class ViscoelasticCardBody {
    private val N = ViscoelasticMeshTopology.N
    val X = DoubleArray(N)
    val Y = DoubleArray(N)
    private val VX = DoubleArray(N)
    private val VY = DoubleArray(N)
    private val FX = DoubleArray(N)
    private val FY = DoubleArray(N)

    // 힙 할당 제로(Zero-Allocation)를 위한 재사용 버퍼
    private val grabStateBuf = DoubleArray(4)

    // 렌더링용 화면 픽셀 정점 배열 (2 * N)
    val screenVerts = FloatArray(N * 2)

    // 단일 패스 무격자(Seamless) 하드웨어 렌더링용 4모서리 좌표 (P: 좌상, S: 우상, R: 우하, Q: 좌하)
    val quadCorners = FloatArray(8)

    var frameTick by mutableIntStateOf(0)
        private set

    var isDeforming by mutableStateOf(false)
        private set

    // 현재 명령에 의해 주입된 점탄성 물리 프로파일 (기본값: 고강성 빠른 끌기 프로파일)
    var activeProfile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_FAST_DRAG_PULL
        private set

    private val grabSigma: Double = 0.42

    private var cmdTime: Double = 0.0
    private var fieldDirX: Double = 1.0
    private var fieldDirY: Double = 0.0
    private var fieldOriginX: Double = ViscoelasticMeshTopology.C0_X
    private var fieldOriginY: Double = ViscoelasticMeshTopology.C0_Y
    private var activeCmdA: Double = 110.0

    private var targetCenterX: Double = ViscoelasticMeshTopology.C0_X
    private var targetCenterY: Double = ViscoelasticMeshTopology.C0_Y
    private var lastCenterX: Double = ViscoelasticMeshTopology.C0_X
    private var lastCenterY: Double = ViscoelasticMeshTopology.C0_Y
    var currentScale: Double = 1.0
        private set
    var targetScale: Double = 1.0
        private set

    private var isControlActive: Boolean = false
    private var isFieldActive: Boolean = false

    internal var ownerManager: ViscoelasticCardPhysicsManager? = null
    internal var isInActiveList: Boolean = false
    internal var boundItemId: Long = Long.MIN_VALUE
    internal var pendingAutoRecycle: Boolean = false

    // 손 잡기 상태 (힙 할당 및 오토박싱 제로를 위해 크기 N 원시 배열 사전 할당)
    private var isGrabbed: Boolean = false
    private val grabIndices: IntArray = IntArray(N)
    private val grabWeights: DoubleArray = DoubleArray(N)
    private var grabCount: Int = 0
    private var grabMaterialX: Double = ViscoelasticMeshTopology.C0_X
    private var grabMaterialY: Double = ViscoelasticMeshTopology.C0_Y
    private var pointerOffsetFromRestX: Double = 0.0
    private var pointerOffsetFromRestY: Double = 0.0
    private var pointerSmoothedX: Double = ViscoelasticMeshTopology.C0_X
    private var pointerSmoothedY: Double = ViscoelasticMeshTopology.C0_Y

    // 드래그 중 루트 좌표 기반 위치 추적
    var isDraggingFollowActive: Boolean = false
        private set
    var hasExceededMoveDeadzone: Boolean = false
        private set
    var desiredSlotRootX: Float = 0f
        private set
    var desiredSlotRootY: Float = 0f
        private set
    var currentLayoutSlotRootX: Float = 0f
        private set
    var currentLayoutSlotRootY: Float = 0f
        private set

    val slotOffsetX: Float
        get() = if (isDraggingFollowActive && hasExceededMoveDeadzone) desiredSlotRootX - currentLayoutSlotRootX else 0f

    val slotOffsetY: Float
        get() = if (isDraggingFollowActive && hasExceededMoveDeadzone) desiredSlotRootY - currentLayoutSlotRootY else 0f

    private var lastCardWidthPx: Float = 1f
    private var lastCardHeightPx: Float = 1f

    init {
        resetToCongruentRest()
    }

    fun applyProfile(profile: ViscoelasticPhysicsProfile) {
        activeProfile = profile
    }

    fun updateLayoutSlotRoot(rootX: Float, rootY: Float, widthPx: Float, heightPx: Float) {
        currentLayoutSlotRootX = rootX
        currentLayoutSlotRootY = rootY
        if (widthPx > 1f && heightPx > 1f) {
            lastCardWidthPx = widthPx
            lastCardHeightPx = heightPx
        }
    }

    fun resetToCongruentRest() {
        for (k in 0 until N) {
            X[k] = ViscoelasticMeshTopology.X0[k]
            Y[k] = ViscoelasticMeshTopology.Y0[k]
            VX[k] = 0.0
            VY[k] = 0.0
        }
        currentScale = 1.0
        targetScale = 1.0
        targetCenterX = ViscoelasticMeshTopology.C0_X
        targetCenterY = ViscoelasticMeshTopology.C0_Y
        lastCenterX = ViscoelasticMeshTopology.C0_X
        lastCenterY = ViscoelasticMeshTopology.C0_Y
        isGrabbed = false
        isControlActive = false
        isFieldActive = false
        isDraggingFollowActive = false
        hasExceededMoveDeadzone = false
        pointerOffsetFromRestX = 0.0
        pointerOffsetFromRestY = 0.0
        cmdTime = 0.0
        isDeforming = false
        updateScreenVertices(lastCardWidthPx, lastCardHeightPx)
    }

    /**
     * 2단계 롱프레스 또는 핸들 그랩 시 카드를 102%(1.022배)로 단단하고 즉각적으로 확대 강조합니다.
     */
    fun activateReorderHoldEmphasisAndGrab(
        touchLocalX: Float,
        touchLocalY: Float,
        initialDesiredRootX: Float,
        initialDesiredRootY: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        context: Context? = null,
        cardTag: String = "",
        profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_HOLD_EMPHASIS
    ) {
        activeProfile = profile
        if (cardWidthPx > 1f && cardHeightPx > 1f) {
            lastCardWidthPx = cardWidthPx
            lastCardHeightPx = cardHeightPx
        }
        val w = lastCardWidthPx.coerceAtLeast(1f)
        val h = lastCardHeightPx.coerceAtLeast(1f)

        desiredSlotRootX = initialDesiredRootX
        desiredSlotRootY = initialDesiredRootY
        isDraggingFollowActive = true
        hasExceededMoveDeadzone = false

        val normX = (touchLocalX / w).coerceIn(0.12f, 0.88f).toDouble()
        val normY = (touchLocalY / h).coerceIn(0.18f, 0.82f).toDouble()
        val mx = ViscoelasticMeshTopology.XS + ViscoelasticMeshTopology.BW * normX
        val my = ViscoelasticMeshTopology.YS + ViscoelasticMeshTopology.BH * normY

        buildGaussianGrabPatch(mx, my)

        targetScale = 1.022
        targetCenterX = ViscoelasticMeshTopology.C0_X
        targetCenterY = ViscoelasticMeshTopology.C0_Y
        isControlActive = true
        isFieldActive = false
        isGrabbed = false

        // 중심에서 바깥쪽으로 대칭적인 102% 팽창 초기 속도 부여 (단단하고 민첩한 확대)
        for (k in 0 until N) {
            val rx = ViscoelasticMeshTopology.X0[k] - ViscoelasticMeshTopology.C0_X
            val ry = ViscoelasticMeshTopology.Y0[k] - ViscoelasticMeshTopology.C0_Y
            VX[k] += rx * 0.52
            VY[k] += ry * 0.52
        }

        pointerOffsetFromRestX = 0.0
        pointerOffsetFromRestY = 0.0
        computeGrabCenterAndVelocityInto(grabStateBuf)
        pointerSmoothedX = grabStateBuf[0]
        pointerSmoothedY = grabStateBuf[1]

        isDeforming = true
        updateScreenVertices(w, h)
        frameTick++
        ownerManager?.notifyBodyActivated(this)

        if (context != null) {
            PlaybackLogger.logEventIfEnabled(
                context,
                "VISCOELASTIC_STAGE2_EMPHASIS_START",
                "점탄성 2단계 102% 확대 강조 활성화 ($cardTag, 프로파일=${profile.name}, 크기=${w.toInt()}x${h.toInt()}px)"
            )
        }
    }

    private fun buildGaussianGrabPatch(mx: Double, my: Double) {
        grabMaterialX = mx
        grabMaterialY = my
        var count = 0
        var sumW = 0.0
        val twoSigma2 = 2.0 * grabSigma * grabSigma
        val x0Arr = ViscoelasticMeshTopology.X0
        val y0Arr = ViscoelasticMeshTopology.Y0
        for (k in 0 until N) {
            val dx = x0Arr[k] - mx
            val dy = y0Arr[k] - my
            val ww = exp(-(dx * dx + dy * dy) / twoSigma2)
            if (ww > 1e-3) {
                grabIndices[count] = k
                grabWeights[count] = ww
                sumW += ww
                count++
            }
        }
        grabCount = count
        if (sumW > 1e-12) {
            val invSumW = 1.0 / sumW
            for (m in 0 until count) {
                grabWeights[m] *= invSumW
            }
        }
    }

    /**
     * 요소를 집고 끌 때의 변위 및 속도를 반영합니다.
     * - 빠르게 요소를 집고 끌었을 때 요소가 지체 없이 즉각 딸려나오도록(딸려나오는 시점 단축):
     *   1) 역방향 지연 시프트(lagShift)를 기존의 1/4 수준(-0.09, 최대 5% 폭)으로 대폭 줄여 카드가 손가락에서 뒤처지지 않게 하고,
     *   2) 드래그 방향(fieldDir)으로 전 정점에 즉각적인 전진 속도 임펄스를 주입하며,
     *   3) 양(+)의 φ_L(0.45)을 가진 공간의 힘의 장으로 앞쪽(SR)과 뒤쪽(PQ)이 동시에 탄력 있게 끌려나오도록 합니다.
     */
    fun updateDragDisplacement(
        newDesiredRootX: Float,
        newDesiredRootY: Float,
        deltaX: Float,
        deltaY: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_FAST_DRAG_PULL
    ) {
        activeProfile = profile
        if (cardWidthPx > 1f && cardHeightPx > 1f) {
            lastCardWidthPx = cardWidthPx
            lastCardHeightPx = cardHeightPx
        }
        val w = lastCardWidthPx.coerceAtLeast(1f)
        val h = lastCardHeightPx.coerceAtLeast(1f)

        desiredSlotRootX = newDesiredRootX
        desiredSlotRootY = newDesiredRootY
        isDraggingFollowActive = true
        hasExceededMoveDeadzone = true
        isGrabbed = true

        val rawPixelStep = hypot(deltaX, deltaY)
        // 손가락을 가만히 누른 채 미세하게 기울일 때(< 1.4px)는 변형 에너지를 주입하지 않음
        if (rawPixelStep < 1.4f) {
            updateScreenVertices(w, h)
            frameTick++
            return
        }

        val simDeltaX = (deltaX / w).toDouble() * ViscoelasticMeshTopology.BW
        val simDeltaY = (deltaY / h).toDouble() * ViscoelasticMeshTopology.BH
        val deltaMag = hypot(simDeltaX, simDeltaY)

        if (deltaMag > 1.0e-3) {
            var curCx = 0.0
            var curCy = 0.0
            for (k in 0 until N) {
                curCx += X[k]
                curCy += Y[k]
            }
            curCx /= N.toDouble()
            curCy /= N.toDouble()

            // 단단한 재질감과 즉각적인 추종을 위해 최대 관성 위상차를 5.2% 이내로 타이트하게 제한
            val maxLagX = ViscoelasticMeshTopology.BW * 0.052
            val maxLagY = ViscoelasticMeshTopology.BH * 0.052
            val lagShiftX = (-simDeltaX * 0.09).coerceIn(
                (ViscoelasticMeshTopology.C0_X - maxLagX) - curCx,
                (ViscoelasticMeshTopology.C0_X + maxLagX) - curCx
            )
            val lagShiftY = (-simDeltaY * 0.09).coerceIn(
                (ViscoelasticMeshTopology.C0_Y - maxLagY) - curCy,
                (ViscoelasticMeshTopology.C0_Y + maxLagY) - curCy
            )

            fieldDirX = simDeltaX / deltaMag
            fieldDirY = simDeltaY / deltaMag
            fieldOriginX = ViscoelasticMeshTopology.C0_X
            fieldOriginY = ViscoelasticMeshTopology.C0_Y

            // 빠른 드래그 시 요소가 즉각 딸려나오도록 이동 방향 속도 임펄스를 정점에 직접 전달
            val velKickScale = min(7.5, deltaMag * 18.0)
            for (k in 0 until N) {
                X[k] += lagShiftX
                Y[k] += lagShiftY
                val u = fieldDirX * (X[k] - fieldOriginX) + fieldDirY * (Y[k] - fieldOriginY)
                val phi = fieldPhi(u, profile.cmdPhiL)
                VX[k] = (VX[k] * 0.72 + fieldDirX * velKickScale * phi).coerceIn(-24.0, 24.0)
                VY[k] = (VY[k] * 0.72 + fieldDirY * velKickScale * phi).coerceIn(-24.0, 24.0)
            }

            // 가우시안 손 패치가 이동 방향으로 앞장서서 강하게 견인
            val maxLeadX = 0.11 * ViscoelasticMeshTopology.BW
            val maxLeadY = 0.11 * ViscoelasticMeshTopology.BH
            pointerOffsetFromRestX = (pointerOffsetFromRestX + simDeltaX * 0.92).coerceIn(-maxLeadX, maxLeadX)
            pointerOffsetFromRestY = (pointerOffsetFromRestY + simDeltaY * 0.92).coerceIn(-maxLeadY, maxLeadY)

            cmdTime = 0.0
            activeCmdA = (profile.cmdA * min(1.35, deltaMag * 15.0)).coerceIn(36.0, profile.cmdA * 1.35)
            isFieldActive = true
        }

        targetScale = 1.022
        isControlActive = true
        isDeforming = true
        updateScreenVertices(w, h)
        frameTick++
        ownerManager?.notifyBodyActivated(this)
    }

    private fun decayGrabLeadTowardsCenter(dt: Double) {
        if (!isGrabbed) return
        val decay = 1.0 - exp(-dt * 22.0)
        pointerOffsetFromRestX *= (1.0 - decay)
        pointerOffsetFromRestY *= (1.0 - decay)
    }

    /**
     * 사용자가 손가락을 놓았을 때 목표 슬롯 위치(0, 0) 및 원래의 100%(1.0) 크기로 단단하고 매끄럽게 복귀합니다.
     */
    fun releaseGrabToTargetSlot(
        remainingOffsetPxX: Float,
        remainingOffsetPxY: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        context: Context? = null,
        cardTag: String = "",
        profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE
    ) {
        activeProfile = profile
        if (cardWidthPx > 1f && cardHeightPx > 1f) {
            lastCardWidthPx = cardWidthPx
            lastCardHeightPx = cardHeightPx
        }
        val w = lastCardWidthPx.coerceAtLeast(1f)
        val h = lastCardHeightPx.coerceAtLeast(1f)

        val effectiveRemX = if (hasExceededMoveDeadzone) remainingOffsetPxX else 0f
        val effectiveRemY = if (hasExceededMoveDeadzone) remainingOffsetPxY else 0f

        isGrabbed = false
        isDraggingFollowActive = false
        hasExceededMoveDeadzone = false
        pointerOffsetFromRestX = 0.0
        pointerOffsetFromRestY = 0.0
        targetScale = 1.0

        val rawShiftX = (effectiveRemX / w).toDouble() * ViscoelasticMeshTopology.BW
        val rawShiftY = (effectiveRemY / h).toDouble() * ViscoelasticMeshTopology.BH
        val maxSpanX = ViscoelasticMeshTopology.BW * 1.15
        val maxSpanY = ViscoelasticMeshTopology.BH * 1.15
        val simShiftX = rawShiftX.coerceIn(-maxSpanX, maxSpanX)
        val simShiftY = rawShiftY.coerceIn(-maxSpanY, maxSpanY)

        for (k in 0 until N) {
            X[k] += simShiftX
            Y[k] += simShiftY
        }

        val moveVecX = -simShiftX
        val moveVecY = -simShiftY
        val dist = hypot(moveVecX, moveVecY)
        if (dist > 0.01) {
            fieldDirX = moveVecX / dist
            fieldDirY = moveVecY / dist
            fieldOriginX = ViscoelasticMeshTopology.C0_X + simShiftX
            fieldOriginY = ViscoelasticMeshTopology.C0_Y + simShiftY
            cmdTime = 0.0
            activeCmdA = (profile.cmdA * min(1.35, dist / 0.6)).coerceIn(45.0, profile.cmdA * 1.35)
            isFieldActive = true

            // 복귀 방향으로 즉각적인 초기 속도 부여 (놓는 즉시 쫀득하게 자리로 빨려들어가듯 안착)
            val releaseKick = min(10.0, dist * 9.5)
            for (k in 0 until N) {
                val u = fieldDirX * (X[k] - fieldOriginX) + fieldDirY * (Y[k] - fieldOriginY)
                val phi = fieldPhi(u, profile.cmdPhiL)
                VX[k] += fieldDirX * releaseKick * phi
                VY[k] += fieldDirY * releaseKick * phi
            }
        } else {
            isFieldActive = false
        }

        targetCenterX = ViscoelasticMeshTopology.C0_X
        targetCenterY = ViscoelasticMeshTopology.C0_Y
        isControlActive = true
        isDeforming = true
        updateScreenVertices(w, h)
        frameTick++
        ownerManager?.notifyBodyActivated(this)

        if (context != null) {
            PlaybackLogger.logEventIfEnabled(
                context,
                "VISCOELASTIC_RELEASE_TO_SLOT",
                "점탄성 카드 릴리즈 및 100% 복귀 시작 ($cardTag, 프로파일=${profile.name}, 잔여오프셋: (${effectiveRemX.toInt()}, ${effectiveRemY.toInt()})px)"
            )
        }
    }

    /**
     * 다른 카드가 자리를 비켜주며 새 슬롯으로 평행이동할 때 호출:
     * 명령받은 CARD_SLOT_SWAP 프로파일을 적용하여 앞쪽 경계(SR)가 즉각 치고 나가고
     * 뒤쪽 경계(PQ)가 단단한 탄성으로 빠르게 따라붙으며 목표 슬롯에 정밀 안착합니다.
     */
    fun triggerSlotShiftTransition(
        fromSlotDeltaPxX: Float,
        fromSlotDeltaPxY: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        context: Context? = null,
        cardTag: String = "",
        profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.CARD_SLOT_SWAP
    ) {
        activeProfile = profile
        if (cardWidthPx > 1f && cardHeightPx > 1f) {
            lastCardWidthPx = cardWidthPx
            lastCardHeightPx = cardHeightPx
        }
        val w = lastCardWidthPx.coerceAtLeast(1f)
        val h = lastCardHeightPx.coerceAtLeast(1f)

        val rawShiftX = (fromSlotDeltaPxX / w).toDouble() * ViscoelasticMeshTopology.BW
        val rawShiftY = (fromSlotDeltaPxY / h).toDouble() * ViscoelasticMeshTopology.BH

        var curCx = 0.0
        var curCy = 0.0
        for (k in 0 until N) {
            curCx += X[k]
            curCy += Y[k]
        }
        curCx /= N.toDouble()
        curCy /= N.toDouble()

        val maxSpanX = ViscoelasticMeshTopology.BW * 1.25
        val maxSpanY = ViscoelasticMeshTopology.BH * 1.25
        val targetCx = (curCx + rawShiftX).coerceIn(
            ViscoelasticMeshTopology.C0_X - maxSpanX,
            ViscoelasticMeshTopology.C0_X + maxSpanX
        )
        val targetCy = (curCy + rawShiftY).coerceIn(
            ViscoelasticMeshTopology.C0_Y - maxSpanY,
            ViscoelasticMeshTopology.C0_Y + maxSpanY
        )
        val simShiftX = targetCx - curCx
        val simShiftY = targetCy - curCy

        for (k in 0 until N) {
            X[k] += simShiftX
            Y[k] += simShiftY
        }

        val moveVecX = ViscoelasticMeshTopology.C0_X - targetCx
        val moveVecY = ViscoelasticMeshTopology.C0_Y - targetCy
        val dist = hypot(moveVecX, moveVecY)
        if (dist > 1e-4) {
            fieldDirX = moveVecX / dist
            fieldDirY = moveVecY / dist
        } else {
            fieldDirX = 1.0
            fieldDirY = 0.0
        }

        fieldOriginX = targetCx
        fieldOriginY = targetCy
        cmdTime = 0.0
        activeCmdA = (profile.cmdA * min(1.35, dist / 0.75)).coerceIn(52.0, profile.cmdA * 1.35)

        // 스왑 즉시 지체 없이 출발하도록 초기 전진 속도 임펄스 주입 (딸려나오는 시점 조기화)
        val initialSwapKick = min(11.5, dist * 8.2)
        for (k in 0 until N) {
            val u = fieldDirX * (X[k] - fieldOriginX) + fieldDirY * (Y[k] - fieldOriginY)
            val phi = fieldPhi(u, profile.cmdPhiL)
            VX[k] = fieldDirX * initialSwapKick * phi
            VY[k] = fieldDirY * initialSwapKick * phi
        }

        targetScale = 1.0
        targetCenterX = ViscoelasticMeshTopology.C0_X
        targetCenterY = ViscoelasticMeshTopology.C0_Y
        isGrabbed = false
        isDraggingFollowActive = false
        hasExceededMoveDeadzone = false
        isControlActive = true
        isFieldActive = true
        isDeforming = true
        updateScreenVertices(w, h)
        frameTick++
        ownerManager?.notifyBodyActivated(this)

        if (context != null) {
            PlaybackLogger.logEventIfEnabled(
                context,
                "VISCOELASTIC_SLOT_SHIFT",
                "점탄성 슬롯 자리바꿈 이동 발동 ($cardTag, 프로파일=${profile.name}, 이동변위: (${fromSlotDeltaPxX.toInt()}, ${fromSlotDeltaPxY.toInt()})px)"
            )
        }
    }

    private fun smoothStep(v: Double): Double {
        val c = v.coerceIn(0.0, 1.0)
        return c * c * (3.0 - 2.0 * c)
    }

    private fun fieldPhi(u: Double, phiL: Double): Double {
        return phiL + (1.0 - phiL) * smoothStep((u + 1.0) / 2.2)
    }

    private fun computeGrabCenterAndVelocityInto(outBuf: DoubleArray) {
        var gx = 0.0
        var gy = 0.0
        var gvx = 0.0
        var gvy = 0.0
        for (m in 0 until grabCount) {
            val k = grabIndices[m]
            val w = grabWeights[m]
            gx += w * X[k]
            gy += w * Y[k]
            gvx += w * VX[k]
            gvy += w * VY[k]
        }
        outBuf[0] = gx
        outBuf[1] = gy
        outBuf[2] = gvx
        outBuf[3] = gvy
    }

    private fun computeStableDt(p: ViscoelasticPhysicsProfile): Double {
        if (currentScale >= 1.0) return p.baseCflDt
        val h = 0.1 * currentScale
        val lam = p.mu * p.lambdaFactor
        val cP = sqrt(lam + 2.0 * p.mu)
        val nu = 2.0 * p.eta + p.zeta + 3.0 * p.edgeSmoothingCS
        return min(2.4e-4, min(0.26 * h / cP, 0.20 * h * h / nu))
    }

    /**
     * 한 프레임(wallDtSeconds) 동안 적응형 CFL 서브스텝 적분 수행 (최적화된 Zero-Allocation 루프)
     */
    fun advanceFrame(wallDtSeconds: Double, cardWidthPx: Float, cardHeightPx: Float) {
        if (cardWidthPx > 1f && cardHeightPx > 1f) {
            lastCardWidthPx = cardWidthPx
            lastCardHeightPx = cardHeightPx
        }
        val p = activeProfile
        val speedFactor = p.speedMultiplier.coerceIn(0.2, 2.5)
        val clampedWall = (wallDtSeconds.coerceIn(0.001, 0.028) * speedFactor).coerceIn(0.0005, 0.036)
        if (isGrabbed) {
            decayGrabLeadTowardsCenter(clampedWall)
        }

        val cflDt = computeStableDt(p)
        val simTotal = clampedWall * 1.45
        // 대칭 홀드 대기 중(데드존 돌파 전)에는 18스텝, 실제 비대칭 변형/이동 중에는 최대 52스텝으로 제한하여
        // 다수 카드 동시 스왑 시에도 120fps 프레임을 여유 있게 방어
        val maxSubSteps = if (isDraggingFollowActive && !hasExceededMoveDeadzone && !isFieldActive) 18 else 52
        val neededSteps = (simTotal / cflDt).toInt().coerceIn(8, maxSubSteps)
        val dt = min(cflDt * 1.35, simTotal / neededSteps.toDouble())

        for (step in 0 until neededSteps) {
            stepSimulation(dt, p)
        }

        smoothBoundaryRelativeToCurrentCenter()

        // 수치 안정성 검사
        if (!X[0].isFinite() || !Y[N - 1].isFinite() || abs(X[N / 2]) > 30.0 || abs(Y[N / 2]) > 30.0) {
            val keepDragging = isDraggingFollowActive
            val keepDeadzone = hasExceededMoveDeadzone
            val keepScale = targetScale
            for (k in 0 until N) {
                X[k] = ViscoelasticMeshTopology.C0_X + keepScale * (ViscoelasticMeshTopology.X0[k] - ViscoelasticMeshTopology.C0_X)
                Y[k] = ViscoelasticMeshTopology.C0_Y + keepScale * (ViscoelasticMeshTopology.Y0[k] - ViscoelasticMeshTopology.C0_Y)
                VX[k] = 0.0
                VY[k] = 0.0
            }
            currentScale = keepScale
            isDraggingFollowActive = keepDragging
            hasExceededMoveDeadzone = keepDeadzone
            updateScreenVertices(lastCardWidthPx, lastCardHeightPx)
            frameTick++
            return
        }

        // 그랩 해제 후 목표 위치 및 원래 크기(100%)에 수렴했는지 판정
        if (!isGrabbed && !isDraggingFollowActive) {
            var maxPosErr = 0.0
            var maxVel = 0.0
            for (k in 0 until N) {
                val tx = targetCenterX + targetScale * (ViscoelasticMeshTopology.X0[k] - ViscoelasticMeshTopology.C0_X)
                val ty = targetCenterY + targetScale * (ViscoelasticMeshTopology.Y0[k] - ViscoelasticMeshTopology.C0_Y)
                val err = hypot(X[k] - tx, Y[k] - ty)
                val vel = hypot(VX[k], VY[k])
                if (err > maxPosErr) maxPosErr = err
                if (vel > maxVel) maxVel = vel
            }
            if (maxPosErr < 0.0028 && maxVel < 0.018 && abs(currentScale - targetScale) < 0.0015) {
                resetToCongruentRest()
                frameTick++
                return
            }
        }

        updateScreenVertices(lastCardWidthPx, lastCardHeightPx)
        frameTick++
    }

    private fun stepSimulation(dt: Double, p: ViscoelasticPhysicsProfile) {
        cmdTime += dt
        if (abs(targetScale - currentScale) > 1e-7) {
            currentScale += (targetScale - currentScale) * (1.0 - exp(-p.scaleRate * dt))
        }

        val mu = p.mu
        val lam = mu * p.lambdaFactor
        val eta = p.eta
        val zeta = p.zeta
        val gamma = p.gamma
        val ss = p.strainHardeningSS
        val cs = p.edgeSmoothingCS

        val w2 = p.cmdW * p.cmdW
        val cW = 2.0 * p.cmdZ * p.cmdW
        val gPulse = (cmdTime / p.cmdTau) * exp(1.0 - cmdTime / p.cmdTau)

        FX.fill(0.0)
        FY.fill(0.0)

        val T = ViscoelasticMeshTopology.T
        val tri0 = ViscoelasticMeshTopology.tri0
        val tri1 = ViscoelasticMeshTopology.tri1
        val tri2 = ViscoelasticMeshTopology.tri2
        val DI = ViscoelasticMeshTopology.DI
        val A0t = ViscoelasticMeshTopology.A0t
        val invSc = 1.0 / currentScale
        val sc2 = currentScale * currentScale

        for (k in 0 until T) {
            val i0 = tri0[k]
            val i1 = tri1[k]
            val i2 = tri2[k]

            val d00 = X[i1] - X[i0]
            val d10 = Y[i1] - Y[i0]
            val d01 = X[i2] - X[i0]
            val d11 = Y[i2] - Y[i0]

            val base = k * 4
            val ia = DI[base] * invSc
            val ib = DI[base + 1] * invSc
            val ic = DI[base + 2] * invSc
            val id = DI[base + 3] * invSc

            val F00 = d00 * ia + d01 * ic
            val F01 = d00 * ib + d01 * id
            val F10 = d10 * ia + d11 * ic
            val F11 = d10 * ib + d11 * id

            val rawJ = F00 * F11 - F01 * F10
            val J = rawJ.coerceIn(0.32, 2.05)
            val invJ = 1.0 / J

            val trFtF = F00 * F00 + F01 * F01 + F10 * F10 + F11 * F11
            val mus = mu * (1.0 + ss * max(0.0, 0.5 * trFtF - 1.05))

            val iT00 = F11 * invJ
            val iT01 = -F10 * invJ
            val iT10 = -F01 * invJ
            val iT11 = F00 * invJ
            val lj = ln(J)

            var P00 = mus * (F00 - iT00) + lam * lj * iT00
            var P01 = mus * (F01 - iT01) + lam * lj * iT01
            var P10 = mus * (F10 - iT10) + lam * lj * iT10
            var P11 = mus * (F11 - iT11) + lam * lj * iT11

            val w00 = VX[i1] - VX[i0]
            val w10 = VY[i1] - VY[i0]
            val w01 = VX[i2] - VX[i0]
            val w11 = VY[i2] - VY[i0]

            val G00 = w00 * ia + w01 * ic
            val G01 = w00 * ib + w01 * id
            val G10 = w10 * ia + w11 * ic
            val G11 = w10 * ib + w11 * id

            val iF00 = iT00
            val iF01 = iT10
            val iF10 = iT01
            val iF11 = iT11

            val L00 = G00 * iF00 + G01 * iF10
            val L01 = G00 * iF01 + G01 * iF11
            val L10 = G10 * iF00 + G11 * iF10
            val L11 = G10 * iF01 + G11 * iF11

            val D00 = L00
            val D11 = L11
            val D01 = 0.5 * (L01 + L10)
            val trD = D00 + D11

            val S00 = 2.0 * eta * D00 + zeta * trD
            val S01 = 2.0 * eta * D01
            val S11 = 2.0 * eta * D11 + zeta * trD

            P00 += J * (S00 * iT00 + S01 * iT10)
            P01 += J * (S00 * iT01 + S01 * iT11)
            P10 += J * (S01 * iT00 + S11 * iT10)
            P11 += J * (S01 * iT01 + S11 * iT11)

            val area = A0t[k] * sc2
            val H00 = -area * (P00 * ia + P01 * ib)
            val H01 = -area * (P00 * ic + P01 * id)
            val H10 = -area * (P10 * ia + P11 * ib)
            val H11 = -area * (P10 * ic + P11 * id)

            FX[i1] += H00
            FY[i1] += H10
            FX[i2] += H01
            FY[i2] += H11
            FX[i0] -= (H00 + H01)
            FY[i0] -= (H10 + H11)
        }

        val edgeA = ViscoelasticMeshTopology.edgeA
        val edgeB = ViscoelasticMeshTopology.edgeB
        for (e in 0 until ViscoelasticMeshTopology.edgeCount) {
            val ea = edgeA[e]
            val eb = edgeB[e]
            val ex = cs * (VX[eb] - VX[ea])
            val ey = cs * (VY[eb] - VY[ea])
            FX[ea] += ex
            FY[ea] += ey
            FX[eb] -= ex
            FY[eb] -= ey
        }

        if (isGrabbed && grabCount > 0) {
            computeGrabCenterAndVelocityInto(grabStateBuf)
            val restGrabX = targetCenterX + currentScale * (grabMaterialX - ViscoelasticMeshTopology.C0_X)
            val restGrabY = targetCenterY + currentScale * (grabMaterialY - ViscoelasticMeshTopology.C0_Y)
            val targetPtrX = restGrabX + pointerOffsetFromRestX
            val targetPtrY = restGrabY + pointerOffsetFromRestY

            val pa = 1.0 - exp(-dt / p.ptrTau)
            var pdx = (targetPtrX - pointerSmoothedX) * pa
            var pdy = (targetPtrY - pointerSmoothedY) * pa
            val pl = hypot(pdx, pdy)
            val maxStepMove = p.ptrMaxSpeed * dt
            if (pl > maxStepMove && pl > 1e-9) {
                val scale = maxStepMove / pl
                pdx *= scale
                pdy *= scale
            }
            pointerSmoothedX += pdx
            pointerSmoothedY += pdy

            var fx = p.grabKG * (pointerSmoothedX - grabStateBuf[0]) - p.grabCG * grabStateBuf[2]
            var fy = p.grabKG * (pointerSmoothedY - grabStateBuf[1]) - p.grabCG * grabStateBuf[3]
            val fm = hypot(fx, fy)
            if (fm > 1e-9) {
                val fs = p.grabFMax * tanh(fm / p.grabFMax) / fm
                fx *= fs
                fy *= fs
            }
            for (m in 0 until grabCount) {
                val kk = grabIndices[m]
                val w = grabWeights[m]
                FX[kk] += w * fx
                FY[kk] += w * fy
            }
        }

        val invM = ViscoelasticMeshTopology.invM
        val M = ViscoelasticMeshTopology.M
        val X0 = ViscoelasticMeshTopology.X0
        val Y0 = ViscoelasticMeshTopology.Y0
        val vmax = 26.0
        val vmax2 = vmax * vmax
        var cxAcc = 0.0
        var cyAcc = 0.0

        for (k in 0 until N) {
            var ax = FX[k] * invM[k] - gamma * VX[k]
            var ay = FY[k] * invM[k] - gamma * VY[k]
            val x = X[k]
            val y = Y[k]

            if (isControlActive) {
                val tx = targetCenterX + currentScale * (X0[k] - ViscoelasticMeshTopology.C0_X)
                val ty = targetCenterY + currentScale * (Y0[k] - ViscoelasticMeshTopology.C0_Y)
                ax += w2 * (tx - x) - cW * VX[k]
                ay += w2 * (ty - y) - cW * VY[k]
            }

            if (isFieldActive) {
                val u = fieldDirX * (x - fieldOriginX) + fieldDirY * (y - fieldOriginY)
                val aField = activeCmdA * gPulse * fieldPhi(u, p.cmdPhiL)
                ax += fieldDirX * aField
                ay += fieldDirY * aField
            }

            var vx = VX[k] + ax * dt
            var vy = VY[k] + ay * dt
            val sp2 = vx * vx + vy * vy
            if (sp2 > vmax2) {
                val sf = vmax / sqrt(sp2)
                vx *= sf
                vy *= sf
            }
            VX[k] = vx
            VY[k] = vy
            val nx = x + vx * dt
            val ny = y + vy * dt
            X[k] = nx
            Y[k] = ny
            val mk = M[k]
            cxAcc += mk * nx
            cyAcc += mk * ny
        }

        val invTotalM = 1.0 / ViscoelasticMeshTopology.totalMass
        lastCenterX = cxAcc * invTotalM
        lastCenterY = cyAcc * invTotalM

        lockRotation(lastCenterX, lastCenterY)
    }

    private fun lockRotation(cx: Double, cy: Double) {
        val M = ViscoelasticMeshTopology.M
        val X0 = ViscoelasticMeshTopology.X0
        val Y0 = ViscoelasticMeshTopology.Y0

        var L = 0.0
        var I = 0.0
        var s1 = 0.0
        var s2 = 0.0
        for (k in 0 until N) {
            val mk = M[k]
            val rx = X[k] - cx
            val ry = Y[k] - cy
            val qx = X0[k] - ViscoelasticMeshTopology.C0_X
            val qy = Y0[k] - ViscoelasticMeshTopology.C0_Y
            L += mk * (rx * VY[k] - ry * VX[k])
            I += mk * (rx * rx + ry * ry)
            s1 += mk * (qx * ry - qy * rx)
            s2 += mk * (qx * rx + qy * ry)
        }
        if (I < 1e-9) return
        val omega = L / I
        val theta = atan2(s1, s2)
        val co = cos(theta)
        val si = sin(theta)

        for (k in 0 until N) {
            val rx = X[k] - cx
            val ry = Y[k] - cy
            VX[k] += omega * ry
            VY[k] -= omega * rx
            X[k] = cx + co * rx + si * ry
            Y[k] = cy - si * rx + co * ry
        }
    }

    private fun smoothBoundaryRelativeToCurrentCenter() {
        val NX = ViscoelasticMeshTopology.NX
        val NY = ViscoelasticMeshTopology.NY
        val X0 = ViscoelasticMeshTopology.X0
        val Y0 = ViscoelasticMeshTopology.Y0
        val cx = lastCenterX
        val cy = lastCenterY

        val blend = 0.22
        for (i in 1 until NX - 1) {
            val top = i
            val topL = i - 1
            val topR = i + 1
            val uLx = X[topL] - (cx + currentScale * (X0[topL] - ViscoelasticMeshTopology.C0_X))
            val uRx = X[topR] - (cx + currentScale * (X0[topR] - ViscoelasticMeshTopology.C0_X))
            val uCx = X[top] - (cx + currentScale * (X0[top] - ViscoelasticMeshTopology.C0_X))
            val uLy = Y[topL] - (cy + currentScale * (Y0[topL] - ViscoelasticMeshTopology.C0_Y))
            val uRy = Y[topR] - (cy + currentScale * (Y0[topR] - ViscoelasticMeshTopology.C0_Y))
            val uCy = Y[top] - (cy + currentScale * (Y0[top] - ViscoelasticMeshTopology.C0_Y))
            X[top] += (0.5 * (uLx + uRx) - uCx) * blend
            Y[top] += (0.5 * (uLy + uRy) - uCy) * blend

            val bot = (NY - 1) * NX + i
            val botL = bot - 1
            val botR = bot + 1
            val bLx = X[botL] - (cx + currentScale * (X0[botL] - ViscoelasticMeshTopology.C0_X))
            val bRx = X[botR] - (cx + currentScale * (X0[botR] - ViscoelasticMeshTopology.C0_X))
            val bCx = X[bot] - (cx + currentScale * (X0[bot] - ViscoelasticMeshTopology.C0_X))
            val bLy = Y[botL] - (cy + currentScale * (Y0[botL] - ViscoelasticMeshTopology.C0_Y))
            val bRy = Y[botR] - (cy + currentScale * (Y0[botR] - ViscoelasticMeshTopology.C0_Y))
            val bCy = Y[bot] - (cy + currentScale * (Y0[bot] - ViscoelasticMeshTopology.C0_Y))
            X[bot] += (0.5 * (bLx + bRx) - bCx) * blend
            Y[bot] += (0.5 * (bLy + bRy) - bCy) * blend
        }

        for (j in 1 until NY - 1) {
            val left = j * NX
            val leftU = (j - 1) * NX
            val leftD = (j + 1) * NX
            val lUx = X[leftU] - (cx + currentScale * (X0[leftU] - ViscoelasticMeshTopology.C0_X))
            val lDx = X[leftD] - (cx + currentScale * (X0[leftD] - ViscoelasticMeshTopology.C0_X))
            val lCx = X[left] - (cx + currentScale * (X0[left] - ViscoelasticMeshTopology.C0_X))
            val lUy = Y[leftU] - (cy + currentScale * (Y0[leftU] - ViscoelasticMeshTopology.C0_Y))
            val lDy = Y[leftD] - (cy + currentScale * (Y0[leftD] - ViscoelasticMeshTopology.C0_Y))
            val lCy = Y[left] - (cy + currentScale * (Y0[left] - ViscoelasticMeshTopology.C0_Y))
            X[left] += (0.5 * (lUx + lDx) - lCx) * blend
            Y[left] += (0.5 * (lUy + lDy) - lCy) * blend

            val right = j * NX + (NX - 1)
            val rightU = (j - 1) * NX + (NX - 1)
            val rightD = (j + 1) * NX + (NX - 1)
            val rUx = X[rightU] - (cx + currentScale * (X0[rightU] - ViscoelasticMeshTopology.C0_X))
            val rDx = X[rightD] - (cx + currentScale * (X0[rightD] - ViscoelasticMeshTopology.C0_X))
            val rCx = X[right] - (cx + currentScale * (X0[right] - ViscoelasticMeshTopology.C0_X))
            val rUy = Y[rightU] - (cy + currentScale * (Y0[rightU] - ViscoelasticMeshTopology.C0_Y))
            val rDy = Y[rightD] - (cy + currentScale * (Y0[rightD] - ViscoelasticMeshTopology.C0_Y))
            val rCy = Y[right] - (cy + currentScale * (Y0[right] - ViscoelasticMeshTopology.C0_Y))
            X[right] += (0.5 * (rUx + rDx) - rCx) * blend
            Y[right] += (0.5 * (rUy + rDy) - rCy) * blend
        }

        smoothCornerRelativeToCenter(cx, cy, ViscoelasticMeshTopology.CORNER_P, 1, NX, NX + 1)
        smoothCornerRelativeToCenter(cx, cy, ViscoelasticMeshTopology.CORNER_S, NX - 2, 2 * NX - 1, 2 * NX - 2)
        smoothCornerRelativeToCenter(cx, cy, ViscoelasticMeshTopology.CORNER_Q, (NY - 2) * NX, (NY - 1) * NX + 1, (NY - 2) * NX + 1)
        smoothCornerRelativeToCenter(cx, cy, ViscoelasticMeshTopology.CORNER_R, (NY - 2) * NX + (NX - 1), (NY - 1) * NX + (NX - 2), (NY - 2) * NX + (NX - 2))
    }

    private fun smoothCornerRelativeToCenter(cx: Double, cy: Double, corner: Int, adj1: Int, adj2: Int, diag: Int) {
        val X0 = ViscoelasticMeshTopology.X0
        val Y0 = ViscoelasticMeshTopology.Y0
        val dx1 = X[adj1] - (cx + currentScale * (X0[adj1] - ViscoelasticMeshTopology.C0_X))
        val dy1 = Y[adj1] - (cy + currentScale * (Y0[adj1] - ViscoelasticMeshTopology.C0_Y))
        val dx2 = X[adj2] - (cx + currentScale * (X0[adj2] - ViscoelasticMeshTopology.C0_X))
        val dy2 = Y[adj2] - (cy + currentScale * (Y0[adj2] - ViscoelasticMeshTopology.C0_Y))
        val dxd = X[diag] - (cx + currentScale * (X0[diag] - ViscoelasticMeshTopology.C0_X))
        val dyd = Y[diag] - (cy + currentScale * (Y0[diag] - ViscoelasticMeshTopology.C0_Y))

        val expectedX = cx + currentScale * (X0[corner] - ViscoelasticMeshTopology.C0_X) + (dx1 + dx2 - dxd)
        val expectedY = cy + currentScale * (Y0[corner] - ViscoelasticMeshTopology.C0_Y) + (dy1 + dy2 - dyd)

        val cornerBlend = 0.42
        X[corner] += (expectedX - X[corner]) * cornerBlend
        Y[corner] += (expectedY - Y[corner]) * cornerBlend
        VX[corner] = 0.5 * (VX[adj1] + VX[adj2])
        VY[corner] = 0.5 * (VY[adj1] + VY[adj2])
    }

    fun updateScreenVertices(cardWidthPx: Float, cardHeightPx: Float) {
        val w = cardWidthPx.coerceAtLeast(1f)
        val h = cardHeightPx.coerceAtLeast(1f)
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val scaleX = (w / ViscoelasticMeshTopology.BW).toFloat()
        val scaleY = (h / ViscoelasticMeshTopology.BH).toFloat()
        val offX = slotOffsetX
        val offY = slotOffsetY

        val nx = ViscoelasticMeshTopology.NX
        val ny = ViscoelasticMeshTopology.NY
        val c0x = ViscoelasticMeshTopology.C0_X
        val c0y = ViscoelasticMeshTopology.C0_Y

        val pNode = ViscoelasticMeshTopology.CORNER_P
        val sNode = ViscoelasticMeshTopology.CORNER_S
        val rNode = ViscoelasticMeshTopology.CORNER_R
        val qNode = ViscoelasticMeshTopology.CORNER_Q

        val pAdjNode = 1 * nx + 1
        val sAdjNode = 1 * nx + (nx - 2)
        val rAdjNode = (ny - 2) * nx + (nx - 2)
        val qAdjNode = (ny - 2) * nx + 1

        // 273개 전체 정점 루프 대신 단일 패스 4코너 매핑에 필요한 8개 정점만 직접 투영하여 프레임당 투영 연산량 97% 절감
        val pSx = halfW + (X[pNode] - c0x).toFloat() * scaleX + offX
        val pSy = halfH + (Y[pNode] - c0y).toFloat() * scaleY + offY
        val sSx = halfW + (X[sNode] - c0x).toFloat() * scaleX + offX
        val sSy = halfH + (Y[sNode] - c0y).toFloat() * scaleY + offY
        val rSx = halfW + (X[rNode] - c0x).toFloat() * scaleX + offX
        val rSy = halfH + (Y[rNode] - c0y).toFloat() * scaleY + offY
        val qSx = halfW + (X[qNode] - c0x).toFloat() * scaleX + offX
        val qSy = halfH + (Y[qNode] - c0y).toFloat() * scaleY + offY

        val pAdjSx = halfW + (X[pAdjNode] - c0x).toFloat() * scaleX + offX
        val pAdjSy = halfH + (Y[pAdjNode] - c0y).toFloat() * scaleY + offY
        val sAdjSx = halfW + (X[sAdjNode] - c0x).toFloat() * scaleX + offX
        val sAdjSy = halfH + (Y[sAdjNode] - c0y).toFloat() * scaleY + offY
        val rAdjSx = halfW + (X[rAdjNode] - c0x).toFloat() * scaleX + offX
        val rAdjSy = halfH + (Y[rAdjNode] - c0y).toFloat() * scaleY + offY
        val qAdjSx = halfW + (X[qAdjNode] - c0x).toFloat() * scaleX + offX
        val qAdjSy = halfH + (Y[qAdjNode] - c0y).toFloat() * scaleY + offY

        screenVerts[pNode * 2] = pSx; screenVerts[pNode * 2 + 1] = pSy
        screenVerts[sNode * 2] = sSx; screenVerts[sNode * 2 + 1] = sSy
        screenVerts[rNode * 2] = rSx; screenVerts[rNode * 2 + 1] = rSy
        screenVerts[qNode * 2] = qSx; screenVerts[qNode * 2 + 1] = qSy

        val stepW = w / (nx - 1f)
        val stepH = h / (ny - 1f)

        quadCorners[0] = 0.78f * pSx + 0.22f * (pAdjSx - stepW)
        quadCorners[1] = 0.78f * pSy + 0.22f * (pAdjSy - stepH)

        quadCorners[2] = 0.78f * sSx + 0.22f * (sAdjSx + stepW)
        quadCorners[3] = 0.78f * sSy + 0.22f * (sAdjSy - stepH)

        quadCorners[4] = 0.78f * rSx + 0.22f * (rAdjSx + stepW)
        quadCorners[5] = 0.78f * rSy + 0.22f * (rAdjSy + stepH)

        quadCorners[6] = 0.78f * qSx + 0.22f * (qAdjSx - stepW)
        quadCorners[7] = 0.78f * qSy + 0.22f * (qAdjSy + stepH)
    }
}

/**
 * =========================================================================================
 * 통합 마스터 점탄성 물리 엔진 (UnifiedViscoelasticEngine / ViscoelasticCardPhysicsManager)
 * =========================================================================================
 *
 * 앱 전체의 2D 연속체 바디들과 1D 연속체 채널들을 단일 프레임 클럭에서 일괄 제어합니다.
 * - 원시 인덱스 리스트(activeBodies, activeChannels)로 Iterator 객체 할당 0건 보장
 * - 유휴(Idle) 시 마스터 루프가 완전히 슬립(Suspend)하여 CPU 점유율 0% 달성
 * - 비활성 카드 바디 풀링(bodyPool)으로 다량 카드 스크롤 시에도 메모리 상한선 유지
 */
@Stable
open class ViscoelasticCardPhysicsManager {
    private val bodies = ConcurrentHashMap<Long, ViscoelasticCardBody>()
    private val channels = ConcurrentHashMap<Long, ViscoelasticChannelNode>()
    private val bodyPool = ArrayDeque<ViscoelasticCardBody>(24)
    private val activeBodies = ArrayList<ViscoelasticCardBody>(32)
    private val activeChannels = ArrayList<ViscoelasticChannelNode>(64)

    var wakeSignal by mutableIntStateOf(0)
        private set

    /** 지연 생성된 물리 바디가 등록/반환될 때만 증가하여 대기 중인 카드의 draw/zIndex만 반응시킴 (일반 스크롤 중 0회 변경) */
    var bodyRegistryVersion by mutableIntStateOf(0)
        private set

    val activeBodyMapSize: Int
        get() = bodies.size

    val pooledBodyCount: Int
        get() = bodyPool.size

    var totalRecycledToPoolCount: Long = 0L
        private set

    private fun reportPhysicsPoolCounters() {
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_PHYSICS_ACTIVE_MAP_SIZE,
            bodies.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_PHYSICS_POOL_SIZE,
            bodyPool.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_PHYSICS_POOL_RECYCLE_COUNT,
            totalRecycledToPoolCount
        )
    }

    internal fun notifyBodyActivated(body: ViscoelasticCardBody) {
        if (!body.isInActiveList) {
            body.isInActiveList = true
            activeBodies.add(body)
        }
        wakeSignal++
    }

    private fun registerActiveChannel(ch: ViscoelasticChannelNode) {
        if (!ch.isInActiveList) {
            ch.isInActiveList = true
            activeChannels.add(ch)
        }
        wakeSignal++
    }

    private fun recycleBodyToPool(itemId: Long, body: ViscoelasticCardBody): Boolean {
        if (itemId == Long.MIN_VALUE) return false
        if (!bodies.remove(itemId, body)) return false
        ScrollPerfTrace.section(PerfettoTraceCategories.PHYSICS_BODY_AUTO_RECYCLE) {
            body.resetToCongruentRest()
            body.boundItemId = Long.MIN_VALUE
            body.pendingAutoRecycle = false
            body.ownerManager = null
            if (bodyPool.size < 24) {
                bodyPool.addLast(body)
            }
            totalRecycledToPoolCount++
            bodyRegistryVersion++
            reportPhysicsPoolCounters()
        }
        return true
    }

    /**
     * 카드 Composable이 화면 밖으로 이탈(onDispose)할 때 호출합니다.
     * - 현재 정지 상태(유휴)이면 즉시 bodyPool로 반환하여 활성 맵 크기를 0에 가깝게 유지합니다.
     * - 아직 복원/변형 중이면 즉시 중단하지 않고 pendingAutoRecycle만 표시하여
     *   복원 완료 시점(stepAllActive)에 안전하게 자동 반환합니다.
     */
    fun releaseIfIdle(itemId: Long): Boolean {
        val body = bodies[itemId] ?: return false
        if (!body.isDeforming && !body.isDraggingFollowActive && !body.isInActiveList) {
            return recycleBodyToPool(itemId, body)
        }
        body.pendingAutoRecycle = true
        return false
    }

    fun getOrCreateBody(itemId: Long, context: Context? = null): ViscoelasticCardBody {
        bodies[itemId]?.let { existing ->
            existing.pendingAutoRecycle = false
            return existing
        }
        val startNs = System.nanoTime()
        var reusedFromPool = false
        val created = ScrollPerfTrace.section(PerfettoTraceCategories.PHYSICS_BODY_CREATE) {
            // 안전 상한선: 비정상적으로 많은 유휴 바디가 누적된 경우에만 보조 회수
            if (bodies.size > 48) {
                ScrollPerfTrace.section(PerfettoTraceCategories.PHYSICS_BODY_RECLAIM_IDLE) {
                    val iter = bodies.entries.iterator()
                    var reclaimed = 0
                    while (iter.hasNext() && reclaimed < 16) {
                        val entry = iter.next()
                        val candidate = entry.value
                        if (!candidate.isDeforming && !candidate.isDraggingFollowActive && !candidate.isInActiveList) {
                            iter.remove()
                            candidate.resetToCongruentRest()
                            candidate.boundItemId = Long.MIN_VALUE
                            candidate.pendingAutoRecycle = false
                            candidate.ownerManager = null
                            if (bodyPool.size < 24) {
                                bodyPool.addLast(candidate)
                            }
                            totalRecycledToPoolCount++
                            reclaimed++
                        }
                    }
                }
            }
            val pooled = bodyPool.pollFirst()
            reusedFromPool = pooled != null
            val body = pooled ?: ScrollPerfTrace.section(PerfettoTraceCategories.PHYSICS_BODY_ALLOCATE_MESH) {
                ViscoelasticCardBody()
            }
            body.ownerManager = this
            body.boundItemId = itemId
            body.pendingAutoRecycle = false
            body
        }
        val prev = bodies.putIfAbsent(itemId, created)
        if (prev != null) {
            created.ownerManager = null
            created.boundItemId = Long.MIN_VALUE
            if (bodyPool.size < 24) bodyPool.addLast(created)
            prev.pendingAutoRecycle = false
            return prev
        }
        bodyRegistryVersion++
        reportPhysicsPoolCounters()
        if (context != null) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            PlaybackLogger.logEventIfEnabled(
                context,
                "PHYSICS_BODY_CREATE",
                "점탄성 물리 객체 지연 생성 완료 (id=$itemId, 풀재사용=$reusedFromPool, 총활성맵=${bodies.size}, 풀보유=${bodyPool.size}, 소요=${String.format("%.3f", elapsedMs)} ms)"
            )
        }
        return created
    }

    fun getBodyOrNull(itemId: Long): ViscoelasticCardBody? = bodies[itemId]

    fun getOrCreateChannel(channelId: Long, initialValue: Float): ViscoelasticChannelNode {
        return channels.getOrPut(channelId) { ViscoelasticChannelNode(initialValue) }
    }

    fun removeChannel(channelId: Long) {
        val removed = channels.remove(channelId)
        if (removed != null) {
            removed.snapTo(removed.value)
        }
    }

    /**
     * 명령(ViscoelasticCommand)을 엔진에 전달하여 물리 파라미터를 반영하고 시뮬레이션을 구동합니다.
     */
    fun dispatch(command: ViscoelasticCommand) {
        when (command) {
            is ViscoelasticCommand.ActivateHoldEmphasis -> {
                val body = getOrCreateBody(command.bodyId, command.context)
                body.activateReorderHoldEmphasisAndGrab(
                    touchLocalX = command.touchLocalX,
                    touchLocalY = command.touchLocalY,
                    initialDesiredRootX = command.initialDesiredRootX,
                    initialDesiredRootY = command.initialDesiredRootY,
                    cardWidthPx = command.cardWidthPx,
                    cardHeightPx = command.cardHeightPx,
                    context = command.context,
                    cardTag = command.cardTag,
                    profile = command.profile
                )
            }
            is ViscoelasticCommand.UpdateGrabDrag -> {
                val body = getOrCreateBody(command.bodyId)
                body.updateDragDisplacement(
                    newDesiredRootX = command.newDesiredRootX,
                    newDesiredRootY = command.newDesiredRootY,
                    deltaX = command.deltaX,
                    deltaY = command.deltaY,
                    cardWidthPx = command.cardWidthPx,
                    cardHeightPx = command.cardHeightPx,
                    profile = command.profile
                )
            }
            is ViscoelasticCommand.TriggerSlotShift -> {
                val body = getOrCreateBody(command.bodyId, command.context)
                body.triggerSlotShiftTransition(
                    fromSlotDeltaPxX = command.fromSlotDeltaPxX,
                    fromSlotDeltaPxY = command.fromSlotDeltaPxY,
                    cardWidthPx = command.cardWidthPx,
                    cardHeightPx = command.cardHeightPx,
                    context = command.context,
                    cardTag = command.cardTag,
                    profile = command.profile
                )
            }
            is ViscoelasticCommand.ReleaseToRest -> {
                val body = getOrCreateBody(command.bodyId, command.context)
                body.releaseGrabToTargetSlot(
                    remainingOffsetPxX = command.remainingOffsetPxX,
                    remainingOffsetPxY = command.remainingOffsetPxY,
                    cardWidthPx = command.cardWidthPx,
                    cardHeightPx = command.cardHeightPx,
                    context = command.context,
                    cardTag = command.cardTag,
                    profile = command.profile
                )
            }
            is ViscoelasticCommand.ResetBody -> {
                bodies[command.bodyId]?.resetToCongruentRest()
                releaseIfIdle(command.bodyId)
            }
            is ViscoelasticCommand.DriveChannel -> {
                val ch = getOrCreateChannel(command.channelId, command.targetValue)
                ch.applyCommand(
                    newTarget = command.targetValue,
                    impulseVel = command.impulseVelocity,
                    newProfile = command.profile,
                    threshold = command.visibilityThreshold,
                    speedMultiplierOverride = command.speedMultiplier
                )
                if (ch.isActive) {
                    registerActiveChannel(ch)
                }
            }
            is ViscoelasticCommand.SnapChannel -> {
                val ch = getOrCreateChannel(command.channelId, command.snapValue)
                ch.snapTo(command.snapValue)
            }
        }
    }

    fun hasActiveDeformations(): Boolean {
        return activeBodies.isNotEmpty() || activeChannels.isNotEmpty()
    }

    /**
     * Iterator 할당 없이 O(1) 스왑 제거 방식으로 활성 노드만 정확히 순회 및 갱신합니다.
     * 복원 완료(!isDeforming && !isDraggingFollowActive)된 바디는 즉시 bodyPool로 자동 반환하여
     * 카드 수와 무관하게 활성 물리 바디 맵 크기를 0에 가깝게 유지합니다.
     */
    fun stepAllActive(wallDtSeconds: Double) {
        for (i in activeBodies.size - 1 downTo 0) {
            val body = activeBodies[i]
            if (body.isDeforming) {
                body.advanceFrame(wallDtSeconds, 0f, 0f)
            }
            if (!body.isDeforming) {
                val lastIdx = activeBodies.size - 1
                val last = activeBodies.removeAt(lastIdx)
                if (i < lastIdx) {
                    activeBodies[i] = last
                }
                body.isInActiveList = false
                if (!body.isDraggingFollowActive) {
                    recycleBodyToPool(body.boundItemId, body)
                }
            }
        }
        for (i in activeChannels.size - 1 downTo 0) {
            val ch = activeChannels[i]
            if (ch.isActive) {
                ch.advanceFrame(wallDtSeconds)
            }
            if (!ch.isActive) {
                val lastIdx = activeChannels.size - 1
                val last = activeChannels.removeAt(lastIdx)
                if (i < lastIdx) {
                    activeChannels[i] = last
                }
                ch.isInActiveList = false
            }
        }
    }
}

typealias UnifiedViscoelasticEngine = ViscoelasticCardPhysicsManager

private val channelIdGenerator = AtomicLong(1_000_000L)

val LocalUnifiedViscoelasticEngine = compositionLocalOf<UnifiedViscoelasticEngine?> { null }

/**
 * 루트(MainLayout 등)에서 단일 거대 점탄성 물리 엔진을 제공하고 마스터 프레임 루프를 구동합니다.
 */
@Composable
fun ProvideUnifiedViscoelasticEngine(
    content: @Composable () -> Unit
) {
    val engine = remember { UnifiedViscoelasticEngine() }
    DriveUnifiedViscoelasticLoop(engine)
    CompositionLocalProvider(LocalUnifiedViscoelasticEngine provides engine) {
        content()
    }
}

@Composable
private fun DriveUnifiedViscoelasticLoop(engine: UnifiedViscoelasticEngine) {
    LaunchedEffect(engine) {
        // 활성 애니메이션이 없을 때는 withFrameNanos를 호출하지 않고 완전히 Suspend하여 유휴 CPU 0% 달성
        snapshotFlow { engine.wakeSignal }.collect {
            var lastNanos = 0L
            while (engine.hasActiveDeformations()) {
                withFrameNanos { nowNanos ->
                    val dt = if (lastNanos == 0L) {
                        0.016
                    } else {
                        ((nowNanos - lastNanos) / 1_000_000_000.0).coerceIn(0.001, 0.033)
                    }
                    lastNanos = nowNanos
                    engine.stepAllActive(dt)
                }
            }
        }
    }
}

/**
 * 현재 컴포지션 트리의 마스터 점탄성 엔진을 반환합니다 (다이얼로그 등 별도 윈도우에서는 로컬 마스터 엔진 자동 연결).
 */
@Composable
fun rememberViscoelasticCardPhysicsManager(namespaceOffset: Long = 0L): ViscoelasticCardPhysicsManager {
    val parentEngine = LocalUnifiedViscoelasticEngine.current
    if (parentEngine != null && namespaceOffset == 0L) {
        return parentEngine
    }
    val localEngine = remember(namespaceOffset) { UnifiedViscoelasticEngine() }
    DriveUnifiedViscoelasticLoop(localEngine)
    return localEngine
}

/**
 * 단일 거대 점탄성 엔진에 명령(DriveChannel)을 전달하여 Float 상태를 점탄성 물리로 애니메이션합니다.
 * 기존 Compose의 animateFloatAsState를 완전히 대체합니다.
 */
@Composable
fun rememberViscoelasticFloatAsState(
    targetValue: Float,
    profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
    impulseVelocity: Float = 0f,
    visibilityThreshold: Float = 0.001f,
    speedMultiplier: Double? = null,
    label: String = "ViscoelasticFloat"
): State<Float> {
    val engine = rememberViscoelasticCardPhysicsManager()
    val channelId = remember(label) { channelIdGenerator.incrementAndGet() }
    val channel = remember(engine, channelId) {
        engine.getOrCreateChannel(channelId, targetValue)
    }
    // 직전 명령된 목표값을 보관하여 스크롤이나 일반 리컴포지션 시 불필요한 DriveChannel 재호출 및 진동을 원천 차단
    val lastCommandedTarget = remember(channelId) { floatArrayOf(targetValue) }

    SideEffect {
        if (abs(lastCommandedTarget[0] - targetValue) > visibilityThreshold * 0.5f) {
            lastCommandedTarget[0] = targetValue
            engine.dispatch(
                ViscoelasticCommand.DriveChannel(
                    channelId = channelId,
                    targetValue = targetValue,
                    impulseVelocity = impulseVelocity,
                    profile = profile,
                    visibilityThreshold = visibilityThreshold,
                    speedMultiplier = speedMultiplier
                )
            )
        }
    }

    DisposableEffect(engine, channelId) {
        onDispose {
            engine.removeChannel(channelId)
        }
    }

    return channel
}

/**
 * 단일 거대 점탄성 엔진에 명령(DriveChannel)을 전달하여 Dp 상태를 점탄성 물리로 애니메이션합니다.
 * 기존 Compose의 animateDpAsState를 완전히 대체합니다.
 */
@Composable
fun rememberViscoelasticDpAsState(
    targetValue: Dp,
    profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SIDEBAR_MORPH,
    impulseVelocity: Float = 0f,
    visibilityThresholdDp: Float = 0.25f,
    speedMultiplier: Double? = null,
    label: String = "ViscoelasticDp"
): State<Dp> {
    val floatState = rememberViscoelasticFloatAsState(
        targetValue = targetValue.value,
        profile = profile,
        impulseVelocity = impulseVelocity,
        visibilityThreshold = visibilityThresholdDp,
        speedMultiplier = speedMultiplier,
        label = label
    )
    return remember(floatState) {
        derivedStateOf { floatState.value.dp }
    }
}

/**
 * 단일 거대 점탄성 엔진에 의해 구동되는 컨테이너 가시성/전개 애니메이션.
 * 기존 Compose의 AnimatedVisibility(fadeIn/fadeOut/scaleIn/scaleOut/slideIn/expandVertically)를
 * 점탄성 연속체 방정식(앞쪽 경계 SR 선행 + 뒤쪽 경계 PQ 탄성 추종)으로 완전히 대체합니다.
 */
@Composable
fun ViscoelasticAnimatedVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
    initialScale: Float = 0.88f,
    scaleFrom: Float = initialScale,
    slideFactorY: Float = 0f,
    slideFactorX: Float = 0f,
    expandHeight: Boolean = false,
    label: String = "ViscoelasticVisibility",
    content: @Composable () -> Unit
) {
    val progress by rememberViscoelasticFloatAsState(
        targetValue = if (visible) 1f else 0f,
        profile = profile,
        visibilityThreshold = 0.004f,
        label = label
    )

    if (visible || progress > 0.008f) {
        val clampedP = progress.coerceIn(0f, 1.06f)
        val alphaVal = progress.coerceIn(0f, 1f)
        val scaleVal = scaleFrom + (1f - scaleFrom) * clampedP

        Box(
            modifier = modifier
                .then(
                    if (expandHeight) {
                        Modifier
                            .drawWithContent {
                                val settleP = clampedP.coerceAtMost(1f)
                                val subtleScaleX = 0.988f + 0.012f * settleP
                                val isSettled = alphaVal >= 0.999f && subtleScaleX >= 0.9999f
                                if (isSettled) {
                                    this@drawWithContent.drawContent()
                                } else if (size.height > 0.5f && alphaVal > 0.001f) {
                                    // placeRelativeWithLayer는 레이아웃 바운드(0..w) 바깥의 ClothLift 그림자/광택 에이프런을
                                    // 절단하므로, 넉넉한 좌우·상단 에이프런을 포함한 clipRect + saveLayerAlpha로 합성합니다.
                                    val horizontalApron = 44.dp.toPx()
                                    val topApron = 32.dp.toPx()
                                    val bottomApron = 18.dp.toPx() * ((alphaVal - 0.92f) / 0.08f).coerceIn(0f, 1f)
                                    val clipLeft = -horizontalApron
                                    val clipTop = -topApron
                                    val clipRight = size.width + horizontalApron
                                    val clipBottom = size.height + bottomApron
                                    clipRect(
                                        left = clipLeft,
                                        top = clipTop,
                                        right = clipRight,
                                        bottom = clipBottom
                                    ) {
                                        val alphaInt = (alphaVal * 255f).roundToInt().coerceIn(0, 255)
                                        val canvas = drawContext.canvas.nativeCanvas
                                        val saveCount = if (alphaInt < 255) {
                                            canvas.saveLayerAlpha(
                                                clipLeft,
                                                clipTop,
                                                clipRight,
                                                clipBottom,
                                                alphaInt
                                            )
                                        } else {
                                            -1
                                        }
                                        try {
                                            scale(
                                                scaleX = subtleScaleX,
                                                scaleY = 1f,
                                                pivot = Offset(size.width * 0.5f, 0f)
                                            ) {
                                                this@drawWithContent.drawContent()
                                            }
                                        } finally {
                                            if (saveCount != -1) {
                                                canvas.restoreToCount(saveCount)
                                            }
                                        }
                                    }
                                }
                            }
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val currentH = (placeable.height * alphaVal).roundToInt().coerceAtLeast(0)
                                layout(placeable.width, currentH) {
                                    val yOff = ((1f - clampedP.coerceAtMost(1f)) * placeable.height * slideFactorY).roundToInt()
                                    placeable.placeRelative(0, yOff)
                                }
                            }
                    } else {
                        Modifier.graphicsLayer {
                            clip = false
                            compositingStrategy = CompositingStrategy.Auto
                            alpha = alphaVal
                            scaleX = scaleVal
                            scaleY = scaleVal
                            translationY = (1f - clampedP) * size.height * slideFactorY
                            translationX = (1f - clampedP) * size.width * slideFactorX
                        }
                    }
                )
        ) {
            content()
        }
    }
}

/**
 * 사이드바/네비게이션 바 선택 영역 강조 표시(`NAV_INDICATOR_SLIDE`)와 동기화된 방향성 탭 전환기.
 * - 주요 탭 간 전환(`targetOrder != initialOrder`):
 *   - 모바일 하단 네비게이션 바(`isVertical == false`): 강조 표시와 동일한 좌우 방향 슬라이드
 *   - 태블릿/폴더블 사이드바(`isVertical == true`): 강조 표시와 동일한 위아래 방향 슬라이드
 * - 동일 슬롯 내 하위 화면 전환(`targetOrder == initialOrder`, 예: 타종↔예약, 설정↔사운드 보관함):
 *   - 부드러운 교차 페이드 + 미세 탄성 팝 전환 유지
 */
@Composable
fun <T> ViscoelasticTabTransition(
    targetState: T,
    stateOrderSelector: (T) -> Int = { (it as? Number)?.toInt() ?: it.hashCode() },
    isWideScreen: Boolean = false,
    isVertical: Boolean = isWideScreen,
    modifier: Modifier = Modifier,
    profile: ViscoelasticPhysicsProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
    backdropColorProvider: ((initial: T, target: T) -> Color?)? = null,
    content: @Composable (T) -> Unit
) {
    var lastCommittedState by remember { mutableStateOf(targetState) }
    var popTriggerCount by remember { mutableIntStateOf(0) }
    var lastTransitionWasDirectional by remember { mutableStateOf(false) }

    if (targetState != lastCommittedState) {
        val prevOrder = stateOrderSelector(lastCommittedState)
        val nextOrder = stateOrderSelector(targetState)
        lastTransitionWasDirectional = (nextOrder != prevOrder)
        lastCommittedState = targetState
        if (!lastTransitionWasDirectional) {
            popTriggerCount++
        }
    }

    val transition = updateTransition(targetState = targetState, label = "ViscoelasticTabTransition")
    val seamBackdropColor = backdropColorProvider?.invoke(transition.currentState, transition.targetState)

    transition.AnimatedContent(
        modifier = modifier.drawBehind {
            if (seamBackdropColor != null) {
                drawRect(color = seamBackdropColor)
            }
        },
        contentAlignment = Alignment.Center,
        transitionSpec = {
            val initialOrder = stateOrderSelector(initialState)
            val targetOrder = stateOrderSelector(targetState)
            val direction = when {
                targetOrder > initialOrder -> 1
                targetOrder < initialOrder -> -1
                else -> 0
            }

            if (direction != 0) {
                // NAV_INDICATOR_SLIDE(cmdW=19.5, cmdZ=1.04)와 일치하는 임계감쇠 스프링 슬라이드
                val slideSpec = spring<IntOffset>(
                    dampingRatio = 0.96f,
                    stiffness = 310f,
                    visibilityThreshold = IntOffset(1, 1)
                )
                val enter = if (isVertical) {
                    slideInVertically(animationSpec = slideSpec) { fullHeight -> direction * fullHeight }
                } else {
                    slideInHorizontally(animationSpec = slideSpec) { fullWidth -> direction * fullWidth }
                }
                val exit = if (isVertical) {
                    slideOutVertically(animationSpec = slideSpec) { fullHeight -> -direction * fullHeight }
                } else {
                    slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -direction * fullWidth }
                }
                (enter togetherWith exit) using SizeTransform(clip = false)
            } else {
                fadeIn(
                    animationSpec = tween(
                        durationMillis = 215,
                        easing = LinearOutSlowInEasing
                    )
                ) togetherWith (
                    fadeOut(
                        animationSpec = tween(
                            durationMillis = 180,
                            easing = FastOutSlowInEasing
                        )
                    ) + scaleOut(
                        targetScale = 0.986f,
                        transformOrigin = TransformOrigin.Center,
                        animationSpec = tween(
                            durationMillis = 180,
                            easing = FastOutSlowInEasing
                        )
                    )
                ) using SizeTransform(clip = false)
            }
        }
    ) { tabState ->
        val isIncomingActiveTarget = (tabState == targetState)
        val shouldPop = !lastTransitionWasDirectional && popTriggerCount > 0 && isIncomingActiveTarget
        val popScaleAnim = remember { Animatable(if (shouldPop) 0.972f else 1f) }

        LaunchedEffect(isIncomingActiveTarget, popTriggerCount, lastTransitionWasDirectional) {
            if (isIncomingActiveTarget && !lastTransitionWasDirectional && popTriggerCount > 0) {
                popScaleAnim.snapTo(0.972f)
                popScaleAnim.animateTo(
                    targetValue = 1f,
                    initialVelocity = 0.54f,
                    animationSpec = spring(
                        dampingRatio = 0.54f,
                        stiffness = 580f
                    )
                )
            } else if (popScaleAnim.value != 1f) {
                popScaleAnim.snapTo(1f)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = popScaleAnim.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin.Center
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
        ) {
            content(tabState)
        }
    }
}

/**
 * 하드웨어 가속 GraphicsLayer 및 커스텀 캔버스 환경에서 Android 13+의
 * RippleDrawable.STYLE_PATTERNED 오류가 발생하지 않도록 점탄성 연속체 방정식으로 파동을 렌더링하는 공용 Indication
 */
object ViscoelasticRippleIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return ViscoelasticRippleNode(interactionSource)
    }

    override fun hashCode(): Int = -1092837465
    override fun equals(other: Any?): Boolean = other === this
}

private class ViscoelasticRippleNode(
    private val interactionSource: InteractionSource
) : Modifier.Node(), DrawModifierNode {
    private val radiusChannel = ViscoelasticChannelNode(0f)
    private val alphaChannel = ViscoelasticChannelNode(0f)
    private var pressPosition: Offset = Offset.Unspecified
    private var isLoopRunning = false

    private fun startPhysicsLoopIfNeeded() {
        if (isLoopRunning) return
        isLoopRunning = true
        coroutineScope.launch {
            var lastNanos = 0L
            while (radiusChannel.isActive || alphaChannel.isActive) {
                withFrameNanos { nowNanos ->
                    val dt = if (lastNanos == 0L) 0.016 else ((nowNanos - lastNanos) / 1_000_000_000.0).coerceIn(0.001, 0.032)
                    lastNanos = nowNanos
                    radiusChannel.advanceFrame(dt)
                    alphaChannel.advanceFrame(dt)
                }
            }
            isLoopRunning = false
        }
    }

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressPosition = interaction.pressPosition
                        radiusChannel.snapTo(0.22f)
                        radiusChannel.applyCommand(
                            newTarget = 1f,
                            impulseVel = 3.2f,
                            newProfile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
                            threshold = 0.005f
                        )
                        alphaChannel.snapTo(0.12f)
                        startPhysicsLoopIfNeeded()
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        alphaChannel.applyCommand(
                            newTarget = 0f,
                            impulseVel = -0.8f,
                            newProfile = ViscoelasticProfilePresets.SMOOTH_PROGRESS,
                            threshold = 0.002f
                        )
                        startPhysicsLoopIfNeeded()
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val alpha = alphaChannel.value.coerceIn(0f, 0.25f)
        if (alpha > 0.002f) {
            val center = if (pressPosition != Offset.Unspecified) {
                pressPosition
            } else {
                Offset(size.width * 0.5f, size.height * 0.5f)
            }
            val maxR = hypot(size.width, size.height) * 0.65f
            drawCircle(
                color = Color.White.copy(alpha = alpha),
                radius = maxR * radiusChannel.value.coerceIn(0f, 1.15f),
                center = center
            )
        }
    }
}

/**
 * 카드(ScheduleCard, GroupCard 등)의 시각적 모양을 100% 하드웨어 가속 GraphicsLayer(RenderNode)에 기록한 뒤,
 * 셀 분할(clipRect) 없이 21×13 점탄성 연속체 시뮬레이션의 4코너(P, S, R, Q) 변형 행렬로
 * 단일 패스(Single-Pass) 렌더링하는 Modifier.
 *
 * [메모리 및 GPU 최적화]:
 * - 정지 상태(`isDeforming == false`)인 카드에는 오프스크린 GraphicsLayer(RenderNode)를 아예 할당하지 않으며,
 *   실제로 점탄성 변형이 시작될 때만 지연 할당(Lazy Acquire)하고 변형 종료 즉시 GraphicsContext에 반환(Release)합니다.
 */
fun Modifier.viscoelasticCardMesh(
    physicsBody: ViscoelasticCardBody?,
    physicsManager: ViscoelasticCardPhysicsManager? = null,
    bodyId: Long = Long.MIN_VALUE
): Modifier {
    if (physicsBody == null && physicsManager == null) return this
    return this.then(ViscoelasticCardMeshElement(physicsBody, physicsManager, bodyId))
}

private data class ViscoelasticCardMeshElement(
    val physicsBody: ViscoelasticCardBody?,
    val physicsManager: ViscoelasticCardPhysicsManager?,
    val bodyId: Long
) : ModifierNodeElement<ViscoelasticCardMeshNode>() {
    override fun create(): ViscoelasticCardMeshNode = ViscoelasticCardMeshNode(physicsBody, physicsManager, bodyId)

    override fun update(node: ViscoelasticCardMeshNode) {
        node.updateTarget(physicsBody, physicsManager, bodyId)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "viscoelasticCardMesh"
        properties["physicsBody"] = physicsBody
        properties["bodyId"] = bodyId
    }
}

private class ViscoelasticCardMeshNode(
    private var physicsBody: ViscoelasticCardBody?,
    private var physicsManager: ViscoelasticCardPhysicsManager?,
    private var bodyId: Long
) : Modifier.Node(), DrawModifierNode {
    private var activeGraphicsLayer: GraphicsLayer? = null
    private val quadMatrix = android.graphics.Matrix()
    private val srcQuad = FloatArray(8)

    fun updateTarget(
        newBody: ViscoelasticCardBody?,
        newManager: ViscoelasticCardPhysicsManager?,
        newBodyId: Long
    ) {
        physicsBody = newBody
        physicsManager = newManager
        bodyId = newBodyId
    }

    private fun releaseLayerIfAllocated() {
        val layer = activeGraphicsLayer
        if (layer != null) {
            activeGraphicsLayer = null
            if (isAttached) {
                runCatching { requireGraphicsContext().releaseGraphicsLayer(layer) }
            }
        }
    }

    override fun onDetach() {
        releaseLayerIfAllocated()
        super.onDetach()
    }

    override fun ContentDrawScope.draw() {
        val body = physicsBody ?: physicsManager?.let { mgr ->
            // 신규 바디가 지연 생성된 시점에만 draw 단계가 자동 무효화되도록 버전 구독 (일반 스크롤 중 0회 변경)
            mgr.bodyRegistryVersion
            mgr.getBodyOrNull(bodyId)
        }
        if (body == null || !body.isDeforming) {
            releaseLayerIfAllocated()
            drawContent()
            return
        }
        val tick = body.frameTick
        if (tick < 0 || size.width <= 1f || size.height <= 1f) {
            drawContent()
            return
        }

        ScrollPerfTrace.section(PerfettoTraceCategories.PHYSICS_BODY_MESH_DRAW) {
            val layer = activeGraphicsLayer ?: requireGraphicsContext().createGraphicsLayer().also {
                it.clip = false
                activeGraphicsLayer = it
            }

            // 1. 하드웨어 가속 GraphicsLayer(RenderNode)에 원본 카드를 단일 레이어로 기록
            layer.record {
                this@draw.drawContent()
            }

            // 2. 최신 21×13 FEM 정점 및 4코너(P, S, R, Q) 좌표 갱신
            val w = size.width
            val h = size.height
            body.updateScreenVertices(w, h)

            srcQuad[0] = 0f; srcQuad[1] = 0f
            srcQuad[2] = w;  srcQuad[3] = 0f
            srcQuad[4] = w;  srcQuad[5] = h
            srcQuad[6] = 0f; srcQuad[7] = h

            val dstQuad = body.quadCorners
            val nativeCanvas = drawContext.canvas.nativeCanvas

            // 3. 셀 분할 없이 단일 패스(Single-Pass) 4코너 연속체 매핑으로 그리기 -> 격자 현상 0%
            if (quadMatrix.setPolyToPoly(srcQuad, 0, dstQuad, 0, 4)) {
                nativeCanvas.save()
                nativeCanvas.concat(quadMatrix)
                drawLayer(layer)
                nativeCanvas.restore()
            } else {
                drawLayer(layer)
            }
        }
    }
}

