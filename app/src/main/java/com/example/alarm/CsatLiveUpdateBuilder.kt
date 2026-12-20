package com.example.alarm

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ScaleXSpan
import com.example.domain.alarm.StudySessionStatus
import com.example.ui.screens.timer.CsatEmbeddedData
import com.example.ui.screens.timer.CsatPreset
import com.example.ui.screens.timer.CsatPresetStep
import com.example.ui.screens.timer.CsatSequenceEngine
import com.example.utils.AppLocale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CsatLiveAmbientPalette(
    val coreColors: IntArray,
    val accentColor: Int,
    val elapsedGrayColor: Int
)

data class CsatLiveProgressSpec(
    val segmentLengths: IntArray,
    val segmentColors: IntArray,
    val accentColor: Int,
    val progressCurrent: Int,
    val progressMax: Int,
    val syncIntervalSec: Long
) {
    val fingerprint: String
        get() = buildString(96) {
            append(progressMax).append('|').append(accentColor).append(':')
            for (i in segmentLengths.indices) {
                if (i > 0) append(',')
                append(segmentLengths[i]).append('@').append(segmentColors.getOrElse(i) { 0 })
            }
        }
}

data class CsatLiveNotificationTexts(
    val title: String,
    val contentText: String,
    val subText: String
)

/**
 * Android 16 (API 36+) Live Update (`Notification.ProgressStyle`) 전용 프로그레스 바·색상·텍스트 빌더.
 *
 * [Live Update 프로그레스 바 구성 정책]
 * 1. 색상 정책:
 *    - 활성·잔여 구간: 앱 내부 사용자가 설정한 앰비언트(Ambient) 팔레트의 핵심 단일 색상들을 세그먼트 개수에 맞춰 배치
 *    - 경과 구간: 진행 완료된 구간은 단일 회색(Neutral Gray)으로 통일하여 잔여 구간과 시각적으로 구분
 *    - 승격 정책 준수: 세그먼트 및 강조색(`setColor`)에만 적용하며 `setColorized(true)`는 절대 사용하지 않음
 *    - 가독성 보정: 시스템 라이트/다크 모드 배경에 묻히지 않도록 HSL 명도 및 WCAG 대비율 자동 보정
 * 2. 세그먼트 길이 산정 원칙:
 *    - 등간격이 아닌 전체 시험 시간 대비 각 구간 소요 시간 비율에 정확히 비례
 *    - 분·초 혼합 구간(예: 한국사 7분 30초 = 450초) 오차 방지를 위해 초(second) 단위 정수로 계산
 * 3. 영역별 세그먼트 분할 기준 (본령 ~ 종료령):
 *    - 국어(80분/4구간): 18 : 32 : 27 : 3 (1080, 1920, 1620, 180초)
 *    - 수학(100분/9구간): 30 : 15 : 8 : 8 : 9 : 9 : 9 : 9 : 3 (1800, 900, 480, 480, 540, 540, 540, 540, 180초)
 *    - 영어(70분/5구간): 25 : 13 : 13 : 16 : 3 (1500, 780, 780, 960, 180초)
 *    - 한국사(30분/4균등): 450, 450, 450, 450초 (각 7분 30초)
 *    - 탐구 제1·2선택(각 30분/5구간): 3 : 6 : 6 : 13 : 2 (180, 360, 360, 780, 120초)
 *    - 제2외국어/한문(40분/4균등): 600, 600, 600, 600초 (각 10분)
 *    - 본령~종료령 외 구간(입실, 예비령·준비령, 쉬는 시간, 점심시간 등): 분할 없이 단일 세그먼트(1개 구간)
 */
object CsatLiveUpdateBuilder {

    // 경과(완료) 구간 단일 Neutral Gray (다크/라이트 배경 대비 최적화)
    const val NEUTRAL_GRAY_DARK = 0xFF8E9599.toInt()
    const val NEUTRAL_GRAY_LIGHT = 0xFFB0B5BA.toInt()

    // 알림 카드 기준 배경색 (가독성 대비 보정 계산용)
    private const val DARK_SURFACE_ARGB = 0xFF1D201F.toInt()
    private const val LIGHT_SURFACE_ARGB = 0xFFF8F9FA.toInt()

    // 앱 내부 AmbientPalettes.PALETTES (index 1..5) 와 1:1 동기화된 핵심 원색
    private val PRESET_AMBIENT_CORES: Array<IntArray> = arrayOf(
        // index 0: 동적 색상 연동 폴백 (API 31+ 에서는 시스템 Dynamic Color 사용)
        intArrayOf(0xFF6750A4.toInt(), 0xFF38BDF8.toInt(), 0xFF7D5260.toInt()),
        // index 1: 라벤더 & 하늘색
        intArrayOf(0xFF8B5CF6.toInt(), 0xFF38BDF8.toInt(), 0xFFA78BFA.toInt()),
        // index 2: 선셋 파스텔
        intArrayOf(0xFFFF758C.toInt(), 0xFFFFB199.toInt(), 0xFFFA709A.toInt()),
        // index 3: 민트 & 에메랄드
        intArrayOf(0xFF10B981.toInt(), 0xFF06B6D4.toInt(), 0xFF34D399.toInt()),
        // index 4: 웜 피치
        intArrayOf(0xFFF97316.toInt(), 0xFFFBBF24.toInt(), 0xFFFDA4AF.toInt()),
        // index 5: 딥 오로라
        intArrayOf(0xFF818CF8.toInt(), 0xFFC084FC.toInt(), 0xFF2DD4BF.toInt())
    )

    // 영역별 본령~종료령 공식 세그먼트 가중치 (초 단위 정수)
    val WEIGHTS_KOR_SEC = intArrayOf(18 * 60, 32 * 60, 27 * 60, 3 * 60)
    val WEIGHTS_MATH_SEC = intArrayOf(30 * 60, 15 * 60, 8 * 60, 8 * 60, 9 * 60, 9 * 60, 9 * 60, 9 * 60, 3 * 60)
    val WEIGHTS_ENG_SEC = intArrayOf(25 * 60, 13 * 60, 13 * 60, 16 * 60, 3 * 60)
    val WEIGHTS_HIST_SEC = intArrayOf(450, 450, 450, 450)
    val WEIGHTS_INQ_SEC = intArrayOf(3 * 60, 6 * 60, 6 * 60, 13 * 60, 2 * 60)
    val WEIGHTS_LANG_SEC = intArrayOf(600, 600, 600, 600)

    const val MIN_PERIODIC_SYNC_SEC = 15L
    const val MAX_PERIODIC_SYNC_SEC = 30L
    private const val TARGET_BAR_WIDTH_DP = 280L

    fun computePeriodicSyncIntervalSec(durationSec: Int): Long {
        if (durationSec <= 0) return MIN_PERIODIC_SYNC_SEC
        return (durationSec.toLong() / TARGET_BAR_WIDTH_DP).coerceIn(MIN_PERIODIC_SYNC_SEC, MAX_PERIODIC_SYNC_SEC)
    }

    fun isSystemDarkMode(context: Context): Boolean {
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolveAmbientPalette(context: Context): CsatLiveAmbientPalette {
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val paletteIndex = prefs.getInt("ambientColorPalette", 0).coerceAtLeast(0)
        val isDark = isSystemDarkMode(context)

        val dynamicCores = if (paletteIndex == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (isDark) {
                    intArrayOf(
                        context.getColor(android.R.color.system_accent1_300),
                        context.getColor(android.R.color.system_accent2_300),
                        context.getColor(android.R.color.system_accent3_300)
                    )
                } else {
                    intArrayOf(
                        context.getColor(android.R.color.system_accent1_500),
                        context.getColor(android.R.color.system_accent2_500),
                        context.getColor(android.R.color.system_accent3_500)
                    )
                }
            }.getOrNull()
        } else {
            null
        }

        return resolveAmbientPaletteFromIndex(
            paletteIndex = paletteIndex,
            isDarkMode = isDark,
            dynamicCoreColors = dynamicCores
        )
    }

    fun resolveAmbientPaletteFromIndex(
        paletteIndex: Int,
        isDarkMode: Boolean,
        dynamicCoreColors: IntArray? = null
    ): CsatLiveAmbientPalette {
        val rawCores = when {
            paletteIndex == 0 && dynamicCoreColors != null && dynamicCoreColors.isNotEmpty() -> dynamicCoreColors
            paletteIndex in PRESET_AMBIENT_CORES.indices -> PRESET_AMBIENT_CORES[paletteIndex]
            else -> PRESET_AMBIENT_CORES[0]
        }
        val adjustedCores = IntArray(rawCores.size) { i ->
            adjustForNotificationReadability(rawCores[i], isDarkMode)
        }
        val gray = if (isDarkMode) NEUTRAL_GRAY_DARK else NEUTRAL_GRAY_LIGHT
        return CsatLiveAmbientPalette(
            coreColors = adjustedCores,
            accentColor = adjustedCores.first(),
            elapsedGrayColor = gray
        )
    }

    /**
     * 현재 활성 구간(`displayWindow`)에 대한 프로그레스 바 스펙을 초(second) 단위 정수로 산출합니다.
     * - 본령~종료령(`main`, `listen`, `warn`): 영역별 공식 비율 세그먼트 적용
     * - 그 외 구간(`entry`, `prelim`, `prep`, `end` 쉬는시간/점심시간 등): 단일 세그먼트(1개 구간)
     * - 이미 경과한 구간(`0..elapsedSec`)은 단일 Neutral Gray로 통합하고, 잔여 구간은 앰비언트 핵심 색상 유지
     */
    fun buildWindowProgressSpec(
        preset: CsatPreset,
        currentStepIndex: Int,
        currentClockSec: Double,
        isFinished: Boolean,
        displayWindow: CsatSequenceEngine.CsatRemainingDisplayWindow,
        ambientPalette: CsatLiveAmbientPalette
    ): CsatLiveProgressSpec {
        val windowDurationSec = max(1, (displayWindow.endClockSec - displayWindow.startClockSec).roundToInt())
        val syncInterval = computePeriodicSyncIntervalSec(windowDurationSec)
        val activeStep = displayWindow.activeStep ?: preset.steps.getOrNull(currentStepIndex)

        val subjectWeights = resolveSubjectBaseWeightsSec(activeStep)
        val baseLengths: IntArray = if (subjectWeights != null) {
            scaleWeightsProportionalSeconds(subjectWeights, windowDurationSec)
        } else {
            intArrayOf(windowDurationSec)
        }
        val totalUnits = baseLengths.sum().coerceAtLeast(1)

        val elapsedUnits = if (isFinished) {
            totalUnits
        } else {
            val rawElapsedSec = (currentClockSec - displayWindow.startClockSec).coerceIn(0.0, windowDurationSec.toDouble())
            if (totalUnits == windowDurationSec) {
                rawElapsedSec.roundToInt().coerceIn(0, totalUnits)
            } else {
                ((rawElapsedSec / windowDurationSec.toDouble()) * totalUnits.toDouble()).roundToInt().coerceIn(0, totalUnits)
            }
        }

        val baseColors = assignAmbientColorsToSegments(ambientPalette.coreColors, baseLengths.size)
        val (finalLengths, finalColors) = applyElapsedNeutralGray(
            baseLengths = baseLengths,
            baseColors = baseColors,
            elapsedUnits = elapsedUnits,
            totalUnits = totalUnits,
            elapsedGrayColor = ambientPalette.elapsedGrayColor
        )

        return CsatLiveProgressSpec(
            segmentLengths = finalLengths,
            segmentColors = finalColors,
            accentColor = ambientPalette.accentColor,
            progressCurrent = elapsedUnits,
            progressMax = totalUnits,
            syncIntervalSec = syncInterval
        )
    }

    /**
     * 스톱워치용 60초 순환 프로그레스 바 (초 단위 4분할 = 각 15초, 앰비언트 색상 + 경과 Neutral Gray 동기화)
     */
    fun buildStopwatchProgressSpec(
        elapsedSec: Double,
        ambientPalette: CsatLiveAmbientPalette
    ): CsatLiveProgressSpec {
        val baseLengths = intArrayOf(15, 15, 15, 15)
        val totalUnits = 60
        val cycleElapsed = (floor(elapsedSec).toInt() % totalUnits).coerceIn(0, totalUnits)
        val baseColors = assignAmbientColorsToSegments(ambientPalette.coreColors, baseLengths.size)
        val (finalLengths, finalColors) = applyElapsedNeutralGray(
            baseLengths = baseLengths,
            baseColors = baseColors,
            elapsedUnits = cycleElapsed,
            totalUnits = totalUnits,
            elapsedGrayColor = ambientPalette.elapsedGrayColor
        )
        return CsatLiveProgressSpec(
            segmentLengths = finalLengths,
            segmentColors = finalColors,
            accentColor = ambientPalette.accentColor,
            progressCurrent = cycleElapsed,
            progressMax = totalUnits,
            syncIntervalSec = MIN_PERIODIC_SYNC_SEC
        )
    }

    /**
     * 학습 기록(STUDY_PLAN) 전용 목표 달성 프로그레스 바 (0% ~ 100%, 목표 초과 시 100% 고정).
     */
    fun buildGoalProgressSpec(
        elapsedSeconds: Long,
        targetSeconds: Long,
        ambientPalette: CsatLiveAmbientPalette
    ): CsatLiveProgressSpec {
        val safeTarget = targetSeconds.coerceIn(60L, 86_400L).toInt()
        val clampedElapsed = elapsedSeconds.coerceIn(0L, safeTarget.toLong()).toInt()
        val baseLengths = intArrayOf(safeTarget)
        val baseColors = intArrayOf(ambientPalette.accentColor)
        val (finalLengths, finalColors) = applyElapsedNeutralGray(
            baseLengths = baseLengths,
            baseColors = baseColors,
            elapsedUnits = clampedElapsed,
            totalUnits = safeTarget,
            elapsedGrayColor = ambientPalette.elapsedGrayColor
        )
        return CsatLiveProgressSpec(
            segmentLengths = finalLengths,
            segmentColors = finalColors,
            accentColor = ambientPalette.accentColor,
            progressCurrent = clampedElapsed,
            progressMax = safeTarget,
            syncIntervalSec = MIN_PERIODIC_SYNC_SEC
        )
    }

    fun formatStudyClock(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        val h = safe / 3600L
        val m = (safe % 3600L) / 60L
        val s = safe % 60L
        return if (h > 0L) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    }

    fun buildStudyLiveTexts(
        label: String,
        status: StudySessionStatus,
        totalElapsedSeconds: Long,
        targetSeconds: Long,
        isKorean: Boolean
    ): CsatLiveNotificationTexts {
        val safeTitle = label.trim().ifEmpty { if (isKorean) "학습 기록" else "Study Record" }
        val safeTarget = targetSeconds.coerceAtLeast(60L)
        val safeElapsed = totalElapsedSeconds.coerceAtLeast(0L)
        val overtime = (safeElapsed - safeTarget).coerceAtLeast(0L)

        val contentText = if (overtime > 0L) {
            if (isKorean) {
                "목표 초과 +${formatStudyClock(overtime)} · 목표 ${formatStudyClock(safeTarget)}"
            } else {
                "Overtime +${formatStudyClock(overtime)} · Goal ${formatStudyClock(safeTarget)}"
            }
        } else {
            "${formatStudyClock(safeElapsed)} / ${formatStudyClock(safeTarget)}"
        }

        val subText = when (status) {
            StudySessionStatus.PREPARED -> if (isKorean) "준비 완료" else "Ready"
            StudySessionStatus.RUNNING -> if (overtime > 0L) {
                if (isKorean) "목표 초과 진행 중" else "Overtime running"
            } else {
                if (isKorean) "학습 진행 중" else "Studying"
            }
            StudySessionStatus.PAUSED -> if (isKorean) "일시 정지" else "Paused"
            StudySessionStatus.ENDED_PENDING, StudySessionStatus.IDLE -> if (isKorean) "완료" else "Done"
        }

        return CsatLiveNotificationTexts(
            title = safeTitle,
            contentText = contentText,
            subText = subText
        )
    }

    /**
     * XML 시안에 맞춘 알림 카드 텍스트 슬롯 생성:
     * - title (`setContentTitle`): 속해있는 영역 · 울린 종 (예: `국어 영역 · 본령`)
     * - contentText (`setContentText`): 현재 단계 / 전체 단계 · 교시 (예: `5 / 38 단계 · 1교시`)
     * - subText (`setSubText`): 상단 헤더 보조 문구 — 종료 시각 또는 다음 타종 시각 (예: `10:00 종료`)
     */
    fun buildDisplayTexts(
        preset: CsatPreset,
        currentStepIndex: Int,
        isPaused: Boolean,
        isFinished: Boolean,
        displayWindow: CsatSequenceEngine.CsatRemainingDisplayWindow,
        isKorean: Boolean
    ): CsatLiveNotificationTexts {
        val steps = preset.steps
        val totalSteps = steps.size.coerceAtLeast(1)
        val stepNum = (currentStepIndex + 1).coerceIn(1, totalSteps)
        val activeStep = displayWindow.activeStep ?: steps.getOrNull(currentStepIndex)
        val nextStep = displayWindow.targetNextStep

        val periodRaw = activeStep?.period ?: preset.period
        val periodLoc = AppLocale.localizeCsatText(periodRaw, isKorean)

        if (isFinished) {
            return CsatLiveNotificationTexts(
                title = if (isKorean) "수능 타종 완료" else "CSAT Bell Complete",
                contentText = if (isKorean) {
                    "$totalSteps / $totalSteps 단계 · 전체 완료"
                } else {
                    "Step $totalSteps / $totalSteps · All complete"
                },
                subText = if (isKorean) "수능 타종 타이머" else "CSAT Bell Timer"
            )
        }

        val title = if (activeStep != null) {
            val subjLoc = AppLocale.localizeCsatText(activeStep.subject, isKorean)
            val stageLoc = AppLocale.localizeCsatText(activeStep.stage, isKorean)
            if (subjLoc.equals(stageLoc, ignoreCase = true) || subjLoc.isBlank()) {
                "$periodLoc · $stageLoc"
            } else {
                "$subjLoc · $stageLoc"
            }
        } else {
            AppLocale.localizeCsatText(preset.subject, isKorean)
        }

        val baseContent = if (isKorean) {
            "$stepNum / $totalSteps 단계 · $periodLoc"
        } else {
            "Step $stepNum / $totalSteps · $periodLoc"
        }
        val contentText = if (isPaused) {
            if (isKorean) "$baseContent · 일시정지" else "$baseContent · Paused"
        } else {
            baseContent
        }

        val subText = if (isPaused) {
            if (isKorean) "일시정지됨" else "Paused"
        } else {
            val endClockStr = CsatSequenceEngine.format24hTime(displayWindow.endClockSec)
            val activeStageType = activeStep?.stageType ?: ""
            when {
                activeStageType in setOf("main", "listen", "warn") -> {
                    if (isKorean) "$endClockStr 종료" else "Ends $endClockStr"
                }
                nextStep != null -> {
                    val nextStageLoc = AppLocale.localizeCsatText(nextStep.stage, isKorean)
                    "$endClockStr $nextStageLoc"
                }
                else -> {
                    if (isKorean) "$endClockStr 종료" else "Ends $endClockStr"
                }
            }
        }

        return CsatLiveNotificationTexts(
            title = title,
            contentText = contentText,
            subText = subText
        )
    }

    /**
     * Samsung One UI 8+ Live Update(`Notification.ProgressStyle`) 카드에서 OS Chronometer가
     * `contentTitle` 바로 오른쪽에 여백 없이 붙어 렌더링되는 현상(예: `국어 영역 · 본령1:19:56`)을 방지합니다.
     * - Samsung 기기 + Live Update + Chronometer 활성 시에만 줄바꿈 불가 공백(`\u00A0`)과 은은한 구분선(`|`)을 삽입하여
     *   제목과 실시간 타이머를 시각적으로 선명하게 분리합니다.
     * - AOSP/Pixel 등 별도 헤더 행에 타이머를 표시하는 기기나 일시정지/종료 상태에서는 원본 제목을 그대로 반환합니다.
     */
    fun formatTitleWithChronometerSeparation(
        title: String,
        isLiveUpdate: Boolean,
        isChronometerShown: Boolean
    ): CharSequence {
        if (!isLiveUpdate || !isChronometerShown || title.isBlank()) {
            return title
        }
        val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        if (!isSamsung) {
            return title
        }
        val isCompactTitle = title.length > 12
        val gap = if (isCompactTitle) "\u00A0\u00A0" else "\u00A0\u00A0\u00A0"
        val gapScaleX = if (isCompactTitle) 1.15f else 1.25f

        val sb = SpannableStringBuilder(title)

        val leadStart = sb.length
        sb.append(gap)
        sb.setSpan(ScaleXSpan(gapScaleX), leadStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        val divStart = sb.length
        sb.append("|")
        sb.setSpan(RelativeSizeSpan(0.76f), divStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(0x889BA3AE.toInt()), divStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        val trailStart = sb.length
        sb.append(gap)
        sb.setSpan(ScaleXSpan(gapScaleX), trailStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        return sb
    }

    /**
     * 본령~종료령 구간(`main`, `listen`, `warn`)이면 해당 영역의 공식 세그먼트 가중치(초)를 반환하고,
     * 입실·예비령·준비령·쉬는시간·점심시간 등 본령 외 구간이면 null(단일 세그먼트)을 반환합니다.
     */
    fun resolveSubjectBaseWeightsSec(activeStep: CsatPresetStep?): IntArray? {
        if (activeStep == null) return null
        if (activeStep.stageType !in setOf("main", "listen", "warn")) {
            return null
        }
        return when (resolveSubjectGroupId(activeStep)) {
            "kor" -> WEIGHTS_KOR_SEC
            "math" -> WEIGHTS_MATH_SEC
            "eng" -> WEIGHTS_ENG_SEC
            "hist" -> WEIGHTS_HIST_SEC
            "inq1", "inq2" -> WEIGHTS_INQ_SEC
            "lang" -> WEIGHTS_LANG_SEC
            else -> null
        }
    }

    private fun resolveSubjectGroupId(step: CsatPresetStep): String {
        CsatEmbeddedData.CUE_NODE_BY_ID[step.nodeId]?.groupId?.let { return it }
        val subj = step.subject
        val period = step.period
        return when {
            subj.contains("국어") || subj.contains("Korean", ignoreCase = true) || period.startsWith("1") -> "kor"
            subj.contains("수학") || subj.contains("Math", ignoreCase = true) || period.startsWith("2") -> "math"
            subj.contains("영어") || subj.contains("English", ignoreCase = true) || period.startsWith("3") -> "eng"
            subj.contains("한국사") || subj.contains("History", ignoreCase = true) -> "hist"
            subj.contains("탐구") || subj.contains("Inquiry", ignoreCase = true) -> "inq1"
            subj.contains("제2외국어") || subj.contains("한문") || subj.contains("Second", ignoreCase = true) || period.startsWith("5") -> "lang"
            else -> ""
        }
    }

    /**
     * 최대 잔여법(Hamilton Method)으로 가중치 배열을 목표 초(second) 정수 합계에 정확히 비례 배분합니다.
     * - 표준 시험 시간과 동일하면 원본 초 배열을 오차 0으로 그대로 반환합니다.
     */
    fun scaleWeightsProportionalSeconds(weights: IntArray, targetTotalSec: Int): IntArray {
        if (weights.isEmpty()) return intArrayOf(max(1, targetTotalSec))
        val weightSum = weights.sum().coerceAtLeast(1)
        val safeTarget = max(targetTotalSec, weights.size)
        if (weightSum == safeTarget) {
            return weights.copyOf()
        }

        val exact = DoubleArray(weights.size) { i ->
            (weights[i].toDouble() * safeTarget.toDouble()) / weightSum.toDouble()
        }
        val assigned = IntArray(weights.size) { i ->
            floor(exact[i]).toInt().coerceAtLeast(1)
        }
        var diff = safeTarget - assigned.sum()

        if (diff > 0) {
            val order = weights.indices.sortedByDescending { exact[it] - floor(exact[it]) }
            var cursor = 0
            while (diff > 0) {
                assigned[order[cursor % order.size]]++
                diff--
                cursor++
            }
        } else if (diff < 0) {
            val order = weights.indices.sortedBy { exact[it] - floor(exact[it]) }
            var cursor = 0
            var guard = 0
            while (diff < 0 && guard < weights.size * 4) {
                val idx = order[cursor % order.size]
                if (assigned[idx] > 1) {
                    assigned[idx]--
                    diff++
                }
                cursor++
                guard++
            }
        }
        return assigned
    }

    /**
     * 앰비언트 핵심 단일 색상들을 세그먼트 개수에 따라 인접 구간이 겹치지 않게 배치합니다.
     */
    fun assignAmbientColorsToSegments(coreColors: IntArray, segmentCount: Int): IntArray {
        if (segmentCount <= 0) return IntArray(0)
        if (coreColors.isEmpty()) return IntArray(segmentCount) { PRESET_AMBIENT_CORES[0][0] }
        if (segmentCount == 1 || coreColors.size == 1) {
            return IntArray(segmentCount) { coreColors[0] }
        }

        // c0와 c2가 유사 계열(예: 라벤더/연보라, 코랄/로즈, 에메랄드/민트)이면
        // 대비색인 c1을 사이에 교차 배치(0, 1, 2, 1, ...)하여 인접 구간 경계를 선명하게 유지
        val useAlternatingWave = coreColors.size >= 3 && colorRgbDistance(coreColors[0], coreColors[2]) < 95.0
        val wavePattern = intArrayOf(0, 1, 2, 1)

        return IntArray(segmentCount) { i ->
            if (useAlternatingWave) {
                coreColors[wavePattern[i % wavePattern.size]]
            } else {
                coreColors[i % coreColors.size]
            }
        }
    }

    /**
     * 경과 구간(0..elapsedUnits)은 단일 Neutral Gray 세그먼트로 통합하고,
     * 잔여 구간(elapsedUnits..totalUnits)은 원래 세그먼트 경계와 앰비언트 색상을 그대로 유지합니다.
     */
    fun applyElapsedNeutralGray(
        baseLengths: IntArray,
        baseColors: IntArray,
        elapsedUnits: Int,
        totalUnits: Int,
        elapsedGrayColor: Int
    ): Pair<IntArray, IntArray> {
        val clampedElapsed = elapsedUnits.coerceIn(0, totalUnits)
        if (clampedElapsed <= 0) {
            return Pair(baseLengths.copyOf(), baseColors.copyOf())
        }
        if (clampedElapsed >= totalUnits) {
            return Pair(intArrayOf(totalUnits), intArrayOf(elapsedGrayColor))
        }

        val outLengths = ArrayList<Int>(baseLengths.size + 1)
        val outColors = ArrayList<Int>(baseLengths.size + 1)

        // 1) 이미 지나간 구간을 단일 Neutral Gray 세그먼트로 통일
        outLengths.add(clampedElapsed)
        outColors.add(elapsedGrayColor)

        // 2) 현재 진행 중 및 잔여 세그먼트 유지
        var cursor = 0
        for (i in baseLengths.indices) {
            val segStart = cursor
            val segEnd = cursor + baseLengths[i]
            cursor = segEnd
            if (segEnd <= clampedElapsed) continue
            val remainingInSeg = segEnd - max(segStart, clampedElapsed)
            if (remainingInSeg > 0) {
                outLengths.add(remainingInSeg)
                outColors.add(baseColors.getOrElse(i) { baseColors.first() })
            }
        }

        return Pair(outLengths.toIntArray(), outColors.toIntArray())
    }

    /**
     * 라이트/다크 모드 알림 배경에 프로그레스 바가 묻히지 않도록 HSL 명도 및 WCAG 대비율(>= 3.0:1)을 보정합니다.
     */
    fun adjustForNotificationReadability(argb: Int, isDarkMode: Boolean): Int {
        val hsl = rgbToHsl(argb)
        val surface = if (isDarkMode) DARK_SURFACE_ARGB else LIGHT_SURFACE_ARGB
        val minContrast = if (isDarkMode) 4.2 else 3.0

        // 초기 적정 명도·채도 범위 정규화
        if (isDarkMode) {
            hsl[2] = hsl[2].coerceIn(0.56f, 0.78f)
            if (hsl[1] > 0.08f) hsl[1] = hsl[1].coerceAtLeast(0.42f)
        } else {
            hsl[2] = hsl[2].coerceIn(0.32f, 0.52f)
            if (hsl[1] > 0.08f) hsl[1] = hsl[1].coerceAtLeast(0.45f)
        }

        var candidate = hslToRgb(hsl[0], hsl[1], hsl[2])
        var guard = 0
        while (contrastRatio(candidate, surface) < minContrast && guard < 24) {
            hsl[2] = if (isDarkMode) {
                (hsl[2] + 0.03f).coerceAtMost(0.90f)
            } else {
                (hsl[2] - 0.03f).coerceAtLeast(0.20f)
            }
            candidate = hslToRgb(hsl[0], hsl[1], hsl[2])
            guard++
        }
        return candidate
    }

    fun contrastRatio(argbA: Int, argbB: Int): Double {
        val lumA = relativeLuminance(argbA)
        val lumB = relativeLuminance(argbB)
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(argb: Int): Double {
        fun linearize(channel8: Int): Double {
            val s = channel8 / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = linearize((argb ushr 16) and 0xFF)
        val g = linearize((argb ushr 8) and 0xFF)
        val b = linearize(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun colorRgbDistance(argbA: Int, argbB: Int): Double {
        val dr = (((argbA ushr 16) and 0xFF) - ((argbB ushr 16) and 0xFF)).toDouble()
        val dg = (((argbA ushr 8) and 0xFF) - ((argbB ushr 8) and 0xFF)).toDouble()
        val db = ((argbA and 0xFF) - (argbB and 0xFF)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun rgbToHsl(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
