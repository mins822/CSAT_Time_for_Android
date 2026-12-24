package com.example.data.backup.domains

import android.content.Context
import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.BackupWarning
import com.example.data.backup.DomainReader
import com.example.data.backup.DomainResult
import com.example.data.backup.DomainSummary
import com.example.data.backup.DomainWriter
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.LocalizedText
import com.example.data.backup.RestoreContext
import com.example.data.backup.RestoreMode
import com.example.data.backup.Selection
import com.example.data.local.LegacyProgressImporter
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

private suspend fun markLearningMigrationDone(ctx: RestoreContext) {
    val now = System.currentTimeMillis()
    runCatching {
        ctx.context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("progress_json_v2_migrated_to_room", true)
            .apply()
    }
    runCatching {
        ctx.subjectDao.upsertMigrationState(
            MigrationStateEntity(
                key = LegacyProgressImporter.MIGRATION_KEY_PROGRESS_V2,
                status = MigrationStateStatus.COMPLETED,
                detailsJson = """{"source":"backup_restore"}""",
                updatedAt = now
            )
        )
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
        markLearningMigrationDone(ctx)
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
        markLearningMigrationDone(ctx)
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
        val rawItems = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLAN_ITEMS)) { DomainRowParsers.parseStudyPlanItem(it) }
        val warnings = mutableListOf<BackupWarning>()
        var skipped = 0

        val preservedLocalItems = if (mode == RestoreMode.MERGE && plans.isNotEmpty()) {
            val incomingPlanIds = plans.mapTo(hashSetOf()) { it.id }
            ctx.subjectDao.getAllStudyPlanItemsOnce().filter { it.planId in incomingPlanIds }
        } else {
            emptyList()
        }

        if (mode == RestoreMode.REPLACE) {
            ctx.subjectDao.deleteAllStudyPlanItems()
            ctx.subjectDao.deleteAllStudyPlans()
        }

        val validPlanIds = mutableSetOf<String>()
        if (plans.isNotEmpty()) {
            ctx.subjectDao.upsertStudyPlans(plans)
            plans.forEach { validPlanIds.add(it.id) }
        }
        if (mode == RestoreMode.MERGE) {
            ctx.subjectDao.getAllStudyPlansOnce().forEach { validPlanIds.add(it.id) }
        }

        // FK(StudyPlanItemEntity -> StudyPlanEntity) 위반 방지를 위해 부모 계획이 없는 고아 항목은 격리 및 건너뜀
        val validItems = mutableListOf<StudyPlanItemEntity>()
        val orphanQuarantines = mutableListOf<MigrationQuarantineEntity>()
        rawItems.forEach { item ->
            if (item.planId in validPlanIds) {
                validItems.add(item)
            } else {
                skipped++
                warnings.add(
                    BackupWarning(
                        code = BackupWarning.CODE_INVALID_ROW_SKIPPED,
                        domain = id,
                        itemName = item.id,
                        message = "상위 학습 계획(${item.planId})이 없는 세부 항목을 격리 보관 후 건너뜀"
                    )
                )
                orphanQuarantines.add(
                    MigrationQuarantineEntity(
                        id = "backup_orphan_plan_item_${item.id}",
                        migrationKey = "backup_restore",
                        sourceType = "BACKUP_STUDY_PLAN_ITEM",
                        sourceId = item.id,
                        sourcePayload = JsonDataCodec.gson.toJson(item),
                        errorCode = "ORPHAN_REFERENCE",
                        errorMessage = "StudyPlanItem '${item.id}' references missing planId '${item.planId}'",
                        createdAt = now
                    )
                )
            }
        }
        if (orphanQuarantines.isNotEmpty()) {
            ctx.subjectDao.upsertQuarantines(orphanQuarantines)
        }

        // 구버전(단일 연결 study_plans) 백업에서 세부 항목이 없을 경우 기본 항목 자동 생성
        val coveredPlanIds = validItems.mapTo(hashSetOf()) { it.planId }
        plans.forEach { plan ->
            val hasSingleLink = plan.subjectId != null || plan.materialId != null || plan.chapterId != null
            if (hasSingleLink && plan.id !in coveredPlanIds) {
                validItems.add(
                    StudyPlanItemEntity(
                        id = "item_${plan.id}",
                        planId = plan.id,
                        sortOrder = 0,
                        subjectId = plan.subjectId,
                        materialId = plan.materialId,
                        chapterId = plan.chapterId,
                        targetAmount = plan.plannedAmount.coerceAtLeast(0),
                        targetUnit = "COUNT",
                        plannedDurationMinutes = plan.plannedDurationMinutes.coerceAtLeast(0),
                        memo = plan.memo
                    )
                )
            }
        }

        // MERGE 시 부모 REPLACE로 인해 CASCADE 삭제될 수 있는 기존 로컬 세부 항목 복구
        if (preservedLocalItems.isNotEmpty()) {
            val incomingItemIds = validItems.mapTo(hashSetOf()) { it.id }
            val missingPreserved = preservedLocalItems.filter { it.id !in incomingItemIds && it.planId in validPlanIds }
            if (missingPreserved.isNotEmpty()) {
                ctx.subjectDao.insertStudyPlanItemsIgnore(missingPreserved)
            }
        }

        if (validItems.isNotEmpty()) {
            ctx.subjectDao.upsertStudyPlanItems(validItems)
        }

        return DomainResult(
            domainId = id,
            restoredCount = plans.size + validItems.size,
            skippedCount = skipped,
            warnings = warnings
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        markLearningMigrationDone(ctx)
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
        markLearningMigrationDone(ctx)
        reloadProgressRepository(ctx.context)
    }

    companion object {
        const val ID = "study_records"
        const val TABLE_RECORDS = "learning_records"
        const val TABLE_RECORD_SUBJECTS = "record_subjects"
    }
}

/**
 * 연간 플래너 도메인 (`planner_year`):
 * `planner_items`, `annual_study_plans`, `annual_study_milestones`.
 * - v2부터 `{ planner_items: [...], annual_study_plans: [...], annual_study_milestones: [...] }` 객체로 저장하며,
 *   v1 구버전 단일 배열 `[...]` 백업 파일도 무손실 복원합니다.
 */
class PlannerYearDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("연간 플래너", "Yearly planner")
    override val schemaVersion: Int = 2
    override val entityClasses: List<KClass<*>> = listOf(
        PlannerItem::class,
        AnnualStudyPlanEntity::class,
        AnnualStudyMilestoneEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val items = ctx.plannerDao.getAllItemsOnce()
        val plans = ctx.annualStudyPlanDao.getAllPlansOnce()
        val milestones = ctx.annualStudyPlanDao.getAllMilestonesOnce()
        return DomainSummary(
            domainId = id,
            itemCount = items.size + plans.size,
            estimatedBytes = (items.size * 180L) + (plans.size * 340L) + (milestones.size * 200L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val items = ctx.plannerDao.getAllItemsOnce()
        val plans = ctx.annualStudyPlanDao.getAllPlansOnce()
        val milestones = ctx.annualStudyPlanDao.getAllMilestonesOnce()
        val data = JsonObject().apply {
            add(TABLE_PLANNER_ITEMS, encodeArray(items))
            add(TABLE_ANNUAL_PLANS, encodeArray(plans))
            add(TABLE_ANNUAL_MILESTONES, encodeArray(milestones))
        }
        out.writeJsonEnvelope(id, schemaVersion, items.size + plans.size + milestones.size, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val raw = reader.rawData ?: return DomainSummary(domainId = id, itemCount = 0)
        val now = System.currentTimeMillis()
        val count = when {
            raw.isJsonArray -> DomainRowParsers.parseTypedList(raw) {
                DomainRowParsers.parsePlannerItem(it)
            }.size
            raw.isJsonObject -> {
                val obj = raw.asJsonObject
                val items = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLANNER_ITEMS)) {
                    DomainRowParsers.parsePlannerItem(it)
                }
                val plans = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_ANNUAL_PLANS)) {
                    DomainRowParsers.parseAnnualStudyPlan(it, now)
                }
                items.size + plans.size
            }
            else -> 0
        }
        return DomainSummary(domainId = id, itemCount = count)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val raw = reader.rawData ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val items: List<PlannerItem>
        val plans: List<AnnualStudyPlanEntity>
        val milestones: List<AnnualStudyMilestoneEntity>
        when {
            raw.isJsonArray -> {
                items = DomainRowParsers.parseTypedList(raw) { DomainRowParsers.parsePlannerItem(it) }
                plans = emptyList()
                milestones = emptyList()
            }
            raw.isJsonObject -> {
                val obj = raw.asJsonObject
                items = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_PLANNER_ITEMS)) {
                    DomainRowParsers.parsePlannerItem(it)
                }
                plans = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_ANNUAL_PLANS)) {
                    DomainRowParsers.parseAnnualStudyPlan(it, now)
                }
                milestones = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_ANNUAL_MILESTONES)) {
                    DomainRowParsers.parseAnnualStudyMilestone(it, now)
                }
            }
            else -> return DomainResult(domainId = id)
        }

        val preservedLocalMilestones = if (mode == RestoreMode.MERGE && plans.isNotEmpty()) {
            val incomingPlanIds = plans.mapTo(hashSetOf()) { it.id }
            ctx.annualStudyPlanDao.getAllMilestonesOnce().filter { it.planId in incomingPlanIds }
        } else {
            emptyList()
        }

        if (mode == RestoreMode.REPLACE) {
            ctx.annualStudyPlanDao.deleteAllMilestones()
            ctx.annualStudyPlanDao.deleteAllPlans()
            ctx.plannerDao.deleteAll()
            if (items.isNotEmpty()) ctx.plannerDao.upsertAll(items)
        } else {
            items.forEach { ctx.plannerDao.upsertForDate(it.copy(id = 0L)) }
        }

        val validPlanIds = mutableSetOf<String>()
        if (plans.isNotEmpty()) {
            ctx.annualStudyPlanDao.upsertPlans(plans)
            plans.forEach { validPlanIds.add(it.id) }
        }
        if (mode == RestoreMode.MERGE) {
            ctx.annualStudyPlanDao.getAllPlansOnce().forEach { validPlanIds.add(it.id) }
        }
        val validMilestones = milestones.filter { it.planId in validPlanIds }
        if (preservedLocalMilestones.isNotEmpty()) {
            val incomingMilestoneIds = validMilestones.mapTo(hashSetOf()) { it.id }
            val toKeep = preservedLocalMilestones.filter { it.id !in incomingMilestoneIds && it.planId in validPlanIds }
            if (toKeep.isNotEmpty()) {
                ctx.annualStudyPlanDao.upsertMilestones(toKeep)
            }
        }
        if (validMilestones.isNotEmpty()) {
            ctx.annualStudyPlanDao.upsertMilestones(validMilestones)
        }

        return DomainResult(
            domainId = id,
            restoredCount = items.size + plans.size + validMilestones.size
        )
    }

    companion object {
        const val ID = "planner_year"
        const val TABLE_PLANNER_ITEMS = "planner_items"
        const val TABLE_ANNUAL_PLANS = "annual_study_plans"
        const val TABLE_ANNUAL_MILESTONES = "annual_study_milestones"
    }
}

/**
 * 주간 루틴 도메인 (`planner_week`):
 * `weekly_routine_items`, `weekly_routine_completions`.
 * - v2부터 `{ weekly_routine_items: [...], weekly_routine_completions: [...] }` 객체로 저장하며,
 *   v1 구버전 단일 배열 `[...]` 백업 파일도 무손실 복원합니다.
 */
class PlannerWeekDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.STUDY
    override val title: LocalizedText = LocalizedText("주간 루틴", "Weekly routine")
    override val schemaVersion: Int = 2
    override val entityClasses: List<KClass<*>> = listOf(
        WeeklyRoutineItem::class,
        WeeklyRoutineCompletionEntity::class
    )

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val routines = ctx.weeklyRoutineDao.getAllRoutinesOnce()
        val completions = ctx.weeklyRoutineDao.getAllCompletionsOnce()
        return DomainSummary(
            domainId = id,
            itemCount = routines.size,
            estimatedBytes = (routines.size * 200L) + (completions.size * 80L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val routines = ctx.weeklyRoutineDao.getAllRoutinesOnce()
        val completions = ctx.weeklyRoutineDao.getAllCompletionsOnce()
        val data = JsonObject().apply {
            add(TABLE_ROUTINES, encodeArray(routines))
            add(TABLE_COMPLETIONS, encodeArray(completions))
        }
        out.writeJsonEnvelope(id, schemaVersion, routines.size + completions.size, data)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val raw = reader.rawData ?: return DomainSummary(domainId = id, itemCount = 0)
        val routines = when {
            raw.isJsonArray -> DomainRowParsers.parseTypedList(raw) { DomainRowParsers.parseWeeklyRoutine(it) }
            raw.isJsonObject -> DomainRowParsers.parseTypedList(raw.asJsonObject.tableArray(TABLE_ROUTINES)) {
                DomainRowParsers.parseWeeklyRoutine(it)
            }
            else -> emptyList()
        }
        return DomainSummary(domainId = id, itemCount = routines.size)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val raw = reader.rawData ?: return DomainResult(domainId = id)
        val now = System.currentTimeMillis()
        val routines: List<WeeklyRoutineItem>
        val completions: List<WeeklyRoutineCompletionEntity>
        when {
            raw.isJsonArray -> {
                routines = DomainRowParsers.parseTypedList(raw) { DomainRowParsers.parseWeeklyRoutine(it) }
                completions = emptyList()
            }
            raw.isJsonObject -> {
                val obj = raw.asJsonObject
                routines = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_ROUTINES)) {
                    DomainRowParsers.parseWeeklyRoutine(it)
                }
                completions = DomainRowParsers.parseTypedList(obj.tableArray(TABLE_COMPLETIONS)) {
                    DomainRowParsers.parseWeeklyRoutineCompletion(it, now)
                }
            }
            else -> return DomainResult(domainId = id)
        }

        if (mode == RestoreMode.REPLACE) {
            ctx.weeklyRoutineDao.deleteAllCompletions()
            ctx.weeklyRoutineDao.deleteAll()
            if (routines.isNotEmpty()) ctx.weeklyRoutineDao.upsertAll(routines)
            if (completions.isNotEmpty()) ctx.weeklyRoutineDao.upsertAllCompletions(completions)
        } else {
            // 병합 복원 시 새 auto-generated id로 삽입하고, 완료 상태의 routineId를 매핑해 보존합니다.
            val idMap = mutableMapOf<Long, Long>()
            routines.forEach { r ->
                val newId = ctx.weeklyRoutineDao.upsert(r.copy(id = 0L))
                if (r.id > 0L) idMap[r.id] = newId
            }
            val remappedCompletions = completions.mapNotNull { c ->
                val mappedId = idMap[c.routineId] ?: return@mapNotNull null
                c.copy(routineId = mappedId)
            }
            if (remappedCompletions.isNotEmpty()) {
                ctx.weeklyRoutineDao.upsertAllCompletions(remappedCompletions)
            }
        }

        return DomainResult(
            domainId = id,
            restoredCount = routines.size + completions.size
        )
    }

    companion object {
        const val ID = "planner_week"
        const val TABLE_ROUTINES = "weekly_routine_items"
        const val TABLE_COMPLETIONS = "weekly_routine_completions"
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
