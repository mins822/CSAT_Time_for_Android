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
    const val DRAG_SCALE = 1.28f
}

/**
 * ClothLiftEngine과 CsatClockStage가 공유하는 셰이더 튜닝 및 공통 AGSL 수학 정의
 */
object ClothLiftTuning {
    const val MAX_REF_DP = 120f
    const val SHADOW_SCALE_RATIO = 0.016f
    const val APRON_REACH_RATIO = 0.44f
    const val MEMBRANE_HEIGHT_RATIO = 0.34f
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
const float3 LIGHT_DIR = float3(-0.63283, -0.63283, 0.44298);

float memz(float d, float H, float ref) {
    float fil = 0.036 * (1.3 - 0.3 * H) * ref;
    float L = 0.135 * (0.55 + 0.45 * sqrt(max(H, 0.0))) * ref;
    float h = 0.34 * H * ref;
    float s = clamp((d + fil) / max(2.0 * fil, 0.001), 0.0, 1.0);
    float de = max(d - fil, 0.0) + fil * s * s * s * (2.0 - s);
    float u = de / max(L, 0.001);
    float u1 = 1.0 + u;
    float core = pow(u1, -1.75) * exp(-0.08 * u * u / u1);
    float w = clamp(1.0 - u / 2.5, 0.0, 1.0);
    return h * core * w * w * w * (10.0 - 15.0 * w + 6.0 * w * w);
}
"""
