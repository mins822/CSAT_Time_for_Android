package com.example.update

import com.example.alarm.CsatLiveUpdateBuilder
import com.example.data.model.planner.DayTaskEntry
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialType
import com.example.data.repository.MockExamLogRange
import com.example.domain.alarm.MockExamArea
import com.example.domain.alarm.MockExamBellSessionTracker
import com.example.domain.alarm.StudySessionStatus
import com.example.domain.alarm.detectMockExamAreaFromBlock
import com.example.domain.alarm.isMockExamStudyBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MockExamBellAndLiveUpdateTest {

    @Test
    fun inquiryAreas_u5_1_bothStartAtNode025() {
        assertEquals("025", MockExamArea.INQUIRY_1.startNodeId)
        assertEquals("025", MockExamArea.INQUIRY_2.startNodeId)
        assertEquals("020", MockExamArea.KOREAN_HISTORY.startNodeId)
        assertEquals("033", MockExamArea.SECOND_LANG.startNodeId)
    }

    @Test
    fun detectMockExamArea_u5_2_autoDetectsSpecificAreaAndPromptsForGenericInquiry() {
        val koreanMockMat = LearningMaterialItem(
            id = "mat_kor_mock",
            materialType = MaterialType.BOOK,
            title = "이감 모의고사",
            presetKinds = setOf(MaterialKindPreset.MOCK_EXAM),
            selectedAreas = setOf(ExamAreaId.KOREAN)
        )
        val genericSciMat = LearningMaterialItem(
            id = "mat_sci_mock",
            materialType = MaterialType.BOOK,
            title = "서바이벌 물리학1 모의고사",
            presetKinds = setOf(MaterialKindPreset.MOCK_EXAM),
            selectedAreas = setOf(ExamAreaId.SCIENCE_INQUIRY)
        )
        val materials = mapOf(
            koreanMockMat.id to koreanMockMat,
            genericSciMat.id to genericSciMat
        )

        val korBlock = StudyBlock(
            id = "b_kor",
            taskId = "t1",
            chipIndex = 0,
            label = "이감 모의고사",
            categoryName = "국어",
            startCell = 0,
            lengthCells = 8,
            entry = DayTaskEntry(materialId = koreanMockMat.id)
        )
        assertTrue(isMockExamStudyBlock(korBlock, materials))
        assertEquals(MockExamArea.KOREAN, detectMockExamAreaFromBlock(korBlock, materials, emptyMap()))

        // 탐구 제1선택 / 제2선택 구분 없는 포괄 탐구 자료 -> null (팝업 선택 대상)
        val genericSciBlock = StudyBlock(
            id = "b_sci",
            taskId = "t2",
            chipIndex = 0,
            label = "물리학1 모의고사",
            categoryName = "탐구",
            startCell = 10,
            lengthCells = 3,
            entry = DayTaskEntry(materialId = genericSciMat.id)
        )
        assertNull(detectMockExamAreaFromBlock(genericSciBlock, materials, emptyMap()))

        // 탐구 제1선택 명시 시 INQUIRY_1 자동 매칭
        val explicitInq1Block = genericSciBlock.copy(categoryName = "탐구1")
        assertEquals(MockExamArea.INQUIRY_1, detectMockExamAreaFromBlock(explicitInq1Block, materials, emptyMap()))
    }

    @Test
    fun mockExamTracker_u3_u4_accumulatesMainToEndAndConsumesOnEndBell() {
        val tracker = MockExamBellSessionTracker()
        val block = StudyBlock(
            id = "blk_math",
            taskId = "t_math",
            chipIndex = 0,
            label = "실전 수학 모의",
            categoryName = "수학",
            startCell = 30,
            lengthCells = 10
        )

        // MAIN_TO_END: 예비령(009) 구간은 누적하지 않고 본령(011) 이후부터 누적
        tracker.beginContext(
            block = block,
            date = PlannerDate(2026, 11, 19),
            subjectIds = listOf("math_1"),
            materialIds = listOf("mat_math_mock"),
            baselineSeconds = 0L,
            area = MockExamArea.MATH,
            logRange = MockExamLogRange.MAIN_TO_END,
            startedAtEpochMs = 1_000_000L
        )
        tracker.onActiveTick(deltaMs = 30_000L, currentNodeId = "009", currentClockSec = 10 * 3600 + 25 * 60.0)
        assertEquals(0L, tracker.current()?.activeAccumulatedMs)

        // 본령 011 도달 후 누적
        tracker.markMainBellReachedIfMatched("011")
        tracker.onActiveTick(deltaMs = 120_000L, currentNodeId = "011", currentClockSec = 10 * 3600 + 32 * 60.0)
        assertEquals(120_000L, tracker.current()?.activeAccumulatedMs)
        assertEquals(120L, tracker.current()?.recordedDurationSeconds)

        assertFalse(tracker.isAreaEndBell("012"))
        assertTrue(tracker.isAreaEndBell("013"))

        val completed = tracker.completeAndConsume()
        assertNotNull(completed)
        assertEquals(MockExamArea.MATH, completed?.area)
        assertNull(tracker.current())
    }

    @Test
    fun liveUpdateBuilder_goalProgressClampsAt100AndFormatsOvertimeTexts() {
        val palette = CsatLiveUpdateBuilder.resolveAmbientPaletteFromIndex(
            paletteIndex = 1,
            isDarkMode = false
        )

        val half = CsatLiveUpdateBuilder.buildGoalProgressSpec(
            elapsedSeconds = 900L,
            targetSeconds = 1800L,
            ambientPalette = palette
        )
        assertEquals(900, half.progressCurrent)
        assertEquals(1800, half.progressMax)
        assertEquals(2, half.segmentLengths.size)

        val tiny = CsatLiveUpdateBuilder.buildGoalProgressSpec(
            elapsedSeconds = 3L,
            targetSeconds = 3600L,
            ambientPalette = palette
        )
        assertEquals(3, tiny.progressCurrent)
        assertEquals(3600, tiny.progressMax)

        val overtimeSpec = CsatLiveUpdateBuilder.buildGoalProgressSpec(
            elapsedSeconds = 2400L,
            targetSeconds = 1800L,
            ambientPalette = palette
        )
        assertEquals(1800, overtimeSpec.progressCurrent)
        assertEquals(1800, overtimeSpec.progressMax)
        assertEquals(1, overtimeSpec.segmentLengths.size)

        val normalTexts = CsatLiveUpdateBuilder.buildStudyLiveTexts(
            label = "비문학 독서",
            status = StudySessionStatus.RUNNING,
            totalElapsedSeconds = 600L,
            targetSeconds = 1800L,
            isKorean = true
        )
        assertEquals("비문학 독서", normalTexts.title)
        assertEquals("10:00 / 30:00", normalTexts.contentText)
        assertEquals("학습 진행 중", normalTexts.subText)

        val overtimeTexts = CsatLiveUpdateBuilder.buildStudyLiveTexts(
            label = "비문학 독서",
            status = StudySessionStatus.RUNNING,
            totalElapsedSeconds = 1925L,
            targetSeconds = 1800L,
            isKorean = true
        )
        assertEquals("목표 초과 +02:05 · 목표 30:00", overtimeTexts.contentText)
        assertEquals("목표 초과 진행 중", overtimeTexts.subText)
    }
}
