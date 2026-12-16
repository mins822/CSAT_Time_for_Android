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

        // fallbackToDestructiveMigration 없이 v17 Room 오픈 + 전체 마이그레이션 적용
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
                AppDatabase.MIGRATION_16_17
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

            // v17 신규 테이블(learning_materials, study_plans) 정상 동작 확인
            assertTrue(subjectDao.getAllLearningMaterialsOnce().isEmpty())
            assertTrue(subjectDao.getAllStudyPlansOnce().isEmpty())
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
