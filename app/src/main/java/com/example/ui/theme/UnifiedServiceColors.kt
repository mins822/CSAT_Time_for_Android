package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 전체 서비스 · 학습 관리 · 일정 관리 · 영역별 대표 색상을 하나로 통합 관리하는 토큰.
 *
 * - 전체 서비스 / 학습 관리: 고정 대표 색상
 * - 학습 계획 개별 TASK: [TaskChipColorResolver]가 OKLCH 1,157 후보에서 자동 배정
 * - 영역별 기준 색상: 국어(노란), 수학(초록), 영어(주황), 한국사(보라), 과탐(파란), 사탐(갈색), 제2외국어(붉은)
 */
object UnifiedServiceColors {

    // 2.1 전체 서비스 최상위 범주 고정 대표 색상
    const val EXAM_OPERATION_HEX = "#3478C6"      // Cobalt Blue
    const val LEARNING_MANAGEMENT_HEX = "#805DB8" // Violet
    const val SCHEDULE_MANAGEMENT_HEX = "#C8752B" // Orange

    // 시험 운영 하위 기능 대표 색상 (인접 항목 간 명확한 색차 확보)
    const val BELL_MANAGEMENT_HEX = "#3478C6"       // Cobalt Blue
    const val EXAM_HALL_MODE_HEX = "#5A6D7E"        // Slate Steel (저채도/중립 계열)
    const val BELL_SOUND_MANAGEMENT_HEX = "#0F85A0" // Cerulean Cyan
    const val EXAM_TIMETABLE_HEX = "#4F5EC4"        // Royal Periwinkle

    // 2.2 학습 관리 하위 기능 고정 대표 색상
    const val STUDY_PLAN_HEX = "#13887E"          // Teal
    const val STUDY_RECORD_HEX = "#B84F80"        // Rose
    const val PROGRESS_MANAGEMENT_HEX = "#2F8559" // Emerald
    const val SUBJECT_MANAGEMENT_HEX = "#5B64B6"  // Indigo

    // 일정 관리 하위 기능 대표 색상 (인접 항목 간 명확한 색차 확보)
    const val EXAM_MOCK_SCHEDULE_HEX = "#C24156"     // Crimson Coral
    const val CLASS_ACADEMY_SCHEDULE_HEX = "#B7791F" // Amber Ochre
    const val PERSONAL_SCHEDULE_HEX = "#8A5A44"      // Warm Umber
    const val D_DAY_HEX = "#C8752B"                  // Orange
    const val SCHEDULE_ALERTS_HEX = "#68707D"        // Cool Graphite (무채색 계열)

    // 영역별 기본 대표 색상 (사용자 지정 계열 준수)
    const val SUBJECT_KOREAN_HEX = "#D4A71F"         // 노란색 계열
    const val SUBJECT_MATH_HEX = "#2E9A62"           // 초록색 계열
    const val SUBJECT_ENGLISH_HEX = "#E07B2D"        // 주황 계열
    const val SUBJECT_KOREAN_HISTORY_HEX = "#8A5CC2" // 보라색 계열
    const val SUBJECT_SCIENCE_HEX = "#3578C7"        // 파란색 계열
    const val SUBJECT_SOCIAL_HEX = "#8C6244"         // 갈색 계열
    const val SUBJECT_FOREIGN_HEX = "#C9464E"        // 붉은 계열

    val DEFAULT_SUBJECT_PALETTE_HEX: List<String> = listOf(
        SUBJECT_KOREAN_HEX,
        SUBJECT_MATH_HEX,
        SUBJECT_ENGLISH_HEX,
        SUBJECT_KOREAN_HISTORY_HEX,
        SUBJECT_SCIENCE_HEX,
        SUBJECT_SOCIAL_HEX,
        SUBJECT_FOREIGN_HEX
    )

    fun parseColor(hex: String, fallback: Color = Color(0xFF3478C6)): Color {
        val rgb = OklabColor.parseRgbOrNull(hex) ?: return fallback
        return Color(red = rgb.first, green = rgb.second, blue = rgb.third)
    }

    /**
     * 라이트/다크 테마에 맞게 정체성(H·C)을 유지한 대표 색상을 Compose [Color]로 반환합니다.
     */
    fun themedAccent(hex: String, darkTheme: Boolean, fallback: Color = Color(0xFF3478C6)): Color {
        val adapted = OklabColor.adaptForTheme(hex, darkTheme)
        return parseColor(adapted, fallback)
    }

    /**
     * 대표 색상을 surface 위에 은은하게 혼합한 칩/아이콘 배경색.
     */
    fun softContainer(surface: Color, accent: Color, darkTheme: Boolean, selected: Boolean = false): Color {
        val ratio = when {
            darkTheme && selected -> 0.28f
            darkTheme -> 0.18f
            selected -> 0.16f
            else -> 0.11f
        }
        return lerp(surface, accent, ratio)
    }
}
