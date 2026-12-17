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
        com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile
        )
        val repo1 = ProgressManagementRepository(
            context = context,
            overrideDao = dao
        )
        repo1.awaitInitialSync()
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
        val migratedRecords = subjectRepo.allLearningRecords.first()
        assertEquals(1, migratedRecords.size)
        assertEquals("2026-12-10", migratedRecords.first().logDate)
        assertEquals("미분 핵심 정리", migratedRecords.first().memo)

        // 레거시 JSON에 다른 항목이 있어도 플래그가 true면 재중복/재덮어쓰기 하지 않음
        val repo2 = ProgressManagementRepository(
            context = context,
            overrideDao = dao
        )
        repo2.awaitInitialSync()
        assertEquals(1, repo2.materials.value.size)

        // repo1에서 신규 자료 등록 시 DB를 공유하는 repo2.reloadFromStorageAsync()에서도 즉시 동일 상태 조회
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
        repo1.awaitPendingWrites()
        repo2.reloadFromStorageAsync()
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

    @Test
    fun legacyProgressImporter_backfillsIdempotentlyAndQuarantinesCorruptData() = runBlocking {
        val dao = db.subjectManagementDao()
        val quarantineFile = File(context.filesDir, "legacy_import_quarantine.json")
        val backupFile = File(context.filesDir, "progress_management_store.json.bak")
        if (quarantineFile.exists()) quarantineFile.delete()
        if (backupFile.exists()) backupFile.delete()

        // 정상 항목 1개 + 손상된 항목(title 공백 등) 1개 준비
        legacyJsonFile.writeText(
            """
            {
              "schemaVersion": 2,
              "materials": [
                {
                  "id": "mat_valid_1",
                  "materialType": "BOOK",
                  "title": "유효한 교재",
                  "totalCount": 50,
                  "completedCount": 10,
                  "studyLogs": [
                    {
                      "id": "log_valid_1",
                      "date": "2026-12-14",
                      "amountStudied": 5,
                      "studyDurationMinutes": 30,
                      "studyContent": "1단원",
                      "memo": "잘 풀림",
                      "createdAt": 1765670400000
                    }
                  ]
                },
                {
                  "id": "",
                  "materialType": "COURSE",
                  "title": "",
                  "totalCount": -1
                }
              ]
            }
            """.trimIndent()
        )

        // 1. 임포터 실행
        val result = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile
        )
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES, result.status)
        assertEquals(1, result.migratedCount)
        assertEquals(1, result.quarantinedCount)

        // DB에 정상 항목만 들어갔는지 확인
        val materials = dao.getAllLearningMaterialsOnce()
        assertEquals(1, materials.size)
        assertEquals("mat_valid_1", materials.first().id)
        assertEquals("유효한 교재", materials.first().title)
        // studyLogsJson은 '[]'로 비워져 단일 원본 확립되었는지 확인
        assertEquals("[]", materials.first().studyLogsJson)

        // learning_records에 studyLogs가 단일 원본으로 등록되었는지 확인
        val records = dao.getAllLearningRecordsOnce()
        assertEquals(1, records.size)
        assertEquals("log_valid_1", records.first().id)
        assertEquals("MATERIAL_LOG", records.first().sourceType)
        assertEquals("2026-12-14", records.first().logDate)
        assertEquals("잘 풀림", records.first().memo)

        // 격리 파일 및 .bak 파일 생성 검증
        assertTrue(quarantineFile.exists())
        assertTrue(backupFile.exists())

        // migration_state 테이블에 상태 기록 확인
        val state = dao.getMigrationState(com.example.data.local.LegacyProgressImporter.MIGRATION_KEY_PROGRESS_V2)
        assertNotNull(state)
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES, state!!.status)

        // 2. 2회차 호출 시 멱등하게 스킵되는지 확인
        val secondResult = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile
        )
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES, secondResult.status)

        // 정리
        if (quarantineFile.exists()) quarantineFile.delete()
        if (backupFile.exists()) backupFile.delete()
    }

    @Test
    fun legacyProgressImporter_avoidsStartupRescan_supportsAllImportModes_andUnionFallback() = runBlocking {
        com.example.data.local.LegacyProgressImporter.resetExecutionCountersForTesting()
        val dao = db.subjectManagementDao()

        legacyJsonFile.writeText(
            """
            {
              "schemaVersion": 2,
              "materials": [
                {
                  "id": "mat_ok_1",
                  "materialType": "BOOK",
                  "title": "정상 교재",
                  "totalCount": 30,
                  "selectedSubjectIds": ["math_1"]
                },
                {
                  "id": "",
                  "materialType": "BOOK",
                  "title": "누락ID"
                }
              ]
            }
            """.trimIndent()
        )

        val firstRun = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile,
            mode = com.example.data.local.ImportMode.NORMAL
        )
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES, firstRun.status)
        assertEquals(1, dao.getUnresolvedQuarantineCountOnce())
        val countAfterFirst = com.example.data.local.LegacyProgressImporter.getBackfillExecutionCountForTesting()

        // 두 번째 NORMAL 실행 시 완료된 버전 키는 전체 재스캔하지 않음
        val secondRun = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile,
            mode = com.example.data.local.ImportMode.NORMAL
        )
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES, secondRun.status)
        assertEquals(countAfterFirst, com.example.data.local.LegacyProgressImporter.getBackfillExecutionCountForTesting())

        // VERIFY_ONLY 점검 리포트 확인
        val verifyOnly = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile,
            mode = com.example.data.local.ImportMode.VERIFY_ONLY
        )
        assertNotNull(verifyOnly.verificationReport)
        assertFalse(verifyOnly.verificationReport!!.isClean)
        assertEquals(1, verifyOnly.verificationReport!!.unresolvedQuarantines)

        // DB 격리 항목 파일 내보내기 검증
        val exportedQuarantine = File(context.filesDir, "exported_quarantine_test.json")
        if (exportedQuarantine.exists()) exportedQuarantine.delete()
        com.example.data.local.LegacyProgressImporter.exportQuarantinesToFile(dao, exportedQuarantine)
        assertTrue(exportedQuarantine.exists())
        assertTrue(exportedQuarantine.readText().contains("MISSING_ID") || exportedQuarantine.readText().contains("LEGACY_JSON_MATERIAL"))

        // 격리 레코드를 수정 가능한 페이로드로 갱신한 뒤 REPROCESS_QUARANTINED 실행
        val existingQuarantine = dao.getUnresolvedQuarantinesOnce().first()
        dao.upsertQuarantine(
            existingQuarantine.copy(
                sourcePayload = """{"id":"mat_fixed_from_q","materialType":"BOOK","title":"복구된 교재","totalCount":10}"""
            )
        )
        val reprocessed = com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile,
            mode = com.example.data.local.ImportMode.REPROCESS_QUARANTINED
        )
        assertEquals(com.example.data.model.subject.MigrationStateStatus.COMPLETED, reprocessed.status)
        assertEquals(0, dao.getUnresolvedQuarantineCountOnce())
        assertNotNull(dao.getLearningMaterialById("mat_fixed_from_q"))

        // 합집합 읽기 폴백 검증: 미이관 JSON 로그 + learning_records(DB 우선 충돌 해소)
        val residualEntity = com.example.data.model.subject.LearningMaterialEntity(
            id = "mat_union",
            materialType = "BOOK",
            title = "합집합 테스트",
            totalCount = 10,
            studyLogsJson = """
                [
                  {"id":"rec_same","date":"2026-12-01","amountStudied":1,"studyDurationMinutes":10,"studyContent":"구버전"},
                  {"id":"rec_only_json","date":"2026-12-02","amountStudied":2,"studyDurationMinutes":20,"studyContent":"JSON잔여"}
                ]
            """.trimIndent()
        )
        val dbRecord = com.example.data.model.subject.LearningRecordEntity(
            id = "rec_same",
            materialId = "mat_union",
            materialTitleSnapshot = "합집합 테스트",
            durationSeconds = 1800L,
            amountStudied = 5,
            content = "DB최신",
            createdAt = 1765500000000L,
            logDate = "2026-12-10"
        )
        val domain = com.example.data.model.subject.LearningMaterialEntityCodec.toDomain(
            entity = residualEntity,
            linkedRecords = listOf(dbRecord)
        )
        assertEquals(2, domain.studyLogs.size)
        val sameLog = domain.studyLogs.first { it.id == "rec_same" }
        assertEquals("DB최신", sameLog.studyContent)
        assertEquals(30, sameLog.studyDurationMinutes)
        assertTrue(domain.studyLogs.any { it.id == "rec_only_json" && it.studyContent == "JSON잔여" })

        if (exportedQuarantine.exists()) exportedQuarantine.delete()
    }

    @Test
    fun memoIsRestoredForRecordsAlreadyMirroredByV16_onlyOnce() = runBlocking {
        legacyJsonFile.writeText(
            """
            {"schemaVersion":2,"materials":[{"id":"mat_memo","title":"자료","createdAt":1765324800000,
              "studyLogs":[{"id":"log_memo","studyContent":"1강","memo":"복습 필요","createdAt":1765324800000}]}]}
            """.trimIndent()
        )
        val dao = db.subjectManagementDao()
        // v16 앱이 미리 만들어 둔 memo 없는 기록
        dao.upsertLearningRecord(
            com.example.data.model.subject.LearningRecordEntity(
                id = "log_memo",
                materialId = "mat_memo",
                content = "1강",
                createdAt = 1765324800000L
            )
        )

        com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile
        )
        assertEquals("복습 필요", dao.getLearningRecordById("log_memo")?.memo)

        // 이관 후 비운 메모는 재검증을 실행해도 되살아나지 않아야 함
        dao.upsertLearningRecord(dao.getLearningRecordById("log_memo")!!.copy(memo = null))
        com.example.data.local.LegacyProgressImporter.importIfNeeded(
            context = context,
            db = db,
            legacyFile = legacyJsonFile,
            mode = com.example.data.local.ImportMode.RETRY_FAILED
        )
        assertEquals(null, dao.getLearningRecordById("log_memo")?.memo)
    }
}
