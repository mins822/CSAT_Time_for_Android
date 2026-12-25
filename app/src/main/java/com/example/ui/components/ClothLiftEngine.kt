package com.example.ui.components

import android.content.Context
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.example.alarm.PlaybackLogger
import com.example.ui.graphics.VulkanRenderCapabilities
import com.example.ui.graphics.VulkanRenderEngine
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ScrollPerfTrace
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * =========================================================================================
 * ClothLift — Zero-Composition Modifier.Node + Vulkan VkImage 캐싱 + 오브젝트 결합형 SDF 엔진
 * =========================================================================================
 *
 * - 단일 범용 SPIR-V AGSL 셰이더(CLOTH_LIFT_VULKAN_SHADER_SOURCE) 및 Zero-Composition Modifier.Node로
 *   원판, 둥근 사각형, 알약, 꽃 등 도형의 종류·모양에 무관하게 동일한 천 들림 효과를 적용합니다.
 * - Zero-Composition 파이프라인:
 *   Modifier.composed / SideEffect / LaunchedEffect / SnapshotState를 완전히 제거하고
 *   ModifierNodeElement<ClothLiftElementNode>(DrawModifierNode)로 직접 렌더링하여
 *   120fps 스크롤 시 컴포지션 단계 부하를 0으로 절감합니다.
 * - 픽셀 정렬 Vulkan VkImage 레이어 캐싱:
 *   정수 픽셀 격자(floor(drawLeft), floor(drawTop))와 카드 중심(cx, cy)·크기(cardW, cardH)를
 *   엄격히 대조하여 스크롤·리사이즈·아이템 재사용 중에도 0.00px 오차로 내부 요소와 동기화합니다.
 */

private const val MAX_GPU_CACHE_DIM_PX = 2048

/**
 * 도형의 종류 및 모양을 SDF 파라미터로 추상화하는 범용 도형 디스크립터 (HTML `SHAPES` 11종 1:1 대응).
 */
@Immutable
sealed interface ClothLiftShape {
    val shaderType: Float

    /** 원판 (HTML `circle`, type = 0) */
    data object Circle : ClothLiftShape {
        override val shaderType: Float = 0f
    }

    /** Material 3 Shape Scale 호환 둥근 사각형 (HTML `rrect`, type = 1) */
    data class RoundedRect(val cornerRadius: Dp) : ClothLiftShape {
        override val shaderType: Float = 1f
    }

    /** 스퀘어클 |x|^5 + |y|^5 = 1 (HTML `squircle`, type = 2) */
    data object Squircle : ClothLiftShape {
        override val shaderType: Float = 2f
    }

    /** 알약 / 캡슐 (HTML `capsule`, type = 3, 모서리 반경을 min(hw, hh)로 자동 클램프) */
    data object Pill : ClothLiftShape {
        override val shaderType: Float = 3f
    }

    /** HTML `capsule` 별칭 */
    data object Capsule : ClothLiftShape {
        override val shaderType: Float = 3f
    }

    /** 타원 (HTML `ellipse`, type = 4) */
    data object Ellipse : ClothLiftShape {
        override val shaderType: Float = 4f
    }

    /** 직사각형 PQRS (HTML `rect`, type = 5) */
    data object Rect : ClothLiftShape {
        override val shaderType: Float = 5f
    }

    /** 모서리 깎기 사각형 (HTML `cut`, type = 6) */
    data class CutCorner(val chamfer: Dp) : ClothLiftShape {
        override val shaderType: Float = 6f
    }

    /** 마름모 (HTML `diamond`, type = 7) */
    data object Diamond : ClothLiftShape {
        override val shaderType: Float = 7f
    }

    /** 육각형 (HTML `hex`, type = 8) */
    data object Hexagon : ClothLiftShape {
        override val shaderType: Float = 8f
    }

    /** 쿠키 9 (HTML `cookie`, type = 9) */
    data object Cookie9 : ClothLiftShape {
        override val shaderType: Float = 9f
    }

    /** 꽃잎 도형 (HTML `flower`, type = 10, petals = 꽃잎 수) */
    data class Flower(val petals: Int = 8) : ClothLiftShape {
        override val shaderType: Float = 10f
    }

    /**
     * Kotlin 측 SDF 미러 함수 (히트 테스트 / 기하 판정용, AGSL `clothEvalShapeSdf`와 1:1 동일).
     */
    fun signedDistancePx(
        qx: Float,
        qy: Float,
        halfW: Float,
        halfH: Float,
        paramPx: Float
    ): Float = when (this) {
        Circle -> hypot(qx, qy) - halfW
        is RoundedRect, Pill, Capsule -> {
            val rr = if (this is Pill || this is Capsule) min(halfW, halfH) else min(paramPx, min(halfW, halfH))
            val ax = abs(qx) - halfW + rr
            val ay = abs(qy) - halfH + rr
            hypot(max(ax, 0f), max(ay, 0f)) + min(max(ax, ay), 0f) - rr
        }
        Squircle -> {
            val sx = max(halfW, 1e-4f)
            val sy = max(halfH, 1e-4f)
            val ux = abs(qx) / sx
            val uy = abs(qy) / sy
            val ux4 = ux * ux * ux * ux
            val uy4 = uy * uy * uy * uy
            val f = ux4 * ux + uy4 * uy
            if (f < 1e-8f) -min(sx, sy) else {
                val r = Math.pow(f.toDouble(), 0.2).toFloat()
                val fm08 = Math.pow(f.toDouble(), -0.8).toFloat()
                val gx = fm08 * ux4 / sx
                val gy = fm08 * uy4 / sy
                (r - 1f) / max(hypot(gx, gy), 1e-5f)
            }
        }
        Ellipse -> {
            val sx = max(halfW, 1e-4f)
            val sy = max(halfH, 1e-4f)
            val k0 = hypot(qx / sx, qy / sy)
            val k1 = hypot(qx / (sx * sx), qy / (sy * sy))
            k0 * (k0 - 1f) / max(k1, 1e-5f)
        }
        Rect -> {
            val ax = abs(qx) - halfW
            val ay = abs(qy) - halfH
            hypot(max(ax, 0f), max(ay, 0f)) + min(max(ax, ay), 0f)
        }
        is CutCorner -> {
            val cc = paramPx.coerceIn(0f, min(halfW, halfH))
            val ax = abs(qx) - halfW
            val ay = abs(qy) - halfH
            val dBox = hypot(max(ax, 0f), max(ay, 0f)) + min(max(ax, ay), 0f)
            if (cc <= 1e-3f) dBox else {
                val dChamfer = (abs(qx) + abs(qy) - (halfW + halfH - cc)) * 0.70710678f
                max(dBox, dChamfer)
            }
        }
        Diamond -> {
            val ax = abs(qx)
            val ay = abs(qy)
            val ex = -halfW
            val ey = halfH
            val h = (((halfW - 2f * ax) * ex + (halfH - 2f * ay) * ey) / max(ex * ex + ey * ey, 1e-5f)).coerceIn(-1f, 1f)
            val wx = ax - 0.5f * halfW * (1f - h)
            val wy = ay - 0.5f * halfH * (1f + h)
            val s = ax * halfH + ay * halfW - halfW * halfH
            hypot(wx, wy) * if (s < 0f) -1f else 1f
        }
        Hexagon -> {
            val ax = abs(qx)
            val ay = abs(qy)
            val dTop = ay - halfH
            val nLen = hypot(halfH, 0.5f * halfW).coerceAtLeast(1e-5f)
            val nx = halfH / nLen
            val ny = (0.5f * halfW) / nLen
            val dSlope = (ax - halfW) * nx + ay * ny
            val dOut = max(dTop, dSlope)
            if (dOut <= 0f) dOut else {
                val v0x = 0.5f * halfW
                val v0y = halfH
                val ex = halfW - v0x
                val ey = -v0y
                val t = (((ax - v0x) * ex + (ay - v0y) * ey) / max(ex * ex + ey * ey, 1e-5f)).coerceIn(0f, 1f)
                val dEdge = hypot(ax - (v0x + ex * t), ay - (v0y + ey * t))
                val dFlat = if (ax <= v0x) abs(ay - halfH) else hypot(ax - v0x, ay - v0y)
                min(dEdge, dFlat)
            }
        }
        Cookie9 -> {
            val th = atan2(qy, qx)
            (hypot(qx, qy) - halfW * (1f + (0.07f / 0.58f) * cos(9f * th))) * 0.85f
        }
        is Flower -> {
            val flowerHw = halfW * 0.9f
            val amp = if (abs(paramPx - 5f) < 0.5f) (0.22f / 0.50f) else 0.11f
            (hypot(qx, qy) - flowerHw * (1f + amp * cos(paramPx * atan2(qy, qx)))) * 0.78f
        }
    }
}

/**
 * PHASE 3(GPU 사전 준비)에서 실제 카드 크기에 맞춰 대표 음영 레이어를 선제 베이크하기 위한 명세.
 */
@Immutable
data class ClothPrewarmSpec(
    val widthPx: Float,
    val heightPx: Float,
    val shape: ClothLiftShape,
    val lift: Float,
    val label: String = ""
)

/**
 * ClothLiftSurface가 하위 모든 clothLiftElement에 전파하는 테마/앰비언트/스크롤/물성 환경 설정.
 * isScrollingProvider 람다로 스크롤 상태를 조회하므로 스크롤 시작/종료 시 하위 트리가 리컴포지션되지 않습니다.
 */
@Immutable
data class ClothLiftSurfaceConfig(
    val ambientEnabled: Boolean = true,
    val isDarkTheme: Boolean = false,
    val isScrollingProvider: () -> Boolean = { false },
    val physics: ClothPhysicsConstants = ClothPhysicsConstants.DEFAULT,
    val quality: ClothQualityPreset = ClothQualityPreset.HIGH,
    val physicsHash: Int = 0
)

val LocalClothLiftConfig = compositionLocalOf<ClothLiftSurfaceConfig?> { null }

/**
 * 3열 그리드 등의 ±1px 정수 나눗셈 편차와 사전 워밍업 크기를 동일 캐시 버킷에 정렬하기 위한 2px 내림 양자화.
 * 올림 양자화로 베이크 영역이 실제 카드 외곽보다 커져 미세한 흰 틈이 생기는 현상을 방지합니다.
 */
private fun quantizeCardDimPx(px: Float): Float = (floor(px * 0.5f).toInt() * 2).toFloat().coerceAtLeast(2f)

private class ClothBakeSpec(
    val key: ClothBakeKey,
    val layerW: Int,
    val layerH: Int,
    val drawOriginX: Float,
    val drawOriginY: Float,
    val cxLayer: Float,
    val cyLayer: Float,
    val hw: Float,
    val hh: Float,
    val shapeType: Float,
    val shapeParam: Float,
    val effectiveH: Float,
    val hMeters: Float,
    val pxs: Float,
    val cMeters: Float,
    val lbMeters: Float,
    val lMeters: Float,
    val dlMeters: Float,
    val reachPx: Float,
    val effectiveRef: Float,
    val uSh: Float,
    val isDarkTheme: Boolean,
    val ambientEnabled: Boolean,
    val densityPx: Float,
    val shadowSteps: Int
)

private fun computeClothBakeSpec(
    actualCardW: Float,
    actualCardH: Float,
    sc: Float,
    shape: ClothLiftShape,
    liftH: Float,
    isDarkTheme: Boolean,
    ambientEnabled: Boolean,
    densityPx: Float,
    shadowSteps: Int,
    physics: ClothPhysicsConstants = ClothLiftPhysicsStore.constants,
    physicsHash: Int = ClothLiftPhysicsStore.physicsHash()
): ClothBakeSpec? {
    // HTML 물리: 물체 높이 h = CL.HMAX * H (드래그 스케일/카드 크기와 독립)
    val effectiveH = liftH.coerceIn(0f, 1.55f)
    if (effectiveH <= 0.001f) return null

    val derived = ClothLiftPhysicsMath.clothP(physics)
    val hMeters = ClothLiftPhysicsMath.hOf(effectiveH, physics)
    val lMeters = ClothLiftPhysicsMath.lgOf(hMeters, derived.c)
    if (hMeters <= 1e-4f || lMeters <= 1e-4f) return null
    // UI 카드 외곽 에이프런은 카드 경계(d=0) 바로 바깥에서부터 곧바로 기울기·그림자가 이어져야
    // 틴트 서브타일 외곽에 굽힘 평탄 구간(δ)으로 인한 흰색 테두리 띠가 생기지 않는다.
    val dlMeters = 0f
    val edgeLbMeters = 0f

    val quantW = quantizeCardDimPx(actualCardW)
    val quantH = quantizeCardDimPx(actualCardH)
    val pxs = ClothLiftPhysicsMath.UI_UNIT_DP * densityPx

    val hw = quantW * 0.5f * sc * if (shape is ClothLiftShape.Flower) 0.9f else 1f
    val hh = quantH * 0.5f * sc

    val shapeParam = when (shape) {
        ClothLiftShape.Circle,
        ClothLiftShape.Squircle,
        ClothLiftShape.Ellipse,
        ClothLiftShape.Rect,
        ClothLiftShape.Diamond,
        ClothLiftShape.Hexagon,
        ClothLiftShape.Cookie9 -> 0f
        is ClothLiftShape.RoundedRect -> min(shape.cornerRadius.value * densityPx * sc, min(hw, hh))
        ClothLiftShape.Pill, ClothLiftShape.Capsule -> min(hw, hh)
        is ClothLiftShape.CutCorner -> min(shape.chamfer.value * densityPx * sc, min(hw, hh))
        is ClothLiftShape.Flower -> shape.petals.toFloat()
    }

    // HTML uSh = 0.016 * 0.625 * pxs, 융기 반경 = min(l_g, R_MAX) * pxs
    val uSh = 0.016f * 0.625f * pxs
    val clampedLMeters = min(lMeters, ClothLiftPhysicsMath.R_MAX)
    val reach = clampedLMeters * pxs + 5f * densityPx
    val shPad = 16.0f * uSh * 0.85f + 4f * densityPx
    val effectiveRef = (clampedLMeters * pxs).coerceAtLeast(18f * densityPx)

    val qCx = quantW * 0.5f
    val qCy = quantH * 0.5f
    val qOriginX = floor(qCx - hw - reach)
    val qOriginY = floor(qCy - hh - reach)
    val layerW = ceil((qCx + hw + reach + shPad) - qOriginX).toInt()
    val layerH = ceil((qCy + hh + reach + shPad) - qOriginY).toInt()
    val cxLayer = qCx - qOriginX
    val cyLayer = qCy - qOriginY

    // 베이크 중심(cxLayer, cyLayer)을 실제 카드 중심(actualCardW/2, actualCardH/2)에 0.0px 오차로 대칭 정렬
    val drawOriginX = actualCardW * 0.5f - cxLayer
    val drawOriginY = actualCardH * 0.5f - cyLayer

    val key = ClothBakeKey(
        layerW = layerW,
        layerH = layerH,
        cardWq = quantW.toInt(),
        cardHq = quantH.toInt(),
        originX = qOriginX.toInt(),
        originY = qOriginY.toInt(),
        liftQ = (effectiveH * 1000f).roundToInt(),
        scaleQ = (sc * 1000f).roundToInt(),
        shapeType = shape.shaderType.toInt(),
        shapeParamQ = (shapeParam * 10f).roundToInt(),
        isDark = isDarkTheme,
        ambient = ambientEnabled,
        steps = shadowSteps,
        densityQ = (densityPx * 100f).roundToInt(),
        physicsHash = physicsHash
    )

    return ClothBakeSpec(
        key = key,
        layerW = layerW,
        layerH = layerH,
        drawOriginX = drawOriginX,
        drawOriginY = drawOriginY,
        cxLayer = cxLayer,
        cyLayer = cyLayer,
        hw = hw,
        hh = hh,
        shapeType = shape.shaderType,
        shapeParam = shapeParam,
        effectiveH = effectiveH,
        hMeters = hMeters,
        pxs = pxs,
        cMeters = derived.c,
        lbMeters = edgeLbMeters,
        lMeters = clampedLMeters,
        dlMeters = dlMeters,
        reachPx = reach,
        effectiveRef = effectiveRef,
        uSh = uSh,
        isDarkTheme = isDarkTheme,
        ambientEnabled = ambientEnabled,
        densityPx = densityPx,
        shadowSteps = shadowSteps
    )
}

/**
 * 상·하 절반 분할 + 중앙 직선부 3-Slice 확장 카드용 표준 기준 높이(refCardH)를 계산합니다.
 * 실제 카드 높이(actualCardH)와 완전히 독립적이므로 접힘/펼침 애니메이션 전 프레임에서
 * 단 1개의 GPU 레이어만 베이크·재사용하며, 모서리 곡률과 그림자 깊이가 100% 불변으로 유지됩니다.
 */
private fun computeVerticalSplitRefHeightPx(
    actualCardW: Float,
    sc: Float,
    shape: ClothLiftShape.RoundedRect,
    densityPx: Float,
    physics: ClothPhysicsConstants = ClothLiftPhysicsStore.constants
): Float {
    val quantW = quantizeCardDimPx(actualCardW)
    val pxs = ClothLiftPhysicsMath.UI_UNIT_DP * densityPx
    val derived = ClothLiftPhysicsMath.clothP(physics)
    val hw = quantW * 0.5f * sc
    val rPx = min(shape.cornerRadius.value * densityPx * sc, hw)
    val uSh = 0.016f * 0.625f * pxs
    val reach = min(derived.lgMax, ClothLiftPhysicsMath.R_MAX) * pxs + 5f * densityPx
    val shPad = 16.0f * uSh * 0.85f + 4f * densityPx
    val minHalfForSteadyEdge = ceil(rPx + reach + shPad + 8f)
    val minHalfForRef = ceil(min(derived.lgMax, ClothLiftPhysicsMath.R_MAX) * pxs + 12f * densityPx)
    val halfH = max(minHalfForSteadyEdge, minHalfForRef)
    return quantizeCardDimPx(halfH * 2f)
}

/**
 * 표준 기준 높이로 1회 베이크된 단일 ClothLift GPU 레이어를 상단 절반 / 중앙 1px 직선부 / 하단 절반으로
 * 분할 합성합니다. 닫힌 상태(actualCardH <= refCardH)에서는 정중앙 분할로, 펼쳐진 상태에서는
 * 중앙 1px 수직 스트레치로 이음매 없이 확장됩니다.
 */
private fun DrawScope.drawVerticallySplitLayer(
    layer: GraphicsLayer,
    spec: ClothBakeSpec,
    actualCardH: Float,
    sc: Float
) {
    val scaledTop = actualCardH * 0.5f * (1f - sc)
    val scaledBottom = actualCardH * 0.5f * (1f + sc)
    val scaledMid = actualCardH * 0.5f

    val bakedTop = spec.cyLayer - spec.hh
    val bakedMid = spec.cyLayer
    val bakedBottom = spec.cyLayer + spec.hh

    val topOriginY = scaledTop - bakedTop
    val bottomOriginY = scaledBottom - bakedBottom
    val topCapEndY = scaledTop + spec.hh
    val bottomCapStartY = scaledBottom - spec.hh

    val layerLeft = spec.drawOriginX - 2f
    val layerRight = spec.drawOriginX + spec.layerW.toFloat() + 2f
    val outerTop = topOriginY - 2f
    val outerBottom = bottomOriginY + spec.layerH.toFloat() + 2f

    if (topCapEndY >= bottomCapStartY) {
        // 닫힌/컴팩트 상태: 상단 절반과 하단 절반을 카드 정중앙에서 정밀 분할
        clipRect(
            left = layerLeft,
            top = outerTop,
            right = layerRight,
            bottom = scaledMid
        ) {
            translate(left = spec.drawOriginX, top = topOriginY) {
                drawLayer(layer)
            }
        }
        clipRect(
            left = layerLeft,
            top = scaledMid,
            right = layerRight,
            bottom = outerBottom
        ) {
            translate(left = spec.drawOriginX, top = bottomOriginY) {
                drawLayer(layer)
            }
        }
    } else {
        // 펼쳐진/확장 중 상태: 상단 캡 + 1px 중앙 직선부 수직 스트레치 + 하단 캡 (3-Slice GPU 합성)
        clipRect(
            left = layerLeft,
            top = outerTop,
            right = layerRight,
            bottom = topCapEndY
        ) {
            translate(left = spec.drawOriginX, top = topOriginY) {
                drawLayer(layer)
            }
        }

        val gap = bottomCapStartY - topCapEndY
        if (gap > 0.25f) {
            val midScreenY = (topCapEndY + bottomCapStartY) * 0.5f
            val sy = gap + 1f
            clipRect(
                left = layerLeft,
                top = topCapEndY,
                right = layerRight,
                bottom = bottomCapStartY
            ) {
                withTransform({
                    translate(
                        left = spec.drawOriginX,
                        top = midScreenY - bakedMid * sy
                    )
                    scale(scaleX = 1f, scaleY = sy, pivot = Offset.Zero)
                }) {
                    drawLayer(layer)
                }
            }
        }

        clipRect(
            left = layerLeft,
            top = bottomCapStartY,
            right = layerRight,
            bottom = outerBottom
        ) {
            translate(left = spec.drawOriginX, top = bottomOriginY) {
                drawLayer(layer)
            }
        }
    }
}

private fun recordClothBakeLayer(
    layer: GraphicsLayer,
    spec: ClothBakeSpec,
    density: Density,
    layoutDirection: LayoutDirection,
    shaderHolder: ClothLiftElementAgslHolder?
) {
    layer.record(
        density = density,
        layoutDirection = layoutDirection,
        size = IntSize(spec.layerW, spec.layerH)
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            shaderHolder.draw(
                drawScope = this,
                left = 0f,
                top = 0f,
                right = spec.layerW.toFloat(),
                bottom = spec.layerH.toFloat(),
                cx = spec.cxLayer,
                cy = spec.cyLayer,
                hw = spec.hw,
                hh = spec.hh,
                shapeType = spec.shapeType,
                shapeParam = spec.shapeParam,
                hMeters = spec.hMeters,
                pxs = spec.pxs,
                cMeters = spec.cMeters,
                lbMeters = spec.lbMeters,
                lMeters = spec.lMeters,
                dlMeters = spec.dlMeters,
                liftRaw = spec.effectiveH,
                uB = if (spec.isDarkTheme) 0f else 1f,
                ambientEnabled = spec.ambientEnabled,
                densityPx = spec.densityPx,
                uSh = spec.uSh,
                shadowSteps = spec.shadowSteps
            )
        } else {
            drawClothLiftElementFallback(
                cx = spec.cxLayer,
                cy = spec.cyLayer,
                hw = spec.hw,
                hh = spec.hh,
                type = spec.shapeType,
                param = spec.shapeParam,
                H = spec.effectiveH,
                ref = spec.effectiveRef,
                uB = if (spec.isDarkTheme) 0f else 1f,
                ambientEnabled = spec.ambientEnabled
            )
        }
    }
}

/**
 * 개별 도형 요소의 HTML ClothLift 물리 상태 (순수 원시 필드만 사용 -> 스냅샷/리컴포지션 0건):
 * - liftH: 코사인 보간 들림 높이 (0.5 - 0.5 * cos(pi * p))
 * - scaleSc: 드래그 확장 스프링 적분기 (K = 260, Z = 0.5)
 */
private class ClothLiftElementAnimState(initialLift: Float) {
    var liftH: Float = initialLift
    var liftFrom: Float = initialLift
    var liftTarget: Float = initialLift
    var liftStartMs: Long = 0L
    var liftDurationMs: Float = 1f

    var scaleSc: Float = 1f
    var scaleTarget: Float = 1f
    var scaleVel: Float = 0f

    var lightMix: Float = -1f
    var lightFrom: Float = 0f
    var lightTarget: Float = 0f
    var lightStartMs: Long = 0L
    var lightDurationMs: Float = com.example.ui.theme.ClothMotion.THEME_MS.toFloat()

    fun syncLightTarget(isLight: Boolean, nowMs: Long): Boolean {
        val next = if (isLight) 1f else 0f
        if (lightMix < 0f) {
            lightMix = next
            lightFrom = next
            lightTarget = next
            return false
        }
        if (abs(next - lightTarget) >= 0.002f) {
            lightFrom = lightMix
            lightTarget = next
            lightStartMs = nowMs
            lightDurationMs = max(com.example.ui.theme.ClothMotion.THEME_MS.toFloat() * abs(next - lightMix), 120f)
            return true
        }
        return false
    }

    fun snapTo(lift: Float, expanded: Boolean) {
        val clamped = lift.coerceIn(0f, 1.35f)
        liftH = clamped
        liftFrom = clamped
        liftTarget = clamped
        liftStartMs = 0L
        liftDurationMs = 1f
        val sc = if (expanded) com.example.ui.theme.ClothMotion.DRAG_SCALE else 1.0f
        scaleSc = sc
        scaleTarget = sc
        scaleVel = 0f
        lightMix = -1f
    }

    fun snapLiftOnly(lift: Float): Boolean {
        val clamped = lift.coerceIn(0f, 1.35f)
        val changed = abs(clamped - liftH) >= 0.0005f || abs(clamped - liftTarget) >= 0.0005f
        liftH = clamped
        liftFrom = clamped
        liftTarget = clamped
        liftStartMs = 0L
        liftDurationMs = 1f
        return changed
    }

    fun updateTargets(targetLift: Float, expanded: Boolean, nowMs: Long): Boolean {
        val clampedLift = targetLift.coerceIn(0f, 1.35f)
        var changed = false

        if (abs(clampedLift - liftTarget) >= 0.002f) {
            liftFrom = liftH
            liftTarget = clampedLift
            liftStartMs = nowMs
            val baseDur = if (clampedLift > liftH) {
                com.example.ui.theme.ClothMotion.CARD_RISE_MS
            } else {
                com.example.ui.theme.ClothMotion.CARD_DROP_MS
            }
            liftDurationMs = max(baseDur * abs(clampedLift - liftH), 140f)
            changed = true
        }

        val nextScaleTarget = if (expanded) com.example.ui.theme.ClothMotion.DRAG_SCALE else 1.0f
        if (abs(nextScaleTarget - scaleTarget) >= 0.0008f) {
            scaleTarget = nextScaleTarget
            changed = true
        }

        return changed
    }

    fun hasActiveWork(): Boolean {
        if (abs(liftH - liftTarget) > 0.002f) return true
        if (abs(scaleSc - scaleTarget) > 0.0008f || abs(scaleVel) > 0.002f) return true
        if (lightMix >= 0f && abs(lightMix - lightTarget) > 0.002f) return true
        return false
    }

    fun stepFrame(nowMs: Long, dtSeconds: Float): Boolean {
        val dt = dtSeconds.coerceIn(0.001f, 0.033f)
        var changed = false
        val kSpring = 260f
        val zDamp = 0.5f
        val dampCoef = 2f * zDamp * sqrt(kSpring)

        if (liftH != liftTarget) {
            val p = ((nowMs - liftStartMs).toFloat() / max(liftDurationMs, 1f)).coerceIn(0f, 1f)
            liftH = if (p < 1f) {
                liftFrom + (liftTarget - liftFrom) * ClothLiftPhysicsMath.smoother(p)
            } else {
                liftTarget
            }
            changed = true
        }

        if (lightMix >= 0f && lightMix != lightTarget) {
            val p = ((nowMs - lightStartMs).toFloat() / max(lightDurationMs, 1f)).coerceIn(0f, 1f)
            lightMix = if (p < 1f) {
                lightFrom + (lightTarget - lightFrom) * (p * p * (3f - 2f * p))
            } else {
                lightTarget
            }
            changed = true
        }

        val scErr = scaleSc - scaleTarget
        if (abs(scErr) > 0.0008f || abs(scaleVel) > 0.002f) {
            val acc = -kSpring * scErr - dampCoef * scaleVel
            scaleVel += acc * dt
            scaleSc += scaleVel * dt
            changed = true
        } else if (scaleSc != scaleTarget || scaleVel != 0f) {
            scaleSc = scaleTarget
            scaleVel = 0f
            changed = true
        }

        return changed
    }
}

@Volatile
private var isClothVulkanPipelineWarmed: Boolean = false

private val clothPerfCacheMissCounter = AtomicLong(0L)
private val clothPerfTempFallbackCounter = AtomicLong(0L)

/**
 * ClothLift 환경 컨텍스트, 공용 GPU 베이크 레이어 풀(LocalClothLiftPool),
 * PHASE 3 실제 크기별 대표 음영 레이어 워밍업 및 PHASE 5 스크롤 종료 후 분산 베이크 워커를 제공하는 래퍼.
 */
@Composable
fun ClothLiftSurface(
    ambientEnabled: Boolean,
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
    isScrollingProvider: () -> Boolean = { false },
    prewarmSpecs: List<ClothPrewarmSpec> = emptyList(),
    onPrewarmComplete: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    val latestIsScrollingProvider = rememberUpdatedState(isScrollingProvider)
    val latestOnPrewarmComplete = rememberUpdatedState(onPrewarmComplete)
    val stableScrollProvider = remember { { latestIsScrollingProvider.value.invoke() } }

    val context = LocalContext.current
    remember(context) {
        ClothLiftPhysicsStore.init(context)
        true
    }
    val physicsConstants = ClothLiftPhysicsStore.constants
    val qualityPreset = ClothLiftPhysicsStore.quality
    val physicsHash = remember(physicsConstants, qualityPreset) {
        ClothLiftPhysicsStore.physicsHash()
    }

    val config = remember(ambientEnabled, isDarkTheme, physicsConstants, qualityPreset, physicsHash) {
        ClothLiftSurfaceConfig(
            ambientEnabled = ambientEnabled,
            isDarkTheme = isDarkTheme,
            isScrollingProvider = stableScrollProvider,
            physics = physicsConstants,
            quality = qualityPreset,
            physicsHash = physicsHash
        )
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val graphicsContext = LocalGraphicsContext.current
    val vulkanCaps = com.example.ui.graphics.LocalVulkanCapabilities.current
    val effectiveShadowSteps = qualityPreset.shadowSteps
    val layerPool = remember(graphicsContext) { ClothLiftLayerPool(graphicsContext) }
    val animCoordinator = remember(stableScrollProvider) {
        ClothLiftAnimationCoordinator(isScrollingProvider = stableScrollProvider)
    }
    DisposableEffect(layerPool, animCoordinator) {
        onDispose {
            animCoordinator.clear()
            layerPool.releaseAll()
        }
    }

    // P0: 카드별 개별 Animation/Crossfade Job을 단일 공유 프레임 루프로 통합.
    // 활성 노드가 없거나 스크롤 중 비필수 애니메이션만 대기 중일 때는 withFrameNanos를 완전히 중단(CPU 0%)하고
    // 스크롤 종료 시점에 남은 애니메이션을 자동 재개합니다.
    LaunchedEffect(animCoordinator) {
        snapshotFlow {
            val wake = animCoordinator.wakeSignal.intValue
            val scrolling = stableScrollProvider()
            Triple(wake, scrolling, animCoordinator.hasActiveNodes())
        }.collect { (_, _, hasActive) ->
            if (!hasActive) return@collect
            var lastNanos = 0L
            while (animCoordinator.hasRunnableNodesNow(SystemClock.uptimeMillis())) {
                withFrameNanos { nowNanos ->
                    val defaultDt = 1f / VulkanRenderEngine.currentTargetRefreshRateHz.coerceIn(60f, 240f)
                    val dt = if (lastNanos == 0L) defaultDt
                    else ((nowNanos - lastNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.033f)
                    lastNanos = nowNanos
                    animCoordinator.stepFrame(SystemClock.uptimeMillis(), dt)
                }
            }
        }
    }

    // 화면 밀도/테마/앰비언트/물성/품질 구성이 변경되면 이전 설정 기준 대기 베이크 작업을 즉시 취소·정리
    LaunchedEffect(layerPool, density.density, isDarkTheme, ambientEnabled, physicsHash) {
        val densityQ = (density.density * 100f).roundToInt()
        layerPool.cancelStaleWorkForConfigChange(
            currentDensityQ = densityQ,
            isDark = isDarkTheme,
            ambient = ambientEnabled,
            physicsHash = physicsHash
        )
    }

    // 첫 프레임 이후 공용 AGSL 셰이더가 아직 준비되지 않았다면 저우선순위 백그라운드 워밍업 예약
    val shaderReadyTick = clothLiftShaderReadySignal.intValue
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ClothLiftElementAgslHolder.peekShared() == null) {
            withFrameNanos { }
            prewarmClothLiftShaderAsync()
        }
    }

    // PHASE 3: 공용 셰이더 준비 완료 후 실제 그룹/알람 카드 크기별 대표 음영 레이어를 프레임당 1개씩 선제 워밍업
    LaunchedEffect(layerPool, prewarmSpecs, density.density, isDarkTheme, ambientEnabled, effectiveShadowSteps, physicsHash, shaderReadyTick) {
        if (prewarmSpecs.isEmpty() || !vulkanCaps.useGpuLayerCaching) return@LaunchedEffect
        val shaderHolder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ClothLiftElementAgslHolder.peekShared() ?: return@LaunchedEffect
        } else {
            null
        }
        // 첫 화면 초기 배치가 끝난 뒤 시작하여 최초 프레임 경합 방지
        withFrameNanos { }

        // 중복되는 ClothBakeKey를 사전 제거하여 불필요한 베이크 방지
        val uniqueTargets = ArrayList<Pair<ClothPrewarmSpec, ClothBakeSpec>>(prewarmSpecs.size)
        val seenKeys = HashSet<ClothBakeKey>(prewarmSpecs.size)
        for (item in prewarmSpecs) {
            if (item.widthPx <= 2f || item.heightPx <= 2f) continue
            val spec = computeClothBakeSpec(
                actualCardW = item.widthPx,
                actualCardH = item.heightPx,
                sc = 1f,
                shape = item.shape,
                liftH = item.lift,
                isDarkTheme = isDarkTheme,
                ambientEnabled = ambientEnabled,
                densityPx = density.density,
                shadowSteps = effectiveShadowSteps,
                physics = physicsConstants,
                physicsHash = physicsHash
            ) ?: continue
            if (spec.layerW !in 2..MAX_GPU_CACHE_DIM_PX || spec.layerH !in 2..MAX_GPU_CACHE_DIM_PX) continue
            if (seenKeys.add(spec.key)) {
                uniqueTargets.add(item to spec)
            }
        }
        if (uniqueTargets.isEmpty()) {
            latestOnPrewarmComplete.value.invoke()
            return@LaunchedEffect
        }

        val traceCookie = System.identityHashCode(layerPool) xor uniqueTargets.size
        ScrollPerfTrace.beginAsync(PerfettoTraceCategories.LAYER_PREWARM_SESSION, traceCookie)
        PlaybackLogger.logEventIfEnabled(
            context,
            "CLOTH_PREWARM_START",
            "대표 ClothLift GPU 레이어 사전 워밍업 시작 (고유 키=${uniqueTargets.size}종, 요청=${prewarmSpecs.size}종)"
        )

        val totalStartNs = System.nanoTime()
        var newlyBakedCount = 0
        try {
            for ((item, spec) in uniqueTargets) {
                if (stableScrollProvider()) {
                    snapshotFlow { !stableScrollProvider() }.first { it }
                }
                if (layerPool.hasKey(spec.key)) continue

                var bakedMs: Double? = null
                withFrameNanos {
                    if (!stableScrollProvider()) {
                        bakedMs = layerPool.prewarmIfAbsent(
                            key = spec.key,
                            context = context,
                            label = "prewarm:${item.label}"
                        ) { layer ->
                            recordClothBakeLayer(layer, spec, density, layoutDirection, shaderHolder)
                        }
                    }
                }
                if (bakedMs != null) {
                    newlyBakedCount++
                    if (bakedMs!! > 6.0) {
                        withFrameNanos { }
                    }
                }
            }
        } finally {
            ScrollPerfTrace.endAsync(PerfettoTraceCategories.LAYER_PREWARM_SESSION, traceCookie)
        }
        val totalMs = (System.nanoTime() - totalStartNs) / 1_000_000.0
        val poolMb = layerPool.currentTotalEstimatedBytes / (1024.0 * 1024.0)
        ScrollPerfTrace.instant(PerfettoTraceCategories.LAYER_PREWARM_COMPLETE)
        PlaybackLogger.logEventIfEnabled(
            context,
            "CLOTH_PREWARM_COMPLETE",
            "대표 ClothLift GPU 레이어 사전 워밍업 완료 (고유 키=${uniqueTargets.size}종, 신규 기록=${newlyBakedCount}개, 풀 추정 메모리=${String.format("%.2f", poolMb)}MB, 총 소요=${String.format("%.2f", totalMs)} ms)"
        )
        layerPool.logCacheTelemetry(context, "prewarm_complete")
        ClothLiftPhysicsStore.updatePerfSnapshot(
            ClothLiftPhysicsStore.perfSnapshot.copy(
                bakedLayerCount = layerPool.currentEntryCount,
                lastFrameMs = totalMs.toFloat()
            )
        )
        latestOnPrewarmComplete.value.invoke()
    }

    // PHASE 5: 스크롤 중 큐에 적재된 캐시 미스 레이어를 스크롤 정지 후 프레임당 1개씩 분산 베이크
    LaunchedEffect(layerPool) {
        snapshotFlow {
            val scrolling = stableScrollProvider()
            val signal = layerPool.pendingQueueSignal.intValue
            (!scrolling && layerPool.hasPendingBakes()) to signal
        }.collect { (shouldDrain, _) ->
            if (!shouldDrain) return@collect
            var drainedCount = 0
            while (!stableScrollProvider() && layerPool.hasPendingBakes()) {
                var elapsedMs: Double? = null
                withFrameNanos {
                    if (!stableScrollProvider()) {
                        elapsedMs = layerPool.processNextBakeReturnMs()
                    }
                }
                if (elapsedMs != null) {
                    drainedCount++
                    if (elapsedMs!! > 6.0) {
                        withFrameNanos { }
                    }
                }
            }
            if (drainedCount > 0) {
                layerPool.logCacheTelemetry(context, "deferred_drain_$drainedCount")
                ClothLiftPhysicsStore.updatePerfSnapshot(
                    ClothLiftPhysicsStore.perfSnapshot.copy(
                        bakedLayerCount = layerPool.currentEntryCount
                    )
                )
            }
        }
    }

    val prewarmModifier = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !isClothVulkanPipelineWarmed &&
        ClothLiftElementAgslHolder.peekShared() != null
    ) {
        Modifier.drawWithContent {
            if (!isClothVulkanPipelineWarmed) {
                val holder = ClothLiftElementAgslHolder.peekShared()
                if (holder != null) {
                    isClothVulkanPipelineWarmed = true
                    val pDerived = ClothLiftPhysicsMath.clothP(physicsConstants)
                    val pPxs = ClothLiftPhysicsMath.UI_UNIT_DP * this.density
                    clipRect(left = 0f, top = 0f, right = 1f, bottom = 1f) {
                        holder.draw(
                            drawScope = this,
                            left = 0f,
                            top = 0f,
                            right = 1f,
                            bottom = 1f,
                            cx = 0.5f,
                            cy = 0.5f,
                            hw = 0.5f,
                            hh = 0.5f,
                            shapeType = 1f,
                            shapeParam = 0.2f,
                            hMeters = 0.01f,
                            pxs = pPxs,
                            cMeters = pDerived.c,
                            lbMeters = pDerived.lb,
                            lMeters = ClothLiftPhysicsMath.lgOf(0.01f, pDerived.c),
                            dlMeters = ClothLiftPhysicsMath.deltaOf(ClothLiftPhysicsMath.lgOf(0.01f, pDerived.c), pDerived),
                            liftRaw = 0.1f,
                            uB = if (isDarkTheme) 0f else 1f,
                            ambientEnabled = ambientEnabled,
                            densityPx = this.density,
                            uSh = 0.016f * 0.625f * pPxs,
                            shadowSteps = effectiveShadowSteps
                        )
                    }
                }
            }
            drawContent()
        }
    } else {
        Modifier
    }

    CompositionLocalProvider(
        LocalClothLiftConfig provides config,
        LocalClothLiftPool provides layerPool,
        LocalClothLiftAnimationCoordinator provides animCoordinator
    ) {
        Box(modifier = modifier.then(prewarmModifier)) {
            content()
        }
    }
}

/**
 * 도형의 종류(원판, 둥근 사각형, 알약, 꽃 등) 및 모양에 무관하게
 * 천 들림(ClothLift) 외피·그림자·선택 무채색 그라데이션 효과를 요소 자체에 결합하는
 * Zero-Composition Modifier.Node 기반 공용 Modifier.
 *
 * - Modifier.composed를 완전히 제거하여 60/120fps 고속 스크롤 시 컴포지션 단계 오버헤드 0건.
 * - 요소의 로컬 DrawModifierNode에서 배경 먼저 그린 뒤 drawContent()를 호출하므로
 *   내부 콘텐츠와 100% 동일한 RenderNode로 이동하며 0.00px 정렬을 유지합니다.
 * - 정지/스크롤 중인 안정 상태에서는 GPU 상주 Vulkan 오프스크린 텍스처(GraphicsLayer Offscreen)에
 *   1회만 셰이더를 베이크한 뒤 단일 텍스처 블릿(drawLayer)하여 GPU 레이마칭 부하를 0으로 절감합니다.
 * - 반드시 .clip(...) 이전에 배치하여 도형 바깥 에이프런/그림자가 잘리지 않도록 합니다.
 */
fun Modifier.clothLiftElement(
    id: String,
    shape: ClothLiftShape,
    lift: Float = 1f,
    isExpandedDrag: Boolean = false,
    animateInitialRise: Boolean = false,
    darkThemeOverride: Boolean? = null,
    clipOutInterior: Boolean = false,
    isSizeAnimating: Boolean = false,
    verticalSplitStretch: Boolean = false,
    directLift: Boolean = false
): Modifier = this.then(
    ClothLiftElementModifier(
        id = id,
        shape = shape,
        lift = lift,
        isExpandedDrag = isExpandedDrag,
        animateInitialRise = animateInitialRise,
        darkThemeOverride = darkThemeOverride,
        clipOutInterior = clipOutInterior,
        isSizeAnimating = isSizeAnimating,
        verticalSplitStretch = verticalSplitStretch,
        directLift = directLift
    )
)

private data class ClothLiftElementModifier(
    val id: String,
    val shape: ClothLiftShape,
    val lift: Float,
    val isExpandedDrag: Boolean,
    val animateInitialRise: Boolean,
    val darkThemeOverride: Boolean? = null,
    val clipOutInterior: Boolean = false,
    val isSizeAnimating: Boolean = false,
    val verticalSplitStretch: Boolean = false,
    val directLift: Boolean = false
) : ModifierNodeElement<ClothLiftElementNode>() {
    override fun create(): ClothLiftElementNode = ClothLiftElementNode(
        elementId = id,
        shape = shape,
        targetLift = lift,
        isExpandedDrag = isExpandedDrag,
        animateInitialRise = animateInitialRise,
        darkThemeOverride = darkThemeOverride,
        clipOutInterior = clipOutInterior,
        isSizeAnimating = isSizeAnimating,
        verticalSplitStretch = verticalSplitStretch,
        directLift = directLift
    )

    override fun update(node: ClothLiftElementNode) {
        node.updateParams(
            newId = id,
            newShape = shape,
            newLift = lift,
            newExpandedDrag = isExpandedDrag,
            newAnimateInitialRise = animateInitialRise,
            newDarkThemeOverride = darkThemeOverride,
            newClipOutInterior = clipOutInterior,
            newIsSizeAnimating = isSizeAnimating,
            newVerticalSplitStretch = verticalSplitStretch,
            newDirectLift = directLift
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "clothLiftElement"
        properties["id"] = id
        properties["shape"] = shape
        properties["lift"] = lift
        properties["isExpandedDrag"] = isExpandedDrag
        properties["darkThemeOverride"] = darkThemeOverride
        properties["clipOutInterior"] = clipOutInterior
        properties["verticalSplitStretch"] = verticalSplitStretch
        properties["directLift"] = directLift
    }
}

private class ClothLiftElementNode(
    private var elementId: String,
    private var shape: ClothLiftShape,
    private var targetLift: Float,
    private var isExpandedDrag: Boolean,
    private var animateInitialRise: Boolean,
    private var darkThemeOverride: Boolean? = null,
    private var clipOutInterior: Boolean = false,
    private var isSizeAnimating: Boolean = false,
    private var verticalSplitStretch: Boolean = false,
    private var directLift: Boolean = false
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode, ClothLiftAnimatable {
    private val interiorClipPath = Path()

    private val animState = ClothLiftElementAnimState(
        initialLift = if (animateInitialRise && !directLift) 0.12f else targetLift
    )

    private var appContext: Context? = null
    private var shaderHolder: ClothLiftElementAgslHolder? = null
    private var layerPool: ClothLiftLayerPool? = null
    private var animCoordinator: ClothLiftAnimationCoordinator? = null
    private var bakedKey: ClothBakeKey? = null
    private var sharedLayer: GraphicsLayer? = null
    private var waitingKey: ClothBakeKey? = null
    private var vulkanCaps: VulkanRenderCapabilities? = null
    private var fallbackLoopJob: Job? = null

    private var usedTempFallback: Boolean = false
    private var crossfadeActive: Boolean = false
    private var crossfadeStartMs: Long = 0L
    private var crossfadeAlpha: Float = 1f
    private var pausedForScroll: Boolean = false
    private var pauseStartMs: Long = 0L
    private var hasLoggedFirstDraw: Boolean = false
    private var lastLoggedLookupKey: ClothBakeKey? = null

    override val isAnimAttached: Boolean
        get() = isAttached

    override val isEssentialAnimation: Boolean
        get() = isExpandedDrag || targetLift >= 1.20f

    override fun hasPendingAnimationWork(): Boolean =
        animState.hasActiveWork() || crossfadeActive

    override fun onCoordinatedScrollPauseChanged(paused: Boolean, nowMs: Long) {
        if (paused == pausedForScroll) return
        if (paused) {
            pausedForScroll = true
            pauseStartMs = nowMs
        } else {
            val pausedDuration = (nowMs - pauseStartMs).coerceAtLeast(0L)
            pausedForScroll = false
            pauseStartMs = 0L
            if (pausedDuration > 0L) {
                animState.liftStartMs += pausedDuration
                if (crossfadeActive) {
                    crossfadeStartMs += pausedDuration
                }
            }
        }
    }

    override fun stepCoordinatedAnimation(nowMs: Long, dtSeconds: Float): Boolean {
        var needsDraw = false
        if (animState.hasActiveWork()) {
            if (animState.stepFrame(nowMs, dtSeconds)) {
                needsDraw = true
            }
        }
        if (crossfadeActive) {
            val elapsed = (nowMs - crossfadeStartMs).toFloat()
            val t = (elapsed / 100f).coerceIn(0f, 1f)
            crossfadeAlpha = t
            needsDraw = true
            if (t >= 1f) {
                crossfadeActive = false
                usedTempFallback = false
                crossfadeAlpha = 1f
            }
        }
        if (needsDraw && isAttached) {
            invalidateDraw()
        }
        return needsDraw
    }

    override fun onCoordinatedAnimationSettled() {
        pausedForScroll = false
        pauseStartMs = 0L
        if (isAttached) {
            invalidateDraw()
        }
    }

    private val onDeferredBakeReady: () -> Unit = {
        waitingKey = null
        if (isAttached) {
            if (usedTempFallback) {
                crossfadeStartMs = SystemClock.uptimeMillis()
                crossfadeAlpha = 0f
                crossfadeActive = true
                scheduleAnimationOnCoordinator()
            }
            invalidateDraw()
        }
    }

    override fun onAttach() {
        super.onAttach()
        if (appContext == null) {
            appContext = currentValueOf(LocalContext)
        }
        if (vulkanCaps == null) {
            vulkanCaps = currentValueOf(com.example.ui.graphics.LocalVulkanCapabilities)
        }
        if (shaderHolder == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // 첫 프레임 경로에서는 동기 RuntimeShader 컴파일을 수행하지 않고 이미 준비된 공용 인스턴스만 참조
            shaderHolder = ClothLiftElementAgslHolder.peekShared()
        }
        layerPool = currentValueOf(LocalClothLiftPool)
        animCoordinator = currentValueOf(LocalClothLiftAnimationCoordinator)

        val changed = if (directLift) {
            animState.snapLiftOnly(targetLift) ||
                animState.updateTargets(
                    targetLift = animState.liftH,
                    expanded = isExpandedDrag,
                    nowMs = SystemClock.uptimeMillis()
                )
        } else {
            animState.updateTargets(
                targetLift = targetLift,
                expanded = isExpandedDrag,
                nowMs = SystemClock.uptimeMillis()
            )
        }
        if (changed || hasPendingAnimationWork()) {
            scheduleAnimationOnCoordinator()
        }
    }

    override fun onDetach() {
        animCoordinator?.unregister(this)
        animCoordinator = null
        fallbackLoopJob?.cancel()
        fallbackLoopJob = null
        crossfadeActive = false
        pausedForScroll = false
        pauseStartMs = 0L
        unregisterWaiter()
        releasePooledLayer()
        layerPool = null
        super.onDetach()
    }

    private fun unregisterWaiter() {
        val wk = waitingKey
        if (wk != null) {
            waitingKey = null
            layerPool?.removeWaiter(wk, onDeferredBakeReady)
        }
    }

    private fun releasePooledLayer() {
        val key = bakedKey
        bakedKey = null
        sharedLayer = null
        if (key != null) {
            layerPool?.release(key)
        }
    }

    private fun scheduleAnimationOnCoordinator() {
        if (!isAttached || !hasPendingAnimationWork()) return
        val coordinator = animCoordinator ?: currentValueOf(LocalClothLiftAnimationCoordinator).also {
            animCoordinator = it
        }
        if (coordinator != null) {
            coordinator.register(this)
            return
        }
        // ClothLiftSurface 외부에서 단독 사용되는 경우를 위한 안전 폴백 루프
        if (fallbackLoopJob?.isActive == true) return
        fallbackLoopJob = coroutineScope.launch {
            var lastNanos = 0L
            while (isAttached && hasPendingAnimationWork()) {
                withFrameNanos { nowNanos ->
                    val defaultDt = 1f / VulkanRenderEngine.currentTargetRefreshRateHz.coerceIn(60f, 240f)
                    val dt = if (lastNanos == 0L) defaultDt
                    else ((nowNanos - lastNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.033f)
                    lastNanos = nowNanos
                    stepCoordinatedAnimation(SystemClock.uptimeMillis(), dt)
                }
            }
            if (isAttached) {
                onCoordinatedAnimationSettled()
            }
        }
    }

    fun updateParams(
        newId: String,
        newShape: ClothLiftShape,
        newLift: Float,
        newExpandedDrag: Boolean,
        newAnimateInitialRise: Boolean,
        newDarkThemeOverride: Boolean? = null,
        newClipOutInterior: Boolean = false,
        newIsSizeAnimating: Boolean = false,
        newVerticalSplitStretch: Boolean = false,
        newDirectLift: Boolean = false
    ) {
        val idChanged = elementId != newId
        val shapeChanged = shape != newShape
        val darkOverrideChanged = darkThemeOverride != newDarkThemeOverride
        val clipOutChanged = clipOutInterior != newClipOutInterior
        val sizeAnimatingChanged = isSizeAnimating != newIsSizeAnimating
        val verticalSplitChanged = verticalSplitStretch != newVerticalSplitStretch
        val directLiftChanged = directLift != newDirectLift
        elementId = newId
        shape = newShape
        targetLift = newLift
        isExpandedDrag = newExpandedDrag
        animateInitialRise = newAnimateInitialRise
        darkThemeOverride = newDarkThemeOverride
        clipOutInterior = newClipOutInterior
        isSizeAnimating = newIsSizeAnimating
        verticalSplitStretch = newVerticalSplitStretch
        directLift = newDirectLift

        if (idChanged) {
            // LazyColumn/LazyRow 노드 재사용 시 이전 카드의 스프링만 즉시 초기화.
            // 공용 베이크 레이어(bakedKey)는 새 카드와 크기·모양·lift가 같으면 그대로 히트하므로 무효화하지 않음!
            animCoordinator?.unregister(this)
            fallbackLoopJob?.cancel()
            fallbackLoopJob = null
            crossfadeActive = false
            pausedForScroll = false
            pauseStartMs = 0L
            unregisterWaiter()
            usedTempFallback = false
            crossfadeAlpha = 1f
            hasLoggedFirstDraw = false
            lastLoggedLookupKey = null
            if (newAnimateInitialRise && !newDirectLift) {
                animState.snapTo(0.12f, newExpandedDrag)
                animState.updateTargets(newLift, newExpandedDrag, SystemClock.uptimeMillis())
            } else {
                animState.snapTo(newLift, newExpandedDrag)
            }
            if (isAttached) {
                if (hasPendingAnimationWork()) scheduleAnimationOnCoordinator()
                invalidateDraw()
            }
            return
        }

        val nowMs = SystemClock.uptimeMillis()
        val targetChanged = if (newDirectLift) {
            val liftChanged = animState.snapLiftOnly(newLift)
            val dragChanged = animState.updateTargets(
                targetLift = animState.liftH,
                expanded = newExpandedDrag,
                nowMs = nowMs
            )
            liftChanged || dragChanged
        } else {
            animState.updateTargets(
                targetLift = newLift,
                expanded = newExpandedDrag,
                nowMs = nowMs
            )
        }
        var themeAnimStarted = false
        if (darkOverrideChanged && isAttached) {
            val resolvedDark = newDarkThemeOverride ?: currentValueOf(LocalClothLiftConfig)?.isDarkTheme ?: false
            themeAnimStarted = animState.syncLightTarget(!resolvedDark, nowMs)
        }
        if (isAttached && (targetChanged || shapeChanged || darkOverrideChanged || clipOutChanged || sizeAnimatingChanged || verticalSplitChanged || directLiftChanged || themeAnimStarted)) {
            if (hasPendingAnimationWork()) {
                scheduleAnimationOnCoordinator()
            }
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val trackFirstDraw = !hasLoggedFirstDraw
        val startNs = if (trackFirstDraw) System.nanoTime() else 0L
        if (trackFirstDraw) {
            ScrollPerfTrace.section(PerfettoTraceCategories.CARD_FIRST_DRAW) {
                if (size.width > 1f && size.height > 1f) {
                    drawClothLiftBehind()
                }
                drawContent()
            }
            hasLoggedFirstDraw = true
            val ctx = appContext
            if (ctx != null) {
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                PlaybackLogger.logEventIfEnabled(
                    ctx,
                    "CARD_FIRST_DRAW",
                    "카드 최초 Draw 완료 (id=$elementId, 크기=${size.width.toInt()}x${size.height.toInt()}px, 소요=${String.format("%.3f", elapsedMs)} ms)"
                )
            }
        } else {
            if (size.width > 1f && size.height > 1f) {
                drawClothLiftBehind()
            }
            drawContent()
        }
    }

    private fun ContentDrawScope.drawClothLiftBehind() {
        if (!clipOutInterior) {
            drawClothLiftBehindBody()
            return
        }
        val cardW = size.width
        val cardH = size.height
        val densityPx = density
        val sc = animState.scaleSc
        val hw = cardW * 0.5f * sc * if (shape is ClothLiftShape.Flower) 0.9f else 1f
        val hh = cardH * 0.5f * sc
        val cx = cardW * 0.5f
        val cy = cardH * 0.5f
        interiorClipPath.reset()
        val clipParam = when (val s = shape) {
            is ClothLiftShape.RoundedRect -> min(s.cornerRadius.value * densityPx * sc, min(hw, hh))
            ClothLiftShape.Pill, ClothLiftShape.Capsule -> min(hw, hh)
            is ClothLiftShape.CutCorner -> min(s.chamfer.value * densityPx * sc, min(hw, hh))
            is ClothLiftShape.Flower -> s.petals.toFloat()
            else -> 0f
        }
        buildShapePathInto(
            path = interiorClipPath,
            type = shape.shaderType,
            cx = cx,
            cy = cy,
            hw = max(hw - 0.5f, 1f),
            hh = max(hh - 0.5f, 1f),
            param = clipParam
        )
        clipPath(interiorClipPath, ClipOp.Difference) {
            drawClothLiftBehindBody()
        }
    }

    private fun DrawScope.drawClothLiftBehindBody() = ScrollPerfTrace.section(PerfettoTraceCategories.CARD_CLOTH_LIFT_PASS) {
        val config = currentValueOf(LocalClothLiftConfig)
        val isDarkTheme = darkThemeOverride ?: config?.isDarkTheme ?: false
        if (animState.syncLightTarget(!isDarkTheme, SystemClock.uptimeMillis())) {
            scheduleAnimationOnCoordinator()
        }
        val currentLightMix = if (animState.lightMix >= 0f) animState.lightMix else if (isDarkTheme) 0f else 1f
        val ambientEnabled = config?.ambientEnabled ?: true
        val isScrolling = config?.isScrollingProvider?.invoke() ?: false
        val physicsConstants = config?.physics ?: ClothLiftPhysicsStore.constants
        val qualityPreset = config?.quality ?: ClothLiftPhysicsStore.quality
        val physicsHash = config?.physicsHash ?: ClothLiftPhysicsStore.physicsHash()

        val densityPx = density
        val cardW = size.width
        val cardH = size.height
        val sc = animState.scaleSc
        val currentShape = shape
        val caps = vulkanCaps ?: VulkanRenderEngine.peekCapabilities()
        val shadowSteps = qualityPreset.shadowSteps

        val useVerticalSplit = verticalSplitStretch &&
            currentShape is ClothLiftShape.RoundedRect &&
            cardH * sc >= currentShape.cornerRadius.value * densityPx * sc * 2f - 1f

        val bakeTargetH = if (useVerticalSplit) {
            computeVerticalSplitRefHeightPx(
                actualCardW = cardW,
                sc = sc,
                shape = currentShape,
                densityPx = densityPx,
                physics = physicsConstants
            )
        } else {
            cardH
        }

        val spec = computeClothBakeSpec(
            actualCardW = cardW,
            actualCardH = bakeTargetH,
            sc = sc,
            shape = currentShape,
            liftH = animState.liftH,
            isDarkTheme = isDarkTheme,
            ambientEnabled = ambientEnabled,
            densityPx = densityPx,
            shadowSteps = shadowSteps,
            physics = physicsConstants,
            physicsHash = physicsHash
        ) ?: return@section

        val actualDrawHh = cardH * 0.5f * sc

        // API 33+에서 백그라운드 셰이더 워밍업 완료 전(첫 프레임)이라면 폴백으로 즉시 그리고
        // clothLiftShaderReadySignal 구독을 통해 준비 직후 Draw 페이즈만 자동 업그레이드합니다.
        val needsAgslShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsAgslShader && shaderHolder == null) {
            val readyNow = ClothLiftElementAgslHolder.peekShared()
            if (readyNow != null) {
                shaderHolder = readyNow
            } else {
                // Draw 스냅샷 관찰 등록 (워밍업 완료 시 리컴포지션 없이 Draw만 자동 재실행)
                @Suppress("UNUSED_VARIABLE")
                val awaitShaderTick = clothLiftShaderReadySignal.intValue
            }
        }
        val agslReadyForPool = !needsAgslShader || shaderHolder != null || ClothLiftElementAgslHolder.hasFailed()

        val pool = layerPool ?: currentValueOf(LocalClothLiftPool).also { layerPool = it }
        val activelyAnimating = animState.hasActiveWork() && !(isScrolling && !isEssentialAnimation)
        val canUseSharedPool = pool != null &&
            agslReadyForPool &&
            caps.useGpuLayerCaching &&
            !activelyAnimating &&
            (useVerticalSplit || !isSizeAnimating) &&
            spec.layerW in 2..MAX_GPU_CACHE_DIM_PX &&
            spec.layerH in 2..MAX_GPU_CACHE_DIM_PX

        if (canUseSharedPool) {
            val key = spec.key
            val ctx = appContext

            if (key != bakedKey || sharedLayer == null) {
                val previousKey = bakedKey
                // 1) 조회 전용(acquireIfPresent): 기존 캐시 적중 시 즉시 반환 (신규 생성 0회)
                val cachedHit = pool.acquireIfPresent(key)
                if (cachedHit != null) {
                    ScrollPerfTrace.instant(PerfettoTraceCategories.LAYER_CACHE_HIT)
                    if (ctx != null && lastLoggedLookupKey != key) {
                        lastLoggedLookupKey = key
                        PlaybackLogger.logEventIfEnabled(
                            ctx,
                            "CLOTH_LAYER_CACHE_HIT",
                            "ClothLift 캐시 적중 (id=$elementId, 크기=${spec.layerW}x${spec.layerH}px, lift=${key.liftQ / 1000f})"
                        )
                    }
                    unregisterWaiter()
                    if (previousKey != null) {
                        pool.release(previousKey)
                    }
                    bakedKey = key
                    sharedLayer = cachedHit
                } else {
                    // 2) 캐시 미스
                    ScrollPerfTrace.instant(PerfettoTraceCategories.LAYER_CACHE_MISS)
                    ScrollPerfTrace.counter(
                        PerfettoTraceCategories.COUNTER_LAYER_CACHE_MISS_TOTAL,
                        clothPerfCacheMissCounter.incrementAndGet()
                    )
                    if (ctx != null && lastLoggedLookupKey != key) {
                        lastLoggedLookupKey = key
                        PlaybackLogger.logEventIfEnabled(
                            ctx,
                            "CLOTH_LAYER_CACHE_MISS",
                            "ClothLift 캐시 미스 (id=$elementId, 스크롤중=$isScrolling, 크기=${spec.layerW}x${spec.layerH}px, lift=${key.liftQ / 1000f})"
                        )
                    }

                    if (isScrolling) {
                        // PHASE 4: 스크롤 중 신규 레이어 기록 금지 -> 작업 큐 등록 + 저비용 임시 음영 표시
                        if (waitingKey != key) {
                            unregisterWaiter()
                            waitingKey = key
                            pool.addWaiter(key, onDeferredBakeReady)
                        }
                        val drawDensity = Density(density = densityPx, fontScale = fontScale)
                        val drawLayoutDir = layoutDirection
                        val holder = shaderHolder
                        pool.enqueueBake(
                            key = key,
                            context = ctx,
                            label = elementId
                        ) { layer ->
                            recordClothBakeLayer(layer, spec, drawDensity, drawLayoutDir, holder)
                        }
                        usedTempFallback = true
                        ScrollPerfTrace.counter(
                            PerfettoTraceCategories.COUNTER_CARD_TEMP_FALLBACK,
                            clothPerfTempFallbackCounter.incrementAndGet()
                        )
                        ScrollPerfTrace.section(PerfettoTraceCategories.CARD_TEMP_SHADING) {
                            drawClothLiftTempShading(
                                cx = cardW * 0.5f,
                                cy = cardH * 0.5f,
                                hw = spec.hw,
                                hh = actualDrawHh,
                                type = spec.shapeType,
                                param = spec.shapeParam,
                                H = spec.effectiveH,
                                ref = spec.effectiveRef,
                                isDarkTheme = isDarkTheme,
                                alphaScale = 1f
                            )
                        }
                        return@section
                    } else {
                        // 비스크롤 정지 상태에서는 즉시 1회 기록 후 공유 풀에 등록
                        unregisterWaiter()
                        val holder = shaderHolder
                        val acquired = pool.acquireOrBakeNow(
                            key = key,
                            context = ctx,
                            label = elementId
                        ) { layer ->
                            recordClothBakeLayer(layer, spec, this, layoutDirection, holder)
                        }
                        if (previousKey != null) {
                            pool.release(previousKey)
                        }
                        bakedKey = if (acquired != null) key else null
                        sharedLayer = acquired
                    }
                }
            }

            val layerToDraw = sharedLayer
            if (layerToDraw != null) {
                ScrollPerfTrace.section(PerfettoTraceCategories.CARD_CACHED_BLIT) {
                    val fadeT = crossfadeAlpha
                    if (fadeT < 0.995f) {
                        // PHASE 5: 스크롤 종료 후 고품질 음영 레이어 준비 완료 시 약 100ms 부드러운 전환
                        drawClothLiftTempShading(
                            cx = cardW * 0.5f,
                            cy = cardH * 0.5f,
                            hw = spec.hw,
                            hh = actualDrawHh,
                            type = spec.shapeType,
                            param = spec.shapeParam,
                            H = spec.effectiveH,
                            ref = spec.effectiveRef,
                            isDarkTheme = isDarkTheme,
                            alphaScale = 1f - fadeT
                        )
                        val alphaInt = (fadeT * 255f).roundToInt().coerceIn(0, 255)
                        val nativeCanvas = drawContext.canvas.nativeCanvas
                        val saveLeft = spec.drawOriginX - 2f
                        val saveRight = spec.drawOriginX + spec.layerW.toFloat() + 2f
                        val saveTop = if (useVerticalSplit) {
                            cardH * 0.5f * (1f - sc) - (spec.cyLayer - spec.hh) - 2f
                        } else {
                            spec.drawOriginY
                        }
                        val saveBottom = if (useVerticalSplit) {
                            cardH * 0.5f * (1f + sc) - (spec.cyLayer + spec.hh) + spec.layerH.toFloat() + 2f
                        } else {
                            spec.drawOriginY + spec.layerH.toFloat()
                        }
                        val saveId = nativeCanvas.saveLayerAlpha(
                            saveLeft,
                            saveTop,
                            saveRight,
                            saveBottom,
                            alphaInt
                        )
                        if (useVerticalSplit) {
                            drawVerticallySplitLayer(
                                layer = layerToDraw,
                                spec = spec,
                                actualCardH = cardH,
                                sc = sc
                            )
                        } else {
                            translate(left = spec.drawOriginX, top = spec.drawOriginY) {
                                drawLayer(layerToDraw)
                            }
                        }
                        nativeCanvas.restoreToCount(saveId)
                    } else if (useVerticalSplit) {
                        drawVerticallySplitLayer(
                            layer = layerToDraw,
                            spec = spec,
                            actualCardH = cardH,
                            sc = sc
                        )
                    } else {
                        translate(left = spec.drawOriginX, top = spec.drawOriginY) {
                            drawLayer(layerToDraw)
                        }
                    }
                }
                return@section
            }
        } else {
            // 활성 들림/드래그 스프링 전환 중에는 풀 참조 및 대기를 해제하고 직접 셰이딩
            unregisterWaiter()
            if (bakedKey != null) {
                releasePooledLayer()
            }
        }

        // 활성 애니메이션 중 또는 폴백 시 직접 셰이딩 경로 (Perfetto에서 활성 애니메이션 직접 셰이더와 일반 폴백을 분리 계측)
        val directSection = if (activelyAnimating) {
            PerfettoTraceCategories.CARD_CLOTH_ANIM_DIRECT_SHADER
        } else {
            PerfettoTraceCategories.CARD_DIRECT_SHADER
        }
        ScrollPerfTrace.section(directSection) {
            val cx = cardW * 0.5f
            val cy = cardH * 0.5f
            val reach = spec.reachPx
            val shPad = 16.0f * spec.uSh * 0.85f + 4f * densityPx
            val drawLeft = cx - spec.hw - reach
            val drawTop = cy - actualDrawHh - reach
            val drawRight = cx + spec.hw + reach + shPad
            val drawBottom = cy + actualDrawHh + reach + shPad

            val holder = shaderHolder
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && holder != null) {
                holder.draw(
                    drawScope = this,
                    left = drawLeft,
                    top = drawTop,
                    right = drawRight,
                    bottom = drawBottom,
                    cx = cx,
                    cy = cy,
                    hw = spec.hw,
                    hh = actualDrawHh,
                    shapeType = spec.shapeType,
                    shapeParam = spec.shapeParam,
                    hMeters = spec.hMeters,
                    pxs = spec.pxs,
                    cMeters = spec.cMeters,
                    lbMeters = spec.lbMeters,
                    lMeters = spec.lMeters,
                    dlMeters = spec.dlMeters,
                    liftRaw = spec.effectiveH,
                    uB = currentLightMix,
                    ambientEnabled = ambientEnabled,
                    densityPx = densityPx,
                    uSh = spec.uSh,
                    shadowSteps = shadowSteps
                )
            } else {
                drawClothLiftElementFallback(
                    cx = cx,
                    cy = cy,
                    hw = spec.hw,
                    hh = actualDrawHh,
                    type = spec.shapeType,
                    param = spec.shapeParam,
                    H = spec.effectiveH,
                    ref = spec.effectiveRef,
                    uB = currentLightMix,
                    ambientEnabled = ambientEnabled
                )
            }
        }
    }
}

/**
 * PHASE 4(스크롤 중 캐시 미스) 시 GPU 레이어 기록 없이 약 0.05ms 이내로 그리는 초경량 임시 음영.
 * 기존 ClothLift 디자인의 그림자·상단 하이라이트 톤을 자연스럽게 유지하며 스크롤 종료 직후 고품질 레이어로 전환됩니다.
 */
private fun DrawScope.drawClothLiftTempShading(
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    type: Float,
    param: Float,
    H: Float,
    ref: Float,
    isDarkTheme: Boolean,
    alphaScale: Float
) {
    if (alphaScale <= 0.01f) return
    val clampedH = H.coerceIn(0f, 1.25f)
    val shadowBase = if (isDarkTheme) Color.Black else Color(0xFF8C8C8C)
    val highlightBase = if (isDarkTheme) Color(0xFF34363A) else Color(0xFFFFFFFF)
    val apron = (0.11f * clampedH * ref).coerceAtLeast(2.5f)
    val shift = apron * 0.42f

    // 1. 우하단 소프트 그림자 (단일 패스)
    drawFallbackShape(
        type = type,
        cx = cx + shift,
        cy = cy + shift,
        hw = hw + apron * 0.32f,
        hh = hh + apron * 0.32f,
        param = param + apron * 0.22f,
        color = shadowBase.copy(alpha = (if (isDarkTheme) 0.14f else 0.08f) * clampedH * alphaScale)
    )
    // 2. 좌상단 에이프런 하이라이트 (단일 패스)
    drawFallbackShape(
        type = type,
        cx = cx - shift * 0.48f,
        cy = cy - shift * 0.48f,
        hw = hw + apron * 0.14f,
        hh = hh + apron * 0.14f,
        param = param + apron * 0.10f,
        color = highlightBase.copy(alpha = (if (isDarkTheme) 0.08f else 0.23f) * clampedH * alphaScale)
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ClothLiftElementAgslHolder(
    private val shader: RuntimeShader
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.shader = this@ClothLiftElementAgslHolder.shader
    }

    fun draw(
        drawScope: DrawScope,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cx: Float,
        cy: Float,
        hw: Float,
        hh: Float,
        shapeType: Float,
        shapeParam: Float,
        hMeters: Float,
        pxs: Float,
        cMeters: Float,
        lbMeters: Float,
        lMeters: Float,
        dlMeters: Float,
        liftRaw: Float,
        uB: Float,
        ambientEnabled: Boolean,
        densityPx: Float,
        uSh: Float,
        shadowSteps: Int
    ) {
        if (right <= left || bottom <= top) return
        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uHalf", hw, hh)
        shader.setFloatUniform("uShape", shapeType, shapeParam, hMeters, pxs)
        shader.setFloatUniform("uPhys", cMeters, lbMeters, lMeters, dlMeters)
        shader.setFloatUniform("uB", uB.coerceIn(0f, 1f))
        shader.setFloatUniform("uSh", uSh)
        shader.setFloatUniform("uDpr", densityPx)
        shader.setFloatUniform("uAmbient", if (ambientEnabled) 1f else 0f)
        shader.setFloatUniform("uLiftRaw", liftRaw)
        shader.setIntUniform("uSteps", shadowSteps.coerceIn(4, 12))
        drawScope.drawContext.canvas.nativeCanvas.drawRect(left, top, right, bottom, paint)
    }

    companion object {
        @Volatile
        private var shared: ClothLiftElementAgslHolder? = null

        @Volatile
        private var failed: Boolean = false

        private val asyncStarted = java.util.concurrent.atomic.AtomicBoolean(false)

        fun peekShared(): ClothLiftElementAgslHolder? = shared

        fun hasFailed(): Boolean = failed

        /**
         * 앱 전체에서 단일 RuntimeShader + Paint 인스턴스를 공유합니다.
         * 모든 draw()가 UI 스레드에서 uniform 설정 직후 즉시 drawRect를 기록하므로 안전하며,
         * 스크롤 중 카드 노드가 새로 attach될 때마다 AGSL 셰이더를 재파싱/재생성하는 비용을 제거합니다.
         */
        fun obtainShared(): ClothLiftElementAgslHolder? {
            shared?.let { return it }
            if (failed) return null
            synchronized(this) {
                shared?.let { return it }
                if (failed) return null
                return runCatching {
                    ClothLiftElementAgslHolder(RuntimeShader(CLOTH_LIFT_VULKAN_SHADER_SOURCE))
                }.onSuccess {
                    shared = it
                }.onFailure {
                    failed = true
                }.getOrNull()
            }
        }

        fun prewarmAsync(onReady: (() -> Unit)? = null) {
            if (shared != null || failed) {
                onReady?.invoke()
                return
            }
            if (!asyncStarted.compareAndSet(false, true)) return
            val worker = Thread({
                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                obtainShared()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    clothLiftShaderReadySignal.intValue++
                    onReady?.invoke()
                }
            }, "ClothLiftShaderWarmup").apply {
                priority = Thread.MIN_PRIORITY + 1
                isDaemon = true
            }
            worker.start()
        }

        fun createOrNull(): ClothLiftElementAgslHolder? = obtainShared()
    }
}

/** 백그라운드 공용 ClothLift AGSL 셰이더 컴파일 완료 시 Draw 페이즈 업그레이드를 알리는 신호 */
internal val clothLiftShaderReadySignal = mutableIntStateOf(0)

/**
 * 첫 프레임 표시 이후 저우선순위 백그라운드 스레드에서 공용 ClothLift AGSL 셰이더 싱글톤을 1회 준비합니다.
 */
fun prewarmClothLiftShaderAsync(onReady: (() -> Unit)? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ClothLiftElementAgslHolder.prewarmAsync(onReady)
    } else {
        onReady?.invoke()
    }
}

/** 하위 호환용 진입점 (동기 블로킹 없이 비동기 저우선순위 준비로 위임) */
fun prewarmClothLiftShader() {
    prewarmClothLiftShaderAsync()
}

/**
 * API 24~32 기기용 오브젝트 결합형 Shape-Agnostic Canvas 폴백 렌더러.
 * 배경 바탕을 덮어쓰지 않고 요소 자체의 음영·하이라이트·선택 무채색 그라데이션만 합성합니다.
 */
private fun DrawScope.drawClothLiftElementFallback(
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    type: Float,
    param: Float,
    H: Float,
    ref: Float,
    uB: Float,
    ambientEnabled: Boolean
) {
    val lightT = uB.coerceIn(0f, 1f)
    val shadowBase = androidx.compose.ui.graphics.lerp(Color.Black, Color(0xFF8C8C8C), lightT)
    val highlightBase = androidx.compose.ui.graphics.lerp(Color(0xFF34363A), Color(0xFFFFFFFF), lightT)
    val apronSpread = (0.12f * H * ref).coerceAtLeast(3.0f)
    val shadowShift = apronSpread * 0.44f
    val highlightShift = apronSpread * 0.22f
    val baseShAlpha = 0.15f + (0.08f - 0.15f) * lightT
    val baseHiAlpha = 0.11f + (0.33f - 0.11f) * lightT

    // 1. 우하단 투사 소프트 그림자
    for (layer in 3 downTo 1) {
        val frac = layer / 3f
        val expand = apronSpread * frac
        val shAlpha = (baseShAlpha * H * (1.15f - frac * 0.7f)).coerceIn(0f, 0.26f)
        drawFallbackShape(
            type = type,
            cx = cx + shadowShift * frac,
            cy = cy + shadowShift * frac,
            hw = hw + expand * 0.50f,
            hh = hh + expand * 0.50f,
            param = param + expand * 0.32f,
            color = shadowBase.copy(alpha = shAlpha)
        )
    }

    // 2. 좌상단 에이프런 하이라이트
    drawFallbackShape(
        type = type,
        cx = cx - highlightShift,
        cy = cy - highlightShift,
        hw = hw + apronSpread * 0.20f,
        hh = hh + apronSpread * 0.20f,
        param = param + apronSpread * 0.16f,
        color = highlightBase.copy(alpha = baseHiAlpha * H.coerceIn(0f, 1.2f))
    )

    // 3. 선택·드래그 시 테두리 없는 무채색(흰색·회백색·회색) 외곽 그라데이션
    val selFactor = ((H - 1.02f) / 0.14f).coerceIn(0f, 1f)
    if (selFactor > 0.01f) {
        val selInner = androidx.compose.ui.graphics.lerp(
            Color(0xFFF2F2F4).copy(alpha = 0.15f * selFactor),
            Color(0xFFFFFFFF).copy(alpha = 0.32f * selFactor),
            lightT
        )
        val selMid = androidx.compose.ui.graphics.lerp(
            Color(0xFFCACAD0).copy(alpha = 0.08f * selFactor),
            Color(0xFFE5E5E5).copy(alpha = 0.14f * selFactor),
            lightT
        )
        val selBrush = Brush.radialGradient(
            colors = listOf(selInner, selMid, Color.Transparent),
            center = Offset(cx - hw * 0.18f, cy - hh * 0.18f),
            radius = max(hw, hh) * 1.15f
        )
        drawFallbackShapeBrush(
            type = type,
            cx = cx,
            cy = cy,
            hw = hw,
            hh = hh,
            param = param,
            brush = selBrush
        )
    }

    // 4. 베벨 림 라이트
    val rimAlphaScale = if (ambientEnabled) 0.92f else 1.0f
    val rimHiAlpha = 0.14f + (0.40f - 0.14f) * lightT
    val rimShAlpha = 0.18f + (0.10f - 0.18f) * lightT
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            highlightBase.copy(alpha = rimHiAlpha * H.coerceIn(0f, 1.2f) * rimAlphaScale),
            Color.Transparent,
            shadowBase.copy(alpha = rimShAlpha * H.coerceIn(0f, 1.2f) * rimAlphaScale)
        ),
        start = Offset(cx - hw, cy - hh),
        end = Offset(cx + hw, cy + hh)
    )
    drawFallbackShapeStroke(
        type = type,
        cx = cx,
        cy = cy,
        hw = hw,
        hh = hh,
        param = param,
        brush = rimBrush,
        strokeWidth = (ref * 0.045f).coerceIn(1.5f, 4.5f)
    )
}

private fun DrawScope.drawFallbackShapeBrush(
    type: Float,
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    param: Float,
    brush: Brush
) {
    if (type < 0.5f) {
        drawCircle(brush = brush, radius = hw, center = Offset(cx, cy))
    } else if (type < 1.5f || (type > 2.5f && type < 3.5f)) {
        val rr = if (type > 2.5f) min(hw, hh) else min(param, min(hw, hh))
        drawRoundRect(
            brush = brush,
            topLeft = Offset(cx - hw, cy - hh),
            size = Size(hw * 2f, hh * 2f),
            cornerRadius = CornerRadius(rr, rr)
        )
    } else {
        val p = Path()
        buildShapePathInto(p, type, cx, cy, hw, hh, param)
        drawPath(path = p, brush = brush)
    }
}

private fun DrawScope.drawFallbackShape(
    type: Float,
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    param: Float,
    color: Color
) {
    if (type < 0.5f) {
        drawCircle(color = color, radius = hw, center = Offset(cx, cy))
    } else if (type < 1.5f || (type > 2.5f && type < 3.5f)) {
        val rr = if (type > 2.5f) min(hw, hh) else min(param, min(hw, hh))
        drawRoundRect(
            color = color,
            topLeft = Offset(cx - hw, cy - hh),
            size = Size(hw * 2f, hh * 2f),
            cornerRadius = CornerRadius(rr, rr)
        )
    } else {
        val p = Path()
        buildShapePathInto(p, type, cx, cy, hw, hh, param)
        drawPath(path = p, color = color)
    }
}

private fun DrawScope.drawFallbackShapeStroke(
    type: Float,
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    param: Float,
    brush: Brush,
    strokeWidth: Float
) {
    val style = Stroke(width = strokeWidth)
    if (type < 0.5f) {
        drawCircle(brush = brush, radius = hw, center = Offset(cx, cy), style = style)
    } else if (type < 1.5f || (type > 2.5f && type < 3.5f)) {
        val rr = if (type > 2.5f) min(hw, hh) else min(param, min(hw, hh))
        drawRoundRect(
            brush = brush,
            topLeft = Offset(cx - hw, cy - hh),
            size = Size(hw * 2f, hh * 2f),
            cornerRadius = CornerRadius(rr, rr),
            style = style
        )
    } else {
        val p = Path()
        buildShapePathInto(p, type, cx, cy, hw, hh, param)
        drawPath(path = p, brush = brush, style = style)
    }
}

internal fun buildShapePathInto(
    path: Path,
    type: Float,
    cx: Float,
    cy: Float,
    hw: Float,
    hh: Float,
    param: Float
) {
    val tInt = type.roundToInt()
    when (tInt) {
        0 -> path.addOval(Rect(cx - hw, cy - hw, cx + hw, cy + hw))
        1, 3 -> {
            val rr = if (tInt == 3) min(hw, hh) else min(param, min(hw, hh))
            path.addRoundRect(
                RoundRect(
                    left = cx - hw,
                    top = cy - hh,
                    right = cx + hw,
                    bottom = cy + hh,
                    cornerRadius = CornerRadius(rr, rr)
                )
            )
        }
        2 -> {
            // Squircle |x|^5 + |y|^5 = 1
            val steps = 64
            for (i in 0..steps) {
                val th = (i.toFloat() / steps) * (2f * PI.toFloat())
                val x = cx + hw * ClothLiftMeasurement.sp(cos(th), 0.4f)
                val y = cy + hh * ClothLiftMeasurement.sp(sin(th), 0.4f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        4 -> path.addOval(Rect(cx - hw, cy - hh, cx + hw, cy + hh))
        5 -> path.addRect(Rect(cx - hw, cy - hh, cx + hw, cy + hh))
        6 -> {
            val c = param.coerceIn(0f, min(hw, hh))
            path.moveTo(cx - hw + c, cy - hh)
            path.lineTo(cx + hw - c, cy - hh)
            path.lineTo(cx + hw, cy - hh + c)
            path.lineTo(cx + hw, cy + hh - c)
            path.lineTo(cx + hw - c, cy + hh)
            path.lineTo(cx - hw + c, cy + hh)
            path.lineTo(cx - hw, cy + hh - c)
            path.lineTo(cx - hw, cy - hh + c)
            path.close()
        }
        7 -> {
            path.moveTo(cx, cy - hh)
            path.lineTo(cx + hw, cy)
            path.lineTo(cx, cy + hh)
            path.lineTo(cx - hw, cy)
            path.close()
        }
        8 -> {
            path.moveTo(cx + 0.5f * hw, cy - hh)
            path.lineTo(cx + hw, cy)
            path.lineTo(cx + 0.5f * hw, cy + hh)
            path.lineTo(cx - 0.5f * hw, cy + hh)
            path.lineTo(cx - hw, cy)
            path.lineTo(cx - 0.5f * hw, cy - hh)
            path.close()
        }
        9 -> {
            val steps = 72
            for (i in 0..steps) {
                val th = (i.toFloat() / steps) * (2f * PI.toFloat())
                val r = hw * (1f + (0.07f / 0.58f) * cos(9f * th))
                val x = cx + r * cos(th)
                val y = cy + r * sin(th)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        else -> {
            val petals = max(param, 3f)
            val amp = if (abs(petals - 5f) < 0.5f) (0.22f / 0.50f) else 0.11f
            val steps = 72
            for (i in 0..steps) {
                val th = (i.toFloat() / steps) * (2f * PI.toFloat())
                val r = hw * (1f + amp * cos(petals * th))
                val x = cx + r * cos(th)
                val y = cy + r * sin(th)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
    }
}

/**
 * Skia-Vulkan SPIR-V 단일 오브젝트 결합형 ClothLift AGSL 셰이더 (HTML 물리 1:1 개편):
 * - 2D 정적 장력-중력 평형 방정식: w(d) = h * (1 - effd(d, δ) / l_g)^2
 * - C2 5차 다항식 유효 거리(clothEffd) + 해석적 도함수(clothDeffp) 기반 정밀 법선
 * - 11종 HTML 도형 통합 SDF(clothEvalShapeSdf)
 * - 12스텝(품질 프리셋별 6~12스텝) 그림자 레이마칭(t = i * uSh * 1.34) 및 hash 디더링
 * - 프리멀티플라이드 알파 출력으로 인접 카드 간 그림자 간섭 0%
 */
internal const val CLOTH_LIFT_VULKAN_SHADER_SOURCE = """
uniform float2 uCenter;
uniform float2 uHalf;
uniform float4 uShape;   // x=type(0..10), y=paramPx, z=hMeters, w=pxs
uniform float4 uPhys;    // x=c(1/m), y=lb(m), z=lMeters(m), w=dlMeters(m)
uniform float uB;        // 0.0 = dark, 1.0 = light
uniform float uSh;       // 0.016 * 0.625 * pxs
uniform float uDpr;
uniform float uAmbient;
uniform float uLiftRaw;
uniform int uSteps;
""" + com.example.ui.theme.CLOTH_COMMON_AGSL + """
half4 main(float2 fragCoord) {
    float hM = uShape.z;
    if (hM <= 0.0001) {
        return half4(0.0);
    }

    float pxs = max(uShape.w, 1.0);
    float cM = max(uPhys.x, 0.0001);
    float lbM = max(uPhys.y, 0.0);
    float lM = max(uPhys.z, 0.0001);
    float dlM = max(uPhys.w, 0.0);

    float reachPx = lM * pxs;
    float shSpanPx = 16.0 * uSh * 0.85;
    float e = max(1.0, uDpr * 0.5);
    float2 dPos = fragCoord - uCenter;
    float2 ext = uHalf + reachPx;

    // 1. 물리 융기 반경 및 투사 그림자 원뿔 밖은 1명령어 즉시 투명 반환
    if (dPos.x < -ext.x - e || dPos.y < -ext.y - e ||
        dPos.x > ext.x + shSpanPx || dPos.y > ext.y + shSpanPx) {
        return half4(0.0);
    }

    float dPx = clothEvalShapeSdf(dPos, uHalf, uShape.x, uShape.y);
    float dM = dPx / pxs;

    float deM = clothEffd(dM, dlM);
    float sp = clothDeffp(dM, dlM);
    float u = clamp(1.0 - deM / lM, 0.0, 1.0);
    float hbM = hM * u * u;

    // 선택·드래그 시 테두리 없이 바깥(0)에서 안쪽으로 스며드는 무채색 그라데이션
    float selGlow = 0.0;
    float sel = clamp((uLiftRaw - 1.02) / 0.14, 0.0, 1.0);
    if (sel > 0.001 && hbM > 0.0001) {
        float edgeFade = smoothstep(0.03, 0.96, hbM / max(hM, 0.0001));
        float2 rel = dPos / max(uHalf, float2(1.0));
        float diag = clamp(0.72 - 0.30 * (rel.x * 0.707 + rel.y * 0.707), 0.28, 1.0);
        selGlow = sel * edgeFade * diag;
    }

    // 2. 볼록 도형(0..8)의 좌상단 사분면 및 좌/상단 외곽은 광원(-x,-y) 방향 자기 차폐(occ) 0
    bool cannotReceiveCastShadow = (uShape.x < 8.5) &&
        ((dPos.x <= 0.0 && dPos.y <= 0.0) || dPos.x <= -uHalf.x || dPos.y <= -uHalf.y);
    if (hbM <= 0.00005 && cannotReceiveCastShadow) {
        return half4(0.0);
    }

    // 3. 해석적 그래디언트: ga = (-2 * h * u / l * sp) * n (HTML 1:1 수식)
    float2 g = float2(0.0);
    if (dM > 0.0 && u > 0.0001 && sp > 0.0001) {
        float dx = clothEvalShapeSdf(dPos + float2(e, 0.0), uHalf, uShape.x, uShape.y) -
                   clothEvalShapeSdf(dPos - float2(e, 0.0), uHalf, uShape.x, uShape.y);
        float dy = clothEvalShapeSdf(dPos + float2(0.0, e), uHalf, uShape.x, uShape.y) -
                   clothEvalShapeSdf(dPos - float2(0.0, e), uHalf, uShape.x, uShape.y);
        float lenN = length(float2(dx, dy));
        if (lenN > 1e-5) {
            float2 n2 = float2(dx, dy) / lenN;
            g = (-2.0 * hM * u / lM * sp) * n2;
        }
    }

    // 미세 직조 질감(HTML mb) — 천이 들린 영역(hbM > 0)에만 페이드 적용
    float2 mb = float2(0.0);
    if (hbM > 0.0002) {
        float weaveScale = 1.9 * (2.0 / max(uDpr, 1.0));
        float2 wv = fragCoord * weaveScale;
        float weaveFade = smoothstep(0.0, 0.08 * hM + 0.0005, hbM);
        mb = (0.007 * weaveFade) * float2(cos(wv.x) * sin(wv.y), sin(wv.x) * cos(wv.y));
    }

    float3 n = normalize(float3(-g - mb, 1.0));
    float diff = dot(n, LIGHT_DIR) - LIGHT_DIR.z;

    // 4. HTML 12-스텝 그림자 레이마칭 (t = i * uSh * 1.34, 품질별 uSteps 6..12)
    float occ = 0.0;
    float gNear = max(dPx, 0.0);
    if (hM > hbM + 0.00002 && !cannotReceiveCastShadow && gNear < 16.0 * uSh + reachPx) {
        float stepScale = 12.0 / max(float(uSteps), 1.0);
        float uShM = uSh / pxs;
        for (int i = 1; i <= 12; i++) {
            if (i > uSteps) break;
            float fi = float(i) * stepScale;
            float tPx = fi * uSh * 1.34;
            float2 spPos = dPos + LIGHT_DIR.xy * tPx;
            float2 spAbs = abs(spPos);
            if (spAbs.x < ext.x && spAbs.y < ext.y) {
                float sdM = clothEvalShapeSdf(spPos, uHalf, uShape.x, uShape.y) / pxs;
                float hSampleM = clothProfMeters(sdM, hM, cM, lbM);
                float tM = tPx / pxs;
                occ = max(occ, max(0.0, (hSampleM - hbM) / (tM + 0.75 * uShM)));
            }
        }
    }
    float sh = 1.0 - occ / (1.0 + 1.15 * occ);

    // 외곽 SDF 등고선 감쇠: 레이어 사각 경계에 도달하기 전에 둥근 등고선을 따라 알파가 0.0으로 완전 소멸
    float outsideD = max(dPx, 0.0);
    float hiOuterFade = 1.0 - smoothstep(reachPx * 0.62, reachPx * 0.98, outsideD);
    float shOuterFade = 1.0 - smoothstep(reachPx * 0.68, reachPx + shSpanPx * 0.88, outsideD);

    // 5. HTML diff 커브 + 라이트/다크 모드별 연속 천 쉐이딩 (프리멀티플라이드 알파 + 미세 디더링)
    float gg = diff < 0.0 ? 0.36 * diff : 0.16 * diff / (1.0 + 1.6 * diff);
    float dither = (clothHash(fragCoord) - 0.5) / 255.0;

    half4 darkOut = half4(0.0);
    if (uB < 0.999) {
        float darkA = clamp((1.0 - sh) * 0.56 + max(-diff, 0.0) * 0.34, 0.0, 0.60) * shOuterFade;
        float hiA = clamp(max(diff, 0.0) * 0.68 + selGlow * 0.24, 0.0, 0.55) * hiOuterFade;
        float sumA = darkA + hiA;
        if (sumA > 0.001) {
            float scaleA = sumA > 0.62 ? (0.62 / sumA) : 1.0;
            float dA = darkA * scaleA;
            float hA = hiA * scaleA;
            float3 hiTint = mix(float3(0.30, 0.31, 0.33), float3(0.86, 0.87, 0.89), clamp(selGlow * 1.25, 0.0, 1.0));
            float3 premul = clamp(float3(0.012, 0.012, 0.016) * dA + hiTint * hA + dither * (dA + hA), 0.0, 1.0);
            darkOut = half4(premul, dA + hA);
        }
        if (uB <= 0.001) {
            return darkOut;
        }
    }

    half4 lightOut = half4(0.0);
    if (uB > 0.001) {
        float shadeMul = (1.0 + min(gg, 0.0)) * (1.0 - 0.34 * (1.0 - sh));
        float darkBoost = mix(0.88, 0.94, uAmbient);
        float hiBoost = mix(3.4, 3.8, uAmbient);
        float darkA = clamp((1.0 - shadeMul) * darkBoost, 0.0, 0.58) * shOuterFade;
        float hiA = clamp(max(gg, 0.0) * hiBoost + selGlow * 0.36, 0.0, 0.56) * hiOuterFade;
        float sumA = darkA + hiA;
        if (sumA > 0.001) {
            float scaleA = sumA > 0.60 ? (0.60 / sumA) : 1.0;
            float dA = darkA * scaleA;
            float hA = hiA * scaleA;
            float3 premul = clamp(float3(0.18, 0.18, 0.18) * dA + float3(1.0, 1.0, 1.0) * hA + dither * (dA + hA), 0.0, 1.0);
            lightOut = half4(premul, dA + hA);
        }
        if (uB >= 0.999) {
            return lightOut;
        }
    }

    return mix(darkOut, lightOut, half(clamp(uB, 0.0, 1.0)));
}
"""
