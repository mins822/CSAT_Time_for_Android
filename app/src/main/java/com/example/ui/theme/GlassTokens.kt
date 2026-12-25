package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * ClothLift 및 Liquid Glass 디자인 시스템의 통일된 반투명 글래스 서피스, 서브 타일 틴트,
 * 모션 타이밍, 공통 AGSL 상수의 단일 소스(Single Source of Truth).
 */
@Immutable
object GlassTokens {
    // Frosted Glass Surfaces (사이드바·검색바·하단바·설정/사운드 카드 공통)
    val SurfaceLightWithBlur = Color(0xB2FFFFFF)   // 70% Alpha
    val SurfaceLightFallback = Color(0xF0FAFAFA)   // 94% Alpha soft off-white
    val SurfaceDarkWithBlur = Color(0x9E141519)    // 62% Alpha (사이드바/크롬 표준 글래스 틴트)
    val SurfaceDarkFallback = Color(0xEA161618)    // 92% Alpha
    val SurfaceSepiaWithBlur = Color(0xB8EFE6D5)   // 72% Alpha warm sepia glass
    val SurfaceSepiaFallback = Color(0xF0EFE6D5)   // 94% Alpha warm sepia fallback

    // Specular Rim Borders (명시적 요청 시에만 사용; 기본 글래스 카드는 실선 테두리 없음)
    val BorderLight = Color(0x24000000)            // 14% Black rim
    val BorderDark = Color(0x28FFFFFF)             // 16% White rim

    // Sub-tile (내부 행/알약) Tints - 카드 위 카드가 되는 무거운 불투명 음영 제거
    val SubTileLightIdle = Color(0x08000000)       // 3% Black tint
    val SubTileLightSelected = Color(0x14000000)   // 8% Black tint
    val SubTileDarkIdle = Color(0x0DFFFFFF)        // 5% White tint
    val SubTileDarkSelected = Color(0x28FFFFFF)    // 16% White tint

    fun surface(
        isDark: Boolean,
        hasBackdropBlur: Boolean = false,
        isSepia: Boolean = false
    ): Color {
        return when {
            isDark && hasBackdropBlur -> SurfaceDarkWithBlur
            isDark -> SurfaceDarkFallback
            isSepia && hasBackdropBlur -> SurfaceSepiaWithBlur
            isSepia -> SurfaceSepiaFallback
            hasBackdropBlur -> SurfaceLightWithBlur
            else -> SurfaceLightFallback
        }
    }

    fun surfaceBorder(isDark: Boolean): Color {
        return if (isDark) BorderDark else BorderLight
    }

    fun subTile(isDark: Boolean, isSelected: Boolean = false): Color {
        return when {
            isDark && isSelected -> SubTileDarkSelected
            isDark -> SubTileDarkIdle
            isSelected -> SubTileLightSelected
            else -> SubTileLightIdle
        }
    }
}

/**
 * 계층별 ClothLift Lift 높이 표준 상수
 */
object ClothTier {
    const val LIFT_STAGE = 1.00f       // 메인 시계 무대
    const val LIFT_CHROME = 1.04f      // 네비게이션 바, 사이드 레일, 상단 검색바 등 시스템 크롬
    const val LIFT_CARD = 0.98f        // 표준 콘텐츠 카드 (설정 카드, 사운드 타임테이블 카드, 그룹 카드 등)
    const val LIFT_ROW = 0.00f         // 카드 내부 행 (카드 위 중첩 그림자 방지)
    const val LIFT_ROW_SELECTED = 0.40f// 카드 내부 선택된 행/알약
    const val LIFT_ROW_RESTING = LIFT_ROW_SELECTED * 0.25f // 0.10f: 카드 내부 미선택 타일 기본 상승량
    const val LIFT_CARD_RESTING = LIFT_CARD * 0.25f        // 0.245f: 비현재 월·요일 카드 기본 상승량
    const val LIFT_BUTTON = 0.58f      // 독립 인터랙티브 버튼
}

/**
 * ClothLift 전 화면 공통 모션 타이밍 및 드래그 스케일 상수
 */
object ClothMotion {
    const val RISE_MS = 1600L
    const val APPEAR_T0_MS = 1250L
    const val STAGE_IN_MS = 400L
    const val STAGE_OUT_MS = 400L
    const val DROP_MS = 1200L
    const val CARD_RISE_MS = 680f
    const val CARD_DROP_MS = 500f
    const val THEME_MS = 420
    const val DRAG_SCALE = 1.06f
}

/**
 * ClothLiftEngine, ClothLiftMultiScene 및 CsatClockStage가 공유하는 물리 기준 상수
 * (HTML `CL`, `SHAPES`, `FS` 1:1 대응)
 */
object ClothLiftTuning {
    const val MAX_REF_DP = 120f
    const val UI_UNIT_DP = 150f
    const val SHADOW_SCALE_RATIO = 0.016f
    const val APRON_REACH_RATIO = 0.44f
    const val MEMBRANE_HEIGHT_RATIO = 0.34f
    const val CL_T_DEFAULT = 1.0f
    const val CL_RHO_DEFAULT = 0.89f
    const val CL_G_DEFAULT = 9.8f
    const val CL_D_DEFAULT = 5e-4f
    const val CL_HMAX_DEFAULT = 0.03f
}

/**
 * 스크롤 컨테이너 알파 마스크(`fadingScrollEdges`) 표준 수치
 */
object FadeEdgeTokens {
    val HorizontalFadeDp = 80.dp          // 56dp -> 80dp (데드존 32dp + 상승 48dp)
    val VerticalFadeDp = 32.dp
    val CrossAxisBleedDp = 84.dp          // ClothLift 최대 외곽 에이프런/그림자 번짐(~78dp) 보존용 교차축 여유
    const val CURVE_STOPS = 12            // 데드존 경계가 뭉개지지 않도록 12구간
    const val HORIZONTAL_DEAD_ZONE = 0.4f // 가로만 적용. 세로는 0f
}

const val CLOTH_COMMON_AGSL = """
// HTML L = normalize(vec3(-0.6, 0.6, 0.42))의 Android Y-down 좌표계 1:1 대응
const float3 LIGHT_DIR = float3(-0.63283, -0.63283, 0.44298);

// HTML hash(p): 8-bit 밴딩 제거용 디더링 노이즈
float clothHash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// HTML effd(d, dl): C2 유효 거리 (굽힘 강성 경계층 5차 다항식)
float clothEffd(float d, float dl) {
    if (d <= 0.0) return 0.0;
    if (dl < 0.001 || d >= dl) return d;
    float t = d / dl;
    return dl * t * t * t * (6.0 - 8.0 * t + 3.0 * t * t);
}

// HTML deffp(d, dl): C2 유효 거리 도함수 d(effd)/dd
float clothDeffp(float d, float dl) {
    if (d <= 0.0) return 0.0;
    if (dl < 0.001 || d >= dl) return 1.0;
    float t = d / dl;
    return t * t * (18.0 - 32.0 * t + 15.0 * t * t);
}

// HTML 단일 물체 높이 프로파일 w(d) = h * (1 - effd(d, min(lb, l)) / l)^2 (미터 단위)
float clothProfMeters(float dM, float hM, float cM, float lbM) {
    if (hM < 0.0001) return 0.0;
    float lM = sqrt(2.0 * hM / max(cM, 0.0001));
    if (lM < 0.0001) return 0.0;
    float dlM = min(lbM, lM);
    float deM = clothEffd(dM, dlM);
    float u = clamp(1.0 - deM / lM, 0.0, 1.0);
    return hM * u * u;
}

// HTML smx(a, ga, b, gb): 높이 + 해석적 그래디언트 smooth-max 결합 (xyz = h, gx, gy)
float3 clothSmx(float a, float2 ga, float b, float2 gb) {
    float mx = max(a, b);
    float m1 = max(mx, 0.001);
    float kv = 0.06 * m1;
    float tv = max(kv - abs(a - b), 0.0) / kv;
    float hv = mx + tv * tv * kv * 0.25;
    float kg = 0.25 * m1;
    float tg = max(kg - abs(a - b), 0.0) / kg;
    float2 g = (a > b) ? ((1.0 - 0.5 * tg) * ga + 0.5 * tg * gb)
                       : ((1.0 - 0.5 * tg) * gb + 0.5 * tg * ga);
    return float3(hv, g.x, g.y);
}

// HTML 11종 도형 통합 SDF 평가기 (픽셀/미터 동일 단위, shapeType = 0..10)
float clothSdfDiamond(float2 p, float2 b) {
    float2 q = abs(p);
    float2 e = float2(-b.x, b.y);
    float h = clamp(dot(b - 2.0 * q, e) / max(dot(e, e), 1e-5), -1.0, 1.0);
    float2 w = q - 0.5 * b * float2(1.0 - h, 1.0 + h);
    float s = q.x * b.y + q.y * b.x - b.x * b.y;
    return length(w) * (s < 0.0 ? -1.0 : 1.0);
}

float clothSdfHex(float2 p, float2 b) {
    // HTML hex: vertices (±0.5*bx, ±by), (±bx, 0)
    float2 q = abs(p);
    float dTop = q.y - b.y;
    // Slanted edge from (0.5*bx, by) to (bx, 0): outward normal (by, 0.5*bx)
    float2 nSlope = normalize(float2(b.y, 0.5 * b.x));
    float dSlope = dot(q - float2(b.x, 0.0), nSlope);
    float dOutside = max(dTop, dSlope);
    if (dOutside <= 0.0) return dOutside;
    // Distance to corner (0.5*bx, by) or (bx, 0) or segment
    float2 v0 = float2(0.5 * b.x, b.y);
    float2 v1 = float2(b.x, 0.0);
    float2 e = v1 - v0;
    float t = clamp(dot(q - v0, e) / max(dot(e, e), 1e-5), 0.0, 1.0);
    float dEdge = length(q - (v0 + e * t));
    float dFlat = (q.x <= 0.5 * b.x) ? abs(q.y - b.y) : length(q - v0);
    return min(dEdge, dFlat);
}

float clothSdfCutRect(float2 p, float2 b, float c) {
    float cc = clamp(c, 0.0, min(b.x, b.y));
    float2 q = abs(p);
    float dBox = length(max(q - b, 0.0)) + min(max(q.x - b.x, q.y - b.y), 0.0);
    if (cc <= 0.001) return dBox;
    float dChamfer = (q.x + q.y - (b.x + b.y - cc)) * 0.70710678;
    return max(dBox, dChamfer);
}

float clothSdfEllipse(float2 p, float2 ab) {
    float2 safeAb = max(ab, float2(1e-4));
    float k0 = length(p / safeAb);
    float k1 = length(p / (safeAb * safeAb));
    return k0 * (k0 - 1.0) / max(k1, 1e-5);
}

float clothSdfSquircle(float2 p, float2 ab) {
    float2 safeAb = max(ab, float2(1e-4));
    float2 u = abs(p) / safeAb;
    float2 u4 = u * u * u * u;
    float f = u4.x * u.x + u4.y * u.y;
    if (f < 1e-8) return -min(safeAb.x, safeAb.y);
    float r = pow(f, 0.2);
    float2 grad = pow(f, -0.8) * (u4 / safeAb);
    return (r - 1.0) / max(length(grad), 1e-5);
}

float clothEvalShapeSdf(float2 q, float2 halfSize, float shapeType, float shapeParam) {
    if (shapeType < 0.5) {
        // 0: Circle
        return length(q) - halfSize.x;
    }
    if (shapeType < 1.5 || (shapeType > 2.5 && shapeType < 3.5)) {
        // 1: RoundedRect, 3: Capsule / Pill
        float rr = (shapeType > 2.5) ? min(halfSize.x, halfSize.y) : min(shapeParam, min(halfSize.x, halfSize.y));
        float2 a = abs(q) - halfSize + rr;
        return length(max(a, 0.0)) + min(max(a.x, a.y), 0.0) - rr;
    }
    if (shapeType < 2.5) {
        // 2: Squircle (|x|^5 + |y|^5 = 1)
        return clothSdfSquircle(q, halfSize);
    }
    if (shapeType < 4.5) {
        // 4: Ellipse
        return clothSdfEllipse(q, halfSize);
    }
    if (shapeType < 5.5) {
        // 5: Sharp Rect
        float2 a = abs(q) - halfSize;
        return length(max(a, 0.0)) + min(max(a.x, a.y), 0.0);
    }
    if (shapeType < 6.5) {
        // 6: CutCorner
        return clothSdfCutRect(q, halfSize, shapeParam);
    }
    if (shapeType < 7.5) {
        // 7: Diamond
        return clothSdfDiamond(q, halfSize);
    }
    if (shapeType < 8.5) {
        // 8: Hexagon
        return clothSdfHex(q, halfSize);
    }
    if (shapeType < 9.5) {
        // 9: Cookie 9 (HTML polar(0.58, 0.07, 9))
        float th = atan(q.y, q.x);
        float baseR = halfSize.x;
        float rEdge = baseR * (1.0 + (0.07 / 0.58) * cos(9.0 * th));
        return (length(q) - rEdge) * 0.85;
    }
    // 10: Flower (petals in shapeParam, HTML default 5 with amp 0.22/0.50 or legacy 8 with 0.11)
    float petals = max(shapeParam, 3.0);
    float amp = (abs(petals - 5.0) < 0.5) ? (0.22 / 0.50) : 0.11;
    float th = atan(q.y, q.x);
    float rEdge = halfSize.x * (1.0 + amp * cos(petals * th));
    return (length(q) - rEdge) * 0.78;
}
"""
