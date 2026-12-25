package com.example.ui.components

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 다중 도형 공유 천 씬 (`ClothLiftMultiScene`, HTML `FS` + `smx` + `sag` 1:1 구현).
 *
 * - 최대 [ClothLiftPhysicsMath.KMAX] (6개) 도형을 단일 AGSL 셰이더에서 동시 평가한다.
 * - 인접 물체 간 smooth-max 높이·그래디언트 결합(`clothSmx`)과 대향 경계 간 현수선 천 연결부(`sag`)를
 *   실시간으로 렌더링한다.
 * - 도형 드래그로 위치를 이동해 연결부 형성/분리를 확인하고, 탭으로 선택 또는 들림/내림 전환을 수행할 수 있다.
 */
@Composable
fun ClothLiftMultiScene(
    bodies: List<ClothPlateBody>,
    selectedBodyId: Int?,
    onSelectBody: (Int) -> Unit,
    onMoveBody: (id: Int, newCx: Float, newCy: Float) -> Unit,
    onToggleLiftBody: (Int) -> Unit,
    modifier: Modifier = Modifier,
    physics: ClothPhysicsConstants = ClothLiftPhysicsStore.constants,
    quality: ClothQualityPreset = ClothLiftPhysicsStore.quality,
    isDarkTheme: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
    onFrameMetrics: ((fps: Float, frameMs: Float) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val latestBodies by rememberUpdatedState(bodies)
    val latestOnSelect by rememberUpdatedState(onSelectBody)
    val latestOnMove by rememberUpdatedState(onMoveBody)
    val latestOnToggleLift by rememberUpdatedState(onToggleLiftBody)
    val latestOnMetrics by rememberUpdatedState(onFrameMetrics)

    // 드래그 중인 도형 ID 및 HTML `GROW = 1.06` 스케일 보간 상태
    var draggingBodyId by remember { mutableStateOf<Int?>(null) }
    var dragScaleAnim by remember { mutableFloatStateOf(1f) }
    var frameTick by remember { mutableIntStateOf(0) }

    // 드래그 중 1.06x 확대 / 해제 시 1.00x 복귀 (물체 높이 hOf는 불변)
    LaunchedEffect(draggingBodyId) {
        val targetScale = if (draggingBodyId != null) ClothLiftPhysicsMath.GROW else 1f
        var lastNanos = 0L
        while (abs(dragScaleAnim - targetScale) > 0.001f) {
            withFrameNanos { nowNanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0.001f, 0.05f)
                lastNanos = nowNanos
                val k = 1f - kotlin.math.exp(-14f * dt)
                dragScaleAnim += (targetScale - dragScaleAnim) * k
                frameTick++
            }
        }
        dragScaleAnim = targetScale
        frameTick++
    }

    val multiShaderHolder = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ClothLiftMultiAgslHolder.obtainShared()
        } else {
            null
        }
    }

    val derived = remember(physics) { ClothLiftPhysicsMath.clothP(physics) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (isDarkTheme) Color(0xFF090A0B) else Color(0xFFECEAE8))
            .testTag("cloth_lift_multi_scene")
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        // HTML 월드 좌표계 BOX_W = 4.0, BOX_H = 2.5 -> 픽셀/미터 스케일 pxs
        val pxs = min(widthPx / ClothLiftPhysicsMath.BOX_W, heightPx / ClothLiftPhysicsMath.BOX_H)
            .coerceAtLeast(1f)
        val originX = widthPx * 0.5f
        val originY = heightPx * 0.5f

        val toScreenX: (Float) -> Float = { wx -> originX + wx * pxs }
        val toScreenY: (Float) -> Float = { wy -> originY + wy * pxs }
        val toWorldX: (Float) -> Float = { sx -> (sx - originX) / pxs }
        val toWorldY: (Float) -> Float = { sy -> (sy - originY) / pxs }

        fun hitTestBodyId(screenPos: Offset): Int? {
            val wx = toWorldX(screenPos.x)
            val wy = toWorldY(screenPos.y)
            // 역순(위에 그려진 도형 우선) 히트 테스트
            for (i in latestBodies.indices.reversed()) {
                val b = latestBodies[i]
                val dx = wx - b.cx
                val dy = wy - b.cy
                val c = cos(-b.angle)
                val s = sin(-b.angle)
                val lx = (dx * c - dy * s) / max(b.scale, 0.2f)
                val ly = (dx * s + dy * c) / max(b.scale, 0.2f)
                val halfW = if (b.kind == ClothShapeKind.CIRCLE || b.kind == ClothShapeKind.COOKIE || b.kind == ClothShapeKind.FLOWER) 0.625f else 1.0f
                val halfH = 0.625f
                if (abs(lx) <= halfW * 1.08f && abs(ly) <= halfH * 1.08f) {
                    return b.id
                }
            }
            return null
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(pxs, originX, originY) {
                    detectTapGestures(
                        onTap = { pos ->
                            val hitId = hitTestBodyId(pos)
                            if (hitId != null) {
                                latestOnSelect(hitId)
                            }
                        },
                        onDoubleTap = { pos ->
                            val hitId = hitTestBodyId(pos)
                            if (hitId != null) {
                                latestOnSelect(hitId)
                                latestOnToggleLift(hitId)
                            }
                        }
                    )
                }
                .pointerInput(pxs, originX, originY) {
                    var activeId: Int? = null
                    var grabOffsetWx = 0f
                    var grabOffsetWy = 0f
                    detectDragGestures(
                        onDragStart = { startPos ->
                            val hitId = hitTestBodyId(startPos)
                            activeId = hitId
                            draggingBodyId = hitId
                            if (hitId != null) {
                                latestOnSelect(hitId)
                                val b = latestBodies.firstOrNull { it.id == hitId }
                                if (b != null) {
                                    grabOffsetWx = b.cx - toWorldX(startPos.x)
                                    grabOffsetWy = b.cy - toWorldY(startPos.y)
                                }
                            }
                        },
                        onDragEnd = {
                            activeId = null
                            draggingBodyId = null
                        },
                        onDragCancel = {
                            activeId = null
                            draggingBodyId = null
                        },
                        onDrag = { change, _ ->
                            val id = activeId ?: return@detectDragGestures
                            change.consume()
                            val maxWx = ClothLiftPhysicsMath.BOX_W * 0.44f
                            val maxWy = ClothLiftPhysicsMath.BOX_H * 0.42f
                            val nx = (toWorldX(change.position.x) + grabOffsetWx).coerceIn(-maxWx, maxWx)
                            val ny = (toWorldY(change.position.y) + grabOffsetWy).coerceIn(-maxWy, maxWy)
                            latestOnMove(id, nx, ny)
                        }
                    )
                }
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick
            val drawStartNs = System.nanoTime()

            val effectiveBodies = bodies.take(ClothLiftPhysicsMath.KMAX).map { b ->
                if (b.id == draggingBodyId) b.copy(scale = b.scale * dragScaleAnim) else b
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && multiShaderHolder != null) {
                multiShaderHolder.draw(
                    drawScope = this,
                    width = size.width,
                    height = size.height,
                    bodies = effectiveBodies,
                    originX = originX,
                    originY = originY,
                    pxs = pxs,
                    physics = physics,
                    derived = derived,
                    uB = if (isDarkTheme) 0f else 1f,
                    dpr = density.density,
                    shadowSteps = quality.shadowSteps
                )
            } else {
                drawMultiSceneFallback(
                    bodies = effectiveBodies,
                    originX = originX,
                    originY = originY,
                    pxs = pxs,
                    physics = physics,
                    derived = derived,
                    isDarkTheme = isDarkTheme
                )
            }

            // 선택된 도형 표시용 미세 점선 링 (UI 피드백)
            val sel = effectiveBodies.firstOrNull { it.id == selectedBodyId }
            if (sel != null) {
                val sx = toScreenX(sel.cx)
                val sy = toScreenY(sel.cy)
                val dims = plateHalfDimsPx(sel.kind, sel.scale, pxs)
                val outlinePath = Path()
                buildShapePathInto(
                    path = outlinePath,
                    type = sel.kind.shaderType.toFloat(),
                    cx = sx,
                    cy = sy,
                    hw = dims.first,
                    hh = dims.second,
                    param = plateShapeParamPx(sel.kind, sel.scale, pxs)
                )
                rotate(degrees = Math.toDegrees(sel.angle.toDouble()).toFloat(), pivot = Offset(sx, sy)) {
                    drawPath(
                        path = outlinePath,
                        color = if (isDarkTheme) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.22f),
                        style = Stroke(width = 1.5f * density.density)
                    )
                }
            }

            val elapsedMs = (System.nanoTime() - drawStartNs) / 1_000_000f
            val estFps = if (elapsedMs > 0.1f) min(120f, 1000f / max(elapsedMs, 8.33f)) else 120f
            latestOnMetrics?.invoke(estFps, elapsedMs)
        }

        // HTML 라벨 페이드인: q = clamp((hOf(b)/CL.HMAX - 0.55)/0.45, 0, 1); op = smooth(q)
        bodies.take(ClothLiftPhysicsMath.KMAX).forEach { b ->
            val op = ClothLiftPhysicsMath.labelOpacityForLift(b.liftH)
            if (op > 0.01f) {
                val sx = toScreenX(b.cx)
                val sy = toScreenY(b.cy)
                val labelColor = if (isDarkTheme) {
                    Color(0xFFE6E6E6).copy(alpha = op * 0.85f)
                } else {
                    Color(0xFF2B2A28).copy(alpha = op * 0.78f)
                }
                Text(
                    text = b.label,
                    color = labelColor,
                    fontSize = 11.sp,
                    fontWeight = if (b.id == selectedBodyId) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (sx - 34.dp.toPx()).roundToInt(),
                                y = (sy - 9.dp.toPx()).roundToInt()
                            )
                        }
                        .graphicsLayer { alpha = op }
                )
            }
        }
    }
}

private fun plateHalfDimsPx(kind: ClothShapeKind, scale: Float, pxs: Float): Pair<Float, Float> {
    val s = scale * pxs
    return when (kind) {
        ClothShapeKind.CIRCLE -> (0.625f * s) to (0.625f * s)
        ClothShapeKind.COOKIE -> (0.58f * s) to (0.58f * s)
        ClothShapeKind.FLOWER -> (0.50f * s) to (0.50f * s)
        else -> (1.0f * s) to (0.625f * s)
    }
}

private fun plateShapeParamPx(kind: ClothShapeKind, scale: Float, pxs: Float): Float {
    val s = scale * pxs
    return when (kind) {
        ClothShapeKind.RRECT -> 0.30f * s
        ClothShapeKind.CAPSULE -> 0.625f * s
        ClothShapeKind.CUT -> 0.35f * s
        ClothShapeKind.FLOWER -> 5f
        else -> 0f
    }
}

/**
 * API 24~32 기기용 다중 도형 씬 Canvas 폴백 렌더러 (개별 윤곽 음영 + 인접 연결부 브릿지 근사).
 */
private fun DrawScope.drawMultiSceneFallback(
    bodies: List<ClothPlateBody>,
    originX: Float,
    originY: Float,
    pxs: Float,
    physics: ClothPhysicsConstants,
    derived: ClothPhysicsDerived,
    isDarkTheme: Boolean,
) {
    val bg = if (isDarkTheme) Color(0xFF090A0B) else Color(0xFFEEECE9)
    drawRect(color = bg)

    val lgPx = min(derived.lgMax, ClothLiftPhysicsMath.R_MAX) * pxs
    val hiCol = if (isDarkTheme) Color(0xFF34363A) else Color.White
    val shCol = if (isDarkTheme) Color.Black else Color(0xFF8C8985)

    // 1. 인접 도형 쌍 간 현수선 브릿지 근사(sag)
    for (i in bodies.indices) {
        val a = bodies[i]
        if (a.liftH <= 0.05f) continue
        val ax = originX + a.cx * pxs
        val ay = originY + a.cy * pxs
        for (j in i + 1 until bodies.size) {
            val b = bodies[j]
            if (b.liftH <= 0.05f) continue
            val bx = originX + b.cx * pxs
            val by = originY + b.cy * pxs
            val dist = hypot(bx - ax, by - ay)
            if (dist < (1.6f * pxs + lgPx * 2f) && dist > 4f) {
                val bridgeAlpha = (1f - dist / (1.6f * pxs + lgPx * 2f)).coerceIn(0f, 1f) * 0.25f * min(a.liftH, b.liftH)
                drawLine(
                    color = hiCol.copy(alpha = bridgeAlpha),
                    start = Offset(ax, ay),
                    end = Offset(bx, by),
                    strokeWidth = lgPx * 0.85f
                )
            }
        }
    }

    // 2. 개별 도형 그림자 및 융기 본체
    bodies.forEach { b ->
        if (b.liftH <= 0.01f) return@forEach
        val sx = originX + b.cx * pxs
        val sy = originY + b.cy * pxs
        val (hw, hh) = plateHalfDimsPx(b.kind, b.scale, pxs)
        val param = plateShapeParamPx(b.kind, b.scale, pxs)
        val hFrac = (ClothLiftPhysicsMath.hOf(b.liftH, physics) / ClothPhysicsConstants.DEFAULT.heightMax).coerceIn(0f, 2f)
        val shift = lgPx * 0.28f * min(hFrac, 1.4f)

        rotate(degrees = Math.toDegrees(b.angle.toDouble()).toFloat(), pivot = Offset(sx, sy)) {
            val shPath = Path()
            buildShapePathInto(shPath, b.kind.shaderType.toFloat(), sx + shift, sy + shift, hw + lgPx * 0.25f, hh + lgPx * 0.25f, param)
            drawPath(shPath, color = shCol.copy(alpha = if (isDarkTheme) 0.42f else 0.16f))

            val bodyPath = Path()
            buildShapePathInto(bodyPath, b.kind.shaderType.toFloat(), sx, sy, hw, hh, param)
            drawPath(
                bodyPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        hiCol.copy(alpha = if (isDarkTheme) 0.22f else 0.85f),
                        bg.copy(alpha = 0.95f)
                    ),
                    start = Offset(sx - hw, sy - hh),
                    end = Offset(sx + hw, sy + hh)
                )
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ClothLiftMultiAgslHolder(private val shader: RuntimeShader) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.shader = this@ClothLiftMultiAgslHolder.shader
    }

    fun draw(
        drawScope: DrawScope,
        width: Float,
        height: Float,
        bodies: List<ClothPlateBody>,
        originX: Float,
        originY: Float,
        pxs: Float,
        physics: ClothPhysicsConstants,
        derived: ClothPhysicsDerived,
        uB: Float,
        dpr: Float,
        shadowSteps: Int,
    ) {
        if (width <= 0f || height <= 0f) return

        shader.setFloatUniform("uRes", width, height)
        val uSh = 0.016f * 0.625f * pxs
        shader.setFloatUniform("uPhys", derived.c, derived.lb, pxs, uSh)
        shader.setFloatUniform("uB", uB.coerceIn(0f, 1f))
        shader.setFloatUniform("uDpr", dpr)
        shader.setIntUniform("uSteps", shadowSteps.coerceIn(4, 12))

        for (i in 0 until ClothLiftPhysicsMath.KMAX) {
            val posName = "uP$i"
            val shpName = "uS$i"
            val hName = "uH$i"
            val b = bodies.getOrNull(i)
            if (b != null && b.liftH > 0.001f) {
                val hM = ClothLiftPhysicsMath.hOf(b.liftH, physics)
                val lM = min(ClothLiftPhysicsMath.lgOf(hM, derived.c), ClothLiftPhysicsMath.R_MAX)
                val dlM = ClothLiftPhysicsMath.deltaOf(lM, derived)
                val cxPx = originX + b.cx * pxs
                val cyPx = originY + b.cy * pxs
                val (hw, hh) = plateHalfDimsPx(b.kind, b.scale, pxs)
                val paramPx = plateShapeParamPx(b.kind, b.scale, pxs)
                shader.setFloatUniform(posName, cxPx, cyPx, cos(b.angle), sin(b.angle))
                shader.setFloatUniform(shpName, hw, hh, b.kind.shaderType.toFloat(), paramPx)
                shader.setFloatUniform(hName, hM, lM, dlM, 1f)
            } else {
                shader.setFloatUniform(posName, 0f, 0f, 1f, 0f)
                shader.setFloatUniform(shpName, 1f, 1f, 0f, 0f)
                shader.setFloatUniform(hName, 0f, 0.01f, 0f, 0f)
            }
        }

        drawScope.drawContext.canvas.nativeCanvas.drawRect(0f, 0f, width, height, paint)
    }

    companion object {
        @Volatile
        private var shared: ClothLiftMultiAgslHolder? = null

        @Volatile
        private var failed: Boolean = false

        fun obtainShared(): ClothLiftMultiAgslHolder? {
            shared?.let { return it }
            if (failed) return null
            synchronized(this) {
                shared?.let { return it }
                if (failed) return null
                return runCatching {
                    ClothLiftMultiAgslHolder(RuntimeShader(CLOTH_LIFT_MULTI_AGSL_SOURCE))
                }.onSuccess {
                    shared = it
                }.onFailure {
                    failed = true
                }.getOrNull()
            }
        }
    }
}

/**
 * HTML `FS` 다중 도형(KM = 6) 1:1 AGSL 셰이더:
 * - 개별 물체 높이/해석적 그래디언트 (`effd`, `deffp`, `w = h*(1-de/l)^2`)
 * - 다중 물체 smooth-max 결합 (`clothSmx`)
 * - 인접 대향 판 쌍 사이 현수선 천 연결부 (`sag` + 해석적 그래디언트 `gs`)
 * - 12스텝 그림자 레이마칭(`t = i * uSh * 1.34`), 미세 직조(`mb`), `cloth`/`dark` 톤매핑, `hash` 디더링
 */
internal const val CLOTH_LIFT_MULTI_AGSL_SOURCE = """
uniform float2 uRes;
uniform float4 uPhys; // x=c(1/m), y=lb(m), z=pxs, w=uSh
uniform float uB;
uniform float uDpr;
uniform int uSteps;

uniform float4 uP0; uniform float4 uS0; uniform float4 uH0;
uniform float4 uP1; uniform float4 uS1; uniform float4 uH1;
uniform float4 uP2; uniform float4 uS2; uniform float4 uH2;
uniform float4 uP3; uniform float4 uS3; uniform float4 uH3;
uniform float4 uP4; uniform float4 uS4; uniform float4 uH4;
uniform float4 uP5; uniform float4 uS5; uniform float4 uH5;
""" + com.example.ui.theme.CLOTH_COMMON_AGSL + """
float4 getP(int i) {
    if (i == 0) return uP0;
    if (i == 1) return uP1;
    if (i == 2) return uP2;
    if (i == 3) return uP3;
    if (i == 4) return uP4;
    return uP5;
}

float4 getS(int i) {
    if (i == 0) return uS0;
    if (i == 1) return uS1;
    if (i == 2) return uS2;
    if (i == 3) return uS3;
    if (i == 4) return uS4;
    return uS5;
}

float4 getH(int i) {
    if (i == 0) return uH0;
    if (i == 1) return uH1;
    if (i == 2) return uH2;
    if (i == 3) return uH3;
    if (i == 4) return uH4;
    return uH5;
}

float evalPlateSdfPx(float2 f, float4 pos, float4 shp) {
    float2 d = f - pos.xy;
    float2 q = float2(d.x * pos.z + d.y * pos.w, -d.x * pos.w + d.y * pos.z);
    return clothEvalShapeSdf(q, shp.xy, shp.z, shp.w);
}

// HTML hgt(f): 그림자 레이마칭용 높이 전용 평가기 (개별 + pairwise sag 포함)
float hgtMulti(float2 f) {
    float cM = max(uPhys.x, 0.0001);
    float pxs = max(uPhys.z, 1.0);
    float e = max(1.0, uDpr * 0.5);

    float dk[6];
    float ek[6];
    float hk[6];
    float lk[6];
    float2 nk[6];
    float ak[6];

    float best = 0.0;
    for (int i = 0; i < 6; i++) {
        float4 hv = getH(i);
        ak[i] = 0.0;
        dk[i] = 0.0; ek[i] = 0.0; hk[i] = 0.0; lk[i] = 0.0; nk[i] = float2(0.0);
        if (hv.w < 0.5 || hv.x < 0.0001) continue;

        float4 pv = getP(i);
        float4 sv = getS(i);
        float dPx = evalPlateSdfPx(f, pv, sv);
        float dM = dPx / pxs;
        float deM = clothEffd(dM, hv.z);
        float u = clamp(1.0 - deM / max(hv.y, 0.0001), 0.0, 1.0);
        float a = hv.x * u * u;

        float2 n2 = float2(0.0);
        if (dPx > -e && dM < hv.y * 1.4) {
            float gx = evalPlateSdfPx(f + float2(e, 0.0), pv, sv) - evalPlateSdfPx(f - float2(e, 0.0), pv, sv);
            float gy = evalPlateSdfPx(f + float2(0.0, e), pv, sv) - evalPlateSdfPx(f - float2(0.0, e), pv, sv);
            float gl = length(float2(gx, gy));
            if (gl > 1e-5) n2 = float2(gx, gy) / gl;
        }

        dk[i] = dM;
        ek[i] = deM;
        hk[i] = hv.x;
        lk[i] = hv.y;
        nk[i] = n2;
        ak[i] = 1.0;

        if (best > 0.0 && a > 0.0) {
            float mx = max(best, a);
            float m1 = max(mx, 0.001);
            float kv = 0.06 * m1;
            float tv = max(kv - abs(best - a), 0.0) / kv;
            best = mx + tv * tv * kv * 0.25;
        } else {
            best = max(best, a);
        }
    }

    for (int i = 0; i < 6; i++) {
        if (ak[i] < 0.5 || dk[i] < 0.0) continue;
        for (int j = 0; j < 6; j++) {
            if (j <= i) continue;
            if (ak[j] < 0.5 || dk[j] < 0.0) continue;
            float dA = ek[i];
            float dB = ek[j];
            float g = dA + dB;
            if (g < 0.001 || g > lk[i] + lk[j]) continue;
            float2 v = dk[i] * nk[i] - dk[j] * nk[j];
            float vl = length(v);
            if (vl < 0.001) continue;
            float2 uu = v / vl;
            float gam = clamp(dot(uu, nk[i]) - dot(uu, nk[j]) - 1.0, 0.0, 1.0);
            float beta = clamp((-dot(nk[i], nk[j]) - 0.2) / 0.8, 0.0, 1.0) * gam;
            if (beta <= 0.0) continue;
            float sag = beta * ((hk[i] * dB + hk[j] * dA) / g - 0.5 * cM * dA * dB);
            if (sag > 0.0) {
                if (best > 0.0) {
                    float mx = max(best, sag);
                    float m1 = max(mx, 0.001);
                    float kv = 0.06 * m1;
                    float tv = max(kv - abs(best - sag), 0.0) / kv;
                    best = mx + tv * tv * kv * 0.25;
                } else {
                    best = sag;
                }
            }
        }
    }
    return best;
}

half4 main(float2 fragCoord) {
    float cM = max(uPhys.x, 0.0001);
    float pxs = max(uPhys.z, 1.0);
    float uSh = max(uPhys.w, 1.0);
    float e = max(1.0, uDpr * 0.5);

    float dk[6];
    float ek[6];
    float hk[6];
    float lk[6];
    float sk[6];
    float2 nk[6];
    float ak[6];

    float best = 0.0;
    float2 G = float2(0.0);
    float gNear = 1e6;

    for (int i = 0; i < 6; i++) {
        float4 hv = getH(i);
        ak[i] = 0.0;
        dk[i] = 0.0; ek[i] = 0.0; hk[i] = 0.0; lk[i] = 0.0; sk[i] = 0.0; nk[i] = float2(0.0);
        if (hv.w < 0.5 || hv.x < 0.0001) continue;

        float4 pv = getP(i);
        float4 sv = getS(i);
        float dPx = evalPlateSdfPx(fragCoord, pv, sv);
        float dM = dPx / pxs;
        gNear = min(gNear, max(dPx, 0.0));

        float deM = clothEffd(dM, hv.z);
        float sp = clothDeffp(dM, hv.z);
        float lM = max(hv.y, 0.0001);
        float u = clamp(1.0 - deM / lM, 0.0, 1.0);
        float a = hv.x * u * u;

        float2 n2 = float2(0.0);
        if (dPx > -e && dM < lM * 1.5) {
            float gx = evalPlateSdfPx(fragCoord + float2(e, 0.0), pv, sv) - evalPlateSdfPx(fragCoord - float2(e, 0.0), pv, sv);
            float gy = evalPlateSdfPx(fragCoord + float2(0.0, e), pv, sv) - evalPlateSdfPx(fragCoord - float2(0.0, e), pv, sv);
            float gl = length(float2(gx, gy));
            if (gl > 1e-5) n2 = float2(gx, gy) / gl;
        }
        float2 ga = (-2.0 * hv.x * u / lM * sp) * n2;

        dk[i] = dM;
        ek[i] = deM;
        hk[i] = hv.x;
        lk[i] = lM;
        sk[i] = sp;
        nk[i] = n2;
        ak[i] = 1.0;

        if (best > 0.0 && a > 0.0) {
            float3 res = clothSmx(best, G, a, ga);
            best = res.x;
            G = res.yz;
        } else if (a > best) {
            best = a;
            G = ga;
        }
    }

    // HTML pairwise sag (인접 대향 판 쌍 사이 현수선 천 연결부)
    for (int i = 0; i < 6; i++) {
        if (ak[i] < 0.5 || dk[i] < 0.0) continue;
        for (int j = 0; j < 6; j++) {
            if (j <= i) continue;
            if (ak[j] < 0.5 || dk[j] < 0.0) continue;

            float dA = ek[i];
            float dB = ek[j];
            float g = dA + dB;
            if (g < 0.001 || g > lk[i] + lk[j]) continue;

            float2 v = dk[i] * nk[i] - dk[j] * nk[j];
            float vl = length(v);
            if (vl < 0.001) continue;
            float2 uu = v / vl;
            float gam = clamp(dot(uu, nk[i]) - dot(uu, nk[j]) - 1.0, 0.0, 1.0);
            float beta = clamp((-dot(nk[i], nk[j]) - 0.2) / 0.8, 0.0, 1.0) * gam;
            if (beta <= 0.0) continue;

            float sag = beta * ((hk[i] * dB + hk[j] * dA) / g - 0.5 * cM * dA * dB);
            if (sag > 0.0) {
                float gaS = dB * (hk[j] - hk[i]) / (g * g) - 0.5 * cM * dB;
                float gbS = dA * (hk[i] - hk[j]) / (g * g) - 0.5 * cM * dA;
                float2 gs = beta * (gaS * sk[i] * nk[i] + gbS * sk[j] * nk[j]);
                if (best > 0.0) {
                    float3 res = clothSmx(best, G, sag, gs);
                    best = res.x;
                    G = res.yz;
                } else {
                    best = sag;
                    G = gs;
                }
            }
        }
    }

    float hb = best;

    // HTML weave perturbation (mb)
    float weaveScale = 1.9 * (2.0 / max(uDpr, 1.0));
    float2 wv = fragCoord * weaveScale;
    float2 mb = 0.01 * float2(cos(wv.x) * sin(wv.y), sin(wv.x) * cos(wv.y));

    float3 n = normalize(float3(-G - mb, 1.0));
    float diff = dot(n, LIGHT_DIR) - LIGHT_DIR.z;

    // HTML 12-step shadow raymarch (t = float(i) * uSh * 1.34)
    float occ = 0.0;
    if (gNear < 16.0 * uSh) {
        float stepScale = 12.0 / max(float(uSteps), 1.0);
        float uShM = uSh / pxs;
        for (int i = 1; i <= 12; i++) {
            if (i > uSteps) break;
            float tPx = float(i) * stepScale * uSh * 1.34;
            float hs = hgtMulti(fragCoord + LIGHT_DIR.xy * tPx);
            float tM = tPx / pxs;
            occ = max(occ, max(0.0, (hs - hb) / (tM + 0.75 * uShM)));
        }
    }
    float sh = 1.0 - occ / (1.0 + 1.15 * occ);

    // HTML diffuse curve & cloth/dark shading + hash dither
    float gg = diff < 0.0 ? 0.36 * diff : 0.16 * diff / (1.0 + 1.6 * diff);
    float lf = dot(fragCoord / max(uRes, float2(1.0)) - 0.5, float2(-0.7, -0.7));

    float3 cloth = float3(0.945, 0.94, 0.935) * (0.98 + gg) * (1.0 - 0.34 * (1.0 - sh)) * (1.0 + 0.10 * lf);
    float3 hi = max(cloth - 0.9, 0.0);
    cloth = min(cloth, float3(0.9)) + hi / (1.0 + 10.0 * hi);

    float3 dark = (float3(0.035, 0.037, 0.04) + float3(0.16, 0.17, 0.18) * max(diff, 0.0)) * (1.0 - 0.5 * (1.0 - sh));

    float3 outCol = mix(dark, cloth, clamp(uB, 0.0, 1.0)) + (clothHash(fragCoord) - 0.5) / 255.0;
    return half4(clamp(outCol, 0.0, 1.0), 1.0);
}
"""
