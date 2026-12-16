package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

interface ProgressMaterialChangeListener {
    fun onMaterialUpserted(material: LearningMaterialItem) {}
    fun onMaterialDeleted(materialId: String) {}
    fun onStudyLogRecorded(material: LearningMaterialItem, log: StudyLogEntry) {}
}

/**
 * 진도 관리(Progress Management) 강좌·교재 저장소 (Room learning_materials 단일 진실 공급원 + 테스트용 JSON 호환)
 * - 앱 런타임(context 전달): Room DB(`learning_materials`)를 단일 원본으로 사용하며 다중 Activity 간 실시간 동기화합니다.
 * - 최초 v17 진입 시 기존 `progress_management_store.json`(v2)이 존재하면 중복 없이 Room으로 1회 멱등 이전합니다.
 * - 단위 테스트(`customStorageFile` 직접 전달): 기존 JSON 파일 모드로 동기 동작합니다.
 */
class ProgressManagementRepository(
    context: Context? = null,
    private val customStorageFile: File? = null,
    private val overrideDao: SubjectManagementDao? = null
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()

    private val appContext: Context? = context?.applicationContext
    private val roomDao: SubjectManagementDao? = overrideDao
        ?: if (customStorageFile == null) {
            AppDatabase.getDatabase(
                requireNotNull(appContext) { "Context, overrideDao, or customStorageFile must be provided" }
            ).subjectManagementDao()
        } else {
            null
        }

    private val legacyJsonFile: File? = customStorageFile
        ?: appContext?.let { File(it.filesDir, STORE_FILE_NAME) }

    private val _materials = MutableStateFlow<List<LearningMaterialItem>>(emptyList())
    val materials: StateFlow<List<LearningMaterialItem>> = _materials.asStateFlow()

    private val changeListeners = CopyOnWriteArrayList<ProgressMaterialChangeListener>()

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
            initializeRoomBackedStore()
        } else {
            loadFromDiskSync()
        }
    }

    private fun initializeRoomBackedStore() {
        val dao = roomDao ?: return
        synchronized(stateLock) {
            migrateLegacyJsonFileToRoomOnceSync(dao)
            val existing = runBlocking(persistDispatcher) {
                dao.getAllLearningMaterialsOnce().map { LearningMaterialEntityCodec.toDomain(it) }
            }
            _materials.value = sanitizeLinks(existing)
        }
        observerScope.launch {
            dao.observeAllLearningMaterials().collectLatest { entities ->
                val domainList = sanitizeLinks(entities.map { LearningMaterialEntityCodec.toDomain(it) })
                synchronized(stateLock) {
                    if (_materials.value != domainList) {
                        _materials.value = domainList
                    }
                }
            }
        }
    }

    fun reloadFromStorage() {
        val dao = roomDao
        synchronized(stateLock) {
            if (dao != null) {
                val loaded = runBlocking(persistDispatcher) {
                    dao.getAllLearningMaterialsOnce().map { LearningMaterialEntityCodec.toDomain(it) }
                }
                _materials.value = sanitizeLinks(loaded)
            } else {
                loadFromDiskSync()
            }
        }
    }

    private fun migrateLegacyJsonFileToRoomOnceSync(dao: SubjectManagementDao) {
        val ctx = appContext
        val prefs = ctx?.getSharedPreferences(MIGRATION_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs?.getBoolean(KEY_LEGACY_PROGRESS_JSON_MIGRATED, false) == true) {
            return
        }
        val file = legacyJsonFile
        if (file == null || !file.exists() || file.length() == 0L) {
            prefs?.edit()?.putBoolean(KEY_LEGACY_PROGRESS_JSON_MIGRATED, true)?.apply()
            return
        }
        try {
            val root = JSONObject(file.readText())
            val schemaVersion = root.optInt("schemaVersion", 1)
            if (schemaVersion >= SCHEMA_VERSION && root.has("materials")) {
                val arr = root.optJSONArray("materials") ?: JSONArray()
                val loaded = mutableListOf<LearningMaterialItem>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseMaterial(obj)?.let { loaded.add(it) }
                }
                val sanitized = sanitizeLinks(loaded)
                if (sanitized.isNotEmpty()) {
                    runBlocking(persistDispatcher) {
                        dao.insertLearningMaterialsIgnore(sanitized.map { LearningMaterialEntityCodec.toEntity(it) })
                    }
                }
            }
            prefs?.edit()?.putBoolean(KEY_LEGACY_PROGRESS_JSON_MIGRATED, true)?.apply()
        } catch (_: Exception) {
            // Do not mark migrated on transient I/O errors unless corrupt JSON is unreadable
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
                val root = JSONObject(dataFile.readText())
                val schemaVersion = root.optInt("schemaVersion", 1)
                if (schemaVersion < SCHEMA_VERSION || !root.has("materials")) {
                    // 기존 v1 예시 데이터(5대 범주/샘플 항목) 완전 삭제 후 v2 빈 상태로 마이그레이션
                    _materials.value = emptyList()
                    persistInternalSync(emptyList())
                    return
                }

                val arr = root.optJSONArray("materials") ?: JSONArray()
                val loaded = mutableListOf<LearningMaterialItem>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseMaterial(obj)?.let { loaded.add(it) }
                }
                _materials.value = sanitizeLinks(loaded)
            } catch (_: Exception) {
                _materials.value = emptyList()
                persistInternalSync(emptyList())
            }
        }
    }

    private fun schedulePersist(snapshot: List<LearningMaterialItem>) {
        val dao = roomDao
        if (dao != null) {
            runBlocking(persistDispatcher) {
                dao.replaceAllLearningMaterials(snapshot.map { LearningMaterialEntityCodec.toEntity(it) })
            }
        } else {
            persistInternalSync(snapshot)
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
            val hasSeriesUnits = normalizedSeries?.enabled == true && normalizedSeries.totalUnitsCount > 0
            val supportsProblems = draft.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) draft.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = when {
                !supportsProblems -> 0
                safeProblemTotal > 0 -> draft.problemCompletedCount.coerceIn(0, safeProblemTotal)
                else -> draft.problemCompletedCount.coerceAtLeast(0)
            }
            val safeTotal = if (draft.materialType == MaterialType.COURSE && hasSeriesUnits) {
                0
            } else if (safeProblemTotal > 0 || hasSeriesUnits) {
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

            val cleanedInstitution = draft.institution.trim()
            val cleanedInstructor = draft.instructor.trim()

            val savedItem = draft.copy(
                id = newId,
                title = resolvedTitle,
                titleLinkedSourceId = effectiveTitleLinkSourceId,
                institution = cleanedInstitution,
                instructor = cleanedInstructor,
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
                }
            }

            val sanitized = sanitizeLinks(currentList)
            _materials.value = sanitized
            schedulePersist(sanitized)
            val persisted = sanitized.first { it.id == savedItem.id }
            changeListeners.forEach { it.onMaterialUpserted(persisted) }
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
            val hasSeriesUnits = normalizedSeries?.enabled == true && normalizedSeries.totalUnitsCount > 0
            val supportsProblems = updated.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) updated.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = when {
                !supportsProblems -> 0
                safeProblemTotal > 0 -> updated.problemCompletedCount.coerceIn(0, safeProblemTotal)
                else -> updated.problemCompletedCount.coerceAtLeast(0)
            }
            val safeTotal = if (updated.materialType == MaterialType.COURSE && hasSeriesUnits) {
                0
            } else if (safeProblemTotal > 0 || hasSeriesUnits) {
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

            // 제목 연동을 켠 연계 항목들의 제목 및 시즌명·호 설정을 원본 변경에 맞춰 자동 동기화 (진도·완료 체크는 독립 유지)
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
                }
            }

            val sanitized = sanitizeLinks(currentList)
            _materials.value = sanitized
            schedulePersist(sanitized)
            val persisted = sanitized.first { it.id == savedItem.id }
            changeListeners.forEach { it.onMaterialUpserted(persisted) }
            return persisted
        }
    }

    /**
     * 학습 자료와 특정 과목의 연결만 해제합니다.
     * 자료 원본, 진도, 학습 기록은 유지됩니다.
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
            if (updatedItem != null) {
                _materials.value = updated
                schedulePersist(updated)
            }
            return updatedItem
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

            val sanitized = sanitizeLinks(currentList)
            _materials.value = sanitized
            schedulePersist(sanitized)
        }
    }

    fun unlinkMaterials(firstId: String, secondId: String) {
        if (firstId == secondId) return
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val updated = _materials.value.map { item ->
                when (item.id) {
                    firstId -> item.copy(
                        linkedMaterialIds = item.linkedMaterialIds.filterNot { it == secondId },
                        titleLinkedSourceId = if (item.titleLinkedSourceId == secondId) null else item.titleLinkedSourceId,
                        updatedAt = now
                    )
                    secondId -> item.copy(
                        linkedMaterialIds = item.linkedMaterialIds.filterNot { it == firstId },
                        titleLinkedSourceId = if (item.titleLinkedSourceId == firstId) null else item.titleLinkedSourceId,
                        updatedAt = now
                    )
                    else -> item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun deleteMaterial(materialId: String) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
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
                        )
                    } else {
                        item
                    }
                }
            _materials.value = updated
            schedulePersist(updated)
            changeListeners.forEach { it.onMaterialDeleted(materialId) }
        }
    }

    fun incrementProgress(materialId: String, delta: Int = 1) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    val nextCompleted = (item.completedCount + delta).coerceIn(0, item.safeTotalCount)
                    item.copy(completedCount = nextCompleted, updatedAt = now)
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun incrementProblemProgress(materialId: String, delta: Int = 1) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val updated = _materials.value.map { item ->
                if (item.id == materialId && item.supportsProblemCount) {
                    val nextCompleted = if (item.safeProblemTotalCount > 0) {
                        (item.problemCompletedCount + delta).coerceIn(0, item.safeProblemTotalCount)
                    } else {
                        (item.problemCompletedCount + delta).coerceAtLeast(0)
                    }
                    item.copy(problemCompletedCount = nextCompleted, updatedAt = now)
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun toggleSeriesUnit(materialId: String, seasonId: String, unitIndex: Int) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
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
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun incrementSeriesProgress(materialId: String, delta: Int = 1) {
        if (delta == 0) return
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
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
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun updateQuickActionTargets(materialId: String, targets: Set<QuickProgressTarget>) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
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
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
        }
    }

    fun setCompletedCount(materialId: String, completedCount: Int) {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    item.copy(
                        completedCount = completedCount.coerceIn(0, item.safeTotalCount),
                        updatedAt = now
                    )
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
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
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).apply {
                timeZone = TimeZone.getTimeZone("Asia/Seoul")
            }.format(Date(now))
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

            val updated = _materials.value.map { item ->
                if (item.id == materialId) {
                    if (!item.hasMainCountProgress && item.hasSeriesProgress && applyToProgress && safeAmount > 0) {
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
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
            updated.firstOrNull { it.id == materialId }?.let { updatedMaterial ->
                changeListeners.forEach { it.onStudyLogRecorded(updatedMaterial, newLog) }
            }
        }
    }

    private fun sanitizeLinks(items: List<LearningMaterialItem>): List<LearningMaterialItem> {
        val validIds = items.map { it.id }.toSet()
        return items.map { item ->
            val filteredLinks = item.linkedMaterialIds
                .filter { it in validIds && it != item.id }
                .distinct()
            val validTitleSourceId = item.titleLinkedSourceId?.takeIf {
                it in filteredLinks && it != item.id
            }
            if (filteredLinks != item.linkedMaterialIds || validTitleSourceId != item.titleLinkedSourceId) {
                item.copy(
                    linkedMaterialIds = filteredLinks,
                    titleLinkedSourceId = validTitleSourceId
                )
            } else {
                item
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
        val cleanedSeasons = raw.seasons
            .filter { it.totalUnits > 0 }
            .mapIndexed { idx, season ->
                val safeId = season.id.takeIf { it.isNotBlank() } ?: "season_${idx + 1}"
                val safeTotal = season.totalUnits.coerceAtLeast(1)
                season.copy(
                    id = safeId,
                    name = season.name.trim(),
                    totalUnits = safeTotal,
                    completedUnitIndices = season.completedUnitIndices.filterTo(linkedSetOf()) { it in 1..safeTotal }
                )
            }
        if (!raw.enabled || cleanedSeasons.isEmpty()) {
            return null
        }
        return raw.copy(
            enabled = true,
            seriesName = raw.seriesName.trim(),
            customUnitLabel = raw.customUnitLabel.trim(),
            unitPrefix = raw.unitPrefix.trim(),
            seasons = cleanedSeasons
        )
    }

    // =========================================================================
    // JSON 직렬화 & 역직렬화
    // =========================================================================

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
                        put("totalUnits", season.safeTotalUnits)
                        put("completedUnitIndices", JSONArray(season.safeCompletedIndices.sorted()))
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

    private fun parseMaterial(obj: JSONObject): LearningMaterialItem? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val type = runCatching {
            MaterialType.valueOf(obj.optString("materialType", MaterialType.COURSE.name))
        }.getOrDefault(MaterialType.COURSE)

        val presetKindsArr = obj.optJSONArray("presetKinds") ?: JSONArray()
        val presetKinds = linkedSetOf<MaterialKindPreset>()
        for (i in 0 until presetKindsArr.length()) {
            runCatching { MaterialKindPreset.valueOf(presetKindsArr.getString(i)) }
                .getOrNull()
                ?.let { presetKinds.add(it) }
        }

        val areasArr = obj.optJSONArray("selectedAreas") ?: JSONArray()
        val selectedAreas = linkedSetOf<ExamAreaId>()
        for (i in 0 until areasArr.length()) {
            runCatching { ExamAreaId.valueOf(areasArr.getString(i)) }
                .getOrNull()
                ?.let { selectedAreas.add(it) }
        }

        val subjectsArr = obj.optJSONArray("selectedSubjectIds") ?: JSONArray()
        val selectedSubjects = linkedSetOf<String>()
        for (i in 0 until subjectsArr.length()) {
            subjectsArr.optString(i).takeIf { it.isNotBlank() }?.let { selectedSubjects.add(it) }
        }

        val chaptersMap = linkedMapOf<String, List<String>>()
        val chaptersObj = obj.optJSONObject("selectedChapterIdsBySubject")
        if (chaptersObj != null) {
            val keys = chaptersObj.keys()
            while (keys.hasNext()) {
                val subjId = keys.next()
                val chArr = chaptersObj.optJSONArray(subjId) ?: JSONArray()
                val chList = mutableListOf<String>()
                for (i in 0 until chArr.length()) {
                    chArr.optString(i).takeIf { it.isNotBlank() }?.let { chList.add(it) }
                }
                chaptersMap[subjId] = chList
            }
        }

        val linkedArr = obj.optJSONArray("linkedMaterialIds") ?: JSONArray()
        val linkedIds = mutableListOf<String>()
        for (i in 0 until linkedArr.length()) {
            linkedArr.optString(i).takeIf { it.isNotBlank() }?.let { linkedIds.add(it) }
        }

        val logsArr = obj.optJSONArray("studyLogs") ?: JSONArray()
        val logs = mutableListOf<StudyLogEntry>()
        for (i in 0 until logsArr.length()) {
            val lObj = logsArr.optJSONObject(i) ?: continue
            val logId = lObj.optString("id").takeIf { it.isNotBlank() } ?: continue
            logs.add(
                StudyLogEntry(
                    id = logId,
                    date = lObj.optString("date", ""),
                    amountStudied = lObj.optInt("amountStudied", 0),
                    studyDurationMinutes = lObj.optInt("studyDurationMinutes", 0),
                    studyContent = lObj.optString("studyContent", ""),
                    memo = lObj.optString("memo", ""),
                    createdAt = lObj.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }

        val titleLinkedSourceId = if (obj.has("titleLinkedSourceId") && !obj.isNull("titleLinkedSourceId")) {
            obj.optString("titleLinkedSourceId").takeIf { it.isNotBlank() }
        } else {
            null
        }

        val quickTargets = if (obj.has("quickActionTargets")) {
            val arr = obj.optJSONArray("quickActionTargets") ?: JSONArray()
            val set = linkedSetOf<QuickProgressTarget>()
            for (i in 0 until arr.length()) {
                QuickProgressTarget.fromKey(arr.optString(i))?.let { set.add(it) }
            }
            set
        } else {
            setOf(QuickProgressTarget.MAIN)
        }

        val seriesObj = obj.optJSONObject("seriesConfig")
        val seriesConfig = if (seriesObj != null && seriesObj.optBoolean("enabled", false)) {
            val seasonsArr = seriesObj.optJSONArray("seasons") ?: JSONArray()
            val seasons = mutableListOf<SeriesSeasonSpec>()
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val sId = sObj.optString("id").takeIf { it.isNotBlank() } ?: "season_${i + 1}"
                val sTotal = sObj.optInt("totalUnits", 1).coerceAtLeast(1)
                val compArr = sObj.optJSONArray("completedUnitIndices") ?: JSONArray()
                val compSet = linkedSetOf<Int>()
                for (j in 0 until compArr.length()) {
                    val idx = compArr.optInt(j, -1)
                    if (idx in 1..sTotal) compSet.add(idx)
                }
                seasons.add(
                    SeriesSeasonSpec(
                        id = sId,
                        name = sObj.optString("name", ""),
                        totalUnits = sTotal,
                        completedUnitIndices = compSet
                    )
                )
            }
            MaterialSeriesConfig(
                enabled = true,
                seriesName = seriesObj.optString("seriesName", ""),
                unitPreset = EpisodeUnitPreset.fromKey(seriesObj.optString("unitPreset")),
                customUnitLabel = seriesObj.optString("customUnitLabel", ""),
                unitPrefix = seriesObj.optString("unitPrefix", ""),
                seasons = seasons
            )
        } else {
            null
        }

        val hasSeries = seriesConfig?.enabled == true && seriesConfig.totalUnitsCount > 0
        val parsedProblemTotal = obj.optInt("problemTotalCount", 0).coerceAtLeast(0)
        val parsedTotal = obj.optInt("totalCount", if (hasSeries || parsedProblemTotal > 0) 0 else 1)
            .let { if (hasSeries || parsedProblemTotal > 0) it.coerceAtLeast(0) else it.coerceAtLeast(1) }

        return LearningMaterialItem(
            id = id,
            materialType = type,
            title = obj.optString("title", ""),
            titleLinkedSourceId = titleLinkedSourceId,
            institution = obj.optString("institution", ""),
            instructor = obj.optString("instructor", ""),
            totalCount = parsedTotal,
            completedCount = obj.optInt("completedCount", 0).coerceIn(0, parsedTotal),
            problemTotalCount = parsedProblemTotal,
            problemCompletedCount = obj.optInt("problemCompletedCount", 0).coerceAtLeast(0),
            quickActionTargets = quickTargets,
            seriesConfig = seriesConfig,
            presetKinds = presetKinds,
            customKind = obj.optString("customKind", ""),
            selectedAreas = selectedAreas,
            selectedSubjectIds = selectedSubjects,
            selectedChapterIdsBySubject = chaptersMap,
            linkedMaterialIds = linkedIds,
            studyLogs = logs,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    companion object {
        const val SCHEMA_VERSION = 2
        private const val STORE_FILE_NAME = "progress_management_store.json"
        private const val MIGRATION_PREFS_NAME = "learning_migration_prefs"
        private const val KEY_LEGACY_PROGRESS_JSON_MIGRATED = "progress_json_v2_migrated_to_room"

        @Volatile
        private var instance: ProgressManagementRepository? = null

        fun getInstance(context: Context): ProgressManagementRepository {
            return instance ?: synchronized(this) {
                instance ?: ProgressManagementRepository(context = context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
