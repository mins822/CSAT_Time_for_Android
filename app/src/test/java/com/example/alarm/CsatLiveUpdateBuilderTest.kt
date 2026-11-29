package com.example.alarm

import com.example.ui.screens.timer.CsatEmbeddedData
import com.example.ui.screens.timer.CsatPreset
import com.example.ui.screens.timer.CsatPresetStep
import com.example.ui.screens.timer.CsatSequenceConfig
import com.example.ui.screens.timer.CsatSequenceEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsatLiveUpdateBuilderTest {

    private val darkPalette = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(
        paletteIndex = 1,
        isDarkMode = true
    )

    private val lightPalette = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(
        paletteIndex = 1,
        isDarkMode = false
    )

    @Test
    fun allSixSubjects_exactProportionalIntegerSecondSegmentsAtStart() {
        // Default sequence uses ENG_1307 (13:07~14:20 = 4380s); verify standard 6 subjects cleanly
        val preset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)

        // 1) 국어 영역 (80분 = 4800초 / 4개 구간: 18, 32, 27, 3분)
        val korIdx = preset.steps.indexOfFirst { it.nodeId == "005" }
        assertTrue(korIdx >= 0)
        val korWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, korIdx, preset.startSec, preset.endSec)
        val korSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = korIdx,
            currentClockSec = korWindow.startClockSec,
            isFinished = false,
            displayWindow = korWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(1080, 1920, 1620, 180), korSpec.segmentLengths)
        assertEquals(4800, korSpec.progressMax)
        assertEquals(0, korSpec.progressCurrent)

        // 2) 수학 영역 (100분 = 6000초 / 9개 구간: 30, 15, 8, 8, 9, 9, 9, 9, 3분)
        val mathIdx = preset.steps.indexOfFirst { it.nodeId == "011" }
        assertTrue(mathIdx >= 0)
        val mathWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, mathIdx, preset.startSec, preset.endSec)
        val mathSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = mathIdx,
            currentClockSec = mathWindow.startClockSec,
            isFinished = false,
            displayWindow = mathWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(1800, 900, 480, 480, 540, 540, 540, 540, 180), mathSpec.segmentLengths)
        assertEquals(6000, mathSpec.progressMax)

        // 3) 영어 영역 표준 70분 (4200초 / 5개 구간: 25, 13, 13, 16, 3분)
        val eng70Config = CsatSequenceConfig(
            selectedIds = listOf("ENG_1307", "017", "018"),
            intervalSecMap = mapOf("ENG_1307->017" to 3600, "017->018" to 600)
        )
        val eng70Preset = CsatSequenceEngine.buildCustomSequencePreset(eng70Config)
        val eng70Idx = eng70Preset.steps.indexOfFirst { it.nodeId == "ENG_1307" }
        assertTrue(eng70Idx >= 0)
        val eng70Window = CsatSequenceEngine.resolveRemainingDisplayWindow(eng70Preset.steps, eng70Idx, eng70Preset.startSec, eng70Preset.endSec)
        val eng70Spec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = eng70Preset,
            currentStepIndex = eng70Idx,
            currentClockSec = eng70Window.startClockSec,
            isFinished = false,
            displayWindow = eng70Window,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(1500, 780, 780, 960, 180), eng70Spec.segmentLengths)
        assertEquals(4200, eng70Spec.progressMax)

        // 3-b) 영어 영역 기본 13:07 듣기 포함 (4380초) 시 정수 초 비례 보정 합계 정확 일치
        val engDefaultIdx = preset.steps.indexOfFirst { it.nodeId == "ENG_1307" }
        assertTrue(engDefaultIdx >= 0)
        val engDefaultWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, engDefaultIdx, preset.startSec, preset.endSec)
        val engDefaultSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = engDefaultIdx,
            currentClockSec = engDefaultWindow.startClockSec,
            isFinished = false,
            displayWindow = engDefaultWindow,
            ambientPalette = darkPalette
        )
        assertEquals(5, engDefaultSpec.segmentLengths.size)
        assertEquals(4380, engDefaultSpec.segmentLengths.sum())

        // 4) 한국사 영역 (30분 = 1800초 / 균등 4분할: 각 7분 30초 = 450초)
        val histIdx = preset.steps.indexOfFirst { it.nodeId == "022" }
        assertTrue(histIdx >= 0)
        val histWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, histIdx, preset.startSec, preset.endSec)
        val histSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = histIdx,
            currentClockSec = histWindow.startClockSec,
            isFinished = false,
            displayWindow = histWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(450, 450, 450, 450), histSpec.segmentLengths)
        assertEquals(1800, histSpec.progressMax)

        // 5) 탐구 영역 제1선택 및 제2선택 (각 30분 = 1800초 / 5개 구간: 3, 6, 6, 13, 2분)
        for (inqNodeId in listOf("026", "029")) {
            val inqIdx = preset.steps.indexOfFirst { it.nodeId == inqNodeId }
            assertTrue("Missing $inqNodeId", inqIdx >= 0)
            val inqWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, inqIdx, preset.startSec, preset.endSec)
            val inqSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
                preset = preset,
                currentStepIndex = inqIdx,
                currentClockSec = inqWindow.startClockSec,
                isFinished = false,
                displayWindow = inqWindow,
                ambientPalette = darkPalette
            )
            assertArrayEquals(intArrayOf(180, 360, 360, 780, 120), inqSpec.segmentLengths)
            assertEquals(1800, inqSpec.progressMax)
        }

        // 6) 제2외국어/한문 영역 (40분 = 2400초 / 균등 4분할: 각 10분 = 600초)
        val langIdx = preset.steps.indexOfFirst { it.nodeId == "035" }
        assertTrue(langIdx >= 0)
        val langWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, langIdx, preset.startSec, preset.endSec)
        val langSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = langIdx,
            currentClockSec = langWindow.startClockSec,
            isFinished = false,
            displayWindow = langWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(600, 600, 600, 600), langSpec.segmentLengths)
        assertEquals(2400, langSpec.progressMax)
    }

    @Test
    fun elapsedPortion_unifiesIntoSingleNeutralGrayAndPreservesRemainingAmbientSegments() {
        val preset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
        val korIdx = preset.steps.indexOfFirst { it.nodeId == "005" }
        val korWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, korIdx, preset.startSec, preset.endSec)

        // 30분(=1800초) 경과: 첫 세그먼트(1080초) 완료 + 두번째 세그먼트(1920초) 중 720초 경과 → 1200초 잔여
        // 결과 세그먼트: [1800 (Neutral Gray), 1200 (seg1), 1620 (seg2), 180 (seg3)]
        val midSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = korIdx,
            currentClockSec = korWindow.startClockSec + 1800.0,
            isFinished = false,
            displayWindow = korWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(1800, 1200, 1620, 180), midSpec.segmentLengths)
        assertEquals(4800, midSpec.segmentLengths.sum())
        assertEquals(1800, midSpec.progressCurrent)
        assertEquals(CsatLiveUpdateBuilder.NEUTRAL_GRAY_DARK, midSpec.segmentColors[0])
        assertTrue(midSpec.segmentColors.drop(1).all { it != CsatLiveUpdateBuilder.NEUTRAL_GRAY_DARK })

        // 종료 10분 전(warn) 단계로 진입해도 같은 국어 4800초 바 연속 유지 (4200초 경과 + 잔여 420초 + 마지막 180초)
        val korWarnIdx = preset.steps.indexOfFirst { it.nodeId == "006" }
        assertTrue(korWarnIdx >= 0)
        val warnWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, korWarnIdx, preset.startSec, preset.endSec)
        val warnSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = korWarnIdx,
            currentClockSec = warnWindow.startClockSec + 4200.0,
            isFinished = false,
            displayWindow = warnWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(4200, 420, 180), warnSpec.segmentLengths)
        assertEquals(4200, warnSpec.progressCurrent)
        assertEquals(4800, warnSpec.progressMax)
        assertEquals(CsatLiveUpdateBuilder.NEUTRAL_GRAY_DARK, warnSpec.segmentColors[0])

        // 완료 상태: 전체 단일 Neutral Gray
        val finishedSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
            preset = preset,
            currentStepIndex = korIdx,
            currentClockSec = korWindow.endClockSec,
            isFinished = true,
            displayWindow = korWindow,
            ambientPalette = darkPalette
        )
        assertArrayEquals(intArrayOf(4800), finishedSpec.segmentLengths)
        assertArrayEquals(intArrayOf(CsatLiveUpdateBuilder.NEUTRAL_GRAY_DARK), finishedSpec.segmentColors)
        assertEquals(4800, finishedSpec.progressCurrent)
    }

    @Test
    fun nonMainPhases_useSingleSegmentWithoutSplitting() {
        val preset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)

        // 입실(entry), 예비령(prelim), 준비령(prep), 쉬는시간/점심시간(end) 모두 단일 세그먼트
        val nonMainTypes = listOf("entry", "prelim", "prep", "end")
        for (stageType in nonMainTypes) {
            val idx = preset.steps.indexOfFirst { it.stageType == stageType && it != preset.steps.last() }
            assertTrue("Missing stageType=$stageType", idx >= 0)
            val window = CsatSequenceEngine.resolveRemainingDisplayWindow(preset.steps, idx, preset.startSec, preset.endSec)
            val windowSec = (window.endClockSec - window.startClockSec).toInt()
            assertTrue("Expected positive window for $stageType", windowSec > 0)

            // 시작 시점: 분할 없이 1개 구간
            val startSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
                preset = preset,
                currentStepIndex = idx,
                currentClockSec = window.startClockSec,
                isFinished = false,
                displayWindow = window,
                ambientPalette = lightPalette
            )
            assertEquals("Expected single segment for $stageType", 1, startSpec.segmentLengths.size)
            assertEquals(windowSec, startSpec.segmentLengths[0])
            assertEquals(lightPalette.accentColor, startSpec.segmentColors[0])

            // 중간 시점: [경과 Neutral Gray, 잔여 1개 Ambient 구간]
            val halfSec = windowSec / 2
            val midSpec = CsatLiveUpdateBuilder.buildWindowProgressSpec(
                preset = preset,
                currentStepIndex = idx,
                currentClockSec = window.startClockSec + halfSec,
                isFinished = false,
                displayWindow = window,
                ambientPalette = lightPalette
            )
            assertEquals(2, midSpec.segmentLengths.size)
            assertEquals(halfSec, midSpec.segmentLengths[0])
            assertEquals(windowSec - halfSec, midSpec.segmentLengths[1])
            assertEquals(CsatLiveUpdateBuilder.NEUTRAL_GRAY_LIGHT, midSpec.segmentColors[0])
            assertEquals(lightPalette.accentColor, midSpec.segmentColors[1])
        }
    }

    @Test
    fun ambientPalettes_meetReadabilityContrastAndAvoidAdjacentDuplicates() {
        val darkSurface = 0xFF1D201F.toInt()
        val lightSurface = 0xFFF8F9FA.toInt()

        for (paletteIdx in 0..5) {
            val darkPal = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(paletteIdx, isDarkMode = true)
            val lightPal = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(paletteIdx, isDarkMode = false)

            for (c in darkPal.coreColors) {
                val contrast = CsatLiveUpdateBuilder.contrastRatio(c, darkSurface)
                assertTrue("Dark palette $paletteIdx contrast too low: $contrast", contrast >= 4.2)
            }
            for (c in lightPal.coreColors) {
                val contrast = CsatLiveUpdateBuilder.contrastRatio(c, lightSurface)
                assertTrue("Light palette $paletteIdx contrast too low: $contrast", contrast >= 3.0)
            }

            // 9구간(수학 영역) 배치 시 인접 세그먼트가 같은 색을 갖지 않음
            val mathColors = CsatLiveUpdateBuilder.assignAmbientColorsToSegments(darkPal.coreColors, 9)
            assertEquals(9, mathColors.size)
            for (i in 1 until mathColors.size) {
                assertNotEquals("Adjacent duplicate at index $i for palette $paletteIdx", mathColors[i - 1], mathColors[i])
            }
        }
    }

    @Test
    fun syncInterval_clampsBetween15And30Seconds() {
        assertEquals(15L, CsatLiveUpdateBuilder.computePeriodicSyncIntervalSec(60))
        assertEquals(15L, CsatLiveUpdateBuilder.computePeriodicSyncIntervalSec(3600))
        assertEquals(20L, CsatLiveUpdateBuilder.computePeriodicSyncIntervalSec(5600))
        assertEquals(30L, CsatLiveUpdateBuilder.computePeriodicSyncIntervalSec(30000))
    }

    @Test
    fun buildDisplayTexts_matchesTemplateFormatInKoreanAndEnglish() {
        val preset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
        val mainKorIdx = preset.steps.indexOfFirst { it.subject.contains("국어") && it.stageType == "main" }
        assertTrue(mainKorIdx >= 0)

        val window = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps = preset.steps,
            currentStepIndex = mainKorIdx,
            presetStartSec = preset.startSec,
            presetEndSec = preset.endSec
        )

        val koTexts = CsatLiveUpdateBuilder.buildDisplayTexts(
            preset = preset,
            currentStepIndex = mainKorIdx,
            isPaused = false,
            isFinished = false,
            displayWindow = window,
            isKorean = true
        )
        assertEquals("국어 영역 · 본령", koTexts.title)
        assertEquals("${mainKorIdx + 1} / ${preset.steps.size} 단계 · 1교시", koTexts.contentText)
        assertEquals("10:00 종료", koTexts.subText)

        val enTexts = CsatLiveUpdateBuilder.buildDisplayTexts(
            preset = preset,
            currentStepIndex = mainKorIdx,
            isPaused = false,
            isFinished = false,
            displayWindow = window,
            isKorean = false
        )
        assertTrue(enTexts.title.contains("Korean"))
        assertTrue(enTexts.contentText.startsWith("Step ${mainKorIdx + 1} / ${preset.steps.size}"))
        assertEquals("Ends 10:00", enTexts.subText)

        val pausedKo = CsatLiveUpdateBuilder.buildDisplayTexts(
            preset = preset,
            currentStepIndex = mainKorIdx,
            isPaused = true,
            isFinished = false,
            displayWindow = window,
            isKorean = true
        )
        assertTrue(pausedKo.contentText.endsWith("· 일시정지"))
        assertEquals("일시정지됨", pausedKo.subText)
    }

    @Test
    fun stopwatchProgressSpec_uses60SecondCycleWithNeutralGrayAndAmbientColors() {
        val spec = CsatLiveUpdateBuilder.buildStopwatchProgressSpec(
            elapsedSec = 30.0,
            ambientPalette = darkPalette
        )
        // 30초 경과 → [30 (Neutral Gray), 15 (seg2), 15 (seg3)]
        assertArrayEquals(intArrayOf(30, 15, 15), spec.segmentLengths)
        assertEquals(60, spec.progressMax)
        assertEquals(30, spec.progressCurrent)
        assertEquals(CsatLiveUpdateBuilder.NEUTRAL_GRAY_DARK, spec.segmentColors[0])
        assertEquals(15L, spec.syncIntervalSec)
    }
}
