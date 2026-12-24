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
import com.example.data.model.progress.buildSideBySidePairedRows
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
 * 진도 관리(강좌/교재 추가 & 강좌·교재 양방향 연계 동기화) 모델 및 저장소 검증 단위 테스트.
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
        assertEquals(ProgressAllDisplayMode.SIDE_BY_SIDE, ProgressAllDisplayMode.fromKey("UNKNOWN"))
        assertEquals(ProgressAllDisplayMode.COMBINED, ProgressAllDisplayMode.fromKey("COMBINED"))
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
        assertTrue(killingCamp.isBookSeasonOnlyProgress)
        assertEquals("킬링캠프 모의고사", killingCamp.seriesDisplayName)
        assertEquals(18, killingCamp.seriesConfig?.totalUnitsCount)
        assertEquals(
            listOf(QuickProgressTarget.EPISODE),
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

    @Test
    fun buildSideBySidePairedRows_pairsLinkedCourseAndBookInSameRowWithoutDisplacing() {
        val c1 = LearningMaterialItem(
            id = "c1",
            materialType = MaterialType.COURSE,
            title = "강좌 1",
            linkedMaterialIds = emptyList()
        )
        val c2 = LearningMaterialItem(
            id = "c2",
            materialType = MaterialType.COURSE,
            title = "강좌 2 (연계)",
            linkedMaterialIds = listOf("b2", "b3")
        )
        val b1 = LearningMaterialItem(
            id = "b1",
            materialType = MaterialType.BOOK,
            title = "독립 교재",
            linkedMaterialIds = emptyList()
        )
        val b2 = LearningMaterialItem(
            id = "b2",
            materialType = MaterialType.BOOK,
            title = "연계 교재 2-A",
            linkedMaterialIds = listOf("c2")
        )
        val b3 = LearningMaterialItem(
            id = "b3",
            materialType = MaterialType.BOOK,
            title = "연계 교재 2-B",
            linkedMaterialIds = listOf("c2")
        )

        val rows = buildSideBySidePairedRows(
            materials = listOf(c1, c2, b1, b2, b3),
            primaryFirstType = MaterialType.COURSE
        )

        assertEquals(3, rows.size)
        // 첫 행: 비연계 강좌 c1은 비연계 교재 b1과 짝을 이루며, 예약된 b2를 가로채지 않음
        assertEquals("c1", rows[0].left?.id)
        assertEquals("b1", rows[0].right?.id)
        assertFalse(rows[0].isLinkedPair)

        // 둘째 행: c2와 연계 교재 b2가 나란히 같은 행에 배치됨
        assertEquals("c2", rows[1].left?.id)
        assertEquals("b2", rows[1].right?.id)
        assertTrue(rows[1].isLinkedPair)

        // 셋째 행: 1:N 추가 연계 교재 b3가 오른쪽에 배치됨
        assertNull(rows[2].left)
        assertEquals("b3", rows[2].right?.id)
        assertTrue(rows[2].isLinkedPair)
    }

    @Test
    fun bookKindsAndSeriesSync_preserveMockExamAndSyncLinkedSeasonsAndLogs() {
        val mockBook = LearningMaterialItem(
            id = "mock_1",
            materialType = MaterialType.BOOK,
            title = "실모 모음",
            presetKinds = setOf(MaterialKindPreset.MOCK_EXAM),
            totalCount = 0,
            problemTotalCount = 0,
            quickActionTargets = setOf(QuickProgressTarget.EPISODE),
            seriesConfig = MaterialSeriesConfig(
                enabled = true,
                unitPreset = EpisodeUnitPreset.NUMBER_ONLY,
                unitPrefix = "독서",
                seasons = listOf(SeriesSeasonSpec(id = "s1", name = "파이널 시즌", totalUnits = 4, completedUnitIndices = setOf(1)))
            )
        )
        assertFalse(mockBook.supportsProblemCount)
        assertEquals("독서 4", mockBook.seriesConfig?.formatTotalCountText(isKo = true))
        assertEquals("독서 1 / 4", mockBook.seriesConfig?.formatProgressRatio(1, 4, isKo = true))
        assertEquals("파이널 시즌", mockBook.seriesConfig?.currentActiveSeason()?.name)

        val updatedSingle = mockBook.seriesConfig!!.withSingleSeasonTotal(8, "시즌 1")
        assertEquals(8, updatedSingle.totalUnitsCount)
        assertEquals(setOf(1), updatedSingle.seasons.first().completedUnitIndices)

        val storeFile = tempFolder.newFile("series_sync_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)
        val sourceCourse = repo.registerMaterial(
            LearningMaterialItem(
                id = "",
                materialType = MaterialType.COURSE,
                title = "서바이벌 강좌",
                totalCount = 0,
                quickActionTargets = setOf(QuickProgressTarget.EPISODE),
                seriesConfig = MaterialSeriesConfig(
                    enabled = true,
                    unitPreset = EpisodeUnitPreset.ROUND_STEP,
                    seasons = listOf(SeriesSeasonSpec(id = "season_1", name = "시즌 1", totalUnits = 6))
                ),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1")
            )
        )
        val linkedBook = repo.registerMaterial(
            LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "",
                titleLinkedSourceId = sourceCourse.id,
                totalCount = 0,
                quickActionTargets = setOf(QuickProgressTarget.EPISODE),
                seriesConfig = MaterialSeriesConfig(
                    enabled = true,
                    unitPreset = EpisodeUnitPreset.ROUND_STEP,
                    seasons = listOf(SeriesSeasonSpec(id = "season_1", name = "시즌 1", totalUnits = 6))
                ),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1")
            ),
            linkToSourceId = sourceCourse.id
        )

        // 원본의 시즌명 & 호 설정 변경 -> titleLinkedSourceId로 연결된 자료의 시즌명·호 설정도 함께 동기화
        val latestCourse = repo.materials.value.first { it.id == sourceCourse.id }
        repo.updateMaterial(
            latestCourse.copy(
                seriesConfig = latestCourse.seriesConfig?.copy(
                    unitPreset = EpisodeUnitPreset.WEEK,
                    unitPrefix = "파이널",
                    seasons = listOf(SeriesSeasonSpec(id = "season_1", name = "시즌 Alpha", totalUnits = 8))
                )
            )
        )
        val syncedBook = repo.materials.value.first { it.id == linkedBook.id }
        assertEquals(EpisodeUnitPreset.WEEK, syncedBook.seriesConfig?.unitPreset)
        assertEquals("파이널", syncedBook.seriesConfig?.unitPrefix)
        assertEquals("시즌 Alpha", syncedBook.seriesConfig?.seasons?.first()?.name)
        assertEquals(6, syncedBook.seriesConfig?.seasons?.first()?.totalUnits)

        // 회차 기반 자료에 학습 기록 추가 시 진도에 회차 진행 반영 확인
        repo.addStudyLog(syncedBook.id, amountStudied = 2, durationMinutes = 80, content = "1~2주차 풀이", memo = "")
        val loggedBook = repo.materials.value.first { it.id == syncedBook.id }
        assertEquals(2, loggedBook.seriesConfig?.completedUnitsCount)
    }

    @Test
    fun linkedMaterialDraft_inheritsPresetsAndCustomKindAndAllowsUserOverride() {
        val course = LearningMaterialItem(
            id = "c_custom",
            materialType = MaterialType.COURSE,
            title = "강기원 심화 미적분",
            institution = "시대인재",
            instructor = "강기원",
            presetKinds = setOf(MaterialKindPreset.N_JE, MaterialKindPreset.CONCEPT_COURSE),
            customKind = "서바이벌 제로",
            selectedAreas = setOf(ExamAreaId.MATH),
            selectedSubjectIds = setOf("math_calculus")
        )

        val draft = com.example.data.model.progress.LinkedMaterialDraft(sourceItem = course)
        assertEquals(MaterialType.BOOK, draft.targetType)
        val autoKinds = draft.suggestedKinds.ifEmpty { course.presetKinds }
        assertTrue(MaterialKindPreset.N_JE in autoKinds)
        assertTrue(MaterialKindPreset.CONCEPT_COURSE in autoKinds)
        assertEquals("서바이벌 제로", course.customKind)

        // 연계로 생성 시 사용자가 제목이나 종류를 직접 수정한 경우에도 온전히 반영됨
        val storeFile = tempFolder.newFile("custom_override_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)
        val savedCourse = repo.registerMaterial(course)

        val customBook = repo.registerMaterial(
            draft = LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "강기원 심화 워크북 (사용자 지정 제목)",
                titleLinkedSourceId = savedCourse.id,
                institution = savedCourse.institution,
                instructor = savedCourse.instructor,
                totalCount = 180,
                problemTotalCount = 240,
                presetKinds = autoKinds - MaterialKindPreset.CONCEPT_COURSE, // 사용자가 하나 해제
                customKind = "파이널 워크북", // 사용자 설정 변경
                selectedAreas = savedCourse.selectedAreas,
                selectedSubjectIds = savedCourse.selectedSubjectIds
            ),
            linkToSourceId = savedCourse.id
        )

        assertEquals("강기원 심화 워크북 (사용자 지정 제목)", customBook.title)
        assertEquals(setOf(MaterialKindPreset.N_JE), customBook.presetKinds)
        assertEquals("파이널 워크북", customBook.customKind)
        assertTrue(savedCourse.id in customBook.linkedMaterialIds)
        val reloadedCourse = repo.materials.value.first { it.id == savedCourse.id }
        assertTrue(customBook.id in reloadedCourse.linkedMaterialIds)
    }

    @Test
    fun courseSeasons_useLectureUnitsOnlyWithoutEpisodeWordingAndKeepSingleProgress() {
        val seriesCfg = MaterialSeriesConfig(
            enabled = true,
            unitPreset = EpisodeUnitPreset.ISSUE_STEP,
            unitPrefix = "테스트",
            seasons = listOf(
                SeriesSeasonSpec(id = "s1", name = "시즌 1", totalUnits = 10),
                SeriesSeasonSpec(id = "s2", name = "시즌 2", totalUnits = 15)
            )
        )

        // 강좌(COURSE) 포맷팅은 교재용 프리셋/접두어('호차', '회차', '테스트')를 무시하고 '강'만 사용함
        assertEquals("강", seriesCfg.resolvedUnitSuffix(isKo = true, materialType = MaterialType.COURSE))
        assertEquals("강", seriesCfg.quickButtonUnitLabel(isKo = true, materialType = MaterialType.COURSE))
        assertEquals("1강", seriesCfg.formatUnitLabel(1, isKo = true, materialType = MaterialType.COURSE))
        assertEquals("25강", seriesCfg.formatTotalCountText(isKo = true, materialType = MaterialType.COURSE))
        assertEquals("3 / 25강", seriesCfg.formatProgressRatio(3, 25, isKo = true, materialType = MaterialType.COURSE))

        // 저장소에 시즌별 강좌 등록 시 totalCount 중복 없이 시즌 진도만 단독 유지됨
        val storeFile = tempFolder.newFile("course_season_only_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)
        val savedCourse = repo.registerMaterial(
            LearningMaterialItem(
                id = "",
                materialType = MaterialType.COURSE,
                title = "시발점 수1",
                totalCount = 25,
                quickActionTargets = setOf(QuickProgressTarget.EPISODE),
                seriesConfig = seriesCfg,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1")
            )
        )

        assertEquals(0, savedCourse.totalCount)
        assertFalse(savedCourse.hasMainCountProgress)
        assertTrue(savedCourse.hasSeriesProgress)
        assertEquals(listOf(QuickProgressTarget.EPISODE), savedCourse.effectiveQuickActionTargets)

        repo.incrementSeriesProgress(savedCourse.id, 4)
        val updated = repo.materials.value.first { it.id == savedCourse.id }
        assertEquals(4, updated.seriesConfig?.completedUnitsCount)
        assertEquals(16, updated.headlineProgressPercent)
    }

    @Test
    fun resolveCardProgressVisibility_hidesUnselectedQuickTargetProgressBars() {
        val book = LearningMaterialItem(
            id = "b_test",
            materialType = MaterialType.BOOK,
            title = "수능완성",
            totalCount = 200,
            completedCount = 50,
            problemTotalCount = 300,
            problemCompletedCount = 150,
            quickActionTargets = setOf(QuickProgressTarget.PROBLEM)
        )

        val vis = book.resolveCardProgressVisibility()
        assertFalse(vis.showMain)
        assertTrue(vis.showProblem)
        assertFalse(vis.showSeries)
        assertEquals(50, vis.headlinePercent)

        val withMain = book.copy(quickActionTargets = setOf(QuickProgressTarget.MAIN, QuickProgressTarget.PROBLEM))
        val visBoth = withMain.resolveCardProgressVisibility()
        assertTrue(visBoth.showMain)
        assertTrue(visBoth.showProblem)
        assertFalse(visBoth.showSeries)
        assertEquals(25, visBoth.headlinePercent)
    }

    @Test
    fun textbookSeasons_calculateTotalPagesAndProblemsPerSeasonAndSerializeProperly() {
        val seriesConfig = MaterialSeriesConfig(
            enabled = true,
            unitPreset = EpisodeUnitPreset.ROUND_STEP,
            seasons = listOf(
                SeriesSeasonSpec(
                    id = "s1",
                    name = "시즌 1",
                    totalUnits = 6,
                    pageCount = 120,
                    problemCount = 180
                ),
                SeriesSeasonSpec(
                    id = "s2",
                    name = "시즌 2",
                    totalUnits = 8,
                    pageCount = 160,
                    problemCount = 240
                )
            )
        )

        assertEquals(14, seriesConfig.totalUnitsCount)
        assertEquals(280, seriesConfig.totalPagesCount)
        assertEquals(420, seriesConfig.totalProblemsCount)
        assertEquals("14회차", seriesConfig.formatTotalCountText(isKo = true, materialType = MaterialType.BOOK))

        // When unitPreset is PROBLEM
        val problemPresetSeries = seriesConfig.copy(
            unitPreset = EpisodeUnitPreset.PROBLEM,
            seasons = listOf(
                SeriesSeasonSpec(id = "s1", name = "시즌 1", totalUnits = 150, pageCount = 80),
                SeriesSeasonSpec(id = "s2", name = "시즌 2", totalUnits = 200, pageCount = 100)
            )
        )
        assertEquals("문제", problemPresetSeries.resolvedUnitSuffix(isKo = true, materialType = MaterialType.BOOK))
        assertEquals(180, problemPresetSeries.totalPagesCount)
        assertEquals(350, problemPresetSeries.totalProblemsCount)

        // Repository persistence test with per-season pages and problems
        val storeFile = tempFolder.newFile("season_page_prob_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)
        val saved = repo.registerMaterial(
            LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "서바이벌 모의고사",
                totalCount = seriesConfig.totalPagesCount,
                problemTotalCount = seriesConfig.totalProblemsCount,
                seriesConfig = seriesConfig,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1")
            )
        )

        assertEquals(280, saved.totalCount)
        assertEquals(420, saved.problemTotalCount)
        assertEquals(2, saved.seriesConfig?.seasons?.size)
        assertEquals(120, saved.seriesConfig?.seasons?.get(0)?.pageCount)
        assertEquals(180, saved.seriesConfig?.seasons?.get(0)?.problemCount)

        val reopened = ProgressManagementRepository(customStorageFile = storeFile)
        val loaded = reopened.materials.value.first { it.id == saved.id }
        assertEquals(280, loaded.totalCount)
        assertEquals(420, loaded.problemTotalCount)
        assertEquals(160, loaded.seriesConfig?.seasons?.get(1)?.pageCount)
        assertEquals(240, loaded.seriesConfig?.seasons?.get(1)?.problemCount)
    }

    @Test
    fun incrementSeasonProgress_updatesTargetSeasonIndependentlyAndPersists() {
        val storeFile = tempFolder.newFile("independent_season_progress_store.json").apply { delete() }
        val repo = ProgressManagementRepository(customStorageFile = storeFile)

        val saved = repo.registerMaterial(
            LearningMaterialItem(
                id = "",
                materialType = MaterialType.BOOK,
                title = "서바이벌 시즌제 모의고사",
                quickActionTargets = setOf(QuickProgressTarget.EPISODE),
                seriesConfig = MaterialSeriesConfig(
                    enabled = true,
                    unitPreset = EpisodeUnitPreset.ROUND_STEP,
                    seasons = listOf(
                        SeriesSeasonSpec(id = "season_1", name = "시즌 1", totalUnits = 9, completedUnitIndices = (1..8).toSet()),
                        SeriesSeasonSpec(id = "season_2", name = "시즌 2", totalUnits = 10, completedUnitIndices = emptySet()),
                        SeriesSeasonSpec(id = "season_3", name = "시즌 3", totalUnits = 8, completedUnitIndices = emptySet())
                    )
                ),
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1")
            )
        )

        fun seasonCounts(targetRepo: ProgressManagementRepository): List<Int> =
            targetRepo.materials.value.first { it.id == saved.id }
                .seriesConfig!!.seasons.map { it.completedCount }

        // 초기 상태: 시즌1=8/9, 시즌2=0/10, 시즌3=0/8
        assertEquals(listOf(8, 0, 0), seasonCounts(repo))

        // 시즌 3 +1 시 시즌 1, 2는 변하지 않고 시즌 3만 1 증가
        repo.incrementSeasonProgress(saved.id, "season_3", 1)
        assertEquals(listOf(8, 0, 1), seasonCounts(repo))

        // 시즌 2 +1 시 시즌 1, 3은 변하지 않고 시즌 2만 1 증가
        repo.incrementSeasonProgress(saved.id, "season_2", 1)
        assertEquals(listOf(8, 1, 1), seasonCounts(repo))

        // 시즌 1 +1 시 시즌 1만 9/9 도달, 상한 초과(+1 추가 호출)해도 9 유지
        repo.incrementSeasonProgress(saved.id, "season_1", 1)
        assertEquals(listOf(9, 1, 1), seasonCounts(repo))
        repo.incrementSeasonProgress(saved.id, "season_1", 3)
        assertEquals(listOf(9, 1, 1), seasonCounts(repo))

        // 시즌 2 -1 시 시즌 2만 0으로 감소, 0에서 -1 추가 호출해도 0 유지 (음수 불가)
        repo.incrementSeasonProgress(saved.id, "season_2", -1)
        assertEquals(listOf(9, 0, 1), seasonCounts(repo))
        repo.incrementSeasonProgress(saved.id, "season_2", -2)
        assertEquals(listOf(9, 0, 1), seasonCounts(repo))

        // 존재하지 않는 seasonId 전달 시 모든 시즌 상태 유지
        repo.incrementSeasonProgress(saved.id, "non_existent_season", 1)
        assertEquals(listOf(9, 0, 1), seasonCounts(repo))

        // 저장소 재로딩 후에도 시즌별 완료 상태가 동일하게 유지됨
        val reopened = ProgressManagementRepository(customStorageFile = storeFile)
        assertEquals(listOf(9, 0, 1), seasonCounts(reopened))
        val persistedSeasons = reopened.materials.value.first { it.id == saved.id }.seriesConfig!!.seasons
        assertEquals((1..9).toSet(), persistedSeasons[0].completedUnitIndices)
        assertEquals(emptySet<Int>(), persistedSeasons[1].completedUnitIndices)
        assertEquals(setOf(1), persistedSeasons[2].completedUnitIndices)
    }

    @Test
    fun textbookWithSeasonsEnabled_showsSeasonProgressOnlyAndHidesCombinedTotals() {
        val seasonBook = LearningMaterialItem(
            id = "book_season_only",
            materialType = MaterialType.BOOK,
            title = "시즌제 N제 교재",
            totalCount = 300,
            completedCount = 150,
            problemTotalCount = 400,
            problemCompletedCount = 100,
            quickActionTargets = setOf(
                QuickProgressTarget.MAIN,
                QuickProgressTarget.PROBLEM,
                QuickProgressTarget.EPISODE
            ),
            seriesConfig = MaterialSeriesConfig(
                enabled = true,
                unitPreset = EpisodeUnitPreset.ROUND_STEP,
                seasons = listOf(
                    SeriesSeasonSpec(id = "s1", name = "시즌 1", totalUnits = 10, completedUnitIndices = (1..5).toSet(), pageCount = 150, problemCount = 200),
                    SeriesSeasonSpec(id = "s2", name = "시즌 2", totalUnits = 10, completedUnitIndices = emptySet(), pageCount = 150, problemCount = 200)
                )
            )
        )

        assertTrue(seasonBook.isBookSeasonOnlyProgress)
        assertEquals(listOf(QuickProgressTarget.EPISODE), seasonBook.availableQuickActionTargets)
        assertEquals(listOf(QuickProgressTarget.EPISODE), seasonBook.effectiveQuickActionTargets)
        assertEquals(25, seasonBook.headlineProgressPercent)

        val visibility = seasonBook.resolveCardProgressVisibility()
        assertFalse(visibility.showMain)
        assertFalse(visibility.showProblem)
        assertTrue(visibility.showSeries)
        assertEquals(25, visibility.headlinePercent)

        // 기존 저장 데이터가 MAIN만 가지고 있더라도 시즌별 교재는 시즌 진도만 표시
        val legacyTargetsBook = seasonBook.copy(quickActionTargets = setOf(QuickProgressTarget.MAIN))
        val legacyVis = legacyTargetsBook.resolveCardProgressVisibility()
        assertFalse(legacyVis.showMain)
        assertFalse(legacyVis.showProblem)
        assertTrue(legacyVis.showSeries)
        assertEquals(listOf(QuickProgressTarget.EPISODE), legacyTargetsBook.effectiveQuickActionTargets)

        // 사용자가 빠른 조정을 모두 끈 경우 카드 빠른 진행 숨김
        val disabledQuickBook = seasonBook.copy(quickActionTargets = emptySet())
        assertTrue(disabledQuickBook.effectiveQuickActionTargets.isEmpty())
        assertFalse(disabledQuickBook.resolveCardProgressVisibility().showSeries)
    }

    @Test
    fun resolveCountFieldLabel_reflectsSelectedOrCustomUnitWithDefaultFallbacks() {
        // 강좌는 항상 '강의 수'
        val courseCfg = MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.VOLUME)
        assertEquals("강의 수", courseCfg.resolveCountFieldLabel(isKo = true, materialType = MaterialType.COURSE))

        // 교재 시즌 비활성화 시 기본 '회차 수'
        val disabledBookCfg = MaterialSeriesConfig(enabled = false, unitPreset = EpisodeUnitPreset.VOLUME)
        assertEquals("회차 수", disabledBookCfg.resolveCountFieldLabel(isKo = true, materialType = MaterialType.BOOK))

        // 교재 프리셋 단위 반영
        assertEquals("회차 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.ROUND_STEP).resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("문제 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.PROBLEM).resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("세트 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.SET).resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("권 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.VOLUME).resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("주차 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.WEEK).resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("호 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.ISSUE).resolveCountFieldLabel(true, MaterialType.BOOK))

        // 직접 지정: 입력 전에는 기본 '회차 수', 입력 후에는 입력 단위 반영 ('수' 중복 방지)
        assertEquals("회차 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.CUSTOM, customUnitLabel = "").resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("편 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.CUSTOM, customUnitLabel = "편").resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("단원 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.CUSTOM, customUnitLabel = "단원 수").resolveCountFieldLabel(true, MaterialType.BOOK))

        // 없음(숫자만): 접두어 미입력 시 기본 '회차 수', 접두어 입력 시 해당 단어 반영
        assertEquals("회차 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.NUMBER_ONLY, unitPrefix = "").resolveCountFieldLabel(true, MaterialType.BOOK))
        assertEquals("독서 수", MaterialSeriesConfig(enabled = true, unitPreset = EpisodeUnitPreset.NUMBER_ONLY, unitPrefix = "독서").resolveCountFieldLabel(true, MaterialType.BOOK))
    }
}
