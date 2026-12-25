package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * ClothLift 물리 상수 (HTML `CL` 1:1 대응, 1d = 1m).
 *
 * 2차원 정적 장력-중력 평형 방정식:
 *   T * ∇²w = ρ * g   =>   c = ρ * g / T
 *   l_g = √(2h / c)   (중력-장력 처짐 폭)
 *   l_b = √(D / T)    (굽힘 강성 전이 폭)
 */
@Immutable
data class ClothPhysicsConstants(
    /** 천 장력 T (N/m). HTML 범위: 0.5..1.5, 기본: 1.0 */
    val tensionT: Float = 1.0f,
    /** 천 면밀도 ρ (kg/m²). HTML 범위: 0.3..2.0, 기본: 0.89 */
    val densityRho: Float = 0.89f,
    /** 중력가속도 g (m/s²). HTML 범위: 4.0..20.0, 기본: 9.8 */
    val gravityG: Float = 9.8f,
    /** 천 굽힘강성 D (N·m). HTML 범위: 1e-4..30e-4, 기본: 5e-4 */
    val bendingD: Float = 5e-4f,
    /** 물체 기준 높이 HMAX (m). 범위: 0.01..0.30, 기본: 0.03 (시계 스테이지는 4배 = 0.12m 적용) */
    val heightMax: Float = 0.03f,
) {
    fun clamped(): ClothPhysicsConstants = copy(
        tensionT = tensionT.coerceIn(T_MIN, T_MAX),
        densityRho = densityRho.coerceIn(RHO_MIN, RHO_MAX),
        gravityG = gravityG.coerceIn(G_MIN, G_MAX),
        bendingD = bendingD.coerceIn(D_MIN, D_MAX),
        heightMax = heightMax.coerceIn(H_MIN, H_MAX),
    )

    companion object {
        const val T_MIN = 0.5f
        const val T_MAX = 1.5f
        const val T_STEP = 0.05f

        const val RHO_MIN = 0.3f
        const val RHO_MAX = 2.0f
        const val RHO_STEP = 0.05f

        const val G_MIN = 4.0f
        const val G_MAX = 20.0f
        const val G_STEP = 0.1f

        const val D_MIN = 1e-4f
        const val D_MAX = 30e-4f
        const val D_STEP = 1e-4f

        const val H_MIN = 0.01f
        const val H_MAX = 0.30f
        const val H_STEP = 0.01f

        val DEFAULT = ClothPhysicsConstants()
    }
}

/**
 * `clothP()` 유도 물리량 (HTML `clothP()` 1:1 대응).
 */
@Immutable
data class ClothPhysicsDerived(
    /** 곡률 계수 c = ρ * g / T (1/m) */
    val c: Float,
    /** 굽힘 경계층 길이 l_b = √(D / T) (m) */
    val lb: Float,
    /** 목표 융기 폭 l_g(HMAX) = √(2 * HMAX / c) (m) */
    val lgTarget: Float,
    /** 최대 융기 폭 l_gMax (m) */
    val lgMax: Float,
)

/**
 * ClothLift 품질 프리셋 (HTML `QUALITY` 1:1 대응).
 */
enum class ClothQualityPreset(
    val key: String,
    val labelKo: String,
    val h0: Float,
    val rs: Float,
    val shadowSteps: Int,
    val sdfResolutionScale: Float,
) {
    HIGH(
        key = "hi",
        labelKo = "높음",
        h0 = 0.10f,
        rs = 2.0f,
        shadowSteps = 12,
        sdfResolutionScale = 1.0f,
    ),
    MEDIUM(
        key = "mid",
        labelKo = "보통",
        h0 = 0.13f,
        rs = 1.5f,
        shadowSteps = 8,
        sdfResolutionScale = 0.85f,
    ),
    LOW(
        key = "lo",
        labelKo = "낮음",
        h0 = 0.17f,
        rs = 1.0f,
        shadowSteps = 6,
        sdfResolutionScale = 0.70f,
    );

    companion object {
        fun fromKey(key: String?): ClothQualityPreset =
            entries.firstOrNull { it.key == key } ?: HIGH
    }
}

/**
 * `configRange()` 동적 윈도우 및 격자 범위 (HTML `configRange()` 1:1 대응).
 */
@Immutable
data class ClothRangeConfig(
    val r: Float,
    val cell: Float,
    val winW: Float,
    val winH: Float,
    val tw: Int,
    val th: Int,
)

/**
 * `smx()` smooth-max 높이 + 해석적 그래디언트 결합 결과.
 */
@Immutable
data class ClothSmxResult(
    val h: Float,
    val gx: Float,
    val gy: Float,
)

/**
 * 개발자 옵션 진단 패널에 노출되는 실시간 성능/캐시 스냅샷 (HTML `updatePerf()` 대응).
 */
@Immutable
data class ClothPerfSnapshot(
    val activeBodies: Int = 0,
    val totalNodes: Int = 0,
    val bakedLayerCount: Int = 0,
    val bakingInFlight: Int = 0,
    val estimatedFps: Float = 60f,
    val lastFrameMs: Float = 0f,
)

/**
 * HTML ClothLift 물리 수학 함수 1:1 구현.
 */
object ClothLiftPhysicsMath {
    /** HTML 상수 */
    const val R_MAX = 1.2f
    const val KMAX = 6
    const val BOX_W = 4.0f
    const val BOX_H = 2.5f
    const val GROW = 1.06f

    /** HTML 리프트 전환 시간 (ms) */
    const val LIFT_RISE_MS = 1600f
    const val LIFT_DROP_MS = 1200f

    /**
     * 일반 Android UI 카드용 1d(=1m) -> dp 매핑 상수.
     * 카드 크기와 무관하게 일정한 물리 스케일을 유지하므로 h = 0.12m일 때
     * 기본 물성(T=1, ρ=0.89, g=9.8)에서 l_g ≈ 0.1659m -> 약 24.9dp 융기 폭을 생성한다.
     */
    const val UI_UNIT_DP = 150f

    /** HTML `lgOf(h, c) = √(2h / c)` */
    fun lgOf(h: Float, c: Float): Float {
        if (h <= 0f || c <= 0f) return 0f
        return sqrt(2f * h / c)
    }

    /** HTML `clothP()` */
    fun clothP(cl: ClothPhysicsConstants): ClothPhysicsDerived {
        val safeT = cl.tensionT.coerceAtLeast(1e-4f)
        val c = (cl.densityRho * cl.gravityG / safeT).coerceAtLeast(1e-4f)
        val lb = sqrt((cl.bendingD / safeT).coerceAtLeast(0f))
        val lg = lgOf(cl.heightMax, c)
        return ClothPhysicsDerived(
            c = c,
            lb = lb,
            lgTarget = lg,
            lgMax = lg,
        )
    }

    /** HTML `hOf(b) = CL.HMAX * b.H` (물체 폭/스케일과 독립) */
    fun hOf(liftFraction: Float, cl: ClothPhysicsConstants): Float =
        cl.heightMax * liftFraction.coerceAtLeast(0f)

    /** HTML `deltaOf(l, P) = min(P.lb, l)` */
    fun deltaOf(l: Float, derived: ClothPhysicsDerived): Float =
        min(derived.lb, l)

    /**
     * HTML C2 유효 거리 `effd(d, dl)`.
     * d ∈ [0, dl] 구간에서 5차 다항식 t³(6 - 8t + 3t²)으로 부드럽게 전환되어
     * 경계(d=0)에서 1차·2차 도함수가 모두 0이 된다.
     */
    fun effd(d: Float, dl: Float): Float {
        if (d <= 0f) return 0f
        if (dl < 1e-5f || d >= dl) return d
        val t = d / dl
        return dl * t * t * t * (6f - 8f * t + 3f * t * t)
    }

    /**
     * HTML C2 유효 거리 도함수 `deffp(d, dl) = d(effd)/dd`.
     * t²(18 - 32t + 15t²)
     */
    fun deffp(d: Float, dl: Float): Float {
        if (d <= 0f) return 0f
        if (dl < 1e-5f || d >= dl) return 1f
        val t = d / dl
        return t * t * (18f - 32f * t + 15f * t * t)
    }

    /**
     * HTML 단일 물체 천 높이 프로파일 `prof(d, h, P)`.
     * w(d) = h * (1 - effd(d, δ) / l_g)²
     */
    fun prof(d: Float, h: Float, derived: ClothPhysicsDerived): Float {
        if (h < 1e-4f) return 0f
        val l = lgOf(h, derived.c)
        if (l < 1e-4f) return 0f
        val de = effd(d, deltaOf(l, derived))
        val u = (1f - de / l).coerceIn(0f, 1f)
        return h * u * u
    }

    /**
     * HTML 스칼라 smooth-max `smaxv(a, b)`.
     */
    fun smaxv(a: Float, b: Float): Float {
        val mx = max(a, b)
        val m1 = max(mx, 1e-3f)
        val k = 0.06f * m1
        val t = max(k - abs(a - b), 0f) / k
        return mx + t * t * k * 0.25f
    }

    /**
     * HTML 높이+그래디언트 smooth-max `smx(a, ga, b, gb)`.
     */
    fun smx(
        a: Float,
        gax: Float,
        gay: Float,
        b: Float,
        gbx: Float,
        gby: Float,
    ): ClothSmxResult {
        val mx = max(a, b)
        val m1 = max(mx, 1e-3f)
        val kv = 0.06f * m1
        val tv = max(kv - abs(a - b), 0f) / kv
        val hv = mx + tv * tv * kv * 0.25f

        val kg = 0.25f * m1
        val tg = max(kg - abs(a - b), 0f) / kg
        val gx: Float
        val gy: Float
        if (a > b) {
            gx = (1f - 0.5f * tg) * gax + 0.5f * tg * gbx
            gy = (1f - 0.5f * tg) * gay + 0.5f * tg * gby
        } else {
            gx = (1f - 0.5f * tg) * gbx + 0.5f * tg * gax
            gy = (1f - 0.5f * tg) * gby + 0.5f * tg * gay
        }
        return ClothSmxResult(hv, gx, gy)
    }

    /** HTML 5차 스무스스텝 `smoother(p) = p³(p(6p - 15) + 10)` */
    fun smoother(p: Float): Float {
        val x = p.coerceIn(0f, 1f)
        return x * x * x * (x * (6f * x - 15f) + 10f)
    }

    /** HTML 3차 스무스스텝 `smooth(x) = x²(3 - 2x)` */
    fun smooth(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** HTML 리프트 전환 시간 계산: 상승 1600ms, 하강 1200ms 비례 */
    fun liftDurationMs(currentH: Float, targetH: Float): Float {
        val base = if (targetH > currentH) LIFT_RISE_MS else LIFT_DROP_MS
        return max(base * abs(targetH - currentH), 1f)
    }

    /** HTML 라벨 페이드인 불투명도: h/HMAX 0.55..1.0 구간 smoothstep */
    fun labelOpacityForLift(liftFraction: Float): Float {
        val q = ((liftFraction - 0.55f) / 0.45f).coerceIn(0f, 1f)
        return smooth(q)
    }

    /** HTML `configRange()` */
    fun configRange(derived: ClothPhysicsDerived): ClothRangeConfig {
        val r = min(derived.lgMax, R_MAX) + 0.06f + 0.17f
        val cell = (r / 20f).coerceIn(1f / 45f, 1f / 20f)
        val winW = 2.6f + 2f * r
        val winH = 1.9f + 2f * r
        return ClothRangeConfig(
            r = r,
            cell = cell,
            winW = winW,
            winH = winH,
            tw = ceil(winW / cell).toInt(),
            th = ceil(winH / cell).toInt(),
        )
    }
}

/**
 * 앱 전역 ClothLift 물성·품질 설정 저장소 (반응형 Compose 상태 + SharedPreferences 영속화).
 * 개발자 옵션에서 변경한 값(h, T, ρ, g, D, 품질 프리셋)이 모든 ClothLiftSurface,
 * CsatClockStage 및 ClothLiftMultiScene에 실시간 반영된다.
 */
object ClothLiftPhysicsStore {
    private const val PREFS_NAME = "cloth_lift_physics_prefs"
    private const val KEY_T = "cl_tension_t"
    private const val KEY_RHO = "cl_density_rho"
    private const val KEY_G = "cl_gravity_g"
    private const val KEY_D = "cl_bending_d"
    private const val KEY_HMAX = "cl_height_max"
    private const val KEY_QUALITY = "cl_quality_key"
    private const val KEY_DEFAULTS_VERSION = "cl_defaults_version"
    private const val CURRENT_DEFAULTS_VERSION = 3

    @Volatile
    private var initialized = false
    private var prefs: SharedPreferences? = null

    var constants by mutableStateOf(ClothPhysicsConstants.DEFAULT)
        private set

    var quality by mutableStateOf(ClothQualityPreset.HIGH)
        private set

    var physicsVersion by mutableIntStateOf(0)
        private set

    var perfSnapshot by mutableStateOf(ClothPerfSnapshot())
        private set

    val derived: ClothPhysicsDerived
        get() = ClothLiftPhysicsMath.clothP(constants)

    val rangeConfig: ClothRangeConfig
        get() = ClothLiftPhysicsMath.configRange(derived)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val savedVer = sp.getInt(KEY_DEFAULTS_VERSION, 1)
            var loadedH = sp.getFloat(KEY_HMAX, ClothPhysicsConstants.DEFAULT.heightMax)
            if (savedVer < CURRENT_DEFAULTS_VERSION) {
                if (abs(loadedH - 0.12f) < 1e-4f || abs(loadedH - 0.06f) < 1e-4f) {
                    loadedH = ClothPhysicsConstants.DEFAULT.heightMax
                }
                sp.edit()
                    .putFloat(KEY_HMAX, loadedH)
                    .putInt(KEY_DEFAULTS_VERSION, CURRENT_DEFAULTS_VERSION)
                    .apply()
            }
            constants = ClothPhysicsConstants(
                tensionT = sp.getFloat(KEY_T, ClothPhysicsConstants.DEFAULT.tensionT),
                densityRho = sp.getFloat(KEY_RHO, ClothPhysicsConstants.DEFAULT.densityRho),
                gravityG = sp.getFloat(KEY_G, ClothPhysicsConstants.DEFAULT.gravityG),
                bendingD = sp.getFloat(KEY_D, ClothPhysicsConstants.DEFAULT.bendingD),
                heightMax = loadedH,
            ).clamped()
            quality = ClothQualityPreset.fromKey(sp.getString(KEY_QUALITY, ClothQualityPreset.HIGH.key))
            initialized = true
        }
    }

    fun updateConstants(newConstants: ClothPhysicsConstants) {
        val clamped = newConstants.clamped()
        if (clamped == constants) return
        constants = clamped
        physicsVersion += 1
        prefs?.edit()
            ?.putFloat(KEY_T, clamped.tensionT)
            ?.putFloat(KEY_RHO, clamped.densityRho)
            ?.putFloat(KEY_G, clamped.gravityG)
            ?.putFloat(KEY_D, clamped.bendingD)
            ?.putFloat(KEY_HMAX, clamped.heightMax)
            ?.apply()
    }

    fun updateQuality(newQuality: ClothQualityPreset) {
        if (newQuality == quality) return
        quality = newQuality
        physicsVersion += 1
        prefs?.edit()
            ?.putString(KEY_QUALITY, newQuality.key)
            ?.apply()
    }

    fun resetDefaults() {
        val changed = constants != ClothPhysicsConstants.DEFAULT || quality != ClothQualityPreset.HIGH
        constants = ClothPhysicsConstants.DEFAULT
        quality = ClothQualityPreset.HIGH
        if (changed) {
            physicsVersion += 1
        }
        prefs?.edit()
            ?.putFloat(KEY_T, constants.tensionT)
            ?.putFloat(KEY_RHO, constants.densityRho)
            ?.putFloat(KEY_G, constants.gravityG)
            ?.putFloat(KEY_D, constants.bendingD)
            ?.putFloat(KEY_HMAX, constants.heightMax)
            ?.putString(KEY_QUALITY, quality.key)
            ?.apply()
    }

    fun updatePerfSnapshot(snapshot: ClothPerfSnapshot) {
        perfSnapshot = snapshot
    }

    /** 캐시 키 무효화용 물성+품질 해시 */
    fun physicsHash(): Int {
        var h = constants.tensionT.toBits()
        h = 31 * h + constants.densityRho.toBits()
        h = 31 * h + constants.gravityG.toBits()
        h = 31 * h + constants.bendingD.toBits()
        h = 31 * h + constants.heightMax.toBits()
        h = 31 * h + quality.ordinal
        return h
    }
}
