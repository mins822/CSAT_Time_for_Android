package com.example.data.backup.domains

import android.content.Context
import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.DomainReader
import com.example.data.backup.DomainResult
import com.example.data.backup.DomainSummary
import com.example.data.backup.DomainWriter
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.LocalizedText
import com.example.data.backup.RestoreContext
import com.example.data.backup.RestoreMode
import com.example.data.backup.Selection
import com.example.data.model.planner.DailyPlanEntity
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationQuarantineEntity
import com.example.data.model.subject.StudyAppEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.ProgressManagementRepository
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.reflect.KClass

private fun <T> encodeArray(items: List<T>): JsonArray = JsonArray().apply {
    items.forEach { add(JsonDataCodec.gson.toJsonTree(it)) }
}

private fun JsonObject.tableArray(tableName: String): JsonArray? =
    get(tableName)?.takeIf { it.isJsonArray }?.asJsonArray

private fun markLearningMigrationDone(context: Context) {
    runCatching {
        context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("progress_json_v2_migrated_to_room", true)
            .apply()
    }
}

private suspend fun reloadProgressRepository(context: Context) {
    runCatching {
        ProgressManagementRepository.getInstance(context).reloadFromStorageAsync()
    }
}

/**
 * 과목 체계 도메인 (`subjects`):
 * `user_subjects`, `subject_chapters`, `subject_goals`, `subject_chapter_progress`.
 */
class SubjectsDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("과목 · 단원 · 목표", "Subjects & chapters")
    override val schemaVersion: Int = 1
    override val entityClasses: List<KClass<*>> = listOf(
        UserSubjectEntity::class,
        SubjectChapterEntity::class,
        SubjectGoalEntity::class,
        SubjectChapterProgressEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val subjects = ctx.subjectDao.getAllSubjectsOnce()
        val chapters = ctx.subjectDao.getAllChaptersOnce()
        val goals = ctx.subjectDao.getAllGoalsOnce()
        val progress = ctx.subjectDao.getAllChapterProgressOnce()
        val total = subjects.size + chapters.size + goals.size + progress.size
        return DomainSummary(
            domainId = id,
            itemCount = subjects.size.takeIf { it > 0 } ?: total,
            estimatedBytes = total * 220L
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val subjects = ctx.subjectDao.getAllSubjectsOnce()
        val chapters = ctx.subjectDao.getAllChaptersOnce()
        val goals = ctx.subjectDao.getAllGoalsOnce()
        val progress = ctx.subjectDao.getAllChapterProgressOnce()
        val data = JsonObject().apply {
            add(TABLE_SUBJECTS, encodeArray(subjects))
            add(TABLE_CHAPTERS, encodeArray(chapters))
            add(TABLE_GOALS, encodeArray(goals))
            add(TABLE_PROGRESS, encodeArray(progress))
        }
        val totalCount = subjects.size + chapters.size + goals.size + progress.size
        out.writeJsonEnvelope(id, schemaVersion, totalCount, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainSummary(domainId = id, itemCount = 0)
        val now = System.currentTimeMillis()
        val subjects = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_SUBJECTS)) { DomainRowParsers.parseUserSubject(it, now) }
        val chapters = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_CHAPTERS)) { DomainRowParsers.parseSubjectChapter(it) }
        val goals = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_GOALS)) { DomainRowParsers.parseSubjectGoal(it, now) }
        val progress = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PROGRESS)) { DomainRowParsers.parseChapterProgress(it, now) }
        val total = subjects.size + chapters.size + goals.size + progress.size
        return DomainSummary(
            domainId = id,
            itemCount = subjects.size.takeIf { it > 0 } ?: total
        )
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val subjects = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_SUBJECTS)) { DomainRowParsers.parseUserSubject(it, now) }
        val chapters = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_CHAPTERS)) { DomainRowParsers.parseSubjectChapter(it) }
        val goals = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_GOALS)) { DomainRowParsers.parseSubjectGoal(it, now) }
        val progress = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PROGRESS)) { DomainRowParsers.parseChapterProgress(it, now) }

        if (mode == RestoreMode.REPLACE) {
            ctx.subjectDao.deleteAllChapterProgress()
            ctx.subjectDao.deleteAllGoals()
            ctx.subjectDao.deleteAllChapters()
            ctx.subjectDao.deleteAllSubjects()
        }
        if (subjects.isNotEmpty()) ctx.subjectDao.upsertSubjects(subjects)
        if (chapters.isNotEmpty()) ctx.subjectDao.upsertChapters(chapters)
        if (goals.isNotEmpty()) ctx.subjectDao.upsertGoals(goals)
        if (progress.isNotEmpty()) ctx.subjectDao.upsertChapterProgressList(progress)

        return DomainResult(
            domainId = id,
            restoredCount = subjects.size + chapters.size + goals.size + progress.size
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        markLearningMigrationDone(ctx.context)
        reloadProgressRepository(ctx.context)
    }

    companion object {
        const val ID = "subjects"
        const val TABLE_SUBJECTS = "user_subjects"
        const val TABLE_CHAPTERS = "subject_chapters"
        const val TABLE_GOALS = "subject_goals"
        const val TABLE_PROGRESS = "subject_chapter_progress"
    }
}

/**
 * 학습 자료·교재·강좌 도메인 (`materials`):
 * `learning_materials`, `learning_material_relations`.
 */
class MaterialsDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("강좌 · 교재 · 학습 자료", "Courses & materials")
    override val schemaVersion: Int = 1
    override val dependsOn: List<String> = listOf(SubjectsDomain.ID)
    override val entityClasses: List<KClass<*>> = listOf(
        LearningMaterialEntity::class,
        LearningMaterialRelationEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val materials = ctx.subjectDao.getAllLearningMaterialsOnce()
        val relations = ctx.subjectDao.getAllRelationsOnce()
        return DomainSummary(
            domainId = id,
            itemCount = materials.size,
            estimatedBytes = (materials.size * 600L) + (relations.size * 160L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val materials = ctx.subjectDao.getAllLearningMaterialsOnce()
        val relations = ctx.subjectDao.getAllRelationsOnce()
        val data = JsonObject().apply {
            add(TABLE_MATERIALS, encodeArray(materials))
            add(TABLE_RELATIONS, encodeArray(relations))
        }
        out.writeJsonEnvelope(id, schemaVersion, materials.size + relations.size, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainSummary(domainId = id, itemCount = 0)
        val now = System.currentTimeMillis()
        val materials = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_MATERIALS)) { DomainRowParsers.parseLearningMaterial(it, now) }
        return DomainSummary(domainId = id, itemCount = materials.size)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val materials = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_MATERIALS)) { DomainRowParsers.parseLearningMaterial(it, now) }
        val relations = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_RELATIONS)) { DomainRowParsers.parseMaterialRelation(it, now) }

        if (mode == RestoreMode.REPLACE) {
            ctx.subjectDao.deleteAllRelations()
            ctx.subjectDao.deleteAllLearningMaterials()
        }
        if (materials.isNotEmpty()) ctx.subjectDao.upsertLearningMaterials(materials)
        if (relations.isNotEmpty()) ctx.subjectDao.upsertRelations(relations)

        return DomainResult(
            domainId = id,
            restoredCount = materials.size + relations.size
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        markLearningMigrationDone(ctx.context)
        reloadProgressRepository(ctx.context)
    }

    companion object {
        const val ID = "materials"
        const val TABLE_MATERIALS = "learning_materials"
        const val TABLE_RELATIONS = "learning_material_relations"
    }
}

/**
 * 학습 계획 도메인 (`study_plans`):
 * `study_plans`, `study_plan_items`.
 */
class StudyPlansDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("학습 계획", "Study plans")
    override val schemaVersion: Int = 1
    override val dependsOn: List<String> = listOf(SubjectsDomain.ID, MaterialsDomain.ID)
    override val entityClasses: List<KClass<*>> = listOf(
        StudyPlanEntity::class,
        StudyPlanItemEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val plans = ctx.subjectDao.getAllStudyPlansOnce()
        val items = ctx.subjectDao.getAllStudyPlanItemsOnce()
        return DomainSummary(
            domainId = id,
            itemCount = plans.size,
            estimatedBytes = (plans.size * 300L) + (items.size * 200L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val plans = ctx.subjectDao.getAllStudyPlansOnce()
        val items = ctx.subjectDao.getAllStudyPlanItemsOnce()
        val data = JsonObject().apply {
            add(TABLE_PLANS, encodeArray(plans))
            add(TABLE_PLAN_ITEMS, encodeArray(items))
        }
        out.writeJsonEnvelope(id, schemaVersion, plans.size + items.size, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainSummary(domainId = id, itemCount = 0)
        val now = System.currentTimeMillis()
        val plans = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLANS)) { DomainRowParsers.parseStudyPlan(it, now) }
        return DomainSummary(domainId = id, itemCount = plans.size)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val plans = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLANS)) { DomainRowParsers.parseStudyPlan(it, now) }
        val items = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLAN_ITEMS)) { DomainRowParsers.parseStudyPlanItem(it) }

        if (mode == RestoreMode.REPLACE) {
            ctx.subjectDao.deleteAllStudyPlanItems()
            ctx.subjectDao.deleteAllStudyPlans()
        }
        if (plans.isNotEmpty()) ctx.subjectDao.upsertStudyPlans(plans)
        if (items.isNotEmpty()) ctx.subjectDao.upsertStudyPlanItems(items)

        return DomainResult(
            domainId = id,
            restoredCount = plans.size + items.size
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        markLearningMigrationDone(ctx.context)
        reloadProgressRepository(ctx.context)
    }

    companion object {
        const val ID = "study_plans"
        const val TABLE_PLANS = "study_plans"
        const val TABLE_PLAN_ITEMS = "study_plan_items"
    }
}

/**
 * 학습 기록 도메인 (`study_records`):
 * `learning_records`, `record_subjects`.
 */
class StudyRecordsDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("학습 기록", "Study records")
    override val schemaVersion: Int = 1
    override val dependsOn: List<String> = listOf(SubjectsDomain.ID, MaterialsDomain.ID, StudyPlansDomain.ID)
    override val entityClasses: List<KClass<*>> = listOf(
        LearningRecordEntity::class,
        LearningRecordSubjectEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val records = ctx.subjectDao.getAllLearningRecordsOnce()
        val links = ctx.subjectDao.getAllRecordSubjectsOnce()
        return DomainSummary(
            domainId = id,
            itemCount = records.size,
            estimatedBytes = (records.size * 380L) + (links.size * 80L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val records = ctx.subjectDao.getAllLearningRecordsOnce()
        val links = ctx.subjectDao.getAllRecordSubjectsOnce()
        val data = JsonObject().apply {
            add(TABLE_RECORDS, encodeArray(records))
            add(TABLE_RECORD_SUBJECTS, encodeArray(links))
        }
        out.writeJsonEnvelope(id, schemaVersion, records.size + links.size, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainSummary(domainId = id, itemCount = 0)
        val now = System.currentTimeMillis()
        val records = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_RECORDS)) { DomainRowParsers.parseLearningRecord(it, now) }
        return DomainSummary(domainId = id, itemCount = records.size)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val obj = reader.rawData?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val records = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_RECORDS)) { DomainRowParsers.parseLearningRecord(it, now) }
        val explicitLinks = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_RECORD_SUBJECTS)) { DomainRowParsers.parseRecordSubject(it) }

        if (mode == RestoreMode.REPLACE) {
            ctx.subjectDao.deleteAllRecordSubjects()
            ctx.subjectDao.deleteAllLearningRecords()
        }
        if (records.isNotEmpty()) {
            ctx.subjectDao.upsertLearningRecords(records)
        }
        val resolvedLinks = if (explicitLinks.isNotEmpty()) {
            explicitLinks
        } else {
            records.flatMap { rec ->
                rec.allSubjectIds.map { sid ->
                    LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
                }
            }
        }
        if (resolvedLinks.isNotEmpty()) {
            ctx.subjectDao.upsertRecordSubjects(resolvedLinks)
        }

        return DomainResult(
            domainId = id,
            restoredCount = records.size
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        markLearningMigrationDone(ctx.context)
        reloadProgressRepository(ctx.context)
    }

    companion object {
        const val ID = "study_records"
        const val TABLE_RECORDS = "learning_records"
        const val TABLE_RECORD_SUBJECTS = "record_subjects"
    }
}

/**
 * 연간 플래너 도메인 (`planner_year`).
 */
class PlannerYearDomain : RoomTableDomain<PlannerItem>(
    id = ID,
    category = BackupCategory.STUDY,
    title = LocalizedText("연간 플래너", "Yearly planner"),
    entityClass = PlannerItem::class
) {
    override suspend fun readAll(ctx: BackupContext): List<PlannerItem> =
        ctx.plannerDao.getAllItemsOnce()

    override fun parseRow(obj: JsonObject, now: Long): PlannerItem? =
        DomainRowParsers.parsePlannerItem(obj)

    override suspend fun clearAll(ctx: RestoreContext) {
        ctx.plannerDao.deleteAll()
    }

    override suspend fun writeRows(ctx: RestoreContext, rows: List<PlannerItem>, mode: RestoreMode) {
        if (mode == RestoreMode.REPLACE) {
            ctx.plannerDao.upsertAll(rows)
        } else {
            rows.forEach { ctx.plannerDao.upsertForDate(it.copy(id = 0L)) }
        }
    }

    companion object {
        const val ID = "planner_year"
    }
}

/**
 * 주간 루틴 도메인 (`planner_week`).
 */
class PlannerWeekDomain : RoomTableDomain<WeeklyRoutineItem>(
    id = ID,
    category = BackupCategory.STUDY,
    title = LocalizedText("주간 루틴", "Weekly routine"),
    entityClass = WeeklyRoutineItem::class
) {
    override suspend fun readAll(ctx: BackupContext): List<WeeklyRoutineItem> =
        ctx.weeklyRoutineDao.getAllRoutinesOnce()

    override fun parseRow(obj: JsonObject, now: Long): WeeklyRoutineItem? =
        DomainRowParsers.parseWeeklyRoutine(obj)

    override suspend fun clearAll(ctx: RestoreContext) {
        ctx.weeklyRoutineDao.deleteAll()
    }

    override suspend fun writeRows(ctx: RestoreContext, rows: List<WeeklyRoutineItem>, mode: RestoreMode) {
        if (mode == RestoreMode.REPLACE) {
            ctx.weeklyRoutineDao.upsertAll(rows)
        } else {
            ctx.weeklyRoutineDao.upsertAll(rows.map { it.copy(id = 0L) })
        }
    }

    companion object {
        const val ID = "planner_week"
    }
}

/**
 * 일일 플래너 도메인 (`planner_day`):
 * `daily_plans` (`tasksJson`, `timeBlocksJson`, `lmids`, `lsid` 등 원본 JSON 보존).
 */
class PlannerDayDomain : RoomTableDomain<DailyPlanEntity>(
    id = ID,
    category = BackupCategory.STUDY,
    title = LocalizedText("일일 플래너", "Daily planner"),
    entityClass = DailyPlanEntity::class
) {
    override suspend fun readAll(ctx: BackupContext): List<DailyPlanEntity> =
        ctx.dailyPlanDao.getAllOnce()

    override fun parseRow(obj: JsonObject, now: Long): DailyPlanEntity? =
        DomainRowParsers.parseDailyPlan(obj, now)

    override suspend fun clearAll(ctx: RestoreContext) {
        ctx.dailyPlanDao.deleteAll()
    }

    override suspend fun writeRows(ctx: RestoreContext, rows: List<DailyPlanEntity>, mode: RestoreMode) {
        if (mode == RestoreMode.REPLACE) {
            ctx.dailyPlanDao.insertAll(rows)
        } else {
            rows.forEach { ctx.dailyPlanDao.upsertForDate(it.copy(id = 0L)) }
        }
    }

    companion object {
        const val ID = "planner_day"
    }
}

/**
 * 학습 기록 연동 앱 도메인 (`study_apps`).
 */
class StudyAppsDomain : RoomTableDomain<StudyAppEntity>(
    id = ID,
    category = BackupCategory.STUDY,
    title = LocalizedText("학습 연동 앱", "Linked study apps"),
    entityClass = StudyAppEntity::class
) {
    override suspend fun readAll(ctx: BackupContext): List<StudyAppEntity> =
        ctx.subjectDao.getAllStudyAppsOnce()

    override fun parseRow(obj: JsonObject, now: Long): StudyAppEntity? =
        DomainRowParsers.parseStudyApp(obj, now)

    override suspend fun clearAll(ctx: RestoreContext) {
        ctx.subjectDao.deleteAllStudyApps()
    }

    override suspend fun writeRows(ctx: RestoreContext, rows: List<StudyAppEntity>, mode: RestoreMode) {
        ctx.subjectDao.upsertStudyApps(rows)
    }

    companion object {
        const val ID = "study_apps"
    }
}

/**
 * 마이그레이션 격리 원본 도메인 (`migration_quarantine`).
 * 명세서 4절: 사용자 UI 목록에서는 숨기되 전체 백업·복원에는 포함.
 */
class MigrationQuarantineDomain : RoomTableDomain<MigrationQuarantineEntity>(
    id = ID,
    category = BackupCategory.STUDY,
    title = LocalizedText("이관 격리 데이터", "Migration quarantine"),
    entityClass = MigrationQuarantineEntity::class,
    visibleInList = false
) {
    override suspend fun readAll(ctx: BackupContext): List<MigrationQuarantineEntity> =
        ctx.subjectDao.getAllQuarantinesOnce()

    override fun parseRow(obj: JsonObject, now: Long): MigrationQuarantineEntity? =
        DomainRowParsers.parseQuarantine(obj, now)

    override suspend fun clearAll(ctx: RestoreContext) {
        ctx.subjectDao.deleteAllQuarantines()
    }

    override suspend fun writeRows(ctx: RestoreContext, rows: List<MigrationQuarantineEntity>, mode: RestoreMode) {
        ctx.subjectDao.upsertQuarantines(rows)
    }

    companion object {
        const val ID = "migration_quarantine"
    }
}
