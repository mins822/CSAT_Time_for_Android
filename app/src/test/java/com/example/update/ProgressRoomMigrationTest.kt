package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.subject.CurriculumVersionId
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.SubjectManagementRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 진도 관리 JSON -> Room learning_materials 1회 멱등 이전, 학습 계획(StudyPlan),
 * 및 다중 Repository 인스턴스 간 Room 단일 진실 공급원 공유 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProgressRoomMigrationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var legacyJsonFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        legacyJsonFile = File(context.filesDir, "progress_management_store.json")
        if (legacyJsonFile.exists()) legacyJsonFile.delete()

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        if (legacyJsonFile.exists()) legacyJsonFile.delete()
        context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun legacyJsonMigratesToRoomOnceIdempotently_andSharesStateAcrossRepositories() = runBlocking {
        // v2 레거시 JSON 파일 시딩
        legacyJsonFile.writeText(
            """
            {
              "schemaVersion": 2,
              "materials": [
                {
                  "id": "mat_json_1",
                  "materialType": "COURSE",
                  "title": "드릴 수학 I",
                  "institution": "메가스터디",
                  "instructor": "현우진",
                  "totalCount": 24,
                  "completedCount": 6,
                  "problemTotalCount": 180,
                  "problemCompletedCount": 45,
                  "quickActionTargets": ["MAIN", "PROBLEM"],
                  "presetKinds": ["QUIZ_WEEKLY"],
                  "customKind": "",
                  "selectedAreas": ["MATH"],
                  "selectedSubjectIds": ["math_1"],
                  "selectedChapterIdsBySubject": {},
                  "linkedMaterialIds": [],
                  "studyLogs": [
                    {
                      "id": "log_json_1",
                      "date": "2026-12-10",
                      "amountStudied": 2,
                      "studyDurationMinutes": 50,
                      "studyContent": "1~2강 수강",
                      "memo": "미분 핵심 정리",
                      "createdAt": 1765324800000
                    }
                  ],
                  "createdAt": 1765324800000,
                  "updatedAt": 1765324800000
                }
              ]
            }
            """.trimIndent()
        )

        val dao = db.subjectManagementDao()
        val repo1 = ProgressManagementRepository(context = context, overrideDao = dao)
        val subjectRepo = SubjectManagementRepository(
            dao = dao,
            progressRepository = repo1,
            ioDispatcher = Dispatchers.Unconfined
        )

        assertEquals(1, repo1.materials.value.size)
        assertEquals("드릴 수학 I", repo1.materials.value.first().title)
        assertTrue(
            context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE)
                .getBoolean("progress_json_v2_migrated_to_room", false)
        )

        // 관계/학습기록 테이블 백필 검증 (logDate, memo, record_subjects 포함)
        subjectRepo.migrateLegacyProgressMaterials()
        val migratedRecords = subjectRepo.allLearningRecords.first()
        assertEquals(1, migratedRecords.size)
        assertEquals("2026-12-10", migratedRecords.first().logDate)
        assertEquals("미분 핵심 정리", migratedRecords.first().memo)

        // 레거시 JSON에 다른 항목이 있어도 플래그가 true면 재중복/재덮어쓰기 하지 않음
        val repo2 = ProgressManagementRepository(context = context, overrideDao = dao)
        assertEquals(1, repo2.materials.value.size)

        // repo1에서 신규 자료 등록 시 DB를 공유하는 repo2.reloadFromStorage()에서도 즉시 동일 상태 조회
        repo1.registerMaterial(
            LearningMaterialItem(
                id = "mat_new_room",
                materialType = MaterialType.BOOK,
                title = "수능특강 영어",
                totalCount = 120,
                selectedAreas = setOf(ExamAreaId.ENGLISH),
                selectedSubjectIds = setOf("eng_1")
            )
        )
        repo2.reloadFromStorage()
        assertEquals(2, repo2.materials.value.size)
        assertNotNull(repo2.materials.value.firstOrNull { it.id == "mat_new_room" })
    }

    @Test
    fun studyPlanCrudAndRecordSubjectLinking_persistAcrossQueries() = runBlocking {
        val dao = db.subjectManagementDao()
        val progressRepo = ProgressManagementRepository(context = context, overrideDao = dao)
        val subjectRepo = SubjectManagementRepository(
            dao = dao,
            progressRepository = progressRepo,
            ioDispatcher = Dispatchers.Unconfined
        )

        val math1 = subjectRepo.addSubjectFromCurriculum(CurriculumVersionId.KR_2015, "math_1")!!
        val mat = progressRepo.registerMaterial(
            LearningMaterialItem(
                id = "mat_plan_1",
                materialType = MaterialType.BOOK,
                title = "쎈 수학 I",
                totalCount = 300,
                selectedAreas = setOf(ExamAreaId.MATH),
                selectedSubjectIds = setOf(math1.id)
            )
        )

        val plan = subjectRepo.addStudyPlan(
            title = "지수함수 유형별 20제 풀기",
            subjectId = math1.id,
            materialId = mat.id,
            plannedDurationMinutes = 60,
            plannedAmount = 20,
            memo = "오답 표시 필수"
        )
        assertFalse(plan.isCompleted)

        subjectRepo.toggleStudyPlanCompleted(plan.id, true)
        val loadedPlan = dao.getStudyPlanById(plan.id)
        assertNotNull(loadedPlan)
        assertTrue(loadedPlan!!.isCompleted)

        val directRecord = subjectRepo.addDirectSubjectStudyRecord(
            subjectId = math1.id,
            durationMinutes = 40,
            content = "로그 방정식 복습",
            memo = "서술형 대비",
            logDate = "2026-12-15",
            amountStudied = 15
        )
        assertEquals("2026-12-15", directRecord.logDate)
        assertEquals("서술형 대비", directRecord.memo)

        val recordSubjects = subjectRepo.allRecordSubjects.first()
        assertTrue(recordSubjects.any { it.recordId == directRecord.id && it.subjectId == math1.id })

        subjectRepo.deleteStudyPlan(plan.id)
        assertTrue(subjectRepo.allStudyPlans.first().isEmpty())
    }
}
