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
                AppDatabase.MIGRATION_17_18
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

            // v18 신규 테이블(learning_materials, study_plans, migration_state) 정상 동작 확인
            assertTrue(subjectDao.getAllLearningMaterialsOnce().isEmpty())
            assertTrue(subjectDao.getAllStudyPlansOnce().isEmpty())
            assertTrue(subjectDao.getAllMigrationStatesOnce().isEmpty())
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

        // MIGRATION_17_18 실행
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_17_18)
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
