package com.example.update

import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.planner.deriveStudyChips
import com.example.data.model.planner.persistResolvedChipColors
import com.example.ui.theme.OklabColor
import com.example.ui.theme.SubjectColorFamily
import com.example.ui.theme.TaskChipColorResolver
import com.example.ui.theme.TaskColorNode
import com.example.ui.theme.TaskColorPool
import com.example.ui.theme.UnifiedServiceColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnifiedColorSystemTest {

    @Test
    fun colorPool_generates1157DeterministicValidCandidates() {
        val first = TaskColorPool.generate()
        val second = TaskColorPool.generate()

        assertEquals(1157, first.size)
        assertEquals(1152, first.count { !it.isNeutral })
        assertEquals(5, first.count { it.isNeutral })
        assertEquals(first.map { it.id }, second.map { it.id })

        val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")
        first.forEach { c ->
            assertTrue("id prefix mismatch: ${c.id}", c.id.startsWith(TaskColorPool.TOKEN_PREFIX))
            assertTrue("invalid lightHex: ${c.lightHex}", hexRegex.matches(c.lightHex))
            assertTrue("invalid darkHex: ${c.darkHex}", hexRegex.matches(c.darkHex))
            assertNotNull(TaskColorPool.findById(c.id))
        }
    }

    @Test
    fun gamutClamp_keepsLightnessAndHueCloseForOutOfGamutChroma() {
        val clampedHex = OklabColor.toHex(lightness = 0.72, chroma = 0.35, hue = 150.0)
        val oklch = OklabColor.toOklch(OklabColor.fromHex(clampedHex))
        val hueDiff = abs(oklch.h - 150.0).let { minOf(it, 360.0 - it) }

        assertTrue("Expected lightness near 0.72, got ${oklch.l}", abs(oklch.l - 0.72) < 0.04)
        assertTrue("Expected hue near 150, got ${oklch.h}", hueDiff < 8.0)
        assertTrue("Expected chroma reduced from 0.35, got ${oklch.c}", oklch.c < 0.35)
    }

    @Test
    fun fixedRepresentativeColors_matchSpecification() {
        assertEquals("#3478C6", UnifiedServiceColors.EXAM_OPERATION_HEX)
        assertEquals("#805DB8", UnifiedServiceColors.LEARNING_MANAGEMENT_HEX)
        assertEquals("#C8752B", UnifiedServiceColors.SCHEDULE_MANAGEMENT_HEX)
        assertEquals("#13887E", UnifiedServiceColors.STUDY_PLAN_HEX)
        assertEquals("#B84F80", UnifiedServiceColors.STUDY_RECORD_HEX)
        assertEquals("#2F8559", UnifiedServiceColors.PROGRESS_MANAGEMENT_HEX)
        assertEquals("#5B64B6", UnifiedServiceColors.SUBJECT_MANAGEMENT_HEX)
    }

    @Test
    fun subjectFamilies_matchUserRequestedColors_andKoreanHistoryPrecedesSocial() {
        assertEquals(SubjectColorFamily.KOREAN, TaskChipColorResolver.matchSubjectFamily("국어"))
        assertEquals(SubjectColorFamily.MATH, TaskChipColorResolver.matchSubjectFamily("미적분"))
        assertEquals(SubjectColorFamily.ENGLISH, TaskChipColorResolver.matchSubjectFamily("영어 독해"))
        assertEquals(SubjectColorFamily.KOREAN_HISTORY, TaskChipColorResolver.matchSubjectFamily("한국사"))
        assertEquals(SubjectColorFamily.SCIENCE, TaskChipColorResolver.matchSubjectFamily("과학탐구 물리학1"))
        assertEquals(SubjectColorFamily.SOCIAL, TaskChipColorResolver.matchSubjectFamily("사회문화"))
        assertEquals(SubjectColorFamily.FOREIGN, TaskChipColorResolver.matchSubjectFamily("제2외국어 일본어"))

        assertEquals(UnifiedServiceColors.SUBJECT_KOREAN_HEX, TaskChipColorResolver.representativeHexForSubject("국어"))
        assertEquals(UnifiedServiceColors.SUBJECT_MATH_HEX, TaskChipColorResolver.representativeHexForSubject("수학"))
        assertEquals(UnifiedServiceColors.SUBJECT_ENGLISH_HEX, TaskChipColorResolver.representativeHexForSubject("영어"))
        assertEquals(UnifiedServiceColors.SUBJECT_KOREAN_HISTORY_HEX, TaskChipColorResolver.representativeHexForSubject("한국사"))
        assertEquals(UnifiedServiceColors.SUBJECT_SCIENCE_HEX, TaskChipColorResolver.representativeHexForSubject("지구과학1"))
        assertEquals(UnifiedServiceColors.SUBJECT_SOCIAL_HEX, TaskChipColorResolver.representativeHexForSubject("생활과 윤리"))
        assertEquals(UnifiedServiceColors.SUBJECT_FOREIGN_HEX, TaskChipColorResolver.representativeHexForSubject("한문"))

        // 노란(국어) / 주황(영어) / 갈색(사탐) 대표 색상 간 OKLab 식별 거리 확인
        val dKorEng = OklabColor.distance(UnifiedServiceColors.SUBJECT_KOREAN_HEX, UnifiedServiceColors.SUBJECT_ENGLISH_HEX)
        val dEngSoc = OklabColor.distance(UnifiedServiceColors.SUBJECT_ENGLISH_HEX, UnifiedServiceColors.SUBJECT_SOCIAL_HEX)
        val dKorSoc = OklabColor.distance(UnifiedServiceColors.SUBJECT_KOREAN_HEX, UnifiedServiceColors.SUBJECT_SOCIAL_HEX)
        assertTrue("국어-영어 색차 부족: $dKorEng", dKorEng >= TaskChipColorResolver.MIN_DISTANCE)
        assertTrue("영어-사탐 색차 부족: $dEngSoc", dEngSoc >= TaskChipColorResolver.MIN_DISTANCE)
        assertTrue("국어-사탐 색차 부족: $dKorSoc", dKorSoc >= TaskChipColorResolver.MIN_DISTANCE)
    }

    @Test
    fun assignColors_separatesAdjacentSameSubjectChips_beyondMinDistance() {
        val keys = (0 until 6).map { "math_$it" }
        val neighbors = TaskChipColorResolver.buildFlowNeighborMap(keys, estimatedRowCapacity = 3)
        val nodes = keys.map { key ->
            TaskColorNode(taskId = key, subject = "수학", neighborIds = neighbors[key].orEmpty())
        }

        val lightAssigned = TaskChipColorResolver.assignColors(nodes, darkTheme = false)
        val darkAssigned = TaskChipColorResolver.assignColors(nodes, darkTheme = true)

        assertEquals(6, lightAssigned.size)
        assertEquals(6, darkAssigned.size)

        keys.forEach { key ->
            val myHex = lightAssigned.getValue(key).colorHex
            neighbors.getValue(key).forEach { nKey ->
                val nHex = lightAssigned.getValue(nKey).colorHex
                val dist = OklabColor.distance(myHex, nHex)
                assertTrue(
                    "Adjacent light chips $key($myHex) and $nKey($nHex) too close: $dist",
                    dist >= TaskChipColorResolver.MIN_DISTANCE
                )
            }
            val myDarkHex = darkAssigned.getValue(key).colorHex
            neighbors.getValue(key).forEach { nKey ->
                val nDarkHex = darkAssigned.getValue(nKey).colorHex
                val dist = OklabColor.distance(myDarkHex, nDarkHex)
                assertTrue(
                    "Adjacent dark chips $key($myDarkHex) and $nKey($nDarkHex) too close: $dist",
                    dist >= TaskChipColorResolver.MIN_DISTANCE
                )
            }
        }
    }

    @Test
    fun assignColors_locksUserFixedColor_andPreservesNonConflictingSavedColors() {
        val fixedHex = "#123456"
        val existingCandidate = TaskColorPool.all().first { it.hue == 150.0 && it.toneIndex == 1 && it.chroma == 0.19 }

        val nodes = listOf(
            TaskColorNode(
                taskId = "a",
                subject = "국어",
                neighborIds = setOf("b"),
                savedColorHex = fixedHex,
                savedColorId = null,
                isUserFixed = true
            ),
            TaskColorNode(
                taskId = "b",
                subject = "수학",
                neighborIds = setOf("a", "c"),
                savedColorHex = existingCandidate.lightHex,
                savedColorId = existingCandidate.id,
                isUserFixed = false
            ),
            TaskColorNode(
                taskId = "c",
                subject = "수학",
                neighborIds = setOf("b"),
                savedColorHex = null,
                savedColorId = null,
                isUserFixed = false
            )
        )

        val resolved = TaskChipColorResolver.assignColors(nodes, darkTheme = false)
        assertEquals(fixedHex, resolved.getValue("a").colorHex)
        assertTrue(resolved.getValue("a").isUserFixed)
        assertEquals(existingCandidate.id, resolved.getValue("b").colorTokenId)
        assertEquals(existingCandidate.lightHex, resolved.getValue("b").colorHex)
        assertFalse(resolved.getValue("c").isUserFixed)

        val distBC = OklabColor.distance(resolved.getValue("b").colorHex, resolved.getValue("c").colorHex)
        assertTrue("New adjacent chip c must separate from preserved chip b: $distBC", distBC >= TaskChipColorResolver.MIN_DISTANCE)
    }

    @Test
    fun assignColors_minimallyRepairsConflictingSavedColor() {
        val sameCandidate = TaskColorPool.all().first { it.hue == 250.0 && it.toneIndex == 1 && it.chroma == 0.19 }
        val nodes = listOf(
            TaskColorNode(
                taskId = "fixed",
                subject = "과학탐구",
                neighborIds = setOf("auto"),
                savedColorHex = sameCandidate.lightHex,
                savedColorId = sameCandidate.id,
                isUserFixed = true
            ),
            TaskColorNode(
                taskId = "auto",
                subject = "과학탐구",
                neighborIds = setOf("fixed"),
                savedColorHex = sameCandidate.lightHex,
                savedColorId = sameCandidate.id,
                isUserFixed = false
            )
        )

        val resolved = TaskChipColorResolver.assignColors(nodes, darkTheme = false)
        assertEquals(sameCandidate.lightHex, resolved.getValue("fixed").colorHex)
        val dist = OklabColor.distance(resolved.getValue("fixed").colorHex, resolved.getValue("auto").colorHex)
        assertTrue("Conflicting non-fixed node must be reassigned away from fixed node: $dist", dist >= TaskChipColorResolver.MIN_DISTANCE)
    }

    @Test
    fun dailyPlanJson_roundTripsColorTokens_andDecodesLegacyJsonSafely() {
        val candidate = TaskColorPool.all().first { it.hue == 100.0 && it.toneIndex == 2 }
        val task = DayTask(
            id = "t1",
            category = "국어, 수학",
            task = "독서, 미적분",
            chipColorHexes = mapOf("0" to candidate.lightHex, "1" to "#2E9A62"),
            chipColorTokenIds = mapOf("0" to candidate.id),
            chipColorUserFixed = setOf("0")
        )
        val encodedTasks = DayPlan.encodeTasks(listOf(task))
        val decodedTasks = DayPlan.decodeTasks(encodedTasks)
        assertEquals(task.chipColorHexes, decodedTasks[0].chipColorHexes)
        assertEquals(task.chipColorTokenIds, decodedTasks[0].chipColorTokenIds)
        assertEquals(task.chipColorUserFixed, decodedTasks[0].chipColorUserFixed)

        val block = StudyBlock(
            id = "b1",
            taskId = "t1",
            chipIndex = 0,
            label = "독서",
            categoryName = "국어",
            colorHex = candidate.lightHex,
            startCell = 10,
            lengthCells = 6,
            colorTokenId = candidate.id,
            isUserFixedColor = true
        )
        val encodedBlocks = DayPlan.encodeBlocks(listOf(block))
        val decodedBlocks = DayPlan.decodeBlocks(encodedBlocks)
        assertEquals(candidate.id, decodedBlocks[0].colorTokenId)
        assertTrue(decodedBlocks[0].isUserFixedColor)

        // Legacy JSON without optional color fields
        val legacyTasks = DayPlan.decodeTasks("""[{"i":"old1","c":"영어","t":"구문","d":false}]""")
        assertTrue(legacyTasks[0].chipColorHexes.isEmpty())
        assertTrue(legacyTasks[0].chipColorTokenIds.isEmpty())
        assertTrue(legacyTasks[0].chipColorUserFixed.isEmpty())

        val legacyBlocks = DayPlan.decodeBlocks(
            """[{"id":"ob1","taskId":"old1","chipIndex":0,"label":"구문","cat":"영어","col":"#E07B2D","start":0,"len":3,"done":false}]"""
        )
        assertNull(legacyBlocks[0].colorTokenId)
        assertFalse(legacyBlocks[0].isUserFixedColor)
    }

    @Test
    fun deriveStudyChipsAndPersist_separatesAdjacentSameSubjectAndSavesTokens() {
        val date = PlannerDate(2026, 12, 20)
        val plan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "수학", task = "드릴, 뉴런, 시냅스")
            }
        )
        val chips = plan.deriveStudyChips(darkTheme = false)
        assertEquals(3, chips.size)
        chips.forEach { assertNotNull("Expected colorTokenId for ${it.label}", it.colorTokenId) }

        val d01 = OklabColor.distance(chips[0].colorHex, chips[1].colorHex)
        val d12 = OklabColor.distance(chips[1].colorHex, chips[2].colorHex)
        assertTrue("Expected distinct color between chips 0 and 1: $d01", d01 >= TaskChipColorResolver.MIN_DISTANCE)
        assertTrue("Expected distinct color between chips 1 and 2: $d12", d12 >= TaskChipColorResolver.MIN_DISTANCE)

        val persisted = plan.persistResolvedChipColors(darkTheme = false)
        assertEquals(3, persisted.tasks[0].chipColorHexes.size)
        assertEquals(3, persisted.tasks[0].chipColorTokenIds.size)
    }
}
