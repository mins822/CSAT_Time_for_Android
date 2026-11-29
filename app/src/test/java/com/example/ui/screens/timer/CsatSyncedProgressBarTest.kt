package com.example.ui.screens.timer

import androidx.compose.ui.unit.dp
import com.example.alarm.CsatLiveUpdateBuilder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CsatSyncedProgressBarTest {

    private val fullPreset: CsatPreset = CsatSequenceEngine.buildCustomSequencePreset(
        CsatSequenceEngine.validateConfig(
            CsatSequenceConfig(
                selectedIds = CsatEmbeddedData.CUE_NODES.map { it.id }
            )
        )
    )

    private val darkPalette = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(
        paletteIndex = 1,
        isDarkMode = true
    )

    private fun indexOfNode(nodeId: String): Int {
        val idx = fullPreset.steps.indexOfFirst { it.nodeId == nodeId }
        require(idx >= 0) { "Node $nodeId not found in fullPreset" }
        return idx
    }

    private fun resolveAtNode(
        nodeId: String,
        elapsedInsideWindowSec: Double = 60.0,
        phase: CsatTimerPhase = CsatTimerPhase.HOLD,
        isStopwatchMode: Boolean = false,
        isFinished: Boolean = false
    ): CsatSyncedExamProgressModel? {
        val idx = indexOfNode(nodeId)
        val window = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps = fullPreset.steps,
            currentStepIndex = idx,
            presetStartSec = fullPreset.startSec,
            presetEndSec = fullPreset.endSec
        )
        return resolveCsatSyncedExamProgressModel(
            phase = phase,
            isStopwatchMode = isStopwatchMode,
            isFinished = isFinished,
            currentClockSec = window.startClockSec + elapsedInsideWindowSec,
            displayWindow = window,
            ambientPalette = darkPalette
        )
    }

    @Test
    fun visibility_hiddenBeforeMainAndAtEndBellAndInactiveStates() {
        // 입실 · 예비령 · 준비령 · 종료령 모두 숨김
        val hiddenNodeIds = listOf(
            "001", "002", "003", "004", "007", // 국어 입실~준비령, 종료령
            "008", "009", "010", "013",        // 수학 입실~준비령, 종료령
            "014", "015", "016", "018",        // 영어 입실~준비령, 종료령
            "019", "020", "021", "024",        // 한국사 입실~준비령, 종료령
            "025", "028",                      // 탐구1 준비령, 종료령
            "031"                              // 탐구2 종료령
        )
        hiddenNodeIds.forEach { nodeId ->
            assertNull("Expected hidden at node $nodeId", resolveAtNode(nodeId))
        }

        // 본령이어도 스톱워치 모드, 완료 상태, IDLE/DROP 단계에서는 숨김
        assertNull(resolveAtNode("005", isStopwatchMode = true))
        assertNull(resolveAtNode("005", isFinished = true))
        assertNull(resolveAtNode("005", phase = CsatTimerPhase.IDLE))
        assertNull(resolveAtNode("005", phase = CsatTimerPhase.DROP))
    }

    @Test
    fun segments_matchLiveUpdateBuilderExactlyForAllRequestedSubjects() {
        // 1교시 국어 (80분 = 4800초): 18:32:27:3
        val kor = resolveAtNode("005", elapsedInsideWindowSec = 1200.0)
        assertNotNull(kor)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_KOR_SEC, kor!!.segmentLengths)
        assertEquals(1200f / 4800f, kor.progressFraction, 1e-4f)
        assertArrayEquals(
            CsatLiveUpdateBuilder.assignAmbientColorsToSegments(darkPalette.coreColors, 4),
            kor.segmentColors
        )

        // 국어 종료 10분 전(warn)에서도 본령~종료령 구간이 끊김 없이 연속 진행
        val korWarn = resolveAtNode("006", elapsedInsideWindowSec = 4200.0)
        assertNotNull(korWarn)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_KOR_SEC, korWarn!!.segmentLengths)
        assertEquals(4200f / 4800f, korWarn.progressFraction, 1e-4f)

        // 2교시 수학 (100분 = 6000초): 30:15:8:8:9:9:9:9:3
        val math = resolveAtNode("011", elapsedInsideWindowSec = 1800.0)
        assertNotNull(math)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_MATH_SEC, math!!.segmentLengths)
        assertEquals(9, math.segmentLengths.size)
        assertEquals(1800f / 6000f, math.progressFraction, 1e-4f)

        // 3교시 영어 (13:07 ~ 14:20 = 73분 = 4380초): 25:13:13:16:3 비례 배분
        val engIdx = indexOfNode("ENG_1307")
        val engWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            fullPreset.steps, engIdx, fullPreset.startSec, fullPreset.endSec
        )
        val engExpected = CsatLiveUpdateBuilder.scaleWeightsProportionalSeconds(
            CsatLiveUpdateBuilder.WEIGHTS_ENG_SEC,
            (engWindow.endClockSec - engWindow.startClockSec).toInt()
        )
        val eng = resolveAtNode("ENG_1307", elapsedInsideWindowSec = 600.0)
        assertNotNull(eng)
        assertArrayEquals(engExpected, eng!!.segmentLengths)
        assertEquals(5, eng.segmentLengths.size)

        // 4교시 한국사 (30분 = 1800초): 4균등 (450초 x 4)
        val hist = resolveAtNode("022", elapsedInsideWindowSec = 450.0)
        assertNotNull(hist)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_HIST_SEC, hist!!.segmentLengths)
        assertEquals(0.25f, hist.progressFraction, 1e-4f)

        // 4교시 탐구 제1선택 (30분 = 1800초): 3:6:6:13:2
        val inq1 = resolveAtNode("026", elapsedInsideWindowSec = 180.0)
        assertNotNull(inq1)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_INQ_SEC, inq1!!.segmentLengths)
        assertEquals(0.10f, inq1.progressFraction, 1e-4f)

        // 4교시 탐구 제2선택 (30분 = 1800초): 3:6:6:13:2
        val inq2 = resolveAtNode("029", elapsedInsideWindowSec = 900.0)
        assertNotNull(inq2)
        assertArrayEquals(CsatLiveUpdateBuilder.WEIGHTS_INQ_SEC, inq2!!.segmentLengths)
        assertEquals(0.50f, inq2.progressFraction, 1e-4f)
    }

    @Test
    fun pauseCancelSpanWidth_matchesTwoButtonsPlusTenDpGap() {
        assertEquals(282.dp, csatPauseCancelSpanWidthDp(CsatFormFactor.TABLET_WIDE))
        assertEquals(282.dp, csatPauseCancelSpanWidthDp(CsatFormFactor.FOLDABLE_INNER))
        assertEquals(258.dp, csatPauseCancelSpanWidthDp(CsatFormFactor.COMPACT_PHONE))
        assertEquals(238.dp, csatPauseCancelSpanWidthDp(CsatFormFactor.NARROW_PHONE))
    }

    @Test
    fun trackerDragXMapping_roundTripsAcrossMultiSegmentSubjects() {
        val drawWidth = 600f
        val cornerR = 12f
        val subjectCases = listOf(
            CsatLiveUpdateBuilder.WEIGHTS_KOR_SEC to 8f,
            CsatLiveUpdateBuilder.WEIGHTS_MATH_SEC to 6f,
            CsatLiveUpdateBuilder.WEIGHTS_ENG_SEC to 8f,
            CsatLiveUpdateBuilder.WEIGHTS_HIST_SEC to 8f,
            CsatLiveUpdateBuilder.WEIGHTS_INQ_SEC to 8f
        )
        val sampleFractions = listOf(0.05f, 0.22f, 0.47f, 0.68f, 0.89f, 0.96f)

        subjectCases.forEach { (weights, gapPx) ->
            sampleFractions.forEach { frac ->
                val x = computeTrackerFrontierX(
                    progressFraction = frac,
                    segmentLengths = weights,
                    drawWidth = drawWidth,
                    gapPx = gapPx,
                    cornerRadiusPx = cornerR
                )
                val mappedBack = mapDragXToProgressFraction(
                    dragX = x,
                    segmentLengths = weights,
                    drawWidth = drawWidth,
                    gapPx = gapPx
                )
                assertEquals(frac, mappedBack, 1e-3f)
            }
            assertEquals(0f, mapDragXToProgressFraction(-20f, weights, drawWidth, gapPx), 1e-5f)
            assertEquals(1f, mapDragXToProgressFraction(drawWidth + 20f, weights, drawWidth, gapPx), 1e-5f)
        }
    }
}
