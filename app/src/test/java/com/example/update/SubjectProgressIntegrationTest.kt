package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.filterAutocompleteSuggestions
import com.example.data.model.subject.ChapterStudyStatus
import com.example.data.model.subject.CurriculumVersionId
import com.example.data.model.subject.MaterialRelationType
import com.example.data.model.subject.SubjectDeleteResult
import com.example.data.model.subject.buildChapterTree
import com.example.data.model.subject.collectDescendantChapterIds
import com.example.data.model.subject.computeOverallSubjectSummary
import com.example.data.model.subject.computeSubjectStatisticsFor
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.SubjectManagementRepository
import com.example.ui.screens.resolveChapterDisplayInfo
import com.example.ui.screens.resolveSubjectDisplayInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 과목 관리 · 진도 관리 통합 연동 및 입시 기관·강사 자동완성 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubjectProgressIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var progressRepo: ProgressManagementRepository
    private lateinit var subjectRepo: SubjectManagementRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val storageFile = tempFolder.newFile("progress_integration_test.json")
        progressRepo = ProgressManagementRepository(customStorageFile = storageFile)
        subjectRepo = SubjectManagementRepository(
            dao = db.subjectManagementDao(),
            progressRepository = progressRepo,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun autocompleteSuggestions_emptyQueryReturnsEmptyAndMatchesPrefixOrSubstring() {
        val institutions = listOf("메가스터디", "대성마이맥", "이투스", "시대인재")
        val instructors = listOf("현우진", "한석원", "이명학")

        assertTrue(filterAutocompleteSuggestions("", institutions).isEmpty())
        assertTrue(filterAutocompleteSuggestions("   ", institutions).isEmpty())

        assertEquals(listOf("메가스터디"), filterAutocompleteSuggestions("메", institutions))
        assertEquals(listOf("메가스터디"), filterAutocompleteSuggestions("메가", institutions))
        assertTrue(filterAutocompleteSuggestions("메가스터디", institutions).isEmpty())

        assertEquals(listOf("현우진"), filterAutocompleteSuggestions("현", instructors))
        assertEquals(listOf("현우진"), filterAutocompleteSuggestions("우진", instructors))
        assertTrue(filterAutocompleteSuggestions("현우진", instructors).isEmpty())
    }

    @Test
    fun curriculumAndCustomSubjects_support2015And2022AndHierarchicalChapters() = runBlocking {
        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")
        val mathAlgebra22 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2022, "kr22_math_algebra")
        val custom = subjectRepo.addCustomSubject(
            area = ExamAreaId.MATH,
            name = "자체 논술 수학",
            displayName = "논술 심화",
            initialChapterNames = listOf("수열의 극한")
        )

        assertNotNull(math1)
        assertNotNull(mathAlgebra22)
        assertEquals("논술 심화", custom.effectiveName)

        // 계층형 단원 (대 -> 중 -> 소단원) 생성 및 하위 단원 수집 검증
        val rootChapters = subjectRepo.observeChaptersBySubject(custom.id).first()
        val root = rootChapters.first()
        val mid = subjectRepo.addChapter(custom.id, root.id, "등비급수")
        val leaf = subjectRepo.addChapter(custom.id, mid.id, "도형 활용")

        val allCustomChapters = subjectRepo.observeChaptersBySubject(custom.id).first()
        val descendants = collectDescendantChapterIds(root.id, allCustomChapters)
        assertEquals(setOf(mid.id, leaf.id), descendants)

        val tree = buildChapterTree(
            chapters = allCustomChapters,
            progressByChapterId = emptyMap(),
            materialCountByChapterId = emptyMap()
        )
        assertEquals(1, tree.size)
        assertEquals(1, tree.first().children.size)
        assertEquals(leaf.id, tree.first().children.first().children.first().chapter.id)

        // 순서 변경 검증
        val beforeOrder = subjectRepo.allSubjects.first().map { it.id }
        assertEquals(listOf("math_1", "kr22_math_algebra", custom.id), beforeOrder)
        subjectRepo.moveSubjectOrder(custom.id, moveUp = true)
        val afterOrder = subjectRepo.allSubjects.first().map { it.id }
        assertEquals(listOf("math_1", custom.id, "kr22_math_algebra"), afterOrder)
    }

    @Test
    fun importSubjectsFromProgress_discoversAndImportsUnregisteredSubjects() = runBlocking {
        progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_import_1",
                materialType = MaterialType.COURSE,
                title = "뉴런 수학 I",
                institution = "메가스터디",
                instructor = "현우진",
                totalCount = 30,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf("math_1", "math_2")
            )
        )

        val candidates = SubjectManagementRepository.findImportableSubjectsFromProgress(
            existingSubjects = subjectRepo.allSubjects.first(),
            materials = progressRepo.materials.value
        )
        assertEquals(setOf("math_1", "math_2"), candidates.map { it.subjectId }.toSet())

        val imported = subjectRepo.importSubjectsFromProgress(listOf("math_1"))
        assertEquals(1, imported.size)
        assertEquals("math_1", imported.first().id)

        val remaining = SubjectManagementRepository.findImportableSubjectsFromProgress(
            existingSubjects = subjectRepo.allSubjects.first(),
            materials = progressRepo.materials.value
        )
        assertEquals(listOf("math_2"), remaining.map { it.subjectId })
    }

    @Test
    fun bidirectionalSync_renamingSubjectReflectsInProgressAndUnlinkPreservesMaterialAndRecords() = runBlocking {
        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")!!
        val chapters = subjectRepo.observeChaptersBySubject(math1.id).first()
        val firstCh = chapters.first()

        val saved = progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_sync_1",
                materialType = MaterialType.BOOK,
                title = "수분감 수학 I",
                institution = "메가스터디",
                instructor = "현우진",
                totalCount = 240,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf(math1.id),
                selectedChapterIdsBySubject = mapOf(math1.id to listOf(firstCh.id))
            )
        )

        // 관계 테이블에 CHAPTER 유형으로 1건 동기화 확인
        val relations = subjectRepo.observeRelationsBySubject(math1.id).first()
        assertEquals(1, relations.size)
        assertEquals(MaterialRelationType.CHAPTER.name, relations.first().relationType)
        assertEquals(firstCh.id, relations.first().chapterId)

        // 과목명 및 단원명 수정 시 ID 유지 및 진도 표시 정보 즉시 반영 확인
        subjectRepo.updateSubject(math1.id, "수학 I", "내 수1 집중", ExamAreaId.MATH.name)
        subjectRepo.renameChapter(firstCh.id, "지수·로그 핵심")
        val updatedSubjects = subjectRepo.allSubjects.first().associateBy { it.id }
        val updatedChapters = subjectRepo.allChapters.first().associateBy { it.id }

        val subjectDisplay = resolveSubjectDisplayInfo(math1.id, updatedSubjects, isKo = true)
        val (chapterDisplayTitle, chapterMissing) = resolveChapterDisplayInfo(math1.id, firstCh.id, updatedChapters, isKo = true)
        assertEquals("내 수1 집중", subjectDisplay.title)
        assertEquals("지수·로그 핵심", chapterDisplayTitle)
        assertFalse(chapterMissing)

        // 학습 기록 추가 후 연결 해제 -> 원본 자료와 학습 기록 보존 확인
        progressRepo.addStudyLog(
            materialId = saved.id,
            amountStudied = 20,
            durationMinutes = 45,
            content = "지수함수 기출 풀이",
            memo = "",
            applyToProgress = true
        )

        subjectRepo.unlinkMaterialFromSubject(saved.id, math1.id)
        assertTrue(subjectRepo.observeRelationsBySubject(math1.id).first().isEmpty())
        val materialAfterUnlink = progressRepo.materials.value.firstOrNull { it.id == saved.id }
        assertNotNull(materialAfterUnlink)
        assertFalse(math1.id in materialAfterUnlink!!.selectedSubjectIds)

        val recordsAfterUnlink = subjectRepo.allLearningRecords.first()
        assertEquals(1, recordsAfterUnlink.size)
        assertEquals(2700L, recordsAfterUnlink.first().durationSeconds)
    }

    @Test
    fun deleteMaterialPreservesStudyRecordSnapshotAndSafeSubjectDeleteDeactivatesWhenLinked() = runBlocking {
        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")!!
        val unused = subjectRepo.addCustomSubject(ExamAreaId.ENGLISH, "임시 영어", null, emptyList())

        val mat = progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_del_1",
                materialType = MaterialType.SELF_STUDY,
                title = "매일 킬러 3제",
                totalCount = 30,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf(math1.id)
            )
        )
        progressRepo.addStudyLog(
            materialId = mat.id,
            amountStudied = 3,
            durationMinutes = 60,
            content = "3문제 완료",
            memo = "",
            applyToProgress = true
        )

        // 연결된 과목 삭제 요청 시 비활성화(DEACTIVATED_WITH_DEPENDENCIES)
        val mathDeleteResult = subjectRepo.deleteSubjectSafely(math1.id, preferDeactivateWhenLinked = true)
        assertEquals(SubjectDeleteResult.DEACTIVATED_WITH_DEPENDENCIES, mathDeleteResult)
        val mathAfter = subjectRepo.allSubjects.first().first { it.id == math1.id }
        assertFalse(mathAfter.isActive)

        // 연결 없는 과목 삭제 요청 시 영구 삭제(DELETED_PERMANENTLY)
        val unusedDeleteResult = subjectRepo.deleteSubjectSafely(unused.id, preferDeactivateWhenLinked = true)
        assertEquals(SubjectDeleteResult.DELETED_PERMANENTLY, unusedDeleteResult)
        assertTrue(subjectRepo.allSubjects.first().none { it.id == unused.id })

        // 자료 삭제 시 관계는 제거되지만 학습 기록(스냅샷 제목 포함)은 보존
        progressRepo.deleteMaterial(mat.id)
        assertTrue(subjectRepo.observeRelationsBySubject(math1.id).first().isEmpty())
        val preservedRecords = subjectRepo.allLearningRecords.first()
        assertEquals(1, preservedRecords.size)
        assertEquals("매일 킬러 3제", preservedRecords.first().materialTitleSnapshot)
    }

    @Test
    fun multiSubjectStudyRecord_doesNotDoubleCountOverallDuration() = runBlocking {
        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")!!
        val math2 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_2")!!

        val multiMat = progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_multi_1",
                materialType = MaterialType.COURSE,
                title = "수1+수2 통합 실전 모의고사",
                totalCount = 10,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf(math1.id, math2.id)
            )
        )
        progressRepo.addStudyLog(
            materialId = multiMat.id,
            amountStudied = 1,
            durationMinutes = 100,
            content = "1회 응시 및 오답",
            memo = "",
            applyToProgress = true
        )

        val subjects = subjectRepo.allSubjects.first()
        val chapters = subjectRepo.allChapters.first()
        val relations = subjectRepo.allRelations.first()
        val records = subjectRepo.allLearningRecords.first()
        val materialsById = progressRepo.materials.value.associateBy { it.id }

        val stats1 = computeSubjectStatisticsFor(math1.id, chapters, emptyList(), relations, materialsById, records)
        val stats2 = computeSubjectStatisticsFor(math2.id, chapters, emptyList(), relations, materialsById, records)
        assertEquals(6000L, stats1.totalDurationSeconds)
        assertEquals(6000L, stats2.totalDurationSeconds)
        assertTrue(stats1.hasSharedMultiSubjectRecords)
        assertTrue(stats2.hasSharedMultiSubjectRecords)

        // 전체 요약에서는 100분(6000초)이 중복 합산(12000초)되지 않고 정확히 6000초로 집계되어야 함
        val summary = computeOverallSubjectSummary(subjects, relations, materialsById, records)
        assertEquals(6000L, summary.totalStudyDurationSeconds)
        assertEquals(1, summary.linkedCourseCount)
    }

    @Test
    fun chapterStatusAndLegacyMigration_workIdempotently() = runBlocking {
        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")!!
        val ch = subjectRepo.observeChaptersBySubject(math1.id).first().first()

        subjectRepo.setChapterStudyStatus(math1.id, ch.id, ChapterStudyStatus.COMPLETED, "기출까지 완료")
        val progressList = subjectRepo.observeChapterProgressBySubject(math1.id).first()
        assertEquals(1, progressList.size)
        assertEquals(ChapterStudyStatus.COMPLETED, progressList.first().studyStatus)
        assertEquals("기출까지 완료", progressList.first().memo)

        // 멱등 마이그레이션 2회 연속 호출해도 관계/기록 중복 생성 없음
        val mat = progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_legacy_1",
                materialType = MaterialType.BOOK,
                title = "기출의 바이블",
                totalCount = 120,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf(math1.id)
            )
        )
        progressRepo.addStudyLog(mat.id, 10, 30, "1단원", "", true)
        val relationCountBefore = subjectRepo.observeRelationsByMaterial(mat.id).first().size
        assertTrue(relationCountBefore >= 1)

        subjectRepo.migrateLegacyProgressMaterials()
        subjectRepo.migrateLegacyProgressMaterials()

        assertEquals(relationCountBefore, subjectRepo.observeRelationsByMaterial(mat.id).first().size)
        assertEquals(1, subjectRepo.allLearningRecords.first().size)
    }
}
