package com.example.ui.components

import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 2D 평면 좌표 (1d = 1m).
 */
@Immutable
data class ClothVec2(
    val x: Float,
    val y: Float,
)

/**
 * HTML `SHAPES` 11종 1:1 도형 열거형.
 * 셰이더 `shapeCode`와 정확히 1:1로 대응한다.
 */
enum class ClothShapeKind(
    val key: String,
    val labelKo: String,
    val shaderType: Int,
) {
    CIRCLE("circle", "원", 0),
    RRECT("rrect", "둥근 사각형", 1),
    SQUIRCLE("squircle", "스퀘어클", 2),
    CAPSULE("capsule", "알약", 3),
    ELLIPSE("ellipse", "타원", 4),
    RECT("rect", "직사각형", 5),
    CUT("cut", "모서리 깎기", 6),
    DIAMOND("diamond", "마름모", 7),
    HEX("hex", "육각형", 8),
    COOKIE("cookie", "쿠키 9", 9),
    FLOWER("flower", "꽃", 10);

    companion object {
        fun fromKey(key: String?): ClothShapeKind =
            entries.firstOrNull { it.key == key } ?: CIRCLE
    }
}

/**
 * 다중 도형 씬(`ClothLiftMultiScene`) 및 융기 폭 측정(`measureBody`)용 물체 모델.
 */
@Immutable
data class ClothPlateBody(
    val id: Int,
    val kind: ClothShapeKind,
    val cx: Float,
    val cy: Float,
    val angle: Float = 0f,
    val scale: Float = 1f,
    /** 정규화 리프트 높이 H ∈ [0, 1]. 실제 물체 높이 h = CL.HMAX * liftH */
    val liftH: Float = 1f,
    val targetH: Float = 1f,
    val label: String = kind.labelKo,
)

/**
 * `ringDistP(px, py, ring)` 결과: 부호 있는 거리 d (내부 < 0, 외부 > 0) 및 바깥쪽 단위 법선 (nx, ny).
 */
@Immutable
data class ClothRingDist(
    val dist: Float,
    val nx: Float,
    val ny: Float,
)

/**
 * `measureBody()` 집계 구간 (외곽 / 연결부 / 직선 / 곡선).
 */
@Immutable
data class ClothMeasureAgg(
    val minVal: Float = Float.POSITIVE_INFINITY,
    val maxVal: Float = 0f,
    val sum: Float = 0f,
    val count: Int = 0,
) {
    val mean: Float get() = if (count > 0) sum / count else 0f
    val hasSamples: Boolean get() = count > 0

    fun record(v: Float): ClothMeasureAgg = ClothMeasureAgg(
        minVal = min(minVal, v),
        maxVal = max(maxVal, v),
        sum = sum + v,
        count = count + 1,
    )
}

/**
 * HTML `measureBody()` 반환 결과.
 */
@Immutable
data class ClothMeasureResult(
    val bodyId: Int,
    val kind: ClothShapeKind,
    val h: Float,
    val lgTheory: Float,
    val outer: ClothMeasureAgg,
    val conn: ClothMeasureAgg,
    val straight: ClothMeasureAgg,
    val curved: ClothMeasureAgg,
    val wp: Float,
    val lp: Float,
    val wt: Float,
    val lt: Float,
    val clipped: Boolean,
)

/**
 * HTML `SHAPES`, `polyRR`, `resample`, `chaikin`, `outlineOf`, `ringDistP`, `clothH`, `measureBody`
 * 및 `updateMeasure` 1:1 구현.
 */
object ClothLiftMeasurement {

    /** HTML `sp(v, p) = sign(v) * |v|^p` */
    fun sp(v: Float, p: Float): Float = sign(v) * abs(v).pow(p)

    /** HTML `par(fn, n)` */
    fun par(n: Int, fn: (Float) -> ClothVec2): List<ClothVec2> {
        val out = ArrayList<ClothVec2>(n)
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until n) {
            out.add(fn(twoPi * i / n))
        }
        return out
    }

    /** HTML `polar(base, amp, k, n=48)` */
    fun polar(base: Float, amp: Float, k: Int, n: Int = 48): List<ClothVec2> =
        par(n) { t ->
            val r = base + amp * cos(k * t)
            ClothVec2(r * cos(t), r * sin(t))
        }

    /**
     * HTML `polyRR(a, b, r, n)`:
     * 반폭 a, 반높이 b, 코너 반경 r, 코너당 분할 수 n의 닫힌 다각형.
     */
    fun polyRR(a: Float, b: Float, r: Float, n: Int): List<ClothVec2> {
        if (r <= 0f || n <= 0) {
            return listOf(
                ClothVec2(-a, -b),
                ClothVec2(a, -b),
                ClothVec2(a, b),
                ClothVec2(-a, b),
            )
        }
        val rc = min(r, min(a, b))
        val cx = a - rc
        val cy = b - rc
        val corners = arrayOf(
            floatArrayOf(cx, -cy, -PI.toFloat() / 2f, 0f),
            floatArrayOf(cx, cy, 0f, PI.toFloat() / 2f),
            floatArrayOf(-cx, cy, PI.toFloat() / 2f, PI.toFloat()),
            floatArrayOf(-cx, -cy, PI.toFloat(), 1.5f * PI.toFloat()),
        )
        val out = ArrayList<ClothVec2>(4 * (n + 1))
        for (corner in corners) {
            val ox = corner[0]
            val oy = corner[1]
            val a0 = corner[2]
            val a1 = corner[3]
            for (i in 0..n) {
                val th = a0 + (a1 - a0) * i / n
                val px = ox + rc * cos(th)
                val py = oy + rc * sin(th)
                if (out.isEmpty() || hypot(px - out.last().x, py - out.last().y) > 1e-4f) {
                    out.add(ClothVec2(px, py))
                }
            }
        }
        if (out.size > 1 && hypot(out.first().x - out.last().x, out.first().y - out.last().y) < 1e-4f) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    /** HTML `SHAPES[kind]` 원형 다각형 (1d = 1m 기준) */
    fun shapePolygon(kind: ClothShapeKind): List<ClothVec2> = when (kind) {
        ClothShapeKind.CIRCLE -> par(48) { t -> ClothVec2(0.625f * cos(t), 0.625f * sin(t)) }
        ClothShapeKind.RRECT -> polyRR(1f, 0.625f, 0.3f, 10)
        ClothShapeKind.SQUIRCLE -> par(48) { t -> ClothVec2(sp(cos(t), 0.4f), 0.625f * sp(sin(t), 0.4f)) }
        ClothShapeKind.CAPSULE -> polyRR(1f, 0.625f, 0.625f, 12)
        ClothShapeKind.ELLIPSE -> par(48) { t -> ClothVec2(cos(t), 0.625f * sin(t)) }
        ClothShapeKind.RECT -> polyRR(1f, 0.625f, 0f, 0)
        ClothShapeKind.CUT -> polyRR(1f, 0.625f, 0.35f, 1)
        ClothShapeKind.DIAMOND -> listOf(
            ClothVec2(0f, -0.625f),
            ClothVec2(1f, 0f),
            ClothVec2(0f, 0.625f),
            ClothVec2(-1f, 0f),
        )
        ClothShapeKind.HEX -> listOf(
            ClothVec2(0.5f, -0.625f),
            ClothVec2(1f, 0f),
            ClothVec2(0.5f, 0.625f),
            ClothVec2(-0.5f, 0.625f),
            ClothVec2(-1f, 0f),
            ClothVec2(-0.5f, -0.625f),
        )
        ClothShapeKind.COOKIE -> polar(0.58f, 0.07f, 9, 54)
        ClothShapeKind.FLOWER -> polar(0.50f, 0.22f, 5, 50)
    }

    /** HTML `resample(pts, step)` */
    fun resample(pts: List<ClothVec2>, step: Float): List<ClothVec2> {
        if (pts.size < 3 || step <= 1e-5f) return pts
        val out = ArrayList<ClothVec2>()
        val n = pts.size
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            val d = hypot(b.x - a.x, b.y - a.y)
            val segs = max(1, ceil(d / step).toInt())
            for (k in 0 until segs) {
                val t = k.toFloat() / segs
                out.add(ClothVec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        return out
    }

    /** HTML `chaikin(pts, it)` */
    fun chaikin(pts: List<ClothVec2>, iterations: Int): List<ClothVec2> {
        var cur = pts
        repeat(iterations.coerceAtLeast(0)) {
            if (cur.size < 3) return cur
            val next = ArrayList<ClothVec2>(cur.size * 2)
            val n = cur.size
            for (i in 0 until n) {
                val a = cur[i]
                val b = cur[(i + 1) % n]
                next.add(ClothVec2(0.75f * a.x + 0.25f * b.x, 0.75f * a.y + 0.25f * b.y))
                next.add(ClothVec2(0.25f * a.x + 0.75f * b.x, 0.25f * a.y + 0.75f * b.y))
            }
            cur = next
        }
        return cur
    }

    /** HTML `outlineOf(body, h0)` — 월드 좌표계(1d = 1m)로 변환된 닫힌 윤곽선 */
    fun outlineOf(body: ClothPlateBody, h0: Float = 0.10f): List<ClothVec2> {
        val base = shapePolygon(body.kind)
        val resampled = resample(base, max(h0 * 0.65f, 0.04f))
        val c = cos(body.angle)
        val s = sin(body.angle)
        val sc = body.scale
        return resampled.map { p ->
            val sx = p.x * sc
            val sy = p.y * sc
            ClothVec2(
                x = body.cx + sx * c - sy * s,
                y = body.cy + sx * s + sy * c,
            )
        }
    }

    /**
     * HTML `ringDistP(px, py, ring)`:
     * 닫힌 다각형 `ring`에 대한 부호 있는 거리 d (내부 < 0, 외부 > 0) 및 바깥쪽 단위 법선 (nx, ny).
     */
    fun ringDistP(px: Float, py: Float, ring: List<ClothVec2>): ClothRingDist {
        val n = ring.size
        if (n < 3) return ClothRingDist(1e6f, 0f, -1f)

        var bestD2 = Float.POSITIVE_INFINITY
        var bestQx = 0f
        var bestQy = 0f
        var inside = false

        var j = n - 1
        for (i in 0 until n) {
            val a = ring[i]
            val b = ring[j]

            // Even-odd ray casting for inside test
            if (((a.y > py) != (b.y > py)) &&
                (px < (b.x - a.x) * (py - a.y) / (b.y - a.y + 1e-12f) + a.x)
            ) {
                inside = !inside
            }

            // Closest point on segment b -> a
            val ex = a.x - b.x
            val ey = a.y - b.y
            val l2 = ex * ex + ey * ey
            val t = if (l2 > 1e-12f) {
                (((px - b.x) * ex + (py - b.y) * ey) / l2).coerceIn(0f, 1f)
            } else {
                0f
            }
            val qx = b.x + ex * t
            val qy = b.y + ey * t
            val dx = px - qx
            val dy = py - qy
            val d2 = dx * dx + dy * dy
            if (d2 < bestD2) {
                bestD2 = d2
                bestQx = qx
                bestQy = qy
            }
            j = i
        }

        val distAbs = sqrt(bestD2)
        val signVal = if (inside) -1f else 1f
        val d = signVal * distAbs
        val vx = px - bestQx
        val vy = py - bestQy
        val vl = hypot(vx, vy)
        val nx: Float
        val ny: Float
        if (vl > 1e-6f) {
            nx = (vx / vl) * signVal
            ny = (vy / vl) * signVal
        } else {
            nx = 0f
            ny = -1f
        }
        return ClothRingDist(dist = d, nx = nx, ny = ny)
    }

    /**
     * HTML `clothH(px, py, bodies, mask, P, cl, outlines)`:
     * 단일 물체 `prof` + 다중 물체 `smaxv` + 대향 물체 쌍 사이 `sag` 현수선 연결부까지
     * 정확히 1:1 CPU 계산한다.
     */
    fun clothH(
        px: Float,
        py: Float,
        bodies: List<ClothPlateBody>,
        activeMask: BooleanArray,
        derived: ClothPhysicsDerived,
        cl: ClothPhysicsConstants,
        outlines: List<List<ClothVec2>>,
    ): Float {
        val n = min(bodies.size, outlines.size)
        val dk = FloatArray(n)
        val ek = FloatArray(n)
        val hk = FloatArray(n)
        val lk = FloatArray(n)
        val nkx = FloatArray(n)
        val nky = FloatArray(n)
        var activeCount = 0
        val activeIdx = IntArray(n)

        var best = 0f
        for (i in 0 until n) {
            if (!activeMask[i]) continue
            val b = bodies[i]
            val h = ClothLiftPhysicsMath.hOf(b.liftH, cl)
            if (h < 1e-4f) continue
            val l = ClothLiftPhysicsMath.lgOf(h, derived.c)
            if (l < 1e-4f) continue
            val rd = ringDistP(px, py, outlines[i])
            val dl = ClothLiftPhysicsMath.deltaOf(l, derived)
            val de = ClothLiftPhysicsMath.effd(rd.dist, dl)
            val u = (1f - de / l).coerceIn(0f, 1f)
            val a = h * u * u

            dk[i] = rd.dist
            ek[i] = de
            hk[i] = h
            lk[i] = l
            nkx[i] = rd.nx
            nky[i] = rd.ny
            activeIdx[activeCount++] = i

            best = if (best > 0f && a > 0f) {
                ClothLiftPhysicsMath.smaxv(best, a)
            } else {
                max(best, a)
            }
        }

        // HTML pairwise inter-plate catenary cloth bridge (`sag`)
        for (ai in 0 until activeCount) {
            val i = activeIdx[ai]
            if (dk[i] < 0f) continue
            for (aj in ai + 1 until activeCount) {
                val j = activeIdx[aj]
                if (dk[j] < 0f) continue

                val dA = ek[i]
                val dB = ek[j]
                val g = dA + dB
                if (g < 1e-3f || g > lk[i] + lk[j]) continue

                val vx = dk[i] * nkx[i] - dk[j] * nkx[j]
                val vy = dk[i] * nky[i] - dk[j] * nky[j]
                val vl = hypot(vx, vy)
                if (vl < 1e-3f) continue
                val uux = vx / vl
                val uuy = vy / vl

                val gam = (uux * nkx[i] + uuy * nky[i] - (uux * nkx[j] + uuy * nky[j]) - 1f)
                    .coerceIn(0f, 1f)
                val dotN = nkx[i] * nkx[j] + nky[i] * nky[j]
                val beta = ((-dotN - 0.2f) / 0.8f).coerceIn(0f, 1f) * gam
                if (beta <= 0f) continue

                val sag = beta * ((hk[i] * dB + hk[j] * dA) / g - 0.5f * derived.c * dA * dB)
                if (sag > 0f) {
                    best = if (best > 0f) ClothLiftPhysicsMath.smaxv(best, sag) else sag
                }
            }
        }
        return best
    }

    /**
     * HTML `measureBody(b, Pc, ols)` 1:1 구현:
     * 물체 윤곽을 따라 법선 방향으로 광선을 쏘아 외곽/연결부 및 직선/곡선 융기 폭과
     * 물리 이론값 `l_g` 대비 오차(Wp, Lp, Wt, Lt, clipped)를 계산한다.
     */
    fun measureBody(
        bodyIndex: Int,
        bodies: List<ClothPlateBody>,
        derived: ClothPhysicsDerived,
        cl: ClothPhysicsConstants,
        outlines: List<List<ClothVec2>>,
    ): ClothMeasureResult {
        val body = bodies[bodyIndex]
        val h = ClothLiftPhysicsMath.hOf(body.liftH, cl)
        val l = ClothLiftPhysicsMath.lgOf(h, derived.c)
        val ring = outlines[bodyIndex]
        val m = ring.size

        if (h < 1e-4f || l < 1e-4f || m < 3) {
            return ClothMeasureResult(
                bodyId = body.id,
                kind = body.kind,
                h = h,
                lgTheory = l,
                outer = ClothMeasureAgg(),
                conn = ClothMeasureAgg(),
                straight = ClothMeasureAgg(),
                curved = ClothMeasureAgg(),
                wp = 0f,
                lp = 0f,
                wt = 0f,
                lt = 0f,
                clipped = false,
            )
        }

        val eps = 0.01f
        val dmax = l * 1.25f + 0.05f
        val steps = ceil(dmax / 0.004f).toInt().coerceIn(60, 240)
        val ds = dmax / steps

        val allMask = BooleanArray(bodies.size) { true }
        val isoMask = BooleanArray(bodies.size) { it == bodyIndex }

        var outer = ClothMeasureAgg()
        var conn = ClothMeasureAgg()
        var straight = ClothMeasureAgg()
        var curved = ClothMeasureAgg()

        val dl = ClothLiftPhysicsMath.deltaOf(l, derived)
        val thr = eps * h

        // Sample boundary vertices (downsample slightly if huge for instant UI updates)
        val stride = max(1, m / 64)
        var idx = 0
        while (idx < m) {
            val prev = ring[(idx - 1 + m) % m]
            val cur = ring[idx]
            val next = ring[(idx + 1) % m]

            val t1x = cur.x - prev.x
            val t1y = cur.y - prev.y
            val l1 = hypot(t1x, t1y).coerceAtLeast(1e-6f)
            val t2x = next.x - cur.x
            val t2y = next.y - cur.y
            val l2 = hypot(t2x, t2y).coerceAtLeast(1e-6f)

            val u1x = t1x / l1
            val u1y = t1y / l1
            val u2x = t2x / l2
            val u2y = t2y / l2

            // Turn angle magnitude (straight vs curved edge classification: turn < 0.06)
            val dotT = (u1x * u2x + u1y * u2y).coerceIn(-1f, 1f)
            val turn = sqrt((2f * (1f - dotT)).coerceAtLeast(0f))

            // Outward normal probe via ringDistP slightly off edge
            val avgTx = u1x + u2x
            val avgTy = u1y + u2y
            val avgLen = hypot(avgTx, avgTy).coerceAtLeast(1e-6f)
            var nx = avgTy / avgLen
            var ny = -avgTx / avgLen
            val probeDist = ringDistP(cur.x + nx * 0.01f, cur.y + ny * 0.01f, ring).dist
            if (probeDist < 0f) {
                nx = -nx
                ny = -ny
            }

            var prevH = h
            var widthFound = dmax
            var isConn = false

            for (s in 1..steps) {
                val dist = s * ds
                val px = cur.x + nx * dist
                val py = cur.y + ny * dist
                val ha = clothH(px, py, bodies, allMask, derived, cl, outlines)
                val hi = clothH(px, py, bodies, isoMask, derived, cl, outlines)
                if (abs(ha - hi) > 0.01f * h) {
                    isConn = true
                }
                if (ha <= thr) {
                    val frac = if (prevH > ha) ((prevH - thr) / (prevH - ha)).coerceIn(0f, 1f) else 0f
                    widthFound = (s - 1 + frac) * ds
                    break
                }
                prevH = ha
            }

            if (isConn) {
                conn = conn.record(widthFound)
            } else {
                outer = outer.record(widthFound)
                if (turn < 0.06f) {
                    straight = straight.record(widthFound)
                } else {
                    curved = curved.record(widthFound)
                }
            }
            idx += stride
        }

        // Physical target width where w(d)/h = eps => 1 - de/l = sqrt(eps) => de = l*(1 - sqrt(eps))
        val targetDe = l * (1f - sqrt(eps))
        val wt = if (targetDe >= dl) targetDe else {
            // Invert effd(d, dl) = targetDe by binary search
            var lo = 0f
            var hi = dl
            repeat(18) {
                val mid = 0.5f * (lo + hi)
                if (ClothLiftPhysicsMath.effd(mid, dl) < targetDe) lo = mid else hi = mid
            }
            0.5f * (lo + hi)
        }
        val lt = l
        val wp = outer.mean
        val lp = wp / (1f - sqrt(eps)).coerceAtLeast(1e-4f)
        val clipped = l > ClothLiftPhysicsMath.R_MAX

        return ClothMeasureResult(
            bodyId = body.id,
            kind = body.kind,
            h = h,
            lgTheory = l,
            outer = outer,
            conn = conn,
            straight = straight,
            curved = curved,
            wp = wp,
            lp = lp,
            wt = wt,
            lt = lt,
            clipped = clipped,
        )
    }

    /**
     * HTML `updateMeasure()` 텍스트 포맷과 동일한 진단 리포트 생성.
     */
    fun formatMeasureReport(
        bodies: List<ClothPlateBody>,
        cl: ClothPhysicsConstants,
        quality: ClothQualityPreset,
    ): String {
        val derived = ClothLiftPhysicsMath.clothP(cl)
        val range = ClothLiftPhysicsMath.configRange(derived)
        val outlines = bodies.map { outlineOf(it, quality.h0) }

        val sb = StringBuilder()
        sb.appendLine(
            String.format(
                Locale.US,
                "이론 l_g=%.3fm  l_b=%.3fm  c=%.2f/m  범위 R=%.2fm (%d×%d)",
                derived.lgTarget,
                derived.lb,
                derived.c,
                range.r,
                range.tw,
                range.th,
            )
        )
        if (bodies.isEmpty()) {
            sb.append("측정할 도형이 없습니다.")
            return sb.toString()
        }

        bodies.forEachIndexed { index, body ->
            val m = measureBody(index, bodies, derived, cl, outlines)
            val errPct = if (m.wt > 1e-4f && m.outer.hasSamples) {
                ((m.wp - m.wt) / m.wt) * 100f
            } else {
                0f
            }
            val outerStr = if (m.outer.hasSamples) {
                String.format(Locale.US, "외곽 %.3fm (min %.3f / max %.3f)", m.wp, m.outer.minVal, m.outer.maxVal)
            } else {
                "외곽 -"
            }
            val connStr = if (m.conn.hasSamples) {
                String.format(Locale.US, " · 연결부 %.3fm (%d)", m.conn.mean, m.conn.count)
            } else {
                ""
            }
            val clipTag = if (m.clipped) " [R_MAX 클립]" else ""
            sb.appendLine(
                String.format(
                    Locale.US,
                    "#%d %s (h=%.2fm): %s%s · 이론 %.3fm (%+.1f%%)%s",
                    index + 1,
                    body.kind.labelKo,
                    m.h,
                    outerStr,
                    connStr,
                    m.wt,
                    errPct,
                    clipTag,
                )
            )
        }
        return sb.toString().trimEnd()
    }
}
