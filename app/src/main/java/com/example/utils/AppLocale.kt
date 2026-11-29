package com.example.utils

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.os.ConfigurationCompat
import java.util.Locale

/**
 * 기기 시스템 언어 설정(ko-KR / en-US) 연동 다국어 유틸리티
 * - 기기 언어가 한국어(ko)이면 한국어(ko-KR), 그 외(en-US 등)이면 영어(en-US)를 제공합니다.
 * - Compose에서는 LocalConfiguration.current를 구독하므로 시스템 언어 변경 시 즉시 UI가 갱신됩니다.
 */
object AppLocale {

    fun isKorean(configuration: Configuration): Boolean {
        val locale = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()
        return locale.language.equals("ko", ignoreCase = true)
    }

    fun isKorean(context: Context): Boolean = isKorean(context.resources.configuration)

    fun isSystemKorean(): Boolean = Locale.getDefault().language.equals("ko", ignoreCase = true)

    fun currentBcp47Tag(context: Context? = null): String {
        val isKo = if (context != null) isKorean(context) else isSystemKorean()
        return if (isKo) "ko-KR" else "en-US"
    }

    fun formatAmPm(isPm: Boolean, isKorean: Boolean): String = if (isKorean) {
        if (isPm) "오후" else "오전"
    } else {
        if (isPm) "PM" else "AM"
    }

    fun formatDuration(totalSec: Int, isKorean: Boolean): String {
        val safeSec = totalSec.coerceAtLeast(0)
        val hours = safeSec / 3600
        val mins = (safeSec % 3600) / 60
        val secs = safeSec % 60
        return if (isKorean) {
            buildString {
                if (hours > 0) append("${hours}시간 ")
                if (mins > 0) append("${mins}분 ")
                if (secs > 0 || (hours == 0 && mins == 0)) append("${secs}초")
            }.trim()
        } else {
            buildString {
                if (hours > 0) append("${hours}h ")
                if (mins > 0) append("${mins}m ")
                if (secs > 0 || (hours == 0 && mins == 0)) append("${secs}s")
            }.trim()
        }
    }

    fun formatShortMinutes(durText: String, isKorean: Boolean): String {
        if (isKorean) return durText
        return durText
            .replace("시간", "h")
            .replace("분", "m")
            .replace("초", "s")
    }

    fun dayShortLabel(dayIndexSun0: Int, isKorean: Boolean): String = if (isKorean) {
        when (dayIndexSun0) {
            0 -> "일"
            1 -> "월"
            2 -> "화"
            3 -> "수"
            4 -> "목"
            5 -> "금"
            6 -> "토"
            else -> ""
        }
    } else {
        when (dayIndexSun0) {
            0 -> "Sun"
            1 -> "Mon"
            2 -> "Tue"
            3 -> "Wed"
            4 -> "Thu"
            5 -> "Fri"
            6 -> "Sat"
            else -> ""
        }
    }

    fun dayCalendarLabel(calendarDayOfWeek: Int, isKorean: Boolean): String {
        val idx = (calendarDayOfWeek - 1).coerceIn(0, 6)
        return dayShortLabel(idx, isKorean)
    }

    /**
     * CSAT 타종/과목/교시/시간표/기본 그룹명 등 내부 데이터 문자열을 en-US 표시용으로 번역합니다.
     * 저장소(Room/JSON 백업)에는 기존 표준 키를 그대로 유지하여 하위 호환성을 100% 보장합니다.
     */
    fun localizeCsatText(text: String, isKorean: Boolean): String {
        if (isKorean || text.isBlank()) return text
        CSAT_EXACT_MAP[text]?.let { return it }

        var out = text
        // 1) 긴 문구 / 복합 구문 우선 치환
        for ((ko, en) in CSAT_PHRASE_REPLACEMENTS) {
            if (out.contains(ko)) {
                out = out.replace(ko, en)
            }
        }
        // 2) 교시 패턴 (1교시 -> Period 1)
        out = PERIOD_REGEX.replace(out) { m -> "Period ${m.groupValues[1]}" }
        // 3) 시간/분/초/타종/개 패턴
        out = BELL_NUM_REGEX.replace(out) { m -> "Bell ${m.groupValues[1]}" }
        out = MIN_BEFORE_REGEX.replace(out) { m -> "${m.groupValues[1]}m Left" }
        out = DURATION_MIN_REGEX.replace(out) { m -> "${m.groupValues[1]}m" }
        out = DURATION_HOUR_REGEX.replace(out) { m -> "${m.groupValues[1]}h" }
        out = DURATION_SEC_REGEX.replace(out) { m -> "${m.groupValues[1]}s" }
        out = COUNT_REGEX.replace(out) { m -> "${m.groupValues[1]}" }
        return out.replace(Regex("\\s{2,}"), " ").trim()
    }

    private val PERIOD_REGEX = Regex("([1-5])교시")
    private val BELL_NUM_REGEX = Regex("(\\d{3})\\s*타종")
    private val MIN_BEFORE_REGEX = Regex("종료\\s*(\\d+)분\\s*전")
    private val DURATION_MIN_REGEX = Regex("(\\d+)분")
    private val DURATION_HOUR_REGEX = Regex("(\\d+)시간")
    private val DURATION_SEC_REGEX = Regex("(\\d+)초")
    private val COUNT_REGEX = Regex("(\\d+)개")

    private val CSAT_EXACT_MAP: Map<String, String> = mapOf(
        "자동" to "Auto",
        "라이트" to "Light",
        "다크" to "Dark",
        "세피아" to "Sepia",
        "모든 시간표" to "All Timetable",
        "선택된 영역 시간표" to "Selected Sections",
        "1교시" to "Period 1",
        "2교시" to "Period 2",
        "3교시" to "Period 3",
        "4교시" to "Period 4",
        "5교시" to "Period 5",
        "1교시 국어 영역" to "P1 Korean",
        "2교시 수학 영역" to "P2 Mathematics",
        "3교시 영어 영역" to "P3 English",
        "4교시 한국사 영역" to "P4 Korean History",
        "4교시 탐구 제1선택" to "P4 Inquiry (1st)",
        "4교시 탐구 제2선택" to "P4 Inquiry (2nd)",
        "5교시 제2외국어 / 한문" to "P5 2nd Foreign Lang.",
        "국어 영역" to "Korean",
        "수학 영역" to "Mathematics",
        "영어 영역" to "English",
        "한국사 영역" to "Korean History",
        "한국사" to "Korean History",
        "탐구 제1선택" to "Inquiry (1st)",
        "탐구 제2선택" to "Inquiry (2nd)",
        "제2외국어 / 한문" to "2nd Foreign Lang.",
        "제2외국어/한문" to "2nd Foreign Lang.",
        "입실 · 감독관" to "Entry · Proctor",
        "감독관 입실" to "Proctor Entry",
        "입실 완료" to "Entry Deadline",
        "예비령" to "Preliminary Bell",
        "준비령" to "Prep Bell",
        "탐구 준비령" to "Inquiry Prep Bell",
        "영어 듣기 · 본령" to "Listening · Main",
        "듣기평가 안내방송 및 본령" to "Listening Guide & Main Bell",
        "본령" to "Main Bell",
        "본령 (제1선택)" to "Main Bell (1st)",
        "제2선택 시작" to "2nd Subject Start",
        "종료 전 안내" to "Warning Bell",
        "종료 10분 전" to "10m Warning",
        "종료 5분 전" to "5m Warning",
        "종료령" to "End Bell",
        "종료령 (제1선택)" to "End Bell (1st)",
        "전체 타종" to "Full CSAT Bells",
        "전체 영역" to "All Sections",
        "대학수학능력시험" to "CSAT Exam",
        "대학수학능력시험 타종" to "CSAT Exam Bells",
        "미분류" to "Uncategorized",
        "기본" to "Default",
        "그룹 없음" to "No Group",
        "음원 없음" to "No Sound",
        "선택 안 함" to "None"
    )

    private val CSAT_PHRASE_REPLACEMENTS: List<Pair<String, String>> = listOf(
        "3교시 영어 듣기평가 안내방송 및 본령 (13:07 시작 · 별도 타종 없음)" to "P3 English Listening & Main Bell (Starts 13:07 · No separate bell)",
        "영어 듣기평가 안내방송 및 본령 (별도 타종 없음)" to "English Listening Guide & Main Bell (No separate bell)",
        "1교시 국어 감독관 입실 (입실준비)" to "P1 Korean Proctor Entry (Room Prep)",
        "1교시 국어 입실 완료 (입실 마감)" to "P1 Korean Entry Complete (Cutoff)",
        "4교시 탐구 제2선택 시작 (본령)" to "P4 Inquiry 2nd Subject Start (Main Bell)",
        "감독관 입실 및 시험실 준비" to "Proctor entry & room preparation",
        "감독관 입실 및 시험 준비" to "Proctor entry & exam preparation",
        "수험생 입실 마감" to "Examinee entry deadline",
        "답안지 배부 및 인적 사항 기재" to "Answer sheet distribution & ID entry",
        "한국사 답안지 배부 및 인적 사항 기재" to "Korean History answer sheet & ID entry",
        "국어 문제지 배부 및 확인" to "Korean exam booklet distribution & check",
        "수학 문제지 배부 및 확인" to "Math exam booklet distribution & check",
        "영어 문제지 배부 및 확인" to "English exam booklet distribution & check",
        "한국사 문제지 배부 및 확인" to "Korean History booklet distribution & check",
        "탐구 문제지 확인 및 시험 준비" to "Inquiry booklet check & exam prep",
        "제2외국어/한문 문제지 배부 및 확인" to "2nd Foreign Lang. booklet check",
        "국어 시험 시작" to "Korean exam begins",
        "수학 시험 시작" to "Math exam begins",
        "한국사 시험 시작" to "Korean History exam begins",
        "탐구 제1선택 과목 시험 시작" to "Inquiry 1st subject exam begins",
        "탐구 제2선택 과목 시험 시작" to "Inquiry 2nd subject exam begins",
        "제2외국어/한문 시험 시작" to "2nd Foreign Lang. exam begins",
        "국어 종료 10분 전 안내" to "Korean 10-min warning",
        "수학 종료 10분 전 안내" to "Math 10-min warning",
        "영어 종료 10분 전 안내" to "English 10-min warning",
        "한국사 종료 5분 전 안내" to "Korean History 5-min warning",
        "탐구 제1선택 종료 5분 전 안내" to "Inquiry 1st 5-min warning",
        "탐구 제2선택 종료 5분 전 안내" to "Inquiry 2nd 5-min warning",
        "제2외국어/한문 종료 10분 전 안내" to "2nd Foreign Lang. 10-min warning",
        "국어 시험 종료 및 휴식" to "Korean exam ends & break",
        "수학 시험 종료 및 점심시간" to "Math exam ends & lunch break",
        "영어 시험 종료 및 휴식" to "English exam ends & break",
        "한국사 시험 종료 및 문답지 교체" to "Korean History ends & sheet swap",
        "탐구 제1선택 종료 및 문제지 회수" to "Inquiry 1st ends & booklet collection",
        "탐구 영역 시험 종료 및 휴식" to "Inquiry section ends & break",
        "제2외국어/한문 및 전체 시험 종료" to "2nd Foreign Lang. & full exam ends",
        "듣기평가 안내방송 및 본령" to "Listening & Main Bell",
        "제2외국어 / 한문" to "2nd Foreign Lang.",
        "제2외국어/한문" to "2nd Foreign Lang.",
        "탐구 제1선택" to "Inquiry (1st)",
        "탐구 제2선택" to "Inquiry (2nd)",
        "탐구 영역" to "Inquiry",
        "탐구 준비령" to "Inquiry Prep Bell",
        "한국사 영역" to "Korean History",
        "한국사" to "Korean History",
        "국어 영역" to "Korean",
        "수학 영역" to "Mathematics",
        "영어 영역" to "English",
        "국어" to "Korean",
        "수학" to "Math",
        "영어" to "English",
        "탐구" to "Inquiry",
        "감독관 입실" to "Proctor Entry",
        "입실 완료" to "Entry Complete",
        "입실준비" to "Room Prep",
        "입실 마감" to "Entry Cutoff",
        "예비령" to "Preliminary Bell",
        "준비령" to "Prep Bell",
        "본령" to "Main Bell",
        "종료령" to "End Bell",
        "제1선택" to "1st Choice",
        "제2선택" to "2nd Choice",
        "대학수학능력시험" to "CSAT Exam",
        "전체 타종" to "Full Bells",
        "사용자 지정 타종" to "Custom Bell Sequence"
    )
}

@Composable
fun isKoreanLocale(): Boolean = AppLocale.isKorean(LocalConfiguration.current)

@Composable
fun tr(ko: String, en: String): String = if (isKoreanLocale()) ko else en

@Composable
fun localizeCsat(text: String): String = AppLocale.localizeCsatText(text, isKoreanLocale())

fun Context.isKoreanLocale(): Boolean = AppLocale.isKorean(this)

fun Context.tr(ko: String, en: String): String = if (isKoreanLocale()) ko else en

fun isSystemKoreanLocale(): Boolean = AppLocale.isSystemKorean()

fun trSys(ko: String, en: String): String = if (isSystemKoreanLocale()) ko else en
