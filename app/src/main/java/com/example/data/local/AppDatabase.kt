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
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.DailyPlanEntity
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.WeeklyRoutineCompletionEntity
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationQuarantineEntity
import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.MigrationStateStatus
import com.example.data.model.subject.StudyAppEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.TimerSessionEntity
import com.example.data.model.subject.UserSubjectEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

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
        StudyPlanItemEntity::class,
        MigrationStateEntity::class,
        MigrationQuarantineEntity::class,
        TimerSessionEntity::class,
        StudyAppEntity::class,
        PlannerItem::class,
        AnnualStudyPlanEntity::class,
        AnnualStudyMilestoneEntity::class,
        WeeklyRoutineItem::class,
        WeeklyRoutineCompletionEntity::class,
        DailyPlanEntity::class
    ],
    version = 25,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun soundDao(): SoundDao
    abstract fun subjectManagementDao(): SubjectManagementDao
    abstract fun plannerItemDao(): PlannerItemDao
    abstract fun annualStudyPlanDao(): AnnualStudyPlanDao
    abstract fun weeklyRoutineDao(): WeeklyRoutineDao
    abstract fun dailyPlanDao(): DailyPlanDao

    companion object {
        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 1) planner_items: 일일 중요 별표 자동 반영 컬럼 추가 (수동 isHighlighted 분리 보존)
                database.execSQL(
                    "ALTER TABLE `planner_items` ADD COLUMN `isDailyStarHighlighted` INTEGER NOT NULL DEFAULT 0"
                )

                // 2) weekly_routine_items: 월별 학습 계획 연결 참조 컬럼 추가
                database.execSQL(
                    "ALTER TABLE `weekly_routine_items` ADD COLUMN `linkedAnnualPlanId` TEXT"
                )

                // 3) annual_study_plans: 연간 목표 및 월별 학습 계획 통합 계층 테이블
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `annual_study_plans` (
                        `id` TEXT NOT NULL,
                        `year` INTEGER NOT NULL,
                        `planLevel` TEXT NOT NULL,
                        `parentPlanId` TEXT,
                        `targetMonth` INTEGER,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `subjectNameSnapshot` TEXT NOT NULL,
                        `materialId` TEXT,
                        `materialTitleSnapshot` TEXT NOT NULL,
                        `targetAmount` INTEGER NOT NULL,
                        `targetUnit` TEXT NOT NULL,
                        `targetMinutes` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `memo` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annual_study_plans_year` ON `annual_study_plans` (`year`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annual_study_plans_parentPlanId` ON `annual_study_plans` (`parentPlanId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annual_study_plans_year_planLevel_targetMonth` ON `annual_study_plans` (`year`, `planLevel`, `targetMonth`)"
                )

                // 4) annual_study_milestones: 세부 목표 / 마일스톤 테이블
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `annual_study_milestones` (
                        `id` TEXT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `targetDate` TEXT,
                        `targetAmount` INTEGER NOT NULL,
                        `targetUnit` TEXT NOT NULL,
                        `targetMinutes` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `subjectId` TEXT,
                        `materialId` TEXT,
                        `chapterId` TEXT,
                        `memo` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`planId`) REFERENCES `annual_study_plans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annual_study_milestones_planId` ON `annual_study_milestones` (`planId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annual_study_milestones_targetDate` ON `annual_study_milestones` (`targetDate`)"
                )
            }
        }

        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 1) weekly_routine_completions 신규 테이블 (주간 루틴 날짜별 완료 상태)
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `weekly_routine_completions` (
                        `routineId` INTEGER NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `completedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`routineId`, `dateKey`)
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_weekly_routine_completions_routineId` ON `weekly_routine_completions` (`routineId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_weekly_routine_completions_dateKey` ON `weekly_routine_completions` (`dateKey`)"
                )

                // 2) weekly_routine_items: 일일 자동 동기화 구분 컬럼 추가 (기존 수동 루틴은 기본값 0으로 보존)
                database.execSQL(
                    "ALTER TABLE `weekly_routine_items` ADD COLUMN `isAutoSynced` INTEGER NOT NULL DEFAULT 0"
                )
                database.execSQL(
                    "ALTER TABLE `weekly_routine_items` ADD COLUMN `sourceDateKey` TEXT"
                )
                database.execSQL(
                    "ALTER TABLE `weekly_routine_items` ADD COLUMN `sourceBlockId` TEXT"
                )

                // 3) planner_items: 일일 자동 반영 과목 전용 컬럼 추가 (기존 수동 일정 content 무손실 보존)
                database.execSQL(
                    "ALTER TABLE `planner_items` ADD COLUMN `autoSyncedContent` TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 1) daily_plans: timeBlocksJson 추가 및 기존 timeGrid 초기화(폐기)
                database.execSQL(
                    "ALTER TABLE `daily_plans` ADD COLUMN `timeBlocksJson` TEXT NOT NULL DEFAULT '[]'"
                )
                database.execSQL("UPDATE `daily_plans` SET `timeGrid` = ''")

                // 기존 daily_plans.tasksJson 각 행에 안정적 "i" (taskId) 부여
                database.query("SELECT `id`, `tasksJson` FROM `daily_plans`").use { cursor ->
                    while (cursor.moveToNext()) {
                        val rowId = cursor.getLong(0)
                        val rawTasks = cursor.getString(1) ?: "[]"
                        val updatedJson = runCatching {
                            val arr = JSONArray(rawTasks)
                            var modified = false
                            for (idx in 0 until arr.length()) {
                                val obj = arr.optJSONObject(idx) ?: continue
                                val existingId = obj.optString("i", "").trim()
                                val c = obj.optString("c", "")
                                val t = obj.optString("t", "")
                                val d = obj.optBoolean("d", false)
                                val hasEntries = (obj.optJSONArray("e")?.length() ?: 0) > 0
                                if (existingId.isEmpty() && (c.isNotBlank() || t.isNotBlank() || d || hasEntries)) {
                                    obj.put("i", "task_${rowId}_${idx}")
                                    modified = true
                                }
                            }
                            if (modified) arr.toString() else null
                        }.getOrNull()
                        if (updatedJson != null) {
                            database.execSQL(
                                "UPDATE `daily_plans` SET `tasksJson` = ? WHERE `id` = ?",
                                arrayOf<Any>(updatedJson, rowId)
                            )
                        }
                    }
                }

                // 2) study_apps 신규 테이블
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_apps` (
                        `packageName` TEXT NOT NULL,
                        `labelSnapshot` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `registeredAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_study_apps_sortOrder` ON `study_apps` (`sortOrder`)"
                )

                // 3) learning_records: 연계 강좌+교재 다중 자료 귀속 CSV
                database.execSQL(
                    "ALTER TABLE `learning_records` ADD COLUMN `linkedMaterialIdsCsv` TEXT NOT NULL DEFAULT ''"
                )

                // 4) timer_sessions: 학습 기록 세션(STUDY_PLAN) 상태·목표·앱·컨텍스트 복구 컬럼
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `targetSeconds` INTEGER DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `baselineSeconds` INTEGER DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `launchPackage` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `label` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `linkedMaterialIdsCsv` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `linkedSubjectIdsCsv` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `dateKey` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `timer_sessions` ADD COLUMN `isMockExam` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE `daily_plans` ADD COLUMN `planIndex` INTEGER NOT NULL DEFAULT 0"
                )
                database.execSQL("DROP INDEX IF EXISTS `index_daily_plans_year_month_day`")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_daily_plans_year_month_day_planIndex` ON `daily_plans` (`year`, `month`, `day`, `planIndex`)"
                )
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_plans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `year` INTEGER NOT NULL,
                        `month` INTEGER NOT NULL,
                        `day` INTEGER NOT NULL,
                        `ddayText` TEXT NOT NULL,
                        `playlist` TEXT NOT NULL,
                        `tasksJson` TEXT NOT NULL,
                        `timeGrid` TEXT NOT NULL,
                        `resolutionsJson` TEXT NOT NULL,
                        `memo` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_daily_plans_year_month_day` ON `daily_plans` (`year`, `month`, `day`)"
                )
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `planner_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `year` INTEGER NOT NULL,
                        `month` INTEGER NOT NULL,
                        `day` INTEGER NOT NULL,
                        `content` TEXT NOT NULL,
                        `isHighlighted` INTEGER NOT NULL,
                        `colorHex` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_planner_items_year_month_day` ON `planner_items` (`year`, `month`, `day`)"
                )

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `weekly_routine_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `content` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `dayOfWeek` INTEGER NOT NULL,
                        `startHour` INTEGER NOT NULL,
                        `startMinute` INTEGER NOT NULL,
                        `endHour` INTEGER NOT NULL,
                        `endMinute` INTEGER NOT NULL,
                        `colorHex` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_weekly_routine_items_dayOfWeek` ON `weekly_routine_items` (`dayOfWeek`)"
                )
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_plan_items` (
                        `id` TEXT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `subjectId` TEXT,
                        `materialId` TEXT,
                        `chapterId` TEXT,
                        `targetAmount` INTEGER NOT NULL,
                        `targetUnit` TEXT NOT NULL,
                        `plannedDurationMinutes` INTEGER NOT NULL,
                        `memo` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`planId`) REFERENCES `study_plans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plan_items_planId_sortOrder` ON `study_plan_items` (`planId`, `sortOrder`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plan_items_subjectId` ON `study_plan_items` (`subjectId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plan_items_materialId` ON `study_plan_items` (`materialId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_study_plan_items_chapterId` ON `study_plan_items` (`chapterId`)")

                // 기존 study_plans의 단일 연결(subjectId/materialId/chapterId)을 세부 항목 1건으로 무손실 변환
                database.execSQL(
                    """
                    INSERT OR IGNORE INTO `study_plan_items` (
                        `id`, `planId`, `sortOrder`, `subjectId`, `materialId`, `chapterId`,
                        `targetAmount`, `targetUnit`, `plannedDurationMinutes`, `memo`
                    )
                    SELECT
                        'item_' || `id`,
                        `id`,
                        0,
                        `subjectId`,
                        `materialId`,
                        `chapterId`,
                        `plannedAmount`,
                        'COUNT',
                        `plannedDurationMinutes`,
                        NULL
                    FROM `study_plans`
                    WHERE `subjectId` IS NOT NULL OR `materialId` IS NOT NULL OR `chapterId` IS NOT NULL
                    """.trimIndent()
                )

                database.execSQL("ALTER TABLE `learning_records` ADD COLUMN `planItemId` TEXT DEFAULT NULL")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_records_planItemId` ON `learning_records` (`planItemId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `migration_quarantine` (
                        `id` TEXT NOT NULL,
                        `migrationKey` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `sourcePayload` TEXT NOT NULL,
                        `errorCode` TEXT NOT NULL,
                        `errorMessage` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `resolvedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_migration_quarantine_migrationKey` ON `migration_quarantine` (`migrationKey`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_migration_quarantine_resolvedAt` ON `migration_quarantine` (`resolvedAt`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_migration_quarantine_sourceType_sourceId` ON `migration_quarantine` (`sourceType`, `sourceId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `timer_sessions` (
                        `id` TEXT NOT NULL,
                        `sessionType` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `startedAtEpochMs` INTEGER NOT NULL,
                        `startedAtElapsedMs` INTEGER NOT NULL,
                        `accumulatedMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `planId` TEXT,
                        `planItemId` TEXT,
                        `subjectId` TEXT,
                        `materialId` TEXT,
                        `chapterId` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_timer_sessions_status` ON `timer_sessions` (`status`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_timer_sessions_planItemId` ON `timer_sessions` (`planItemId`)")
            }
        }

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

                // v17 learning_materials.studyLogsJson -> learning_records 단일 원본 안전 통합
                var processedMaterials = 0
                var clearedMaterials = 0
                var preservedMaterials = 0
                var migratedLogs = 0
                var quarantinedParseCount = 0
                var conflictCount = 0

                database.query(
                    "SELECT `id`, `title`, `selectedSubjectIdsJson`, `studyLogsJson`, `createdAt` FROM `learning_materials` WHERE `studyLogsJson` IS NOT NULL AND TRIM(`studyLogsJson`) != '' AND TRIM(`studyLogsJson`) != '[]'"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        processedMaterials++
                        val materialId = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                        val materialTitle = cursor.getString(1) ?: ""
                        val subjectsJson = cursor.getString(2) ?: "[]"
                        val studyLogsJson = cursor.getString(3) ?: "[]"
                        val matCreatedAt = cursor.getLong(4)

                        val subjectIds = mutableListOf<String>()
                        val subjectParseResult = runCatching {
                            val sArr = JSONArray(subjectsJson)
                            for (i in 0 until sArr.length()) {
                                sArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { subjectIds.add(it) }
                            }
                        }
                        val distinctSubjects = subjectIds.distinct()
                        val primarySubject = distinctSubjects.firstOrNull()
                        val subjectsCsv = distinctSubjects.joinToString(",")

                        val parseResult = LegacyStudyLogParser.parse(
                            rawStudyLogsJson = studyLogsJson,
                            materialId = materialId,
                            fallbackCreatedAt = matCreatedAt
                        )
                        quarantinedParseCount += parseResult.quarantined.size

                        var materialConflicts = 0
                        val expectedRecordIds = mutableListOf<String>()

                        for (parsed in parseResult.valid) {
                            val entry = parsed.entry
                            expectedRecordIds.add(entry.id)
                            val createdAt = entry.createdAt.let { if (it > 0L) it else matCreatedAt }
                            val logDate = entry.date.trim().ifEmpty {
                                if (createdAt > 0L) com.example.data.model.subject.formatLearningKstDate(createdAt) else ""
                            }
                            val memo = entry.memo.trim().takeIf { it.isNotEmpty() }
                            val content = entry.studyContent.trim().ifBlank { memo.orEmpty() }.takeIf { it.isNotBlank() }
                            val durationSec = entry.studyDurationMinutes.coerceAtLeast(0) * 60L
                            val amount = entry.amountStudied.coerceAtLeast(0)

                            var existingFound = false
                            var rowHasConflict = false
                            database.query(
                                """
                                SELECT `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`, `durationSeconds`, `amountStudied`, `content`, `logDate`, `memo`
                                FROM `learning_records`
                                WHERE `id` = ?
                                LIMIT 1
                                """.trimIndent(),
                                arrayOf<Any>(entry.id)
                            ).use { existingCursor ->
                                if (existingCursor.moveToFirst()) {
                                    existingFound = true
                                    val exTitle = existingCursor.getString(0)?.trim().orEmpty()
                                    val exDuration = existingCursor.getLong(3)
                                    val exAmount = existingCursor.getInt(4)
                                    val exContent = existingCursor.getString(5)?.trim().orEmpty()
                                    val exDate = existingCursor.getString(6)?.trim().orEmpty()
                                    val exMemo = existingCursor.getString(7)?.trim().orEmpty()

                                    val incomingContent = content.orEmpty()
                                    val incomingMemo = memo.orEmpty()
                                    if (
                                        (exDate.isNotEmpty() && logDate.isNotEmpty() && exDate != logDate) ||
                                        (exMemo.isNotEmpty() && incomingMemo.isNotEmpty() && exMemo != incomingMemo) ||
                                        (exContent.isNotEmpty() && incomingContent.isNotEmpty() && exContent != incomingContent) ||
                                        (exDuration > 0L && durationSec > 0L && exDuration != durationSec) ||
                                        (exAmount > 0 && amount > 0 && exAmount != amount) ||
                                        (exTitle.isNotEmpty() && materialTitle.trim().isNotEmpty() && exTitle != materialTitle.trim())
                                    ) {
                                        rowHasConflict = true
                                    }
                                }
                            }

                            if (!existingFound) {
                                database.execSQL(
                                    """
                                    INSERT OR IGNORE INTO `learning_records` (
                                        `id`, `materialId`, `materialTitleSnapshot`, `subjectId`, `linkedSubjectIdsCsv`,
                                        `chapterId`, `startedAt`, `completedAt`, `durationSeconds`, `amountStudied`,
                                        `content`, `createdAt`, `logDate`, `memo`, `sourceType`, `planId`
                                    ) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, ?, ?, ?, 'MATERIAL_LOG', NULL)
                                    """.trimIndent(),
                                    arrayOf<Any?>(
                                        entry.id,
                                        materialId,
                                        materialTitle,
                                        primarySubject,
                                        subjectsCsv,
                                        createdAt,
                                        durationSec,
                                        amount,
                                        content,
                                        createdAt,
                                        logDate,
                                        memo
                                    )
                                )
                                migratedLogs++
                            } else {
                                if (rowHasConflict) {
                                    materialConflicts++
                                    conflictCount++
                                }
                                // 동일 ID 기존 행이 있을 때는 비어 있는 필드만 보완(기존 비공백 값 덮어쓰기 금지)
                                database.execSQL(
                                    """
                                    UPDATE `learning_records`
                                    SET `logDate` = CASE WHEN TRIM(`logDate`) = '' AND ? != '' THEN ? ELSE `logDate` END,
                                        `memo` = CASE WHEN (`memo` IS NULL OR TRIM(`memo`) = '') AND ? IS NOT NULL AND TRIM(?) != '' THEN ? ELSE `memo` END,
                                        `content` = CASE WHEN (`content` IS NULL OR TRIM(`content`) = '') AND ? IS NOT NULL AND TRIM(?) != '' THEN ? ELSE `content` END,
                                        `materialTitleSnapshot` = CASE WHEN TRIM(`materialTitleSnapshot`) = '' AND TRIM(?) != '' THEN ? ELSE `materialTitleSnapshot` END,
                                        `subjectId` = CASE WHEN (`subjectId` IS NULL OR TRIM(`subjectId`) = '') AND ? IS NOT NULL AND TRIM(?) != '' THEN ? ELSE `subjectId` END,
                                        `linkedSubjectIdsCsv` = CASE WHEN TRIM(`linkedSubjectIdsCsv`) = '' AND TRIM(?) != '' THEN ? ELSE `linkedSubjectIdsCsv` END
                                    WHERE `id` = ?
                                    """.trimIndent(),
                                    arrayOf<Any?>(
                                        logDate, logDate,
                                        memo, memo ?: "", memo,
                                        content, content ?: "", content,
                                        materialTitle, materialTitle,
                                        primarySubject, primarySubject ?: "", primarySubject,
                                        subjectsCsv, subjectsCsv,
                                        entry.id
                                    )
                                )
                            }

                            for (sid in distinctSubjects) {
                                database.execSQL(
                                    "INSERT OR IGNORE INTO `record_subjects` (`recordId`, `subjectId`) VALUES (?, ?)",
                                    arrayOf<Any>(entry.id, sid)
                                )
                            }
                        }

                        // 자료별 검증 통과 시에만 studyLogsJson 비우기(파싱 오류/충돌/검증 실패 시 원본 보존)
                        var verifiedPresent = 0
                        for (recId in expectedRecordIds) {
                            database.query(
                                "SELECT 1 FROM `learning_records` WHERE `id` = ? LIMIT 1",
                                arrayOf<Any>(recId)
                            ).use { verifyCursor ->
                                if (verifyCursor.moveToFirst()) {
                                    verifiedPresent++
                                }
                            }
                        }

                        val canClearMaterial =
                            subjectParseResult.isSuccess &&
                                parseResult.quarantined.isEmpty() &&
                                materialConflicts == 0 &&
                                verifiedPresent == expectedRecordIds.size

                        if (canClearMaterial) {
                            database.execSQL(
                                "UPDATE `learning_materials` SET `studyLogsJson` = '[]' WHERE `id` = ?",
                                arrayOf<Any>(materialId)
                            )
                            clearedMaterials++
                        } else {
                            preservedMaterials++
                        }
                    }
                }

                if (processedMaterials > 0) {
                    val totalQuarantined = quarantinedParseCount + conflictCount
                    val status = if (totalQuarantined == 0 && preservedMaterials == 0) {
                        MigrationStateStatus.COMPLETED
                    } else {
                        MigrationStateStatus.COMPLETED_WITH_ISSUES
                    }
                    val details = JSONObject().apply {
                        put("processedMaterials", processedMaterials)
                        put("clearedMaterials", clearedMaterials)
                        put("preservedMaterials", preservedMaterials)
                        put("migratedLogs", migratedLogs)
                        put("parseErrors", quarantinedParseCount)
                        put("conflicts", conflictCount)
                    }.toString()
                    database.execSQL(
                        """
                        INSERT OR REPLACE INTO `migration_state` (`key`, `status`, `migratedCount`, `quarantinedCount`, `detailsJson`, `updatedAt`)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any>(
                            "v17_18_study_logs",
                            status,
                            migratedLogs,
                            totalQuarantined,
                            details,
                            System.currentTimeMillis()
                        )
                    )
                }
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
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25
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
