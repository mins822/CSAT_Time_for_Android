package com.example.data.repository

import android.content.Context
import com.example.data.local.AppContainer
import com.example.data.local.LegacyProgressImporter
import com.example.data.local.SubjectManagementDao
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.QuickProgressTarget
import com.example.data.model.progress.SeriesSeasonSpec
import com.example.data.model.progress.StudyLogEntry
import com.example.data.model.subject.LearningMaterialEntityCodec
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.buildMaterialRelationsFor
import com.example.data.model.subject.formatLearningKstDate
import com.example.data.model.subject.studyLogToLearningRecordEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

interface ProgressMaterialChangeListener {
    fun onMaterialUpserted(material: LearningMaterialItem) {}
    fun onMaterialDeleted(materialId: String) {}
    fun onStudyLogRecorded(material: LearningMaterialItem, log: StudyLogEntry) {}
}

/**
 * 진도 관리(Progress Management) 강좌·교재 저장소
 *
 * - 앱 런타임(Room 모드): `learning_materials`와 `learning_records`를 단일 진실 공급원으로 결합 관찰합니다.
 *   생성자에서 `runBlocking`이나 동기 디스크 I/O를 수행하지 않으며 `AppContainer`가 비동기로 초기화합니다.
 *   모든 변경은 전체 테이블 삭제/재삽입 대신 변경 행 대상 `@Transaction`으로 관계·학습기록까지 원자적으로 반영합니다.
 * - 단위 테스트(`customStorageFile` 직접 전달): 기존 파일 기반 동기 동작을 유지하되 v1 파일은 `.v1.bak`으로 보존합니다.
 */
class ProgressManagementRepository(
    context: Context? = null,
    private val customStorageFile: File? = null,
    private val overrideDao: SubjectManagementDao? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistDispatcher = runCatching { ioDispatcher.limitedParallelism(1) }.getOrDefault(ioDispatcher)
    private val persistScope = CoroutineScope(SupervisorJob() + persistDispatcher)
    private val observerScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()

    private val appContext: Context? = context?.applicationContext
    private val roomDao: SubjectManagementDao? = overrideDao
        ?: if (customStorageFile == null && appContext != null) {
            com.example.data.local.AppDatabase.getDatabase(appContext).subjectManagementDao()
        } else {
            null
        }

    val isRoomBacked: Boolean
        get() = roomDao != null

    private val legacyJsonFile: File? = customStorageFile
        ?: appContext?.let { File(it.filesDir, STORE_FILE_NAME) }

    private val _materials = MutableStateFlow<List<LearningMaterialItem>>(emptyList())
    val materials: StateFlow<List<LearningMaterialItem>> = _materials.asStateFlow()

    private val initialSyncDeferred = CompletableDeferred<Unit>()
    private val changeListeners = CopyOnWriteArrayList<ProgressMaterialChangeListener>()
    private val writeJobsLock = Any()
    private val activeWriteJobs = mutableSetOf<kotlinx.coroutines.Job>()

    private fun launchRoomWrite(block: suspend () -> Unit) {
        val job = persistScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val self = coroutineContext[kotlinx.coroutines.Job]
            try {
                block()
            } finally {
                if (self != null) {
                    synchronized(writeJobsLock) {
                        activeWriteJobs.remove(self)
                    }
                }
            }
        }
        synchronized(writeJobsLock) {
            activeWriteJobs.add(job)
        }
        job.start()
    }

    fun addChangeListener(listener: ProgressMaterialChangeListener) {
        if (!changeListeners.contains(listener)) {
            changeListeners.add(listener)
        }
    }

    fun removeChangeListener(listener: ProgressMaterialChangeListener) {
        changeListeners.remove(listener)
    }

    init {
        if (roomDao != null) {
            startRoomObservers(roomDao)
        } else {
            loadFromDiskSync()
            initialSyncDeferred.complete(Unit)
        }
    }

    private fun startRoomObservers(dao: SubjectManagementDao) {
        observerScope.launch {
            try {
                combine(
                    dao.observeAllLearningMaterials(),
                    dao.observeAllLearningRecords()
                ) { materialEntities, recordEntities ->
                    val recordsByMaterialId = LinkedHashMap<String, MutableList<LearningRecordEntity>>()
                    recordEntities.forEach { rec ->
                        rec.allMaterialIds.forEach { matId ->
                            recordsByMaterialId.getOrPut(matId) { mutableListOf() }.add(rec)
                        }
                    }
                    LegacyProgressImporter.sanitizeMaterialLinks(
                        materialEntities.map { entity ->
                            LearningMaterialEntityCodec.toDomain(
                                entity = entity,
                                linkedRecords = recordsByMaterialId[entity.id].orEmpty()
                            )
                        }
                    )
                }.collectLatest { domainList ->
                    synchronized(stateLock) {
                        if (_materials.value != domainList) {
                            _materials.value = domainList
                        }
                    }
                    if (!initialSyncDeferred.isCompleted) {
                        initialSyncDeferred.complete(Unit)
                    }
                }
            } catch (t: Throwable) {
                if (!initialSyncDeferred.isCompleted) {
                    initialSyncDeferred.completeExceptionally(t)
                }
            }
        }
    }

    suspend fun awaitInitialSync() {
        if (roomDao == null) return
        reloadFromStorageAsync()
        initialSyncDeferred.await()
    }

    suspend fun awaitPendingWrites() {
        if (roomDao == null) return
        while (true) {
            val snapshot = synchronized(writeJobsLock) { activeWriteJobs.toList() }
            if (snapshot.isEmpty()) break
            snapshot.forEach { it.join() }
        }
        withContext(persistDispatcher) {}
    }

    suspend fun reloadFromStorageAsync() {
        val dao = roomDao
        if (dao != null) {
            val loaded = withContext(persistDispatcher) {
                val materials = dao.getAllLearningMaterialsOnce()
                val recordsByMat = LinkedHashMap<String, MutableList<LearningRecordEntity>>()
                dao.getAllLearningRecordsOnce().forEach { rec ->
                    rec.allMaterialIds.forEach { matId ->
                        recordsByMat.getOrPut(matId) { mutableListOf() }.add(rec)
                    }
                }
                LegacyProgressImporter.sanitizeMaterialLinks(
                    materials.map { entity ->
                        LearningMaterialEntityCodec.toDomain(
                            entity = entity,
                            linkedRecords = recordsByMat[entity.id].orEmpty()
                        )
                    }
                )
            }
            synchronized(stateLock) {
                _materials.value = loaded
            }
            if (!initialSyncDeferred.isCompleted) {
                initialSyncDeferred.complete(Unit)
            }
        } else {
            loadFromDiskSync()
        }
    }

    fun reloadFromStorage() {
        if (roomDao != null) {
            launchRoomWrite { reloadFromStorageAsync() }
        } else {
            loadFromDiskSync()
        }
    }

    private fun loadFromDiskSync() {
        val dataFile = legacyJsonFile ?: return
        synchronized(stateLock) {
            if (!dataFile.exists() || dataFile.length() == 0L) {
                _materials.value = emptyList()
                persistInternalSync(emptyList())
                return
            }

            try {
                val rawText = dataFile.readText(Charsets.UTF_8)
                val root = JSONObject(rawText)
                val schemaVersion = root.optInt("schemaVersion", 1)
                if (schemaVersion < SCHEMA_VERSION || !root.has("materials")) {
                    // 기존 v1 데이터 백업(.v1.bak) 보존 후 v2 빈 상태로 전환
                    val bakFile = File(dataFile.parentFile, "${dataFile.name}.v1.bak")
                    runCatching {
                        if (!bakFile.exists()) bakFile.writeText(rawText, Charsets.UTF_8)
                    }
                    _materials.value = emptyList()
                    persistInternalSync(emptyList())
                    return
                }

                val arr = root.optJSONArray("materials") ?: JSONArray()
                val loaded = mutableListOf<LearningMaterialItem>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    LegacyProgressImporter.parseMaterialStrict(obj).getOrNull()?.let { loaded.add(it) }
                }
                _materials.value = LegacyProgressImporter.sanitizeMaterialLinks(loaded)
            } catch (_: Exception) {
                _materials.value = emptyList()
                persistInternalSync(emptyList())
            }
        }
    }

    private fun persistRoomUpserts(changedItems: List<LearningMaterialItem>, fullSnapshot: List<LearningMaterialItem>) {
        val dao = roomDao
        if (dao != null) {
            if (changedItems.isEmpty()) return
            val distinctChanged = changedItems.distinctBy { it.id }
            val entities = distinctChanged.map { item ->
                LearningMaterialEntityCodec.toEntity(item, includeStudyLogsJson = false)
            }
            val resetIds = distinctChanged.map { it.id }
            val newRelations = distinctChanged.flatMap { item ->
                buildMaterialRelationsFor(item, item.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
            }
            launchRoomWrite {
                try {
                    dao.upsertMaterialsWithRelationsAtomic(
                        materials = entities,
                        materialIdsToResetRelations = resetIds,
                        newRelations = newRelations
                    )
                } catch (_: Exception) {
                    runCatching { reloadFromStorageAsync() }
                }
            }
        } else {
            persistInternalSync(fullSnapshot)
        }
    }

    private fun persistRoomDelete(
        deletedId: String,
        updatedLinkedItems: List<LearningMaterialItem>,
        fullSnapshot: List<LearningMaterialItem>
    ) {
        val dao = roomDao
        if (dao != null) {
            val linkedEntities = updatedLinkedItems.map {
                LearningMaterialEntityCodec.toEntity(it, includeStudyLogsJson = false)
            }
            launchRoomWrite {
                try {
                    dao.deleteMaterialAtomic(
                        materialId = deletedId,
                        updatedLinkedMaterials = linkedEntities
                    )
                } catch (_: Exception) {
                    runCatching { reloadFromStorageAsync() }
                }
            }
        } else {
            persistInternalSync(fullSnapshot)
        }
    }

    private fun persistRoomStudyLog(
        updatedItem: LearningMaterialItem,
        record: LearningRecordEntity,
        fullSnapshot: List<LearningMaterialItem>
    ) {
        val dao = roomDao
        if (dao != null) {
            val materialEntity = LearningMaterialEntityCodec.toEntity(updatedItem, includeStudyLogsJson = false)
            launchRoomWrite {
                try {
                    dao.recordMaterialStudyLogAtomic(
                        updatedMaterial = materialEntity,
                        record = record
                    )
                } catch (_: Exception) {
                    runCatching { reloadFromStorageAsync() }
                }
            }
        } else {
            persistInternalSync(fullSnapshot)
        }
    }

    private fun persistInternalSync(items: List<LearningMaterialItem>) {
        val dataFile = legacyJsonFile ?: return
        synchronized(stateLock) {
            try {
                dataFile.parentFile?.let { parent ->
                    if (!parent.exists()) parent.mkdirs()
                }
                val root = JSONObject().apply {
                    put("schemaVersion", SCHEMA_VERSION)
                    val arr = JSONArray()
                    items.forEach { arr.put(materialToJson(it)) }
                    put("materials", arr)
                }
                dataFile.writeText(root.toString())
            } catch (_: Exception) {
                // ignore storage write errors cleanly
            }
        }
    }

    // =========================================================================
    // CRUD & 양방향 연계 동기화
    // =========================================================================

    fun registerMaterial(
        draft: LearningMaterialItem,
        linkToSourceId: String? = null
    ): LearningMaterialItem {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val currentList = _materials.value.toMutableList()
            val newId = draft.id.takeIf { it.isNotBlank() }
                ?: ("mat_" + UUID.randomUUID().toString().take(8))

            val sourceIdx = linkToSourceId?.let { srcId ->
                currentList.indexOfFirst { it.id == srcId }
            } ?: -1
            val sourceItem = if (sourceIdx >= 0) currentList[sourceIdx] else null

            val resolvedChapters = CurriculumCatalog.resolveChaptersToSave(
                selectedSubjectIds = draft.selectedSubjectIds,
                rawSelectedChapterIdsBySubject = draft.selectedChapterIdsBySubject
            )

            val normalizedSeries = sanitizeSeriesConfig(draft.seriesConfig)
            val hasSeriesConfigured = normalizedSeries?.enabled == true && normalizedSeries.activeSeasons.isNotEmpty()
            val hasSeriesUnits = normalizedSeries?.enabled == true && normalizedSeries.totalUnitsCount > 0
            val supportsProblems = draft.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) draft.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = when {
                !supportsProblems -> 0
                safeProblemTotal > 0 -> draft.problemCompletedCount.coerceIn(0, safeProblemTotal)
                else -> draft.problemCompletedCount.coerceAtLeast(0)
            }
            val safeTotal = if (draft.materialType == MaterialType.COURSE && hasSeriesConfigured) {
                0
            } else if (safeProblemTotal > 0 || hasSeriesConfigured) {
                draft.totalCount.coerceAtLeast(0)
            } else {
                draft.totalCount.coerceAtLeast(1)
            }
            val safeCompleted = draft.completedCount.coerceIn(0, safeTotal)

            val safeQuickTargets = sanitizeQuickTargets(
                raw = draft.quickActionTargets,
                materialType = draft.materialType,
                hasMain = safeTotal > 0,
                supportsProblems = supportsProblems,
                hasSeries = hasSeriesUnits
            )

            val effectiveTitleLinkSourceId = if (
                sourceItem != null && draft.titleLinkedSourceId == sourceItem.id
            ) {
                sourceItem.id
            } else {
                null
            }

            val resolvedTitle = when {
                draft.title.isNotBlank() -> draft.title.trim()
                effectiveTitleLinkSourceId != null && sourceItem != null -> {
                    LearningMaterialItem.buildSyncedTitle(sourceItem.title, draft.materialType)
                }
                else -> ""
            }

            val initialLinkedIds = buildList {
                addAll(draft.linkedMaterialIds)
                if (sourceItem != null) add(sourceItem.id)
            }.filter { it != newId }.distinct()

            val savedItem = draft.copy(
                id = newId,
                title = resolvedTitle,
                titleLinkedSourceId = effectiveTitleLinkSourceId,
                institution = draft.institution.trim(),
                instructor = draft.instructor.trim(),
                totalCount = safeTotal,
                completedCount = safeCompleted,
                problemTotalCount = safeProblemTotal,
                problemCompletedCount = safeProblemCompleted,
                quickActionTargets = safeQuickTargets,
                seriesConfig = normalizedSeries,
                customKind = draft.customKind.trim(),
                selectedChapterIdsBySubject = resolvedChapters,
                linkedMaterialIds = initialLinkedIds,
                createdAt = if (draft.createdAt > 0L) draft.createdAt else now,
                updatedAt = now
            )

            currentList.add(0, savedItem)

            var updatedSourceId: String? = null
            if (sourceItem != null) {
                val updatedSourceIdx = currentList.indexOfFirst { it.id == sourceItem.id }
                if (updatedSourceIdx >= 0) {
                    val existing = currentList[updatedSourceIdx]
                    currentList[updatedSourceIdx] = existing.copy(
                        linkedMaterialIds = (existing.linkedMaterialIds + savedItem.id)
                            .filter { it != existing.id }
                            .distinct(),
                        updatedAt = now
                    )
                    updatedSourceId = existing.id
                }
            }

            val sanitized = LegacyProgressImporter.sanitizeMaterialLinks(currentList)
            _materials.value = sanitized
            val persisted = sanitized.first { it.id == savedItem.id }
            val changed = buildList {
                add(persisted)
                updatedSourceId?.let { srcId -> sanitized.firstOrNull { it.id == srcId }?.let(::add) }
            }
            persistRoomUpserts(changed, sanitized)
            if (!isRoomBacked) {
                changeListeners.forEach { it.onMaterialUpserted(persisted) }
            }
            return persisted
        }
    }

    fun updateMaterial(updated: LearningMaterialItem): LearningMaterialItem {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val currentList = _materials.value.toMutableList()
            val targetIdx = currentList.indexOfFirst { it.id == updated.id }
            if (targetIdx < 0) {
                return registerMaterial(updated)
            }

            val resolvedChapters = CurriculumCatalog.resolveChaptersToSave(
                selectedSubjectIds = updated.selectedSubjectIds,
                rawSelectedChapterIdsBySubject = updated.selectedChapterIdsBySubject
            )
            val normalizedSeries = sanitizeSeriesConfig(updated.seriesConfig)
            val hasSeriesConfigured = normalizedSeries?.enabled == true && normalizedSeries.activeSeasons.isNotEmpty()
            val hasSeriesUnits = normalizedSeries?.enabled == true && normalizedSeries.totalUnitsCount > 0
            val supportsProblems = updated.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) updated.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = when {
                !supportsProblems -> 0
                safeProblemTotal > 0 -> updated.problemCompletedCount.coerceIn(0, safeProblemTotal)
                else -> updated.problemCompletedCount.coerceAtLeast(0)
            }
            val safeTotal = if (updated.materialType == MaterialType.COURSE && hasSeriesConfigured) {
                0
            } else if (safeProblemTotal > 0 || hasSeriesConfigured) {
                updated.totalCount.coerceAtLeast(0)
            } else {
                updated.totalCount.coerceAtLeast(1)
            }
            val safeCompleted = updated.completedCount.coerceIn(0, safeTotal)

            val safeQuickTargets = sanitizeQuickTargets(
                raw = updated.quickActionTargets,
                materialType = updated.materialType,
                hasMain = safeTotal > 0,
                supportsProblems = supportsProblems,
                hasSeries = hasSeriesUnits
            )

            val titleSource = updated.titleLinkedSourceId?.let { srcId ->
                currentList.firstOrNull { it.id == srcId }
            }
            val effectiveTitleLinkSourceId = if (
                titleSource != null && titleSource.id in updated.linkedMaterialIds
            ) {
                titleSource.id
            } else {
                null
            }
            val resolvedTitle = when {
                updated.title.isNotBlank() -> updated.title.trim()
                effectiveTitleLinkSourceId != null && titleSource != null -> {
                    LearningMaterialItem.buildSyncedTitle(titleSource.title, updated.materialType)
                }
                else -> ""
            }

            val savedItem = updated.copy(
                title = resolvedTitle,
                titleLinkedSourceId = effectiveTitleLinkSourceId,
                institution = updated.institution.trim(),
                instructor = updated.instructor.trim(),
                totalCount = safeTotal,
                completedCount = safeCompleted,
                problemTotalCount = safeProblemTotal,
                problemCompletedCount = safeProblemCompleted,
                quickActionTargets = safeQuickTargets,
                seriesConfig = normalizedSeries,
                customKind = updated.customKind.trim(),
                selectedChapterIdsBySubject = resolvedChapters,
                updatedAt = now
            )

            currentList[targetIdx] = savedItem
            val changedIds = linkedSetOf(savedItem.id)

            // 제목 연동을 켠 연계 항목들의 제목 및 시즌명·호 설정을 원본 변경에 맞춰 자동 동기화
            for (i in currentList.indices) {
                val other = currentList[i]
                if (other.id != savedItem.id && other.titleLinkedSourceId == savedItem.id) {
                    val srcSeries = savedItem.seriesConfig
                    val otherSeries = other.seriesConfig
                    val syncedSeries = if (
                        srcSeries != null && srcSeries.enabled &&
                        otherSeries != null && otherSeries.enabled
                    ) {
                        val srcSeasonsById = srcSeries.seasons.associateBy { it.id }
                        otherSeries.copy(
                            unitPreset = srcSeries.unitPreset,
                            customUnitLabel = srcSeries.customUnitLabel,
                            unitPrefix = srcSeries.unitPrefix,
                            seasons = otherSeries.seasons.map { os ->
                                srcSeasonsById[os.id]?.let { ss -> os.copy(name = ss.name) } ?: os
                            }
                        )
                    } else {
                        otherSeries
                    }
                    currentList[i] = other.copy(
                        title = LearningMaterialItem.buildSyncedTitle(savedItem.title, other.materialType),
                        seriesConfig = syncedSeries,
                        updatedAt = now
                    )
                    changedIds.add(other.id)
                }
            }

            val sanitized = LegacyProgressImporter.sanitizeMaterialLinks(currentList)
            _materials.value = sanitized
            val persisted = sanitized.first { it.id == savedItem.id }
            val changedItems = sanitized.filter { it.id in changedIds }
            persistRoomUpserts(changedItems, sanitized)
            if (!isRoomBacked) {
                changeListeners.forEach { it.onMaterialUpserted(persisted) }
            }
            return persisted
        }
    }

    /**
     * 학습 자료와 특정 과목의 연결만 해제합니다. 자료 원본, 진도, 학습 기록은 유지됩니다.
     */
    fun detachSubjectFromMaterial(materialId: String, subjectId: String): LearningMaterialItem? {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var updatedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId && subjectId in item.selectedSubjectIds) {
                    val remainingSubjects = item.selectedSubjectIds - subjectId
                    val remainingChapters = item.selectedChapterIdsBySubject - subjectId
                    item.copy(
                        selectedSubjectIds = remainingSubjects,
                        selectedChapterIdsBySubject = remainingChapters,
                        updatedAt = now
                    ).also { updatedItem = it }
                } else {
                    item
                }
            }
            val changed = updatedItem
            if (changed != null) {
                _materials.value = updated
                persistRoomUpserts(listOf(changed), updated)
                if (!isRoomBacked) {
                    changeListeners.forEach { it.onMaterialUpserted(changed) }
                }
            }
            return changed
        }
    }

    fun linkMaterials(firstId: String, secondId: String) {
        if (firstId == secondId) return
        synchronized(stateLock) {
            val currentList = _materials.value.toMutableList()
            val firstIdx = currentList.indexOfFirst { it.id == firstId }
            val secondIdx = currentList.indexOfFirst { it.id == secondId }
            if (firstIdx < 0 || secondIdx < 0) return

            val now = System.currentTimeMillis()
            val first = currentList[firstIdx]
            val second = currentList[secondIdx]

            currentList[firstIdx] = first.copy(
                linkedMaterialIds = (first.linkedMaterialIds + secondId).distinct(),
                updatedAt = now
            )
            currentList[secondIdx] = second.copy(
                linkedMaterialIds = (second.linkedMaterialIds + firstId).distinct(),
                updatedAt = now
            )

            val sanitized = LegacyProgressImporter.sanitizeMaterialLinks(currentList)
            _materials.value = sanitized
            val changed = sanitized.filter { it.id == firstId || it.id == secondId }
            persistRoomUpserts(changed, sanitized)
        }
    }

    fun unlinkMaterials(firstId: String, secondId: String) {
        if (firstId == secondId) return
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val changed = mutableListOf<LearningMaterialItem>()
            val updated = _materials.value.map { item ->
                when (item.id) {
                    firstId -> item.copy(
                        linkedMaterialIds = item.linkedMaterialIds.filterNot { it == secondId },
                        titleLinkedSourceId = if (item.titleLinkedSourceId == secondId) null else item.titleLinkedSourceId,
                        updatedAt = now
                    ).also { changed.add(it) }
                    secondId -> item.copy(
                        linkedMaterialIds = item.linkedMaterialIds.filterNot { it == firstId },
                        titleLinkedSourceId = if (item.titleLinkedSourceId == firstId) null else item.titleLinkedSourceId,
                        updatedAt = now
                    ).also { changed.add(it) }
                    else -> item
                }
            }
            _materials.value = updated
            if (changed.isNotEmpty()) {
                persistRoomUpserts(changed, updated)
            }
        }
    }

    fun deleteMaterial(materialId: String) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val updatedLinked = mutableListOf<LearningMaterialItem>()
            val updated = _materials.value
                .filterNot { it.id == materialId }
                .map { item ->
                    val needsLinkCleanup = materialId in item.linkedMaterialIds ||
                        item.titleLinkedSourceId == materialId
                    if (needsLinkCleanup) {
                        item.copy(
                            linkedMaterialIds = item.linkedMaterialIds.filterNot { it == materialId },
                            titleLinkedSourceId = if (item.titleLinkedSourceId == materialId) null else item.titleLinkedSourceId,
                            updatedAt = now
                        ).also { updatedLinked.add(it) }
                    } else {
                        item
                    }
                }
            _materials.value = updated
            persistRoomDelete(materialId, updatedLinked, updated)
            if (!isRoomBacked) {
                changeListeners.forEach { it.onMaterialDeleted(materialId) }
            }
        }
    }

    fun incrementProgress(materialId: String, delta: Int = 1) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    val nextCompleted = (item.completedCount + delta).coerceIn(0, item.safeTotalCount)
                    item.copy(completedCount = nextCompleted, updatedAt = now).also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun incrementProblemProgress(materialId: String, delta: Int = 1) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId && item.supportsProblemCount) {
                    val nextCompleted = if (item.safeProblemTotalCount > 0) {
                        (item.problemCompletedCount + delta).coerceIn(0, item.safeProblemTotalCount)
                    } else {
                        (item.problemCompletedCount + delta).coerceAtLeast(0)
                    }
                    item.copy(problemCompletedCount = nextCompleted, updatedAt = now).also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun toggleSeriesUnit(materialId: String, seasonId: String, unitIndex: Int) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                val cfg = item.seriesConfig
                if (item.id == materialId && cfg != null && cfg.enabled) {
                    val updatedSeasons = cfg.seasons.map { season ->
                        if (season.id == seasonId && unitIndex in 1..season.safeTotalUnits) {
                            val nextSet = season.safeCompletedIndices.toMutableSet()
                            if (unitIndex in nextSet) nextSet.remove(unitIndex) else nextSet.add(unitIndex)
                            season.copy(completedUnitIndices = nextSet)
                        } else {
                            season
                        }
                    }
                    item.copy(seriesConfig = cfg.copy(seasons = updatedSeasons), updatedAt = now)
                        .also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun incrementSeriesProgress(materialId: String, delta: Int = 1) {
        if (delta == 0) return
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                val cfg = item.seriesConfig
                if (item.id == materialId && cfg != null && cfg.enabled && cfg.seasons.isNotEmpty()) {
                    val mutableSeasons = cfg.seasons.toMutableList()
                    var remainingSteps = kotlin.math.abs(delta)
                    if (delta > 0) {
                        while (remainingSteps > 0) {
                            var advanced = false
                            for (i in mutableSeasons.indices) {
                                val season = mutableSeasons[i]
                                val completed = season.safeCompletedIndices
                                val nextMissing = (1..season.safeTotalUnits).firstOrNull { it !in completed }
                                if (nextMissing != null) {
                                    mutableSeasons[i] = season.copy(
                                        completedUnitIndices = completed + nextMissing
                                    )
                                    advanced = true
                                    break
                                }
                            }
                            if (!advanced) break
                            remainingSteps--
                        }
                    } else {
                        while (remainingSteps > 0) {
                            var reverted = false
                            for (i in mutableSeasons.indices.reversed()) {
                                val season = mutableSeasons[i]
                                val completed = season.safeCompletedIndices
                                val lastDone = completed.maxOrNull()
                                if (lastDone != null) {
                                    mutableSeasons[i] = season.copy(
                                        completedUnitIndices = completed - lastDone
                                    )
                                    reverted = true
                                    break
                                }
                            }
                            if (!reverted) break
                            remainingSteps--
                        }
                    }
                    item.copy(seriesConfig = cfg.copy(seasons = mutableSeasons), updatedAt = now)
                        .also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun incrementSeasonProgress(materialId: String, seasonId: String, delta: Int = 1) {
        if (delta == 0) return
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                val cfg = item.seriesConfig
                if (item.id == materialId && cfg != null && cfg.enabled) {
                    var seasonUpdated = false
                    val updatedSeasons = cfg.seasons.map { season ->
                        if (season.id == seasonId) {
                            val currentCompleted = season.safeCompletedIndices
                            val completed = currentCompleted.toMutableSet()
                            var steps = kotlin.math.abs(delta)
                            if (delta > 0) {
                                while (steps > 0) {
                                    val nextMissing = (1..season.safeTotalUnits).firstOrNull { it !in completed }
                                    if (nextMissing != null) {
                                        completed.add(nextMissing)
                                        steps--
                                    } else {
                                        break
                                    }
                                }
                            } else {
                                while (steps > 0) {
                                    val lastDone = completed.maxOrNull()
                                    if (lastDone != null) {
                                        completed.remove(lastDone)
                                        steps--
                                    } else {
                                        break
                                    }
                                }
                            }
                            if (completed != currentCompleted) {
                                seasonUpdated = true
                                season.copy(completedUnitIndices = completed)
                            } else {
                                season
                            }
                        } else {
                            season
                        }
                    }
                    if (seasonUpdated) {
                        item.copy(seriesConfig = cfg.copy(seasons = updatedSeasons), updatedAt = now)
                            .also { changedItem = it }
                    } else {
                        item
                    }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun updateQuickActionTargets(materialId: String, targets: Set<QuickProgressTarget>) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    val sanitizedTargets = sanitizeQuickTargets(
                        raw = targets,
                        materialType = item.materialType,
                        hasMain = item.safeTotalCount > 0,
                        supportsProblems = item.materialType == MaterialType.BOOK,
                        hasSeries = item.hasSeriesProgress
                    )
                    item.copy(quickActionTargets = sanitizedTargets, updatedAt = now)
                        .also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun setCompletedCount(materialId: String, completedCount: Int) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            var changedItem: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    item.copy(
                        completedCount = completedCount.coerceIn(0, item.safeTotalCount),
                        updatedAt = now
                    ).also { changedItem = it }
                } else {
                    item
                }
            }
            val changed = changedItem ?: return
            _materials.value = updated
            persistRoomUpserts(listOf(changed), updated)
        }
    }

    fun addStudyLog(
        materialId: String,
        amountStudied: Int,
        durationMinutes: Int,
        content: String,
        memo: String,
        applyToProgress: Boolean = true
    ) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val todayStr = formatLearningKstDate(now)
            val safeAmount = amountStudied.coerceAtLeast(0)
            val newLog = StudyLogEntry(
                id = "log_" + UUID.randomUUID().toString().take(8),
                date = todayStr,
                amountStudied = safeAmount,
                studyDurationMinutes = durationMinutes.coerceAtLeast(0),
                studyContent = content.trim(),
                memo = memo.trim(),
                createdAt = now
            )

            var updatedMaterial: LearningMaterialItem? = null
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    val nextItem = if ((item.isBookSeasonOnlyProgress || !item.hasMainCountProgress) && item.hasSeriesProgress && applyToProgress && safeAmount > 0) {
                        val cfg = item.seriesConfig!!
                        val mutableSeasons = cfg.seasons.toMutableList()
                        var remaining = safeAmount
                        while (remaining > 0) {
                            var advanced = false
                            for (i in mutableSeasons.indices) {
                                val season = mutableSeasons[i]
                                val completed = season.safeCompletedIndices
                                val nextMissing = (1..season.safeTotalUnits).firstOrNull { it !in completed }
                                if (nextMissing != null) {
                                    mutableSeasons[i] = season.copy(completedUnitIndices = completed + nextMissing)
                                    advanced = true
                                    break
                                }
                            }
                            if (!advanced) break
                            remaining--
                        }
                        item.copy(
                            seriesConfig = cfg.copy(seasons = mutableSeasons),
                            studyLogs = item.studyLogs + newLog,
                            updatedAt = now
                        )
                    } else {
                        val nextCompleted = if (applyToProgress) {
                            (item.completedCount + safeAmount).coerceIn(0, item.safeTotalCount)
                        } else {
                            item.completedCount
                        }
                        item.copy(
                            completedCount = nextCompleted,
                            studyLogs = item.studyLogs + newLog,
                            updatedAt = now
                        )
                    }
                    updatedMaterial = nextItem
                    nextItem
                } else {
                    item
                }
            }

            val changed = updatedMaterial ?: return
            _materials.value = updated
            if (isRoomBacked) {
                val record = studyLogToLearningRecordEntity(changed, newLog)
                persistRoomStudyLog(changed, record, updated)
            } else {
                persistInternalSync(updated)
                changeListeners.forEach { it.onStudyLogRecorded(changed, newLog) }
            }
        }
    }

    /**
     * 학습 기록 세션 종료·저장 경로 전용 시간 기록 (설계서 5.13 · U2).
     *
     * - 이미 세션 측에서 단일 `LearningRecordEntity`(linkedMaterialIdsCsv 포함)를 저장하므로
     *   중복 `learning_records` 행을 생성하지 않고 각 자료의 `studyLogs`에만 시간 로그를 반영합니다.
     */
    fun recordSessionStudyLogs(
        materialIds: Collection<String>,
        durationMinutes: Int,
        content: String,
        memo: String = "",
        createdAt: Long = System.currentTimeMillis(),
        recordId: String = "log_" + UUID.randomUUID().toString().take(8),
        logDate: String = formatLearningKstDate(createdAt)
    ) {
        val targetIds = materialIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (targetIds.isEmpty()) return

        synchronized(stateLock) {
            val newLog = StudyLogEntry(
                id = recordId,
                date = logDate,
                amountStudied = 0,
                studyDurationMinutes = durationMinutes.coerceAtLeast(0),
                studyContent = content.trim(),
                memo = memo.trim(),
                createdAt = createdAt
            )
            val targetSet = targetIds.toSet()
            val changedItems = mutableListOf<LearningMaterialItem>()
            val updated = _materials.value.map { item ->
                if (item.id in targetSet && item.studyLogs.none { it.id == recordId }) {
                    item.copy(
                        studyLogs = item.studyLogs + newLog,
                        updatedAt = createdAt
                    ).also { changedItems.add(it) }
                } else {
                    item
                }
            }
            if (changedItems.isEmpty()) return

            _materials.value = updated
            val dao = roomDao
            if (dao != null) {
                launchRoomWrite {
                    try {
                        dao.touchMaterialsUpdatedAt(targetIds, createdAt)
                    } catch (_: Exception) {
                        runCatching { reloadFromStorageAsync() }
                    }
                }
            } else {
                persistInternalSync(updated)
                changedItems.forEach { changed ->
                    changeListeners.forEach { it.onStudyLogRecorded(changed, newLog) }
                }
            }
        }
    }

    private fun sanitizeQuickTargets(
        raw: Set<QuickProgressTarget>,
        materialType: MaterialType,
        hasMain: Boolean,
        supportsProblems: Boolean,
        hasSeries: Boolean
    ): Set<QuickProgressTarget> {
        if (materialType == MaterialType.BOOK && hasSeries) {
            return if (raw.isEmpty()) {
                emptySet()
            } else {
                setOf(QuickProgressTarget.EPISODE)
            }
        }
        return raw.filterTo(linkedSetOf()) { target ->
            when (target) {
                QuickProgressTarget.MAIN -> hasMain
                QuickProgressTarget.PROBLEM -> materialType == MaterialType.BOOK && supportsProblems
                QuickProgressTarget.EPISODE -> hasSeries
            }
        }
    }

    private fun sanitizeSeriesConfig(raw: MaterialSeriesConfig?): MaterialSeriesConfig? {
        if (raw == null) return null
        if (!raw.enabled || raw.seasons.isEmpty()) {
            return null
        }
        val cleanedSeasons = raw.seasons
            .mapIndexed { idx, season ->
                val safeId = season.id.takeIf { it.isNotBlank() } ?: "season_${idx + 1}"
                val normalizedTotal = season.totalUnits?.takeIf { it > 0 }
                season.copy(
                    id = safeId,
                    name = season.name.trim(),
                    totalUnits = normalizedTotal,
                    completedUnitIndices = if (normalizedTotal != null) {
                        season.completedUnitIndices.filterTo(linkedSetOf()) { it in 1..normalizedTotal }
                    } else {
                        emptySet()
                    },
                    pageCount = season.pageCount.coerceAtLeast(0),
                    problemCount = season.problemCount.coerceAtLeast(0)
                )
            }
        return raw.copy(
            enabled = true,
            seriesName = raw.seriesName.trim(),
            customUnitLabel = raw.customUnitLabel.trim(),
            unitPrefix = raw.unitPrefix.trim(),
            seasons = cleanedSeasons
        )
    }

    private fun materialToJson(item: LearningMaterialItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("materialType", item.materialType.name)
        put("title", item.title)
        item.titleLinkedSourceId?.let { put("titleLinkedSourceId", it) }
        put("institution", item.institution)
        put("instructor", item.instructor)
        put("totalCount", item.totalCount)
        put("completedCount", item.completedCount)
        put("problemTotalCount", item.problemTotalCount)
        put("problemCompletedCount", item.problemCompletedCount)
        put("quickActionTargets", JSONArray(item.quickActionTargets.map { it.name }))
        item.seriesConfig?.let { cfg ->
            put("seriesConfig", JSONObject().apply {
                put("enabled", cfg.enabled)
                put("seriesName", cfg.seriesName)
                put("unitPreset", cfg.unitPreset.name)
                put("customUnitLabel", cfg.customUnitLabel)
                put("unitPrefix", cfg.unitPrefix)
                val seasonsArr = JSONArray()
                cfg.seasons.forEach { season ->
                    seasonsArr.put(JSONObject().apply {
                        put("id", season.id)
                        put("name", season.name)
                        if (season.totalUnits != null && season.totalUnits > 0) {
                            put("totalUnits", season.totalUnits)
                        } else {
                            put("totalUnits", JSONObject.NULL)
                        }
                        put("completedUnitIndices", JSONArray(season.safeCompletedIndices.sorted()))
                        put("pageCount", season.pageCount.coerceAtLeast(0))
                        put("problemCount", season.problemCount.coerceAtLeast(0))
                    })
                }
                put("seasons", seasonsArr)
            })
        }
        put("presetKinds", JSONArray(item.presetKinds.map { it.name }))
        put("customKind", item.customKind)
        put("selectedAreas", JSONArray(item.selectedAreas.map { it.name }))
        put("selectedSubjectIds", JSONArray(item.selectedSubjectIds.toList()))

        val chaptersObj = JSONObject()
        item.selectedChapterIdsBySubject.forEach { (subjectId, chapterIds) ->
            chaptersObj.put(subjectId, JSONArray(chapterIds))
        }
        put("selectedChapterIdsBySubject", chaptersObj)

        put("linkedMaterialIds", JSONArray(item.linkedMaterialIds))

        val logsArr = JSONArray()
        item.studyLogs.forEach { log ->
            logsArr.put(JSONObject().apply {
                put("id", log.id)
                put("date", log.date)
                put("amountStudied", log.amountStudied)
                put("studyDurationMinutes", log.studyDurationMinutes)
                put("studyContent", log.studyContent)
                put("memo", log.memo)
                put("createdAt", log.createdAt)
            })
        }
        put("studyLogs", logsArr)
        put("createdAt", item.createdAt)
        put("updatedAt", item.updatedAt)
    }

    companion object {
        const val SCHEMA_VERSION = 2
        private const val STORE_FILE_NAME = LegacyProgressImporter.STORE_FILE_NAME

        fun getInstance(context: Context): ProgressManagementRepository =
            AppContainer.get(context).progressRepository
    }
}
