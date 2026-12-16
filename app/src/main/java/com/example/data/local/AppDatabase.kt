package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.migration.Migration
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.formatLearningKstDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray

@Database(
    entities = [
        SoundSchedule::class,
        SoundGroup::class,
        CustomSound::class,
        UserSubjectEntity::class,
        SubjectChapterEntity::class,
        SubjectGoalEntity::class,
        LearningMaterialRelationEntity::class,
        SubjectChapterProgressEntity::class,
        LearningRecordEntity::class,
        LearningRecordSubjectEntity::class,
        LearningMaterialEntity::class,
        StudyPlanEntity::class,
        MigrationStateEntity::class
    ],
    version = 18,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun soundDao(): SoundDao
    abstract fun subjectManagementDao(): SubjectManagementDao

    companion object {
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `migration_state` (
                        `key` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `migratedCount` INTEGER NOT NULL,
                        `quarantinedCount` INTEGER NOT NULL,
                        `detailsJson` TEXT NOT NULL DEFAULT '{}',
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`key`)
                    )
                    """.trimIndent()
                )

                database.execSQL("ALTER TABLE `learning_records` ADD COLUMN `sourceType` TEXT NOT NULL DEFAULT 'MATERIAL_LOG'")
                database.execSQL("ALTER TABLE `learning_records` ADD COLUMN `planId` TEXT DEFAULT NULL")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_sourceType` ON `learning_records` (`sourceType`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_planId` ON `learning_records` (`planId`)")
                database.execSQL(
                    """
                    UPDATE `learning_records`
                    SET `sourceType` = 'DIRECT'
                    WHERE `id` LIKE 'rec_%' AND `materialId` IS NULL
                    """.trimIndent()
                )

                // v17 learning_materials.studyLogsJson -> learning_records 단일 원본 통합 (원본 log.date 우선)
                database.query(
                    "SELECT `id`, `title`, `selectedSubjectIdsJson`, `studyLogsJson`, `createdAt` FROM `learning_materials` WHERE `studyLogsJson` IS NOT NULL AND `studyLogsJson` != '' AND `studyLogsJson` != '[]'"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val materialId = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                        val materialTitle = cursor.getString(1) ?: ""
                        val subjectsJson = cursor.getString(2) ?: "[]"
                        val studyLogsJson = cursor.getString(3) ?: "[]"
                        val matCreatedAt = cursor.getLong(4)

                        val subjectIds = mutableListOf<String>()
                        runCatching {
                            val sArr = JSONArray(subjectsJson)
                            for (i in 0 until sArr.length()) {
                                sArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { subjectIds.add(it) }
                            }
                        }
                        val distinctSubjects = subjectIds.distinct()
                        val primarySubject = distinctSubjects.firstOrNull()
                        val subjectsCsv = distinctSubjects.joinToString(",")

                        runCatching {
                            val lArr = JSONArray(studyLogsJson)
                            for (i in 0 until lArr.length()) {
                                val obj = lArr.optJSONObject(i) ?: continue
                                val logId = obj.optString("id").trim().takeIf { it.isNotEmpty() } ?: continue
                                val createdAt = obj.optLong("createdAt", matCreatedAt).let {
                                    if (it > 0L) it else matCreatedAt
                                }
                                val rawDate = obj.optString("date", "").trim()
                                val logDate = rawDate.ifEmpty {
                                    if (createdAt > 0L) formatLearningKstDate(createdAt) else ""
                                }
                                val amountStudied = obj.optInt("amountStudied", 0).coerceAtLeast(0)
                                val durationMin = obj.optInt("studyDurationMinutes", 0).coerceAtLeast(0)
                                val memo = obj.optString("memo", "").trim().takeIf { it.isNotEmpty() }
                                val rawContent = obj.optString("studyContent", "").trim()
                                val content = rawContent.ifBlank { memo.orEmpty() }.takeIf { it.isNotBlank() }

                                database.execSQL(
                                    """
                                    INSERT OR IGNORE INTO `learning_records` (
                                        `id`, `materialId`, `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`,
                                        `chapterId`, `startedAt`, `completedAt`, `durationSeconds`, `amountStudied`,
                                        `content`, `createdAt`, `logDate`, `memo`, `sourceType`, `planId`
                                    ) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, ?, ?, ?, 'MATERIAL_LOG', NULL)
                                    """.trimIndent(),
                                    arrayOf<Any?>(
                                        logId,
                                        materialId,
                                        materialTitle,
                                        primarySubject,
                                        subjectsCsv,
                                        createdAt,
                                        durationMin * 60L,
                                        amountStudied,
                                        content,
                                        createdAt,
                                        logDate,
                                        memo
                                    )
                                )
                                for (sid in distinctSubjects) {
                                    database.execSQL(
                                        "INSERT OR IGNORE INTO `record_subjects` (`recordId`, `subjectId`) VALUES (?, ?)",
                                        arrayOf<Any>(logId, sid)
                                    )
                                }
                            }
                        }
                    }
                }
                database.execSQL("UPDATE `learning_materials` SET `studyLogsJson` = '[]' WHERE `studyLogsJson` != '[]'")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_absoluteHour_absoluteMinute` ON `sound_schedules` (`absoluteHour`, `absoluteMinute`)")
                database.execSQL("ALTER TABLE `learning_records` ADD COLUMN `logDate` TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE `learning_records` ADD COLUMN `memo` TEXT DEFAULT NULL")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_logDate` ON `learning_records` (`logDate`)")
                database.execSQL(
                    """
                    UPDATE `learning_records`
                    SET `logDate` = COALESCE(
                        strftime(
                            '%Y-%m-%d',
                            COALESCE(NULLIF(`createdAt`, 0), NULLIF(`completedAt`, 0), NULLIF(`startedAt`, 0)) / 1000,
                            'unixepoch',
                            '+9 hours'
                        ),
                        ''
                    )
                    WHERE `logDate` = '' AND COALESCE(NULLIF(`createdAt`, 0), NULLIF(`completedAt`, 0), NULLIF(`startedAt`, 0)) > 0
                    """.trimIndent()
                )

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `record_subjects` (
                        `recordId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        PRIMARY KEY(`recordId`, `subjectId`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_record_subjects_recordId` ON `record_subjects` (`recordId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_record_subjects_subjectId` ON `record_subjects` (`subjectId`)")

                database.execSQL(
                    """
                    INSERT OR IGNORE INTO `record_subjects` (`recordId`, `subjectId`)
                    SELECT `id`, TRIM(`subjectId`)
                    FROM `learning_records`
                    WHERE `subjectId` IS NOT NULL AND TRIM(`subjectId`) != ''
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    WITH RECURSIVE split_subjects(recordId, token, rest) AS (
                        SELECT
                            `id`,
                            '',
                            `linkedSubjectIdsCsv` || ','
                        FROM `learning_records`
                        WHERE `linkedSubjectIdsCsv` IS NOT NULL AND TRIM(`linkedSubjectIdsCsv`) != ''
                        UNION ALL
                        SELECT
                            recordId,
                            TRIM(SUBSTR(rest, 1, INSTR(rest, ',') - 1)),
                            SUBSTR(rest, INSTR(rest, ',') + 1)
                        FROM split_subjects
                        WHERE rest != ''
                    )
                    INSERT OR IGNORE INTO `record_subjects` (`recordId`, `subjectId`)
                    SELECT recordId, token
                    FROM split_subjects
                    WHERE token != ''
                    """.trimIndent()
                )

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `learning_materials` (
                        `id` TEXT NOT NULL,
                        `materialType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `titleLinkedSourceId` TEXT,
                        `institution` TEXT NOT NULL DEFAULT '',
                        `instructor` TEXT NOT NULL DEFAULT '',
                        `totalCount` INTEGER NOT NULL,
                        `completedCount` INTEGER NOT NULL,
                        `problemTotalCount` INTEGER NOT NULL,
                        `problemCompletedCount` INTEGER NOT NULL,
                        `quickActionTargetsJson` TEXT NOT NULL DEFAULT '[]',
                        `seriesConfigJson` TEXT,
                        `presetKindsJson` TEXT NOT NULL DEFAULT '[]',
                        `customKind` TEXT NOT NULL DEFAULT '',
                        `selectedAreasJson` TEXT NOT NULL DEFAULT '[]',
                        `selectedSubjectIdsJson` TEXT NOT NULL DEFAULT '[]',
                        `selectedChapterIdsBySubjectJson` TEXT NOT NULL DEFAULT '{}',
                        `linkedMaterialIdsJson` TEXT NOT NULL DEFAULT '[]',
                        `studyLogsJson` TEXT NOT NULL DEFAULT '[]',
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_materials_materialType` ON `learning_materials` (`materialType`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_materials_updatedAt` ON `learning_materials` (`updatedAt`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_plans` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `materialId` TEXT,
                        `chapterId` TEXT,
                        `targetDate` INTEGER,
                        `plannedDurationMinutes` INTEGER NOT NULL,
                        `plannedAmount` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `memo` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plans_subjectId` ON `study_plans` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plans_materialId` ON `study_plans` (`materialId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plans_targetDate` ON `study_plans` (`targetDate`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plans_isCompleted` ON `study_plans` (`isCompleted`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 초기 6->7 인덱스 추가 이후 v8에서 스키마 변경 없이 버전만 상향되어 마이그레이션 체인을 무손실 연결합니다.
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_subjects` (
                        `id` TEXT NOT NULL,
                        `curriculumSubjectId` TEXT,
                        `areaId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `displayName` TEXT,
                        `curriculumId` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_user_subjects_areaId` ON `user_subjects` (`areaId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_user_subjects_curriculumSubjectId` ON `user_subjects` (`curriculumSubjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_user_subjects_sortOrder` ON `user_subjects` (`sortOrder`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_user_subjects_isActive` ON `user_subjects` (`isActive`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_chapters` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `curriculumChapterId` TEXT,
                        `parentId` TEXT,
                        `name` TEXT NOT NULL,
                        `level` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapters_subjectId` ON `subject_chapters` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapters_parentId` ON `subject_chapters` (`parentId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapters_curriculumChapterId` ON `subject_chapters` (`curriculumChapterId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapters_subjectId_sortOrder` ON `subject_chapters` (`subjectId`, `sortOrder`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_goals` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `targetDate` INTEGER,
                        `targetDescription` TEXT,
                        `isCompleted` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_goals_subjectId` ON `subject_goals` (`subjectId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `learning_material_relations` (
                        `id` TEXT NOT NULL,
                        `materialId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `chapterId` TEXT,
                        `relationType` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_material_relations_materialId` ON `learning_material_relations` (`materialId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_material_relations_subjectId` ON `learning_material_relations` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_material_relations_chapterId` ON `learning_material_relations` (`chapterId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_material_relations_materialId_subjectId` ON `learning_material_relations` (`materialId`, `subjectId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_chapter_progress` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `memo` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapter_progress_subjectId` ON `subject_chapter_progress` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapter_progress_chapterId` ON `subject_chapter_progress` (`chapterId`)")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subject_chapter_progress_subjectId_chapterId` ON `subject_chapter_progress` (`subjectId`, `chapterId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `learning_records` (
                        `id` TEXT NOT NULL,
                        `materialId` TEXT,
                        `materialTitleSnapshot` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `linkedSubjectIdsCsv` TEXT NOT NULL,
                        `chapterId` TEXT,
                        `startedAt` INTEGER,
                        `completedAt` INTEGER,
                        `durationSeconds` INTEGER NOT NULL,
                        `amountStudied` INTEGER NOT NULL,
                        `content` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_materialId` ON `learning_records` (`materialId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_subjectId` ON `learning_records` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_chapterId` ON `learning_records` (`chapterId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_createdAt` ON `learning_records` (`createdAt`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `bellSequenceConfigJson` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `bellStartNodeId` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `reservationType` TEXT DEFAULT 'NONE'")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `oneTimeDate` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `cardDisplayMode` TEXT NOT NULL DEFAULT 'PROGRESS_RING'")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `targetDate` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `dDayTitle` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `categoryIcon` TEXT NOT NULL DEFAULT 'BELL'")
                
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `cardDisplayMode` TEXT NOT NULL DEFAULT 'COUNTDOWN'")
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `badgeText` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add indices to sound_schedules
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId` ON `sound_schedules` (`groupId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_isEnabled` ON `sound_schedules` (`isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId_isEnabled` ON `sound_schedules` (`groupId`, `isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_hour_minute` ON `sound_schedules` (`hour`, `minute`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_sortOrder` ON `sound_schedules` (`sortOrder`)")

                // Add indices to sound_groups
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_isEnabled` ON `sound_groups` (`isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_name` ON `sound_groups` (`name`)")

                // Add indices to custom_sounds
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_isBuiltIn` ON `custom_sounds` (`isBuiltIn`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_name` ON `custom_sounds` (`name`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_uriPath` ON `custom_sounds` (`uriPath`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'SOUND'")
                database.execSQL("ALTER TABLE `custom_sounds` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'SOUND'")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `soundTracks` TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_sortOrder` ON `sound_groups` (`sortOrder`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "media_sound_alarm_db"
                )
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18
                )
                // 초기 미배포·개발 구버전(v1~v5) DB만 안전하게 재성성하고 v6 이상 모든 실데이터는 마이그레이션으로 보존
                .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5)
                .addCallback(DatabaseCallback(context))
                .build()
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback(
            private val context: Context
        ) : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateDatabase(database.soundDao())
                    }
                }
            }

            suspend fun populateDatabase(dao: SoundDao) {
                // Initial installation: NO groups and NO alarms pre-populated per user request.
                // Pre-populate Built-in Sounds only so sound library is ready.
                val builtInBase = listOf(
                    CustomSound(name = "디지털 챠임 (Chime)", uriPath = "builtin_chime", isBuiltIn = true, durationSeconds = 5),
                    CustomSound(name = "클래식 벨 (Bell)", uriPath = "builtin_bell", isBuiltIn = true, durationSeconds = 8),
                    CustomSound(name = "부드러운 피아노 (Piano)", uriPath = "builtin_piano", isBuiltIn = true, durationSeconds = 10),
                    CustomSound(name = "새소리 (Nature Birds)", uriPath = "builtin_birds", isBuiltIn = true, durationSeconds = 12),
                    CustomSound(name = "어쿠스틱 기타 (Guitar)", uriPath = "builtin_guitar", isBuiltIn = true, durationSeconds = 8)
                )
                dao.insertCustomSounds(builtInBase)
            }
        }
    }
}
