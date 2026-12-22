package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Room DB v16 -> v17 무손실 스키마 마이그레이션 및 7->8 빈 구간 연결 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppDatabaseMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migrate16To17_preservesAllDataBackfillsLogDateAndPopulatesRecordSubjects() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v16_v17.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(16) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v16Db = helper.writableDatabase

        // 2026-11-19 08:40:00 KST == 2026-11-18 23:40:00 UTC (epoch ms = 1795045200000L)
        val sampleCreatedAtMs = 1795045200000L

        v16Db.execSQL(
            """
            INSERT INTO `sound_groups` (`id`, `name`, `isEnabled`, `colorHex`, `showGroupCountdown`, `imageUri`, `sortOrder`, `cardDisplayMode`, `targetDate`, `dDayTitle`, `categoryIcon`)
            VALUES (1, '수능 실전 그룹', 1, '#7B61FF', 0, NULL, 0, 'PROGRESS_RING', NULL, NULL, 'BELL')
            """.trimIndent()
        )
        v16Db.execSQL(
            """
            INSERT INTO `sound_schedules` (`id`, `groupId`, `title`, `hour`, `minute`, `absoluteHour`, `absoluteMinute`, `relativeHour`, `relativeMinute`, `activeDays`, `isEnabled`, `soundUri`, `soundTitle`, `volume`, `vibrate`, `memo`, `audioOutputDevice`, `repeatCount`, `sortOrder`, `imageUri`, `category`, `soundTracks`, `cardDisplayMode`, `badgeText`, `oneTimeDate`, `reservationType`, `bellSequenceConfigJson`, `bellStartNodeId`)
            VALUES (10, 1, '1교시 본령', 8, 40, 8, 40, NULL, NULL, '[]', 1, 'builtin_chime', 'Chime Alert', 0.8, 1, '', 'DEFAULT', 1, 0, NULL, 'SOUND', '[]', 'COUNTDOWN', '', NULL, 'BELL', NULL, '005')
            """.trimIndent()
        )
        v16Db.execSQL(
            """
            INSERT INTO `user_subjects` (`id`, `curriculumSubjectId`, `areaId`, `name`, `displayName`, `curriculumId`, `sortOrder`, `isActive`, `createdAt`, `updatedAt`)
            VALUES ('math_1', 'math_1', 'MATH', '수학 I', NULL, 'KR_2015', 0, 1, 1000, 1000),
                   ('math_2', 'math_2', 'MATH', '수학 II', NULL, 'KR_2015', 1, 1, 1000, 1000)
            """.trimIndent()
        )
        v16Db.execSQL(
            """
            INSERT INTO `learning_records` (`id`, `materialId`, `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`, `chapterId`, `startedAt`, `completedAt`, `durationSeconds`, `amountStudied`, `content`, `createdAt`)
            VALUES ('rec_legacy_1', 'mat_1', '뉴런 통합', 'math_1', 'math_1,math_2', NULL, NULL, $sampleCreatedAtMs, 3600, 2, '미적분 기출', $sampleCreatedAtMs),
                   ('rec_legacy_2', 'mat_1', '뉴런 통합', 'math_2', 'math_2', NULL, NULL, $sampleCreatedAtMs, 1800, 1, '완료시각 기반', 0)
            """.trimIndent()
        )
        v16Db.close()
        helper.close()

        // fallbackToDestructiveMigration 없이 v18 Room 오픈 + 전체 마이그레이션 적용
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16,
                AppDatabase.MIGRATION_16_17,
                AppDatabase.MIGRATION_17_18,
                AppDatabase.MIGRATION_18_19,
                AppDatabase.MIGRATION_19_20,
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25
            )
            .allowMainThreadQueries()
            .build()

        try {
            val subjectDao = roomDb.subjectManagementDao()
            val soundDao = roomDb.soundDao()

            val schedules = soundDao.getAllSchedulesSync()
            assertEquals(1, schedules.size)
            assertEquals("1교시 본령", schedules.first().title)

            val subjects = subjectDao.getAllSubjectsOnce()
            assertEquals(setOf("math_1", "math_2"), subjects.map { it.id }.toSet())

            val records = subjectDao.getAllLearningRecordsOnce().associateBy { it.id }
            assertEquals(2, records.size)
            val migratedRecord1 = records.getValue("rec_legacy_1")
            assertEquals("2026-11-19", migratedRecord1.logDate)
            assertEquals(null, migratedRecord1.memo)
            assertEquals("MATERIAL_LOG", migratedRecord1.sourceType)
            val migratedRecord2 = records.getValue("rec_legacy_2")
            assertEquals("2026-11-19", migratedRecord2.logDate)

            val recordSubjects = subjectDao.getAllRecordSubjectsOnce()
            assertEquals(
                setOf(
                    "rec_legacy_1" to "math_1",
                    "rec_legacy_1" to "math_2",
                    "rec_legacy_2" to "math_2"
                ),
                recordSubjects.map { it.recordId to it.subjectId }.toSet()
            )

            // v18/v19 신규 테이블 정상 동작 확인
            assertTrue(subjectDao.getAllLearningMaterialsOnce().isEmpty())
            assertTrue(subjectDao.getAllStudyPlansOnce().isEmpty())
            assertTrue(subjectDao.getAllStudyPlanItemsOnce().isEmpty())
            assertTrue(subjectDao.getAllMigrationStatesOnce().isEmpty())
            assertTrue(subjectDao.getAllQuarantinesOnce().isEmpty())
            assertTrue(subjectDao.getActiveTimerSessionsOnce().isEmpty())
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate17To18_addsSourceTypeAndConsolidatesStudyLogs() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v17_v18.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(17) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v17Db = helper.writableDatabase

        // v17 상태: learning_materials에 studyLogsJson이 존재하는 데이터 삽입
        v17Db.execSQL(
            """
            INSERT INTO `user_subjects` (`id`, `curriculumSubjectId`, `areaId`, `name`, `displayName`, `curriculumId`, `sortOrder`, `isActive`, `createdAt`, `updatedAt`)
            VALUES ('sub_kor', 'sub_kor', 'KOREAN', '국어', NULL, 'KR_2015', 0, 1, 1000, 1000)
            """.trimIndent()
        )
        val studyLogsJson = """[{"id":"log_mat_1","date":"2026-12-11","amountStudied":3,"studyDurationMinutes":60,"studyContent":"문학 3지문","memo":"고전문학 오답정리","createdAt":1765411200000}]"""
        v17Db.execSQL(
            """
            INSERT INTO `learning_materials` (`id`, `materialType`, `title`, `institution`, `instructor`, `totalCount`, `completedCount`, `problemTotalCount`, `problemCompletedCount`, `quickActionTargetsJson`, `presetKindsJson`, `customKind`, `selectedAreasJson`, `selectedSubjectIdsJson`, `selectedChapterIdsBySubjectJson`, `linkedMaterialIdsJson`, `studyLogsJson`, `createdAt`, `updatedAt`)
            VALUES ('mat_kor_1', 'BOOK', '수능특강 문학', 'EBS', '김강사', 30, 10, 0, 0, '[]', '[]', '', '["KOREAN"]', '["sub_kor"]', '{}', '[]', '$studyLogsJson', 1765411200000, 1765411200000)
            """.trimIndent()
        )
        // v17 learning_records (sourceType, planId 컬럼이 없음)
        v17Db.execSQL(
            """
            INSERT INTO `learning_records` (`id`, `materialId`, `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`, `chapterId`, `startedAt`, `completedAt`, `durationSeconds`, `amountStudied`, `content`, `createdAt`, `logDate`, `memo`)
            VALUES ('rec_v17_existing', 'mat_kor_1', '수능특강 문학', 'sub_kor', 'sub_kor', NULL, NULL, 1765411200000, 3600, 1, '독서 지문', 1765411200000, '2026-12-11', '메모')
            """.trimIndent()
        )
        v17Db.close()
        helper.close()

        // MIGRATION_17_18 + MIGRATION_18_19 실행
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_17_18, AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = roomDb.subjectManagementDao()

            // 1. learning_records에 레거시 studyLogsJson이 단일 원본(SSoT)으로 통합 이전되었는지 확인
            val records = dao.getAllLearningRecordsOnce().associateBy { it.id }
            assertEquals(2, records.size)

            val existing = records.getValue("rec_v17_existing")
            assertEquals("MATERIAL_LOG", existing.sourceType)
            assertEquals(null, existing.planId)

            val consolidatedLog = records.getValue("log_mat_1")
            assertEquals("MATERIAL_LOG", consolidatedLog.sourceType)
            assertEquals("mat_kor_1", consolidatedLog.materialId)
            assertEquals("2026-12-11", consolidatedLog.logDate)
            assertEquals("고전문학 오답정리", consolidatedLog.memo)
            assertEquals(3600L, consolidatedLog.durationSeconds) // 60분 -> 3600초
            assertEquals(3, consolidatedLog.amountStudied)

            // 2. learning_materials의 studyLogsJson은 '[]'로 초기화되어 이중 저장이 해소되었는지 확인
            val materials = dao.getAllLearningMaterialsOnce()
            assertEquals(1, materials.size)
            assertEquals("[]", materials.first().studyLogsJson)

            // 3. migration_state 테이블 생성 및 CRUD 검증
            val migrationState = com.example.data.model.subject.MigrationStateEntity(
                key = "v18_test_key",
                status = "SUCCESS",
                updatedAt = 123456789L,
                detailsJson = """{"status":"ok"}"""
            )
            dao.upsertMigrationState(migrationState)
            val retrieved = dao.getMigrationState("v18_test_key")
            assertEquals("SUCCESS", retrieved?.status)
            assertEquals(123456789L, retrieved?.updatedAt)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate17To18_preservesMalformedOrConflictingStudyLogs_generatesDeterministicIds_andBackfillsBlanks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v17_v18_hardened.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(17) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v17Db = helper.writableDatabase

        // 1) 손상 JSON 자료 (원본 보존 대상)
        v17Db.execSQL(
            """
            INSERT INTO `learning_materials` (`id`, `materialType`, `title`, `institution`, `instructor`, `totalCount`, `completedCount`, `problemTotalCount`, `problemCompletedCount`, `quickActionTargetsJson`, `presetKindsJson`, `customKind`, `selectedAreasJson`, `selectedSubjectIdsJson`, `selectedChapterIdsBySubjectJson`, `linkedMaterialIdsJson`, `studyLogsJson`, `createdAt`, `updatedAt`)
            VALUES ('mat_corrupt', 'BOOK', '손상자료', '', '', 10, 0, 0, 0, '[]', '[]', '', '["MATH"]', '["math_1"]', '{}', '[]', 'not-valid-json', 1765411200000, 1765411200000)
            """.trimIndent()
        )
        // 2) ID 누락 로그 자료 (결정적 legacy_log_<hex16> ID 생성 + 검증 후 비움)
        val noIdLogs = """[{"date":"2026-12-12","amountStudied":4,"studyDurationMinutes":25,"studyContent":"해시ID 테스트","memo":"해시메모","createdAt":1765500000000}]"""
        v17Db.execSQL(
            """
            INSERT INTO `learning_materials` (`id`, `materialType`, `title`, `institution`, `instructor`, `totalCount`, `completedCount`, `problemTotalCount`, `problemCompletedCount`, `quickActionTargetsJson`, `presetKindsJson`, `customKind`, `selectedAreasJson`, `selectedSubjectIdsJson`, `selectedChapterIdsBySubjectJson`, `linkedMaterialIdsJson`, `studyLogsJson`, `createdAt`, `updatedAt`)
            VALUES ('mat_noid', 'BOOK', '아이디누락교재', '', '', 20, 4, 0, 0, '[]', '[]', '', '["MATH"]', '["math_1"]', '{}', '[]', '$noIdLogs', 1765500000000, 1765500000000)
            """.trimIndent()
        )
        // 3) 기존 레코드와 동일 ID 충돌 자료 (기존 값 보존 + 빈 필드만 보완 + 원본 JSON 보존)
        val conflictLogs = """[{"id":"rec_collide_1","date":"2026-12-15","amountStudied":9,"studyDurationMinutes":90,"studyContent":"보완내용","memo":"새메모","createdAt":1765600000000}]"""
        v17Db.execSQL(
            """
            INSERT INTO `learning_materials` (`id`, `materialType`, `title`, `institution`, `instructor`, `totalCount`, `completedCount`, `problemTotalCount`, `problemCompletedCount`, `quickActionTargetsJson`, `presetKindsJson`, `customKind`, `selectedAreasJson`, `selectedSubjectIdsJson`, `selectedChapterIdsBySubjectJson`, `linkedMaterialIdsJson`, `studyLogsJson`, `createdAt`, `updatedAt`)
            VALUES ('mat_conflict', 'BOOK', '충돌교재', '', '', 20, 1, 0, 0, '[]', '[]', '', '["MATH"]', '["math_1"]', '{}', '[]', '$conflictLogs', 1765600000000, 1765600000000)
            """.trimIndent()
        )
        v17Db.execSQL(
            """
            INSERT INTO `learning_records` (`id`, `materialId`, `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`, `chapterId`, `startedAt`, `completedAt`, `durationSeconds`, `amountStudied`, `content`, `createdAt`, `logDate`, `memo`)
            VALUES ('rec_collide_1', 'mat_conflict', '충돌교재', 'math_1', 'math_1', NULL, NULL, 1765600000000, 1800, 2, NULL, 1765600000000, '2026-12-10', '기존메모')
            """.trimIndent()
        )
        v17Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_17_18, AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = roomDb.subjectManagementDao()
            val materialsById = dao.getAllLearningMaterialsOnce().associateBy { it.id }

            // 손상 JSON과 충돌 자료는 studyLogsJson이 비워지지 않고 원본 보존
            assertEquals("not-valid-json", materialsById.getValue("mat_corrupt").studyLogsJson)
            assertEquals(conflictLogs, materialsById.getValue("mat_conflict").studyLogsJson)
            // 정상 검증 통과 자료만 '[]'로 정리
            assertEquals("[]", materialsById.getValue("mat_noid").studyLogsJson)

            val recordsById = dao.getAllLearningRecordsOnce().associateBy { it.id }
            val generatedRec = recordsById.values.firstOrNull { it.materialId == "mat_noid" }
            assertTrue(generatedRec != null && generatedRec.id.startsWith("legacy_log_"))
            assertEquals("해시ID 테스트", generatedRec?.content)

            // 충돌 레코드: 기존 logDate/memo는 절대 덮어쓰지 않고 null이었던 content만 보완됨
            val collided = recordsById.getValue("rec_collide_1")
            assertEquals("2026-12-10", collided.logDate)
            assertEquals("기존메모", collided.memo)
            assertEquals("보완내용", collided.content)

            val migrationState = dao.getMigrationState("v17_18_study_logs")
            assertEquals(
                com.example.data.model.subject.MigrationStateStatus.COMPLETED_WITH_ISSUES,
                migrationState?.status
            )
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate18To19_convertsSingleLinkPlansToItems_andInitializesTimerAndQuarantineTables() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v18_v19.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(18) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
                AppDatabase.MIGRATION_17_18.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v18Db = helper.writableDatabase

        v18Db.execSQL(
            """
            INSERT INTO `study_plans` (`id`, `title`, `subjectId`, `materialId`, `chapterId`, `targetDate`, `plannedDurationMinutes`, `plannedAmount`, `isCompleted`, `memo`, `createdAt`, `updatedAt`)
            VALUES ('plan_linked', '수특 미적분 15제', 'math_calc', 'mat_1', NULL, NULL, 50, 15, 0, '메모1', 1000, 1000),
                   ('plan_unlinked', '자율 복습', NULL, NULL, NULL, NULL, 30, 0, 0, NULL, 1000, 1000)
            """.trimIndent()
        )
        v18Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = roomDb.subjectManagementDao()
            val items = dao.getAllStudyPlanItemsOnce()
            assertEquals(1, items.size)
            val converted = items.first()
            assertEquals("item_plan_linked", converted.id)
            assertEquals("plan_linked", converted.planId)
            assertEquals("math_calc", converted.subjectId)
            assertEquals("mat_1", converted.materialId)
            assertEquals(15, converted.targetAmount)
            assertEquals("COUNT", converted.targetUnit)
            assertEquals(50, converted.plannedDurationMinutes)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate19To20_createsPlannerAndWeeklyRoutineTables_preservesExistingData_andEnforcesIndices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v19_v20.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(19) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
                AppDatabase.MIGRATION_17_18.migrate(db)
                AppDatabase.MIGRATION_18_19.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v19Db = helper.writableDatabase
        v19Db.execSQL(
            """
            INSERT INTO `study_plans` (`id`, `title`, `subjectId`, `materialId`, `chapterId`, `targetDate`, `plannedDurationMinutes`, `plannedAmount`, `isCompleted`, `memo`, `createdAt`, `updatedAt`)
            VALUES ('plan_keep', '기존 계획 보존', NULL, NULL, NULL, '2026-11-19', 60, 1, 0, '유지됨', 1000, 1000)
            """.trimIndent()
        )
        v19Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()

        try {
            // 기존 학습 데이터 무손실 보존 확인
            val plans = roomDb.subjectManagementDao().getAllStudyPlansOnce()
            assertEquals(1, plans.size)
            assertEquals("plan_keep", plans.first().id)

            // planner_items 고유 인덱스 및 upsertForDate 검증
            val plannerDao = roomDb.plannerItemDao()
            val id1 = plannerDao.upsertForDate(
                com.example.data.model.planner.PlannerItem(
                    year = 2026,
                    month = 11,
                    day = 19,
                    content = "수능 당일",
                    isHighlighted = true,
                    colorHex = "#7B61FF"
                )
            )
            val id2 = plannerDao.upsertForDate(
                com.example.data.model.planner.PlannerItem(
                    year = 2026,
                    month = 11,
                    day = 19,
                    content = "수능 당일 수정",
                    isHighlighted = true,
                    colorHex = "#7B61FF"
                )
            )
            assertEquals(id1, id2)
            assertEquals(1, plannerDao.getAllItemsOnce().size)
            assertEquals("수능 당일 수정", plannerDao.getItemForDate(2026, 11, 19)?.content)

            // planner_items unique index 존재 확인 (중복 INSERT ABORT)
            var constraintFailed = false
            try {
                plannerDao.insertItem(
                    com.example.data.model.planner.PlannerItem(
                        id = 0L,
                        year = 2026,
                        month = 11,
                        day = 19,
                        content = "중복 삽입 시도"
                    )
                )
            } catch (_: android.database.sqlite.SQLiteConstraintException) {
                constraintFailed = true
            }
            assertTrue("Duplicate (year, month, day) insert must fail unique index", constraintFailed)

            // weekly_routine_items 테이블 및 dayOfWeek 인덱스 확인
            val routineDao = roomDb.weeklyRoutineDao()
            routineDao.upsert(
                com.example.data.model.routine.WeeklyRoutineItem(
                    content = "아침 국어 독서",
                    dayOfWeek = 1,
                    startHour = 8,
                    startMinute = 0,
                    endHour = 9,
                    endMinute = 0
                )
            )
            assertEquals(1, routineDao.getAllRoutinesOnce().size)
            roomDb.openHelper.readableDatabase.query("PRAGMA index_list('weekly_routine_items')").use { cursor ->
                val indexNames = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
                assertTrue(
                    "index_weekly_routine_items_dayOfWeek should exist",
                    indexNames.contains("index_weekly_routine_items_dayOfWeek")
                )
            }
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun schemaJsonFiles16Through20_existAndHaveValidVersions() {
        val candidateRoots = listOf(
            java.io.File("schemas/com.example.data.local.AppDatabase"),
            java.io.File("app/schemas/com.example.data.local.AppDatabase")
        )
        val schemaDir = candidateRoots.firstOrNull { it.exists() && it.isDirectory }
        assertTrue("schemas directory should exist", schemaDir != null)
        listOf(16, 17, 18, 19, 20, 23, 25).forEach { ver ->
            val file = java.io.File(schemaDir, "$ver.json")
            assertTrue("${file.name} should exist", file.exists())
            val json = org.json.JSONObject(file.readText(Charsets.UTF_8))
            assertEquals(1, json.getInt("formatVersion"))
            assertEquals(ver, json.getJSONObject("database").getInt("version"))
        }
    }

    @Test
    fun migrate22To23_clearsLegacyTimeGridAddsTimeBlocksStudyAppsAndTimerSessionColumns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v22_v23.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(22) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
                AppDatabase.MIGRATION_17_18.migrate(db)
                AppDatabase.MIGRATION_18_19.migrate(db)
                AppDatabase.MIGRATION_19_20.migrate(db)
                AppDatabase.MIGRATION_20_21.migrate(db)
                AppDatabase.MIGRATION_21_22.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v22Db = helper.writableDatabase

        // v22 일일 플랜: 기존 timeGrid 문자열과 id 없는 tasksJson 삽입
        v22Db.execSQL(
            """
            INSERT INTO `daily_plans` (`id`, `year`, `month`, `day`, `planIndex`, `ddayText`, `playlist`, `tasksJson`, `timeGrid`, `resolutionsJson`, `memo`, `updatedAt`)
            VALUES (7, 2026, 12, 20, 0, 'D-100', '', '[{"c":"국어","t":"비문학 독서","d":false},{"c":"","t":"","d":false}]', '00001111', '[]', '기존 메모', 1766200000000)
            """.trimIndent()
        )
        // v22 timer_sessions 행
        v22Db.execSQL(
            """
            INSERT INTO `timer_sessions` (`id`, `sessionType`, `status`, `startedAtEpochMs`, `startedAtElapsedMs`, `accumulatedMs`, `updatedAt`, `planId`, `planItemId`, `subjectId`, `materialId`, `chapterId`)
            VALUES ('sw_v22_1', 'STOPWATCH', 'PAUSED', 1000, 500, 60000, 2000, NULL, NULL, 'sub_1', NULL, NULL)
            """.trimIndent()
        )
        v22Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()

        try {
            val dailyEntity = roomDb.dailyPlanDao().getForDate(2026, 12, 20)
            assertTrue(dailyEntity != null)
            assertEquals("", dailyEntity?.timeGrid)
            assertEquals("[]", dailyEntity?.timeBlocksJson)
            assertEquals("기존 메모", dailyEntity?.memo)

            val parsedTasks = com.example.data.model.planner.DayPlan.decodeTasks(dailyEntity!!.tasksJson)
            assertEquals("task_7_0", parsedTasks[0].id)
            assertEquals("", parsedTasks[1].id)

            // study_apps 신규 테이블 CRUD
            val dao = roomDb.subjectManagementDao()
            dao.upsertStudyApp(
                com.example.data.model.subject.StudyAppEntity(
                    packageName = "com.example.reader",
                    labelSnapshot = "PDF 리더",
                    sortOrder = 0,
                    registeredAt = 1000L
                )
            )
            val apps = dao.getAllStudyAppsOnce()
            assertEquals(1, apps.size)
            assertEquals("PDF 리더", apps.first().labelSnapshot)

            // timer_sessions 신규 컬럼 복구 확인
            val existingSw = dao.getTimerSessionById("sw_v22_1")
            assertEquals("STOPWATCH", existingSw?.sessionType)
            assertEquals(false, existingSw?.isMockExam)

            dao.upsertTimerSession(
                com.example.data.model.subject.TimerSessionEntity(
                    id = "study_v23_1",
                    sessionType = "STUDY_PLAN",
                    status = "PREPARED",
                    startedAtEpochMs = 0L,
                    startedAtElapsedMs = 0L,
                    accumulatedMs = 0L,
                    updatedAt = 3000L,
                    planId = "daily:2026-12-20",
                    planItemId = "blk_1",
                    targetSeconds = 3600L,
                    baselineSeconds = 600L,
                    launchPackage = "com.example.reader",
                    label = "비문학 독서",
                    linkedMaterialIdsCsv = "mat_1,mat_2",
                    linkedSubjectIdsCsv = "sub_1",
                    dateKey = "2026-12-20",
                    isMockExam = false
                )
            )
            val activeStudySessions = dao.getActiveStudyPlanSessionsOnce()
            assertEquals(1, activeStudySessions.size)
            assertEquals("mat_1,mat_2", activeStudySessions.first().linkedMaterialIdsCsv)
            assertEquals("2026-12-20", activeStudySessions.first().dateKey)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate23To24_preservesDataAndAddsSyncColumnsAndCompletionsTable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v23_v24.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(23) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
                AppDatabase.MIGRATION_17_18.migrate(db)
                AppDatabase.MIGRATION_18_19.migrate(db)
                AppDatabase.MIGRATION_19_20.migrate(db)
                AppDatabase.MIGRATION_20_21.migrate(db)
                AppDatabase.MIGRATION_21_22.migrate(db)
                AppDatabase.MIGRATION_22_23.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v23Db = helper.writableDatabase
        v23Db.execSQL(
            """
            INSERT INTO `planner_items` (`id`, `year`, `month`, `day`, `content`, `isHighlighted`, `colorHex`)
            VALUES (1, 2026, 11, 19, '2027 수능', 1, '#FF5722')
            """.trimIndent()
        )
        v23Db.execSQL(
            """
            INSERT INTO `weekly_routine_items` (`id`, `content`, `type`, `dayOfWeek`, `startHour`, `startMinute`, `endHour`, `endMinute`, `colorHex`)
            VALUES (10, '아침 국어 실모', 'BLOCK', 1, 8, 40, 10, 0, '#F5C443')
            """.trimIndent()
        )
        v23Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            val plannerItem = roomDb.plannerItemDao().getItemForDate(2026, 11, 19)
            assertEquals("2027 수능", plannerItem?.content)
            assertEquals("", plannerItem?.autoSyncedContent)
            assertEquals(false, plannerItem?.isDailyStarHighlighted)

            val routines = roomDb.weeklyRoutineDao().getAllRoutinesOnce()
            assertEquals(1, routines.size)
            assertEquals(false, routines.first().isAutoSynced)
            assertEquals(null, routines.first().sourceDateKey)
            assertEquals(null, routines.first().sourceBlockId)
            assertEquals(null, routines.first().linkedAnnualPlanId)

            roomDb.weeklyRoutineDao().upsertCompletion(
                com.example.data.model.routine.WeeklyRoutineCompletionEntity(
                    routineId = 10L,
                    dateKey = "2026-11-16",
                    completedAt = 12345L
                )
            )
            assertEquals(1, roomDb.weeklyRoutineDao().getAllCompletionsOnce().size)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate24To25_preservesDataAndAddsAnnualPlansAndStarColumns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = tempFolder.newFile("migration_v24_v25.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(24) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createV16Schema(db)
                AppDatabase.MIGRATION_16_17.migrate(db)
                AppDatabase.MIGRATION_17_18.migrate(db)
                AppDatabase.MIGRATION_18_19.migrate(db)
                AppDatabase.MIGRATION_19_20.migrate(db)
                AppDatabase.MIGRATION_20_21.migrate(db)
                AppDatabase.MIGRATION_21_22.migrate(db)
                AppDatabase.MIGRATION_22_23.migrate(db)
                AppDatabase.MIGRATION_23_24.migrate(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v24Db = helper.writableDatabase
        v24Db.execSQL(
            """
            INSERT INTO `planner_items` (`id`, `year`, `month`, `day`, `content`, `isHighlighted`, `colorHex`, `autoSyncedContent`)
            VALUES (1, 2026, 6, 4, '6월 모평', 1, '#7B61FF', '국어 | 수학')
            """.trimIndent()
        )
        v24Db.execSQL(
            """
            INSERT INTO `weekly_routine_items` (`id`, `content`, `type`, `dayOfWeek`, `startHour`, `startMinute`, `endHour`, `endMinute`, `colorHex`, `isAutoSynced`, `sourceDateKey`, `sourceBlockId`)
            VALUES (5, '수학 기출', 'BLOCK', 2, 19, 0, 21, 0, '#34A853', 0, NULL, NULL)
            """.trimIndent()
        )
        v24Db.close()
        helper.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            val planner = roomDb.plannerItemDao().getItemForDate(2026, 6, 4)
            assertEquals("6월 모평", planner?.content)
            assertEquals("국어 | 수학", planner?.autoSyncedContent)
            assertEquals(true, planner?.isHighlighted)
            assertEquals(false, planner?.isDailyStarHighlighted)

            val routine = roomDb.weeklyRoutineDao().getAllRoutinesOnce().single()
            assertEquals("수학 기출", routine.content)
            assertEquals(null, routine.linkedAnnualPlanId)

            val annualDao = roomDb.annualStudyPlanDao()
            val goal = com.example.data.model.planner.AnnualStudyPlanEntity(
                id = "goal_v25",
                year = 2026,
                planLevel = com.example.data.model.planner.AnnualPlanLevel.ANNUAL_GOAL,
                title = "6월 모평 전 기출 완독"
            )
            val milestone = com.example.data.model.planner.AnnualStudyMilestoneEntity(
                id = "ms_v25",
                planId = goal.id,
                title = "수학 기출 1회독",
                targetDate = "2026-05-31",
                isCompleted = true
            )
            annualDao.savePlanWithMilestones(goal, listOf(milestone))
            assertEquals(1, annualDao.getAllPlansOnce().size)
            assertEquals(1, annualDao.getAllMilestonesOnce().size)
        } finally {
            roomDb.close()
        }
    }

    private fun createV16Schema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sound_schedules` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `groupId` INTEGER,
                `title` TEXT NOT NULL,
                `hour` INTEGER NOT NULL,
                `minute` INTEGER NOT NULL,
                `absoluteHour` INTEGER NOT NULL,
                `absoluteMinute` INTEGER NOT NULL,
                `relativeHour` INTEGER,
                `relativeMinute` INTEGER,
                `activeDays` TEXT NOT NULL,
                `isEnabled` INTEGER NOT NULL,
                `soundUri` TEXT NOT NULL,
                `soundTitle` TEXT NOT NULL,
                `volume` REAL NOT NULL,
                `vibrate` INTEGER NOT NULL,
                `memo` TEXT NOT NULL,
                `audioOutputDevice` TEXT NOT NULL,
                `repeatCount` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `imageUri` TEXT,
                `category` TEXT NOT NULL,
                `soundTracks` TEXT NOT NULL,
                `cardDisplayMode` TEXT NOT NULL,
                `badgeText` TEXT NOT NULL,
                `oneTimeDate` TEXT,
                `reservationType` TEXT,
                `bellSequenceConfigJson` TEXT,
                `bellStartNodeId` TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId` ON `sound_schedules` (`groupId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_isEnabled` ON `sound_schedules` (`isEnabled`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId_isEnabled` ON `sound_schedules` (`groupId`, `isEnabled`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_hour_minute` ON `sound_schedules` (`hour`, `minute`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_absoluteHour_absoluteMinute` ON `sound_schedules` (`absoluteHour`, `absoluteMinute`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_sortOrder` ON `sound_schedules` (`sortOrder`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sound_groups` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `isEnabled` INTEGER NOT NULL,
                `colorHex` TEXT NOT NULL,
                `showGroupCountdown` INTEGER NOT NULL,
                `imageUri` TEXT,
                `sortOrder` INTEGER NOT NULL,
                `cardDisplayMode` TEXT NOT NULL,
                `targetDate` TEXT,
                `dDayTitle` TEXT,
                `categoryIcon` TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_isEnabled` ON `sound_groups` (`isEnabled`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_name` ON `sound_groups` (`name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_sortOrder` ON `sound_groups` (`sortOrder`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `custom_sounds` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `uriPath` TEXT NOT NULL,
                `isBuiltIn` INTEGER NOT NULL,
                `durationSeconds` INTEGER NOT NULL,
                `category` TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_isBuiltIn` ON `custom_sounds` (`isBuiltIn`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_name` ON `custom_sounds` (`name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_uriPath` ON `custom_sounds` (`uriPath`)")

        AppDatabase.MIGRATION_15_16.migrate(db)
    }
}
