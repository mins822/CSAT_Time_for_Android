package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.SubjectManagementDao
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.StudyLogEntry
import com.example.data.model.subject.ChapterStudyStatus
import com.example.data.model.subject.CurriculumVersionId
import com.example.data.model.subject.ExtendedCurriculumCatalog
import com.example.data.model.subject.ImportableProgressSubjectCandidate
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MaterialRelationType
import com.example.data.model.subject.MigrationQuarantineEntity
import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.MigrationStateStatus
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.StudyPlanItemProgress
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectDeleteImpact
import com.example.data.model.subject.SubjectDeleteResult
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.buildMaterialRelationsFor
import com.example.data.model.subject.formatLearningKstDate
import com.example.data.model.subject.studyLogToLearningRecordEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * 과목 관리(Subject Management) ↔ 진도 관리(Progress Management) 통합 연동 저장소.
 *
 * - 과목 관리: UserSubject / SubjectChapter / SubjectGoal / SubjectChapterProgress 원본 소유
 * - 진도 관리: LearningMaterialItem 원본 소유 (Room learning_materials + ProgressManagementRepository)
 * - 학습 계획: StudyPlanEntity 원본 소유 (과목·자료·단원 ID 연동)
 * - 공통 연동: LearningMaterialRelation / LearningRecord / LearningRecordSubjectEntity (ID 기반 연결)
 */
class SubjectManagementRepository(
    private val dao: SubjectManagementDao,
    private val progressRepository: ProgressManagementRepository,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val defaultSeedMutex = Mutex()

    val allSubjects: Flow<List<UserSubjectEntity>> = dao.observeAllSubjects()
    val activeSubjects: Flow<List<UserSubjectEntity>> = dao.observeActiveSubjects()
    val allChapters: Flow<List<SubjectChapterEntity>> = dao.observeAllChapters()
    val allGoals: Flow<List<SubjectGoalEntity>> = dao.observeAllGoals()
    val allRelations: Flow<List<LearningMaterialRelationEntity>> = dao.observeAllRelations()
    val allChapterProgress: Flow<List<SubjectChapterProgressEntity>> = dao.observeAllChapterProgress()
    val allLearningRecords: Flow<List<LearningRecordEntity>> = dao.observeAllLearningRecords()
    val allRecordSubjects: Flow<List<LearningRecordSubjectEntity>> = dao.observeAllRecordSubjects()
    val allStudyPlans: Flow<List<StudyPlanEntity>> = dao.observeAllStudyPlans()
    val allStudyPlanItems: Flow<List<StudyPlanItemEntity>> = dao.observeAllStudyPlanItems()
    val studyPlanItemProgressMap: Flow<Map<String, StudyPlanItemProgress>> =
        dao.observeStudyPlanItemProgress().map { list -> list.associateBy { it.planItemId } }
    val unresolvedQuarantines: Flow<List<MigrationQuarantineEntity>> = dao.observeUnresolvedQuarantines()
    val unresolvedQuarantineCount: Flow<Int> = dao.observeUnresolvedQuarantineCount()
    val materials: StateFlow<List<LearningMaterialItem>> = progressRepository.materials

    private val progressListener = object : ProgressMaterialChangeListener {
        override fun onMaterialUpserted(material: LearningMaterialItem) {
            scope.launch {
                syncMaterialRelations(material)
            }
        }

        override fun onMaterialDeleted(materialId: String) {
            scope.launch {
                onProgressMaterialDeleted(materialId)
            }
        }

        override fun onStudyLogRecorded(material: LearningMaterialItem, log: StudyLogEntry) {
            scope.launch {
                recordStudyLogForMaterial(material, log)
            }
        }
    }

    init {
        // Room 모드에서는 ProgressManagementRepository가 동일 DB 트랜잭션 내에서 관계·학습기록을 직접 반영하므로
        // 파일 기반 단위 테스트 호환 모드에서만 리스너를 등록합니다.
        if (!progressRepository.isRoomBacked) {
            progressRepository.addChangeListener(progressListener)
        }
    }

    fun observeChaptersBySubject(subjectId: String): Flow<List<SubjectChapterEntity>> =
        dao.observeChaptersBySubject(subjectId)

    fun observeGoalsBySubject(subjectId: String): Flow<List<SubjectGoalEntity>> =
        dao.observeGoalsBySubject(subjectId)

    fun observeRelationsBySubject(subjectId: String): Flow<List<LearningMaterialRelationEntity>> =
        dao.observeRelationsBySubject(subjectId)

    fun observeRelationsByMaterial(materialId: String): Flow<List<LearningMaterialRelationEntity>> =
        dao.observeRelationsByMaterial(materialId)

    fun observeChapterProgressBySubject(subjectId: String): Flow<List<SubjectChapterProgressEntity>> =
        dao.observeChapterProgressBySubject(subjectId)

    fun observeStudyPlanItemsByPlan(planId: String): Flow<List<StudyPlanItemEntity>> =
        dao.observeStudyPlanItemsByPlan(planId)

    // =========================================================================
    // 1. 과목 구성 관리 (2015 개정 수능 전 과목 기본 등록 / 표준 교육과정 / 사용자 정의 / 진도 관리 연동)
    // =========================================================================

    /**
     * 2015 개정 교육과정 수능 기본 6개 영역 28개 과목을 최초 1회 자동 등록합니다.
     * - 순서: 국어(4) → 수학(5) → 영어(1) → 한국사(1) → 과학탐구(8) → 사회탐구(9)
     * - 이미 존재하는 과목(사용자 수정·비활성화 포함)이나 커스텀 과목은 덮어쓰지 않고 보존합니다.
     */
    suspend fun ensureDefault2015CsatSubjects(): Int = defaultSeedMutex.withLock {
        val existingSubjects = dao.getAllSubjectsOnce()
        val alreadySeeded = dao.getMigrationState(DEFAULT_2015_CSAT_SEED_KEY) != null
        if (alreadySeeded && existingSubjects.isNotEmpty()) return@withLock 0

        val existingIds = existingSubjects
            .flatMap { listOfNotNull(it.id, it.curriculumSubjectId) }
            .toHashSet()
        val templatesByArea = ExtendedCurriculumCatalog.subjects2015.groupBy { it.area }
        val orderedTemplates = DEFAULT_2015_CSAT_AREA_ORDER.flatMap { area ->
            templatesByArea[area].orEmpty()
        }

        val now = System.currentTimeMillis()
        var nextOrder = dao.getMaxSubjectSortOrder() + 1
        var addedCount = 0

        for (template in orderedTemplates) {
            if (template.subjectId in existingIds) continue
            val subject = UserSubjectEntity(
                id = template.subjectId,
                curriculumSubjectId = template.subjectId,
                areaId = template.area.name,
                name = template.titleKo,
                displayName = null,
                curriculumId = CurriculumVersionId.KR_2015.id,
                sortOrder = nextOrder++,
                isActive = true,
                createdAt = now,
                updatedAt = now
            )
            val chapters = template.chapters.mapIndexed { idx, ch ->
                SubjectChapterEntity(
                    id = ch.id,
                    subjectId = subject.id,
                    curriculumChapterId = ch.id,
                    parentId = ch.parentId,
                    name = ch.nameKo,
                    level = ch.level,
                    sortOrder = idx,
                    isActive = true
                )
            }
            dao.insertSubjectWithChapters(subject, chapters)
            syncRelationsForSubjectFromProgress(subject.id)
            existingIds.add(template.subjectId)
            addedCount++
        }

        dao.upsertMigrationState(
            MigrationStateEntity(
                key = DEFAULT_2015_CSAT_SEED_KEY,
                status = MigrationStateStatus.COMPLETED,
                migratedCount = addedCount,
                updatedAt = now
            )
        )
        addedCount
    }

    suspend fun addSubjectFromCurriculum(
        version: CurriculumVersionId,
        curriculumSubjectId: String
    ): UserSubjectEntity? {
        val template = ExtendedCurriculumCatalog.subjectsForVersion(version)
            .firstOrNull { it.subjectId == curriculumSubjectId }
            ?: return null

        val existing = dao.getSubjectById(template.subjectId)
        val now = System.currentTimeMillis()
        if (existing != null) {
            if (!existing.isActive) {
                dao.setSubjectActive(existing.id, true, now)
                return existing.copy(isActive = true, updatedAt = now)
            }
            return existing
        }

        val nextOrder = dao.getMaxSubjectSortOrder() + 1
        val subject = UserSubjectEntity(
            id = template.subjectId,
            curriculumSubjectId = template.subjectId,
            areaId = template.area.name,
            name = template.titleKo,
            displayName = null,
            curriculumId = version.id,
            sortOrder = nextOrder,
            isActive = true,
            createdAt = now,
            updatedAt = now
        )
        val chapters = template.chapters.mapIndexed { idx, ch ->
            SubjectChapterEntity(
                id = ch.id,
                subjectId = subject.id,
                curriculumChapterId = ch.id,
                parentId = ch.parentId,
                name = ch.nameKo,
                level = ch.level,
                sortOrder = idx,
                isActive = true
            )
        }
        dao.insertSubjectWithChapters(subject, chapters)
        syncRelationsForSubjectFromProgress(subject.id)
        return subject
    }

    suspend fun addCustomSubject(
        area: ExamAreaId,
        name: String,
        displayName: String? = null,
        initialChapterNames: List<String> = emptyList()
    ): UserSubjectEntity {
        val now = System.currentTimeMillis()
        val subjectId = "custom_subj_${UUID.randomUUID().toString().take(8)}"
        val nextOrder = dao.getMaxSubjectSortOrder() + 1
        val cleanedName = name.trim()
        val cleanedAlias = displayName?.trim()?.takeIf { it.isNotEmpty() }

        val subject = UserSubjectEntity(
            id = subjectId,
            curriculumSubjectId = null,
            areaId = area.name,
            name = cleanedName,
            displayName = cleanedAlias,
            curriculumId = null,
            sortOrder = nextOrder,
            isActive = true,
            createdAt = now,
            updatedAt = now
        )

        val chapters = initialChapterNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, chName ->
                SubjectChapterEntity(
                    id = "custom_ch_${UUID.randomUUID().toString().take(8)}",
                    subjectId = subjectId,
                    curriculumChapterId = null,
                    parentId = null,
                    name = chName,
                    level = 1,
                    sortOrder = idx,
                    isActive = true
                )
            }

        dao.insertSubjectWithChapters(subject, chapters)
        return subject
    }

    /**
     * 진도 관리에 이미 등록된 학습 자료들에서 과목 관리에 아직 추가되지 않은 과목들을 탐색하여 가져옵니다.
     */
    suspend fun importSubjectsFromProgress(subjectIds: Collection<String>): List<UserSubjectEntity> {
        val materialsSnapshot = progressRepository.materials.value
        val imported = mutableListOf<UserSubjectEntity>()

        for (subjectId in subjectIds.distinct()) {
            val existing = dao.getSubjectById(subjectId)
            if (existing != null) {
                if (!existing.isActive) {
                    val now = System.currentTimeMillis()
                    dao.setSubjectActive(existing.id, true, now)
                    imported.add(existing.copy(isActive = true, updatedAt = now))
                }
                continue
            }

            val template = ExtendedCurriculumCatalog.findSubject(subjectId)
            val created = if (template != null) {
                addSubjectFromCurriculum(template.curriculumVersion, template.subjectId)
            } else {
                val sampleMaterial = materialsSnapshot.firstOrNull { subjectId in it.selectedSubjectIds }
                val inferredArea = sampleMaterial?.selectedAreas?.firstOrNull() ?: ExamAreaId.MATH
                val now = System.currentTimeMillis()
                val nextOrder = dao.getMaxSubjectSortOrder() + 1
                val fallbackSubject = UserSubjectEntity(
                    id = subjectId,
                    curriculumSubjectId = null,
                    areaId = inferredArea.name,
                    name = subjectId,
                    displayName = null,
                    curriculumId = null,
                    sortOrder = nextOrder,
                    isActive = true,
                    createdAt = now,
                    updatedAt = now
                )
                dao.insertSubjectWithChapters(fallbackSubject, emptyList())
                fallbackSubject
            }

            if (created != null) {
                imported.add(created)
            }
        }

        imported.forEach { subj ->
            syncRelationsForSubjectFromProgress(subj.id)
        }
        return imported
    }

    suspend fun updateSubject(
        subjectId: String,
        newName: String,
        newDisplayName: String?,
        newAreaId: String? = null
    ): UserSubjectEntity? {
        val current = dao.getSubjectById(subjectId) ?: return null
        val updated = current.copy(
            name = newName.trim().ifEmpty { current.name },
            displayName = newDisplayName?.trim()?.takeIf { it.isNotEmpty() },
            areaId = newAreaId ?: current.areaId,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateSubject(updated)
        return updated
    }

    suspend fun setSubjectActive(subjectId: String, isActive: Boolean) {
        dao.setSubjectActive(subjectId, isActive, System.currentTimeMillis())
    }

    suspend fun moveSubjectOrder(subjectId: String, moveUp: Boolean) {
        val subjects = dao.getAllSubjectsOnce().toMutableList()
        val index = subjects.indexOfFirst { it.id == subjectId }
        if (index < 0) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in subjects.indices) return
        val item = subjects.removeAt(index)
        subjects.add(targetIndex, item)
        dao.reorderSubjectsAtomic(subjects.map { it.id }, System.currentTimeMillis())
    }

    suspend fun reorderSubjects(orderedIds: List<String>) {
        dao.reorderSubjectsAtomic(orderedIds, System.currentTimeMillis())
    }

    suspend fun getDeleteImpact(subjectId: String): SubjectDeleteImpact {
        val relations = dao.getRelationsBySubjectOnce(subjectId)
        val materialIds = relations.mapTo(hashSetOf()) { it.materialId }
        val materialsById = progressRepository.materials.value.associateBy { it.id }
        val linkedMaterials = materialIds.mapNotNull { materialsById[it] }
        val records = dao.getAllLearningRecordsOnce().filter { subjectId in it.allSubjectIds }

        return SubjectDeleteImpact(
            subjectId = subjectId,
            linkedCourseCount = linkedMaterials.count { it.materialType == MaterialType.COURSE },
            linkedBookCount = linkedMaterials.count { it.materialType == MaterialType.BOOK },
            linkedSelfStudyCount = linkedMaterials.count { it.materialType == MaterialType.SELF_STUDY },
            linkedRecordCount = records.size
        )
    }

    /**
     * 연결된 학습 자료나 학습 기록이 있으면 영구 삭제하지 않고 비활성화로 전환하여 데이터와 연결을 보존합니다.
     */
    suspend fun deleteSubjectSafely(
        subjectId: String,
        preferDeactivateWhenLinked: Boolean = true
    ): SubjectDeleteResult {
        val impact = getDeleteImpact(subjectId)
        return if (impact.hasDependencies && preferDeactivateWhenLinked) {
            dao.setSubjectActive(subjectId, false, System.currentTimeMillis())
            SubjectDeleteResult.DEACTIVATED_WITH_DEPENDENCIES
        } else {
            dao.deleteUnlinkedSubjectCascade(subjectId)
            SubjectDeleteResult.DELETED_PERMANENTLY
        }
    }

    // =========================================================================
    // 2. 단원 계층 및 단원별 학습 상태 관리
    // =========================================================================

    suspend fun addChapter(
        subjectId: String,
        parentId: String?,
        name: String
    ): SubjectChapterEntity {
        val existing = dao.getChaptersBySubjectOnce(subjectId)
        val parent = parentId?.let { pid -> existing.firstOrNull { it.id == pid } }
        val level = (parent?.level ?: 0) + 1
        val siblingCount = existing.count { it.parentId == parent?.id }
        val chapter = SubjectChapterEntity(
            id = "custom_ch_${UUID.randomUUID().toString().take(8)}",
            subjectId = subjectId,
            curriculumChapterId = null,
            parentId = parent?.id,
            name = name.trim(),
            level = level,
            sortOrder = siblingCount,
            isActive = true
        )
        dao.upsertChapter(chapter)
        return chapter
    }

    suspend fun renameChapter(chapterId: String, newName: String) {
        val existing = dao.getChapterById(chapterId) ?: return
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return
        dao.upsertChapter(existing.copy(name = cleaned))
    }

    suspend fun setChapterActive(chapterId: String, isActive: Boolean) {
        dao.setChapterActive(chapterId, isActive)
    }

    suspend fun moveChapterOrder(subjectId: String, chapterId: String, moveUp: Boolean) {
        val all = dao.getChaptersBySubjectOnce(subjectId)
        val target = all.firstOrNull { it.id == chapterId } ?: return
        val siblings = all
            .filter { it.parentId == target.parentId }
            .sortedBy { it.sortOrder }
            .toMutableList()
        val idx = siblings.indexOfFirst { it.id == chapterId }
        if (idx < 0) return
        val newIdx = if (moveUp) idx - 1 else idx + 1
        if (newIdx !in siblings.indices) return
        val moved = siblings.removeAt(idx)
        siblings.add(newIdx, moved)
        siblings.forEachIndexed { order, ch ->
            dao.updateChapterSortOrder(ch.id, order)
        }
    }

    suspend fun deleteChapterSafely(chapterId: String) {
        val target = dao.getChapterById(chapterId) ?: return
        val allRelationsForSubject = dao.getRelationsBySubjectOnce(target.subjectId)
        val isReferenced = allRelationsForSubject.any { it.chapterId == chapterId }
        if (isReferenced) {
            dao.setChapterActive(chapterId, false)
        } else {
            val newLevel = (target.level - 1).coerceAtLeast(1)
            dao.reparentChildren(oldParentId = chapterId, newParentId = target.parentId, newLevel = newLevel)
            dao.deleteProgressForChapter(chapterId)
            dao.deleteChapterById(chapterId)
        }
    }

    suspend fun setChapterStudyStatus(
        subjectId: String,
        chapterId: String,
        status: ChapterStudyStatus,
        memo: String? = null
    ) {
        val entry = SubjectChapterProgressEntity(
            id = SubjectChapterProgressEntity.buildId(subjectId, chapterId),
            subjectId = subjectId,
            chapterId = chapterId,
            status = status.name,
            memo = memo?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertChapterProgress(entry)
    }

    // =========================================================================
    // 3. 과목별 학습 목표 관리
    // =========================================================================

    suspend fun addGoal(
        subjectId: String,
        targetDescription: String,
        targetDate: Long? = null
    ): SubjectGoalEntity {
        val now = System.currentTimeMillis()
        val goal = SubjectGoalEntity(
            id = "goal_${UUID.randomUUID().toString().take(8)}",
            subjectId = subjectId,
            targetDate = targetDate,
            targetDescription = targetDescription.trim(),
            isCompleted = false,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertGoal(goal)
        return goal
    }

    suspend fun toggleGoalCompleted(goalId: String, isCompleted: Boolean) {
        dao.setGoalCompleted(goalId, isCompleted, System.currentTimeMillis())
    }

    suspend fun deleteGoal(goalId: String) {
        dao.deleteGoalById(goalId)
    }

    // =========================================================================
    // 4. 양방향 연결 및 학습 기록 통합 동기화
    // =========================================================================

    suspend fun syncMaterialRelations(material: LearningMaterialItem) {
        val now = System.currentTimeMillis()
        val newRelations = buildMaterialRelationsFor(material, now)
        dao.replaceMaterialRelations(material.id, newRelations)
    }

    private suspend fun syncRelationsForSubjectFromProgress(subjectId: String) {
        val now = System.currentTimeMillis()
        val matchingMaterials = progressRepository.materials.value.filter {
            subjectId in it.selectedSubjectIds
        }
        matchingMaterials.forEach { material ->
            dao.replaceMaterialRelations(material.id, buildMaterialRelationsFor(material, now))
        }
    }

    /**
     * 양방향 연결 해제: 자료 원본과 학습 기록은 보존하고 과목 연결 관계만 제거합니다.
     */
    suspend fun unlinkMaterialFromSubject(materialId: String, subjectId: String) {
        dao.deleteRelationsForMaterialAndSubject(materialId, subjectId)
        progressRepository.detachSubjectFromMaterial(materialId, subjectId)
        progressRepository.awaitPendingWrites()
    }

    /**
     * 학습 자료 삭제 시 연결 정보만 정리하고 기존 학습 기록(LearningRecord)은 자료명 스냅샷과 함께 보존합니다.
     */
    suspend fun onProgressMaterialDeleted(materialId: String) {
        dao.deleteRelationsForMaterial(materialId)
    }

    private fun formatKstDate(timestampMs: Long): String = formatLearningKstDate(timestampMs)

    suspend fun recordStudyLogForMaterial(
        material: LearningMaterialItem,
        log: StudyLogEntry,
        chapterId: String? = null
    ) {
        dao.upsertLearningRecordWithSubjects(
            studyLogToLearningRecordEntity(material = material, log = log, chapterId = chapterId)
        )
    }

    suspend fun addDirectSubjectStudyRecord(
        subjectId: String,
        chapterId: String? = null,
        durationMinutes: Int,
        content: String,
        memo: String? = null,
        logDate: String? = null,
        amountStudied: Int = 0,
        planId: String? = null,
        planItemId: String? = null
    ): LearningRecordEntity {
        val now = System.currentTimeMillis()
        val resolvedDate = logDate?.trim()?.takeIf { it.isNotEmpty() } ?: formatKstDate(now)
        val resolvedMemo = memo?.trim()?.takeIf { it.isNotEmpty() }
        val record = LearningRecordEntity(
            id = "rec_${UUID.randomUUID().toString().take(8)}",
            materialId = null,
            materialTitleSnapshot = "",
            subjectId = subjectId,
            linkedSubjectIdsCsv = subjectId,
            chapterId = chapterId,
            startedAt = now - durationMinutes.coerceAtLeast(0) * 60_000L,
            completedAt = now,
            durationSeconds = durationMinutes.coerceAtLeast(0) * 60L,
            amountStudied = amountStudied.coerceAtLeast(0),
            content = content.trim().takeIf { it.isNotEmpty() },
            createdAt = now,
            logDate = resolvedDate,
            memo = resolvedMemo,
            sourceType = if (planId != null || planItemId != null) {
                LearningRecordSourceType.STUDY_PLAN.name
            } else {
                LearningRecordSourceType.DIRECT.name
            },
            planId = planId,
            planItemId = planItemId
        )
        dao.upsertLearningRecordWithSubjects(record)
        return record
    }

    suspend fun updateLearningRecordDetails(
        record: LearningRecordEntity,
        durationSeconds: Long,
        content: String,
        memo: String?
    ) {
        val updated = record.copy(
            durationSeconds = durationSeconds.coerceAtLeast(0L),
            content = content.trim().takeIf { it.isNotEmpty() },
            memo = memo?.trim()?.takeIf { it.isNotEmpty() }
        )
        dao.upsertLearningRecordWithSubjects(updated)
    }

    suspend fun deleteLearningRecord(recordId: String) {
        if (recordId.isBlank()) return
        dao.deleteLearningRecordAtomic(recordId)
    }

    // =========================================================================
    // 5. 학습 계획(StudyPlan · StudyPlanItem) 관리
    // =========================================================================

    suspend fun addStudyPlan(
        title: String,
        subjectId: String? = null,
        materialId: String? = null,
        chapterId: String? = null,
        targetDate: Long? = null,
        plannedDurationMinutes: Int = 30,
        plannedAmount: Int = 0,
        memo: String? = null
    ): StudyPlanEntity {
        val now = System.currentTimeMillis()
        val planId = "plan_${UUID.randomUUID().toString().take(8)}"
        val cleanSubj = subjectId?.takeIf { it.isNotBlank() }
        val cleanMat = materialId?.takeIf { it.isNotBlank() }
        val cleanChap = chapterId?.takeIf { it.isNotBlank() }
        val plan = StudyPlanEntity(
            id = planId,
            title = title.trim(),
            subjectId = cleanSubj,
            materialId = cleanMat,
            chapterId = cleanChap,
            targetDate = targetDate,
            plannedDurationMinutes = plannedDurationMinutes.coerceAtLeast(0),
            plannedAmount = plannedAmount.coerceAtLeast(0),
            isCompleted = false,
            memo = memo?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = now,
            updatedAt = now
        )
        dao.upsertStudyPlan(plan)
        if (cleanSubj != null || cleanMat != null || cleanChap != null ||
            plannedDurationMinutes > 0 || plannedAmount > 0
        ) {
            val defaultItem = StudyPlanItemEntity(
                id = "item_$planId",
                planId = planId,
                subjectId = cleanSubj,
                materialId = cleanMat,
                chapterId = cleanChap,
                plannedDurationMinutes = plannedDurationMinutes.coerceAtLeast(0),
                targetAmount = plannedAmount.coerceAtLeast(0),
                sortOrder = 0
            )
            dao.upsertStudyPlanItem(defaultItem)
        }
        return plan
    }

    suspend fun updateStudyPlan(plan: StudyPlanEntity): StudyPlanEntity {
        val updated = plan.copy(
            title = plan.title.trim(),
            memo = plan.memo?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertStudyPlan(updated)
        return updated
    }

    suspend fun addStudyPlanItem(
        planId: String,
        subjectId: String? = null,
        materialId: String? = null,
        chapterId: String? = null,
        plannedDurationMinutes: Int = 30,
        plannedAmount: Int = 0
    ): StudyPlanItemEntity {
        val existingCount = dao.getStudyPlanItemsByPlanOnce(planId).size
        val item = StudyPlanItemEntity(
            id = "item_${UUID.randomUUID().toString().take(8)}",
            planId = planId,
            subjectId = subjectId?.takeIf { it.isNotBlank() },
            materialId = materialId?.takeIf { it.isNotBlank() },
            chapterId = chapterId?.takeIf { it.isNotBlank() },
            plannedDurationMinutes = plannedDurationMinutes.coerceAtLeast(0),
            targetAmount = plannedAmount.coerceAtLeast(0),
            sortOrder = existingCount
        )
        dao.upsertStudyPlanItem(item)
        return item
    }

    suspend fun updateStudyPlanItem(item: StudyPlanItemEntity) {
        dao.upsertStudyPlanItem(
            item.copy(
                plannedDurationMinutes = item.plannedDurationMinutes.coerceAtLeast(0),
                targetAmount = item.targetAmount.coerceAtLeast(0)
            )
        )
    }

    suspend fun deleteStudyPlanItem(itemId: String) {
        dao.deleteStudyPlanItemTransactional(itemId)
    }

    suspend fun toggleStudyPlanCompleted(planId: String, isCompleted: Boolean) {
        dao.setStudyPlanCompleted(planId, isCompleted, System.currentTimeMillis())
    }

    suspend fun deleteStudyPlan(planId: String) {
        dao.deleteStudyPlanTransactional(planId)
    }

    /**
     * 기존 진도 관리 학습 자료의 과목·단원 연결 정보와 학습 로그를 Room 관계/기록 테이블로 멱등 보정합니다.
     */
    suspend fun migrateLegacyProgressMaterials() {
        val now = System.currentTimeMillis()
        val allMaterials = progressRepository.materials.value
        val existingRecordsById = dao.getAllLearningRecordsOnce().associateBy { it.id }
        val existingRecordSubjectKeys = dao.getAllRecordSubjectsOnce()
            .mapTo(hashSetOf()) { it.recordId to it.subjectId }
        val recordsToUpsert = mutableListOf<LearningRecordEntity>()

        for (material in allMaterials) {
            val desiredRelations = buildMaterialRelationsFor(material, material.createdAt.takeIf { it > 0L } ?: now)
            dao.replaceMaterialRelations(material.id, desiredRelations)

            for (log in material.studyLogs) {
                val existing = existingRecordsById[log.id]
                val resolvedDate = log.date.trim().ifEmpty {
                    if (log.createdAt > 0L) formatKstDate(log.createdAt) else formatKstDate(now)
                }
                val resolvedMemo = log.memo.trim().takeIf { it.isNotEmpty() }
                if (existing == null) {
                    recordsToUpsert.add(studyLogToLearningRecordEntity(material = material, log = log))
                } else {
                    val needsBackfill = (existing.logDate.isBlank() && resolvedDate.isNotBlank()) ||
                        (existing.memo.isNullOrBlank() && resolvedMemo != null)
                    if (needsBackfill) {
                        recordsToUpsert.add(
                            existing.copy(
                                logDate = existing.logDate.ifBlank { resolvedDate },
                                memo = existing.memo ?: resolvedMemo
                            )
                        )
                    }
                }
            }
        }

        val missingLinks = mutableListOf<LearningRecordSubjectEntity>()
        existingRecordsById.values.forEach { rec ->
            if (rec.logDate.isBlank() && rec.createdAt > 0L && recordsToUpsert.none { it.id == rec.id }) {
                recordsToUpsert.add(rec.copy(logDate = formatKstDate(rec.createdAt)))
            }
            rec.allSubjectIds.forEach { sid ->
                if ((rec.id to sid) !in existingRecordSubjectKeys) {
                    missingLinks.add(LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid))
                }
            }
        }

        if (recordsToUpsert.isNotEmpty()) {
            dao.upsertLearningRecordsWithSubjects(recordsToUpsert)
        }
        if (missingLinks.isNotEmpty()) {
            dao.upsertRecordSubjects(missingLinks)
        }
    }

    companion object {
        fun getInstance(context: Context): SubjectManagementRepository =
            com.example.data.local.AppContainer.get(context).subjectRepository

        /**
         * 진도 관리에 추가되어 있지만 과목 관리에 아직 등록되지 않은 과목 후보를 추출합니다.
         */
        fun findImportableSubjectsFromProgress(
            existingSubjects: List<UserSubjectEntity>,
            materials: List<LearningMaterialItem>
        ): List<ImportableProgressSubjectCandidate> {
            val registeredIds = existingSubjects
                .filter { it.isActive }
                .flatMap { listOfNotNull(it.id, it.curriculumSubjectId) }
                .toHashSet()

            val materialsBySubjectId = linkedMapOf<String, MutableList<LearningMaterialItem>>()
            for (material in materials) {
                for (subjectId in material.selectedSubjectIds) {
                    if (subjectId.isNotBlank() && subjectId !in registeredIds) {
                        materialsBySubjectId.getOrPut(subjectId) { mutableListOf() }.add(material)
                    }
                }
            }

            return materialsBySubjectId.map { (subjectId, linkedList) ->
                val template = ExtendedCurriculumCatalog.findSubject(subjectId)
                val fallbackArea = linkedList.firstOrNull()?.selectedAreas?.firstOrNull() ?: ExamAreaId.MATH
                ImportableProgressSubjectCandidate(
                    subjectId = subjectId,
                    area = template?.area ?: fallbackArea,
                    titleKo = template?.titleKo ?: subjectId,
                    titleEn = template?.titleEn ?: subjectId,
                    curriculumVersion = template?.curriculumVersion ?: CurriculumVersionId.KR_2015,
                    linkedMaterialCount = linkedList.size,
                    sampleMaterialTitles = linkedList.map { it.title }.distinct().take(3)
                )
            }.sortedByDescending { it.linkedMaterialCount }
        }

        private const val DEFAULT_2015_CSAT_SEED_KEY = "default_2015_csat_subjects_v1"

        private val DEFAULT_2015_CSAT_AREA_ORDER: List<ExamAreaId> = listOf(
            ExamAreaId.KOREAN,
            ExamAreaId.MATH,
            ExamAreaId.ENGLISH,
            ExamAreaId.KOREAN_HISTORY,
            ExamAreaId.SCIENCE_INQUIRY,
            ExamAreaId.SOCIAL_INQUIRY
        )
    }
}
