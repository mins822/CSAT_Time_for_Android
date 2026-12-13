package com.example.data.repository

import android.content.Context
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.StudyLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 진도 관리(Progress Management) 강좌·교재 저장소 (Schema v2)
 * - 초기 예시 데이터를 전혀 생성하지 않고 빈 상태로 시작합니다.
 * - 기존 v1 예시 데이터가 저장된 파일이 남아 있으면 v2 초기화 시 자동으로 비웁니다.
 * - 강좌와 교재는 각각 독립 엔티티로 저장되며, 연계 시 양방향 ID 참조로만 연결됩니다.
 * - 제목 연동을 활성화한 항목은 원본 자료의 제목이 수정될 때 연동 제목을 자동 동기화합니다.
 */
class ProgressManagementRepository(
    context: Context? = null,
    private val customStorageFile: File? = null
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(ioDispatcher)
    private val stateLock = Any()

    private val dataFile: File = customStorageFile
        ?: File(
            requireNotNull(context) { "Context or customStorageFile must be provided" }.filesDir,
            STORE_FILE_NAME
        )

    private val _materials = MutableStateFlow<List<LearningMaterialItem>>(emptyList())
    val materials: StateFlow<List<LearningMaterialItem>> = _materials.asStateFlow()

    init {
        loadFromDiskSync()
    }

    private fun loadFromDiskSync() {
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
        if (customStorageFile != null) {
            persistInternalSync(snapshot)
        } else {
            scope.launch {
                persistInternalSync(snapshot)
            }
        }
    }

    private fun persistInternalSync(items: List<LearningMaterialItem>) {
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

            val safeTotal = draft.totalCount.coerceAtLeast(1)
            val safeCompleted = draft.completedCount.coerceIn(0, safeTotal)
            val supportsProblems = draft.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) draft.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = if (safeProblemTotal > 0) {
                draft.problemCompletedCount.coerceIn(0, safeProblemTotal)
            } else {
                0
            }

            val effectiveTitleLinkSourceId = if (
                sourceItem != null && draft.titleLinkedSourceId == sourceItem.id
            ) {
                sourceItem.id
            } else {
                null
            }

            val resolvedTitle = if (effectiveTitleLinkSourceId != null && sourceItem != null) {
                LearningMaterialItem.buildSyncedTitle(sourceItem.title, draft.materialType)
            } else {
                draft.title.trim()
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
            return sanitized.first { it.id == savedItem.id }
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
            val safeTotal = updated.totalCount.coerceAtLeast(1)
            val safeCompleted = updated.completedCount.coerceIn(0, safeTotal)
            val supportsProblems = updated.supportsProblemCount
            val safeProblemTotal = if (supportsProblems) updated.problemTotalCount.coerceAtLeast(0) else 0
            val safeProblemCompleted = if (safeProblemTotal > 0) {
                updated.problemCompletedCount.coerceIn(0, safeProblemTotal)
            } else {
                0
            }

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
            val resolvedTitle = if (effectiveTitleLinkSourceId != null && titleSource != null) {
                LearningMaterialItem.buildSyncedTitle(titleSource.title, updated.materialType)
            } else {
                updated.title.trim()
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
                customKind = updated.customKind.trim(),
                selectedChapterIdsBySubject = resolvedChapters,
                updatedAt = now
            )

            currentList[targetIdx] = savedItem

            // 제목 연동을 켠 연계 항목들의 제목을 원본 변경에 맞춰 자동 동기화 (타 필드 무간섭)
            for (i in currentList.indices) {
                val other = currentList[i]
                if (other.id != savedItem.id && other.titleLinkedSourceId == savedItem.id) {
                    currentList[i] = other.copy(
                        title = LearningMaterialItem.buildSyncedTitle(savedItem.title, other.materialType),
                        updatedAt = now
                    )
                }
            }

            val sanitized = sanitizeLinks(currentList)
            _materials.value = sanitized
            schedulePersist(sanitized)
            return sanitized.first { it.id == savedItem.id }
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
                if (item.id == materialId && item.safeProblemTotalCount > 0) {
                    val nextCompleted = (item.problemCompletedCount + delta)
                        .coerceIn(0, item.safeProblemTotalCount)
                    item.copy(problemCompletedCount = nextCompleted, updatedAt = now)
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
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date(now))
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
                } else {
                    item
                }
            }
            _materials.value = updated
            schedulePersist(updated)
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

        return LearningMaterialItem(
            id = id,
            materialType = type,
            title = obj.optString("title", ""),
            titleLinkedSourceId = titleLinkedSourceId,
            institution = obj.optString("institution", ""),
            instructor = obj.optString("instructor", ""),
            totalCount = obj.optInt("totalCount", 1).coerceAtLeast(1),
            completedCount = obj.optInt("completedCount", 0).coerceAtLeast(0),
            problemTotalCount = obj.optInt("problemTotalCount", 0).coerceAtLeast(0),
            problemCompletedCount = obj.optInt("problemCompletedCount", 0).coerceAtLeast(0),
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
