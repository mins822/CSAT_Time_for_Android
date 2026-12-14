package com.example.update

import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.SeriesSeasonSpec
import com.example.data.repository.ProgressManagementRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 진도 관리(강의 추가 & 강좌·교재 양방향 연계 동기화) 모델 및 저장소 검증 단위 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressManagementModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun materialType_providesDynamicLabelsUnitsAndOpposites() {
        assertEquals("강좌", MaterialType.COURSE.titleKo)
        assertEquals("강", MaterialType.COURSE.unitKo)
        assertEquals(MaterialType.BOOK, MaterialType.COURSE.opposite)

        assertEquals("교재", MaterialType.BOOK.titleKo)
        assertEquals("쪽", MaterialType.BOOK.unitKo)
        assertEquals(MaterialType.COURSE, MaterialType.BOOK.opposite)
    }

    @Test
    fun curriculumCatalog_containsFullStandardCsatAreasAndSubjects() {
        assertEquals(7, ExamAreaId.entries.size)
        assertEquals(4, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.KOREAN)).size)
        val mathSubjects = CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.MATH))
        assertEquals(5, mathSubjects.size)
        assertTrue(mathSubjects.any { it.titleKo == "기하" })
        assertEquals(1, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.ENGLISH)).size)
        assertEquals(1, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.KOREAN_HISTORY)).size)
        assertEquals(9, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.SOCIAL_INQUIRY)).size)
        assertEquals(8, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.SCIENCE_INQUIRY)).size)
        assertEquals(6, CurriculumCatalog.subjectsForAreas(setOf(ExamAreaId.VOCATIONAL_INQUIRY)).size)
    }

    @Test
    fun resolveChaptersToSave_autoSelectsAllChaptersWhenSubjectHasNoExplicitSelection() {
        val math1 = CurriculumCatalog.findSubject("math_1")!!
        val math2 = CurriculumCatalog.findSubject("math_2")!!

        val resolved = CurriculumCatalog.resolveChaptersToSave(
            selectedSubjectIds = setOf("math_1", "math_2"),
            rawSelectedChapterIdsBySubject = mapOf(
                "math_1" to listOf(math1.chapters.first().id)
            )
        )

        assertEquals(listOf(math1.chapters.first().id), resolved["math_1"])
        assertEquals(math2.chapters.map { it.id }, resolved["math_2"])
    }

    @Test
    fun repository_startsWithZeroSampleItemsAndWipesLegacyV1SampleStore() {
        val freshFile = tempFolder.newFile("fresh_store.json").apply { delete() }
        val freshRepo = ProgressManagementRepository(customStorageFile = freshFile)
        assertTrue(freshRepo.materials.value.isEmpty())

        val legacyFile = tempFolder.newFile("legacy_v1_store.json").apply {
            writeText("""{"categories":[{"id":"src_megastudy"}],"items":[{"id":"item_neuron_math2"}]}""")
        }
        val migratedRepo = ProgressManagementRepository(customStorageFile = legacyFile)
        assertTrue(migratedRepo.materials.value.isEmpty())
    }

    @Test
    fun repository_linkedMaterialSupportsTitleSyncIndependenceUnlinkAndDeleteCleanup() {
        val storeFile = tempFolder.newFile("linked_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)

        // 1. 원본 강좌 등록 (단원 미선택 -> 전체 단원 자동 저장)
        val savedCourse = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.COURSE,
                title = "뉴런 수학Ⅱ",
                institution = "메가스터디",
                instructor = "현우진",
                totalCount = 40,
                presetKinds = setOf(MaterialKindPreset.CONCEPT_COURSE),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_2"),
                selectedChapterIdsBySubject = emptyMap()
            )
        )
        assertEquals(3, savedCourse.selectedChapterIdsBySubject["math_2"]?.size)

        // 2. 제목 연동 ON 상태로 연계 교재 추가
        val savedBook = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "",
                titleLinkedSourceId = savedCourse.id,
                institution = savedCourse.institution,
                instructor = savedCourse.instructor,
                totalCount = 280,
                presetKinds = setOf(MaterialKindPreset.N_JE),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_2"),
                selectedChapterIdsBySubject = mapOf("math_2" to listOf("math_2_ch_2"))
            ),
            linkToSourceId = savedCourse.id
        )

        assertEquals("뉴런 수학Ⅱ · 교재", savedBook.title)
        val reloadedCourseAfterLink = repo.materials.value.first { it.id == savedCourse.id }
        assertTrue(savedBook.id in reloadedCourseAfterLink.linkedMaterialIds)
        assertTrue(savedCourse.id in savedBook.linkedMaterialIds)

        // 3. 원본 강좌 제목 변경 시 연계 교재 제목 자동 동기화 (교재 분량/단원은 독립 유지)
        repo.updateMaterial(reloadedCourseAfterLink.copy(title = "2027 뉴런 수학Ⅱ"))
        val syncedBook = repo.materials.value.first { it.id == savedBook.id }
        assertEquals("2027 뉴런 수학Ⅱ · 교재", syncedBook.title)
        assertEquals(280, syncedBook.totalCount)
        assertEquals(listOf("math_2_ch_2"), syncedBook.selectedChapterIdsBySubject["math_2"])

        // 4. 연계 해제 시 두 자료와 범위는 유지되고 연결 및 제목 연동만 해제
        repo.unlinkMaterials(savedCourse.id, savedBook.id)
        val afterUnlinkCourse = repo.materials.value.first { it.id == savedCourse.id }
        val afterUnlinkBook = repo.materials.value.first { it.id == savedBook.id }
        assertFalse(savedBook.id in afterUnlinkCourse.linkedMaterialIds)
        assertFalse(savedCourse.id in afterUnlinkBook.linkedMaterialIds)
        assertNull(afterUnlinkBook.titleLinkedSourceId)
        assertEquals("2027 뉴런 수학Ⅱ · 교재", afterUnlinkBook.title)

        // 5. 다시 연결 후 진도 체크 및 학습 로그, 영속성 재로딩 검증
        repo.linkMaterials(savedCourse.id, savedBook.id)
        repo.incrementProgress(savedCourse.id, 3)
        repo.addStudyLog(savedBook.id, amountStudied = 25, durationMinutes = 60, content = "미분법 연습", memo = "")

        val reopenedRepo = ProgressManagementRepository(customStorageFile = storeFile)
        val persistedCourse = reopenedRepo.materials.value.first { it.id == savedCourse.id }
        val persistedBook = reopenedRepo.materials.value.first { it.id == savedBook.id }
        assertEquals(3, persistedCourse.completedCount)
        assertEquals(25, persistedBook.completedCount)
        assertEquals(1, persistedBook.studyLogs.size)
        assertTrue(persistedBook.id in persistedCourse.linkedMaterialIds)

        // 6. 원본 삭제 시 남은 자료의 linkedMaterialIds 정리
        reopenedRepo.deleteMaterial(savedCourse.id)
        val remainingBook = reopenedRepo.materials.value.first { it.id == savedBook.id }
        assertTrue(remainingBook.linkedMaterialIds.isEmpty())
    }

    @Test
    fun repository_tracksProblemCountsOnlyForBookPastQuestionsOrNJeAndResolvesDisplayMode() {
        assertEquals(ProgressAllDisplayMode.COMBINED, ProgressAllDisplayMode.fromKey("UNKNOWN"))
        assertEquals(ProgressAllDisplayMode.VERTICAL_SPLIT, ProgressAllDisplayMode.fromKey("VERTICAL_SPLIT"))
        assertEquals(ProgressAllDisplayMode.SIDE_BY_SIDE, ProgressAllDisplayMode.fromKey("SIDE_BY_SIDE"))

        val storeFile = tempFolder.newFile("problem_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)

        val nJeBook = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "드릴 수학Ⅱ",
                totalCount = 240,
                problemTotalCount = 320,
                presetKinds = setOf(MaterialKindPreset.N_JE),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_2")
            )
        )
        assertTrue(nJeBook.hasProblemProgress)
        assertEquals(320, nJeBook.problemTotalCount)

        repo.incrementProblemProgress(nJeBook.id, 15)
        val reopened = ProgressManagementRepository(customStorageFile = storeFile)
        val persistedBook = reopened.materials.value.first { it.id == nJeBook.id }
        assertEquals(15, persistedBook.problemCompletedCount)

        // 강좌에는 문제 수가 저장되지 않아야 함
        val courseWithIgnoredProblems = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.COURSE,
                title = "드릴 강좌",
                totalCount = 30,
                problemTotalCount = 320,
                presetKinds = setOf(MaterialKindPreset.N_JE),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_2")
            )
        )
        assertFalse(courseWithIgnoredProblems.hasProblemProgress)
        assertEquals(0, courseWithIgnoredProblems.problemTotalCount)
    }

    @Test
    fun seriesConfig_supportsUnitNamingPresetsSeasonsToggleAndQuickTargetCustomization() {
        // 1. 단위 명칭 프리셋 포맷 검증 (회, 회차, 호, 호차, 주차, 권, 없음+접두어, 사용자 자율)
        val roundCfg = MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.ROUND)
        assertEquals("1회", roundCfg.formatUnitLabel(1, isKo = true))

        val issueCfg = MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.ISSUE)
        assertEquals("2호", issueCfg.formatUnitLabel(2, isKo = true))

        val issueStepCfg = MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.ISSUE_STEP)
        assertEquals("3호차", issueStepCfg.formatUnitLabel(3, isKo = true))

        val weekCfg = MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.WEEK)
        assertEquals("4주차", weekCfg.formatUnitLabel(4, isKo = true))

        val prefixNumberCfg = MaterialSeriesConfig(
            enabled = true,
            unitPreset = EpisodeUnitPreset.NUMBER_ONLY,
            unitPrefix = "독서"
        )
        assertEquals("독서 1 · 독서 2 · 독서 3", prefixNumberCfg.samplePreview(isKo = true))

        val customCfg = MaterialSeriesConfig(
            enabled = true,
            unitPreset = EpisodeUnitPreset.CUSTOM,
            customUnitLabel = "편"
        )
        assertEquals("5편", customCfg.formatUnitLabel(5, isKo = true))

        // 2. 시리즈(킬링캠프) -> 시즌 1, 2, 3 -> 각 6회차 등록 및 개별 회차/순차 +1 검증
        val storeFile = tempFolder.newFile("series_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)

        val killingCamp = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "킬링캠프 모의고사",
                institution = "메가스터디",
                instructor = "현우진",
                totalCount = 0,
                problemTotalCount = 540,
                quickActionTargets = setOf(QuickProgressTarget.PROBLEM, QuickProgressTarget.EPISODE),
                seriesConfig = MaterialSeriesConfig(
                    enabled = true,
                    seriesName = "킬링캠프",
                    unitPreset = EpisodeUnitPreset.ROUND_STEP,
                    seasons = listOf(
                        SeriesSeasonSpec(id = "s1", name = "시즌 1", totalUnits = 6),
                        SeriesSeasonSpec(id = "s2", name = "시즌 2", totalUnits = 6),
                        SeriesSeasonSpec(id = "s3", name = "시즌 3", totalUnits = 6)
                    )
                ),
                presetKinds = setOf(MaterialKindPreset.MOCK_EXAM),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1", "math_2")
            )
        )

        assertTrue(killingCamp.hasSeriesProgress)
        assertEquals("킬링캠프 모의고사", killingCamp.seriesDisplayName)
        assertEquals(18, killingCamp.seriesConfig?.totalUnitsCount)
        assertEquals(
            listOf(QuickProgressTarget.PROBLEM, QuickProgressTarget.EPISODE),
            killingCamp.effectiveQuickActionTargets
        )

        // 개별 회차 토글 (시즌 1의 3회차 직접 체크)
        repo.toggleSeriesUnit(killingCamp.id, "s1", 3)
        // 순차 +1 (아직 미완료인 시즌 1의 1회차, 2회차 순으로 체크됨)
        repo.incrementSeriesProgress(killingCamp.id, 2)
        // 문제 +1
        repo.incrementProblemProgress(killingCamp.id, 1)

        val afterUpdates = repo.materials.value.first { it.id == killingCamp.id }
        assertEquals(setOf(1, 2, 3), afterUpdates.seriesConfig?.seasons?.first()?.completedUnitIndices)
        assertEquals(3, afterUpdates.seriesConfig?.completedUnitsCount)
        assertEquals(1, afterUpdates.problemCompletedCount)

        // 자료별 빠른 +1 버튼 설정 개별 변경
        repo.updateQuickActionTargets(killingCamp.id, setOf(QuickProgressTarget.EPISODE))
        val reopened = ProgressManagementRepository(customStorageFile = storeFile)
        val persisted = reopened.materials.value.first { it.id == killingCamp.id }
        assertEquals(setOf(QuickProgressTarget.EPISODE), persisted.quickActionTargets)
        assertEquals(3, persisted.seriesConfig?.completedUnitsCount)
        assertEquals(18, persisted.seriesConfig?.totalUnitsCount)
    }
}
