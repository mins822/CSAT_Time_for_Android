package com.example.data.repository

import android.content.Context
import com.example.data.model.progress.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 진도 관리(Progress Management) 데이터 저장소
 * - 다단계 계층 범주 트리 관리 (독립적인 5대 상위 범주)
 * - 9개 데이터 그룹을 보유한 학습 항목 관리
 * - 날짜별 누적 학습 기록 관리
 * - Notion 스타일 관계형 링크 및 롤업 통계
 */
class ProgressManagementRepository(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val dataFile = File(context.filesDir, "progress_management_store.json")

    private val _categories = MutableStateFlow<List<ProgressCategoryNode>>(emptyList())
    val categories: StateFlow<List<ProgressCategoryNode>> = _categories.asStateFlow()

    private val _learningItems = MutableStateFlow<List<LearningProgressItem>>(emptyList())
    val learningItems: StateFlow<List<LearningProgressItem>> = _learningItems.asStateFlow()

    init {
        scope.launch {
            loadFromDisk()
        }
    }

    private suspend fun loadFromDisk() = withContext(Dispatchers.IO) {
        if (!dataFile.exists() || dataFile.length() == 0L) {
            val initialCategories = createDefaultCategories()
            val initialItems = createDefaultLearningItems()
            _categories.value = initialCategories
            _learningItems.value = initialItems
            persistToDiskInternal(initialCategories, initialItems)
            return@withContext
        }

        try {
            val jsonStr = dataFile.readText()
            val root = JSONObject(jsonStr)

            val catArray = root.optJSONArray("categories") ?: JSONArray()
            val loadedCats = mutableListOf<ProgressCategoryNode>()
            for (i in 0 until catArray.length()) {
                val obj = catArray.getJSONObject(i)
                loadedCats.add(parseCategoryNode(obj))
            }

            val itemArray = root.optJSONArray("items") ?: JSONArray()
            val loadedItems = mutableListOf<LearningProgressItem>()
            for (i in 0 until itemArray.length()) {
                val obj = itemArray.getJSONObject(i)
                loadedItems.add(parseLearningItem(obj))
            }

            _categories.value = loadedCats.ifEmpty { createDefaultCategories() }
            _learningItems.value = loadedItems.ifEmpty { createDefaultLearningItems() }
        } catch (e: Exception) {
            e.printStackTrace()
            val initialCategories = createDefaultCategories()
            val initialItems = createDefaultLearningItems()
            _categories.value = initialCategories
            _learningItems.value = initialItems
        }
    }

    private fun persistToDisk() {
        val cats = _categories.value
        val items = _learningItems.value
        scope.launch(Dispatchers.IO) {
            persistToDiskInternal(cats, items)
        }
    }

    private fun persistToDiskInternal(cats: List<ProgressCategoryNode>, items: List<LearningProgressItem>) {
        try {
            val root = JSONObject()
            val catArray = JSONArray()
            cats.forEach { cat -> catArray.put(categoryToJson(cat)) }
            root.put("categories", catArray)

            val itemArray = JSONArray()
            items.forEach { item -> itemArray.put(learningItemToJson(item)) }
            root.put("items", itemArray)

            dataFile.writeText(root.toString())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ==========================================
    // 범주 관리 CRUD (다단계 계층 지원)
    // ==========================================

    fun addCategory(
        name: String,
        parentId: String?,
        rootCategory: RootProgressCategory,
        group: ProgressCategoryGroup,
        description: String = ""
    ) {
        val parentNode = parentId?.let { pid -> _categories.value.firstOrNull { it.id == pid } }
        val depth = if (parentNode != null) parentNode.depth + 1 else 0
        val newCategory = ProgressCategoryNode(
            id = "cat_" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            parentId = parentId,
            rootCategory = rootCategory,
            group = group,
            sortOrder = _categories.value.size,
            isUserDefined = true,
            isActive = true,
            description = description.trim(),
            depth = depth
        )
        _categories.value = _categories.value + newCategory
        persistToDisk()
    }

    fun updateCategory(node: ProgressCategoryNode) {
        _categories.value = _categories.value.map { if (it.id == node.id) node else it }
        persistToDisk()
    }

    fun deleteCategory(categoryId: String) {
        // 자식 노드까지 재귀적으로 함께 삭제
        val idsToDelete = mutableSetOf<String>()
        collectDescendantIds(categoryId, _categories.value, idsToDelete)
        idsToDelete.add(categoryId)

        _categories.value = _categories.value.filterNot { idsToDelete.contains(it.id) }
        // 학습 항목에서 삭제된 범주 연결 해제
        _learningItems.value = _learningItems.value.map { item ->
            item.copy(
                educationSourceIds = item.educationSourceIds.filterNot { idsToDelete.contains(it) },
                educationPersonIds = item.educationPersonIds.filterNot { idsToDelete.contains(it) },
                chapterIds = item.chapterIds.filterNot { idsToDelete.contains(it) },
                subjectId = if (idsToDelete.contains(item.subjectId)) null else item.subjectId,
                domainId = if (idsToDelete.contains(item.domainId)) null else item.domainId,
                learningTypeId = if (idsToDelete.contains(item.learningTypeId)) null else item.learningTypeId,
                learningStageId = if (idsToDelete.contains(item.learningStageId)) null else item.learningStageId,
                learningPurposeId = if (idsToDelete.contains(item.learningPurposeId)) null else item.learningPurposeId,
                relatedExamId = if (idsToDelete.contains(item.relatedExamId)) null else item.relatedExamId
            )
        }
        persistToDisk()
    }

    private fun collectDescendantIds(parentId: String, allNodes: List<ProgressCategoryNode>, outSet: MutableSet<String>) {
        val children = allNodes.filter { it.parentId == parentId }
        for (child in children) {
            outSet.add(child.id)
            collectDescendantIds(child.id, allNodes, outSet)
        }
    }

    // ==========================================
    // 학습 항목 관리 CRUD (9개 데이터 그룹)
    // ==========================================

    fun saveLearningItem(item: LearningProgressItem) {
        val currentList = _learningItems.value
        val index = currentList.indexOfFirst { it.id == item.id }
        val updatedList = if (index >= 0) {
            currentList.toMutableList().apply { this[index] = item.copy(updatedAt = System.currentTimeMillis()) }
        } else {
            currentList + item
        }
        _learningItems.value = updatedList
        persistToDisk()
    }

    fun deleteLearningItem(itemId: String) {
        _learningItems.value = _learningItems.value.filterNot { it.id == itemId }
        persistToDisk()
    }

    fun quickIncrementProgress(itemId: String, delta: Double = 1.0) {
        _learningItems.value = _learningItems.value.map { item ->
            if (item.id == itemId) {
                val newAmount = (item.completedAmount + delta).coerceIn(0.0, item.totalAmount.coerceAtLeast(1.0))
                val isDone = newAmount >= item.totalAmount && item.totalAmount > 0.0
                val newStatus = if (isDone) LearningItemStatus.COMPLETED else LearningItemStatus.IN_PROGRESS
                item.copy(
                    completedAmount = newAmount,
                    status = newStatus,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                item
            }
        }
        persistToDisk()
    }

    fun updateManualProgress(itemId: String, percent: Int) {
        _learningItems.value = _learningItems.value.map { item ->
            if (item.id == itemId) {
                val clamped = percent.coerceIn(0, 100)
                val newStatus = if (clamped >= 100) LearningItemStatus.COMPLETED else LearningItemStatus.IN_PROGRESS
                item.copy(
                    manualProgressPercent = clamped,
                    status = newStatus,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                item
            }
        }
        persistToDisk()
    }

    fun addStudyLog(
        itemId: String,
        amountStudied: Double,
        durationMinutes: Int,
        content: String,
        memo: String,
        applyToCompletedAmount: Boolean = true
    ) {
        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.KOREA).format(java.util.Date())
        val newLog = ProgressLogEntry(
            id = "log_" + UUID.randomUUID().toString().take(8),
            date = todayStr,
            amountStudied = amountStudied,
            studyDurationMinutes = durationMinutes,
            studyContent = content.trim(),
            memo = memo.trim(),
            createdAt = System.currentTimeMillis()
        )

        _learningItems.value = _learningItems.value.map { item ->
            if (item.id == itemId) {
                val newCompleted = if (applyToCompletedAmount) {
                    (item.completedAmount + amountStudied).coerceIn(0.0, item.totalAmount.coerceAtLeast(1.0))
                } else {
                    item.completedAmount
                }
                val isDone = newCompleted >= item.totalAmount && item.totalAmount > 0.0
                item.copy(
                    completedAmount = newCompleted,
                    status = if (isDone) LearningItemStatus.COMPLETED else item.status,
                    studyLogs = item.studyLogs + newLog,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                item
            }
        }
        persistToDisk()
    }

    // ==========================================
    // JSON 직렬화 & 역직렬화 헬퍼
    // ==========================================

    private fun categoryToJson(cat: ProgressCategoryNode): JSONObject = JSONObject().apply {
        put("id", cat.id)
        put("name", cat.name)
        cat.parentId?.let { put("parentId", it) }
        put("rootCategory", cat.rootCategory.name)
        put("group", cat.group.name)
        put("sortOrder", cat.sortOrder)
        put("isUserDefined", cat.isUserDefined)
        put("isActive", cat.isActive)
        put("description", cat.description)
        put("depth", cat.depth)
        cat.iconKey?.let { put("iconKey", it) }
    }

    private fun parseCategoryNode(obj: JSONObject): ProgressCategoryNode {
        val rootCatStr = obj.optString("rootCategory", RootProgressCategory.EDUCATION_INFO.name)
        val rootCat = runCatching { RootProgressCategory.valueOf(rootCatStr) }.getOrDefault(RootProgressCategory.EDUCATION_INFO)
        val groupStr = obj.optString("group", ProgressCategoryGroup.EDUCATION_SOURCE.name)
        val group = runCatching { ProgressCategoryGroup.valueOf(groupStr) }.getOrDefault(ProgressCategoryGroup.EDUCATION_SOURCE)

        return ProgressCategoryNode(
            id = obj.getString("id"),
            name = obj.getString("name"),
            parentId = if (obj.has("parentId") && !obj.isNull("parentId")) obj.getString("parentId") else null,
            rootCategory = rootCat,
            group = group,
            sortOrder = obj.optInt("sortOrder", 0),
            isUserDefined = obj.optBoolean("isUserDefined", false),
            isActive = obj.optBoolean("isActive", true),
            description = obj.optString("description", ""),
            depth = obj.optInt("depth", 0),
            iconKey = if (obj.has("iconKey") && !obj.isNull("iconKey")) obj.getString("iconKey") else null
        )
    }

    private fun learningItemToJson(item: LearningProgressItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("title", item.title)
        put("itemType", item.itemType.name)
        put("description", item.description)
        put("customIdentifier", item.customIdentifier)

        put("educationSourceIds", JSONArray(item.educationSourceIds))
        put("educationPersonIds", JSONArray(item.educationPersonIds))

        item.subjectId?.let { put("subjectId", it) }
        item.domainId?.let { put("domainId", it) }
        put("chapterIds", JSONArray(item.chapterIds))

        item.learningTypeId?.let { put("learningTypeId", it) }
        item.learningStageId?.let { put("learningStageId", it) }
        item.learningPurposeId?.let { put("learningPurposeId", it) }
        put("priority", item.priority.name)
        put("customCategory", item.customCategory)

        put("progressMode", item.progressMode.name)
        put("progressUnit", item.progressUnit)
        put("totalAmount", item.totalAmount)
        put("completedAmount", item.completedAmount)
        put("manualProgressPercent", item.manualProgressPercent)
        put("completionCondition", item.completionCondition)

        item.targetStartDate?.let { put("targetStartDate", it) }
        item.actualStartDate?.let { put("actualStartDate", it) }
        item.targetEndDate?.let { put("targetEndDate", it) }
        item.actualEndDate?.let { put("actualEndDate", it) }
        item.reviewDate?.let { put("reviewDate", it) }

        val logsArr = JSONArray()
        item.studyLogs.forEach { log ->
            logsArr.put(JSONObject().apply {
                put("id", log.id)
                put("date", log.date)
                put("amountStudied", log.amountStudied)
                put("studyDurationMinutes", log.studyDurationMinutes)
                put("studyContent", log.studyContent)
                put("resultSummary", log.resultSummary)
                put("memo", log.memo)
                put("createdAt", log.createdAt)
            })
        }
        put("studyLogs", logsArr)

        item.relatedExamId?.let { put("relatedExamId", it) }
        item.score?.let { put("score", it) }
        item.correctRatePercent?.let { put("correctRatePercent", it) }
        put("proficiencyLevel", item.proficiencyLevel.name)
        put("weakPoints", item.weakPoints)

        put("status", item.status.name)
        put("createdAt", item.createdAt)
        put("updatedAt", item.updatedAt)
        put("isArchived", item.isArchived)
        put("memo", item.memo)

        put("relatedItemIds", JSONArray(item.relatedItemIds))
    }

    private fun parseLearningItem(obj: JSONObject): LearningProgressItem {
        val itemTypeStr = obj.optString("itemType", ProgressItemType.COURSE.name)
        val itemType = runCatching { ProgressItemType.valueOf(itemTypeStr) }.getOrDefault(ProgressItemType.COURSE)
        val priorityStr = obj.optString("priority", LearningPriority.NORMAL.name)
        val priority = runCatching { LearningPriority.valueOf(priorityStr) }.getOrDefault(LearningPriority.NORMAL)
        val modeStr = obj.optString("progressMode", ProgressMetricMode.QUANTITY.name)
        val mode = runCatching { ProgressMetricMode.valueOf(modeStr) }.getOrDefault(ProgressMetricMode.QUANTITY)
        val statusStr = obj.optString("status", LearningItemStatus.IN_PROGRESS.name)
        val status = runCatching { LearningItemStatus.valueOf(statusStr) }.getOrDefault(LearningItemStatus.IN_PROGRESS)
        val profStr = obj.optString("proficiencyLevel", ProficiencyLevel.NOT_SET.name)
        val prof = runCatching { ProficiencyLevel.valueOf(profStr) }.getOrDefault(ProficiencyLevel.NOT_SET)

        val srcArr = obj.optJSONArray("educationSourceIds") ?: JSONArray()
        val sources = (0 until srcArr.length()).map { srcArr.getString(it) }

        val personArr = obj.optJSONArray("educationPersonIds") ?: JSONArray()
        val persons = (0 until personArr.length()).map { personArr.getString(it) }

        val chArr = obj.optJSONArray("chapterIds") ?: JSONArray()
        val chapters = (0 until chArr.length()).map { chArr.getString(it) }

        val relatedArr = obj.optJSONArray("relatedItemIds") ?: JSONArray()
        val related = (0 until relatedArr.length()).map { relatedArr.getString(it) }

        val logsArr = obj.optJSONArray("studyLogs") ?: JSONArray()
        val logs = (0 until logsArr.length()).map { i ->
            val lObj = logsArr.getJSONObject(i)
            ProgressLogEntry(
                id = lObj.getString("id"),
                date = lObj.getString("date"),
                amountStudied = lObj.optDouble("amountStudied", 0.0),
                studyDurationMinutes = lObj.optInt("studyDurationMinutes", 0),
                studyContent = lObj.optString("studyContent", ""),
                resultSummary = lObj.optString("resultSummary", ""),
                memo = lObj.optString("memo", ""),
                createdAt = lObj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        return LearningProgressItem(
            id = obj.getString("id"),
            title = obj.getString("title"),
            itemType = itemType,
            description = obj.optString("description", ""),
            customIdentifier = obj.optString("customIdentifier", ""),
            educationSourceIds = sources,
            educationPersonIds = persons,
            subjectId = if (obj.has("subjectId") && !obj.isNull("subjectId")) obj.getString("subjectId") else null,
            domainId = if (obj.has("domainId") && !obj.isNull("domainId")) obj.getString("domainId") else null,
            chapterIds = chapters,
            learningTypeId = if (obj.has("learningTypeId") && !obj.isNull("learningTypeId")) obj.getString("learningTypeId") else null,
            learningStageId = if (obj.has("learningStageId") && !obj.isNull("learningStageId")) obj.getString("learningStageId") else null,
            learningPurposeId = if (obj.has("learningPurposeId") && !obj.isNull("learningPurposeId")) obj.getString("learningPurposeId") else null,
            priority = priority,
            customCategory = obj.optString("customCategory", ""),
            progressMode = mode,
            progressUnit = obj.optString("progressUnit", "강"),
            totalAmount = obj.optDouble("totalAmount", 40.0),
            completedAmount = obj.optDouble("completedAmount", 0.0),
            manualProgressPercent = obj.optInt("manualProgressPercent", 0),
            completionCondition = obj.optString("completionCondition", ""),
            targetStartDate = if (obj.has("targetStartDate") && !obj.isNull("targetStartDate")) obj.getString("targetStartDate") else null,
            actualStartDate = if (obj.has("actualStartDate") && !obj.isNull("actualStartDate")) obj.getString("actualStartDate") else null,
            targetEndDate = if (obj.has("targetEndDate") && !obj.isNull("targetEndDate")) obj.getString("targetEndDate") else null,
            actualEndDate = if (obj.has("actualEndDate") && !obj.isNull("actualEndDate")) obj.getString("actualEndDate") else null,
            reviewDate = if (obj.has("reviewDate") && !obj.isNull("reviewDate")) obj.getString("reviewDate") else null,
            studyLogs = logs,
            relatedExamId = if (obj.has("relatedExamId") && !obj.isNull("relatedExamId")) obj.getString("relatedExamId") else null,
            score = if (obj.has("score") && !obj.isNull("score")) obj.getDouble("score") else null,
            correctRatePercent = if (obj.has("correctRatePercent") && !obj.isNull("correctRatePercent")) obj.getInt("correctRatePercent") else null,
            proficiencyLevel = prof,
            weakPoints = obj.optString("weakPoints", ""),
            status = status,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            isArchived = obj.optBoolean("isArchived", false),
            memo = obj.optString("memo", ""),
            relatedItemIds = related
        )
    }

    // ==========================================
    // 초기 5대 최상위 범주 및 기본 트리 프리셋
    // ==========================================

    private fun createDefaultCategories(): List<ProgressCategoryNode> {
        val list = mutableListOf<ProgressCategoryNode>()

        // Ⅰ. 교육 정보 > 1. 교육 출처
        list.add(ProgressCategoryNode("src_megastudy", "메가스터디", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_SOURCE, 1, false, true, "온라인 입시 플랫폼", 0))
        list.add(ProgressCategoryNode("src_daesung", "대성마이맥", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_SOURCE, 2, false, true, "온라인 입시 플랫폼", 0))
        list.add(ProgressCategoryNode("src_ebsi", "EBSi", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_SOURCE, 3, false, true, "수능 연계 교육 방송", 0))
        list.add(ProgressCategoryNode("src_sidae", "시대인재", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_SOURCE, 4, false, true, "단과 및 재수 종합 학원", 0))
        list.add(ProgressCategoryNode("src_sidae_daechi", "대치 본원", "src_sidae", RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_SOURCE, 5, false, true, "소속 지점", 1))

        // Ⅰ. 교육 정보 > 2. 교육 인력
        list.add(ProgressCategoryNode("per_hyun", "현우진", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_PERSON, 1, false, true, "수학 강사 / 저자", 0))
        list.add(ProgressCategoryNode("per_jung", "정승제", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_PERSON, 2, false, true, "수학 강사", 0))
        list.add(ProgressCategoryNode("per_kang", "강민철", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_PERSON, 3, false, true, "국어 강사", 0))
        list.add(ProgressCategoryNode("per_lee", "이명학", null, RootProgressCategory.EDUCATION_INFO, ProgressCategoryGroup.EDUCATION_PERSON, 4, false, true, "영어 강사", 0))

        // Ⅱ. 학습 자료 > 1. 강좌
        list.add(ProgressCategoryNode("res_online_course", "온라인 인강", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.COURSE_RESOURCE, 1, false, true, "인터넷 스트리밍 수강 강좌", 0))
        list.add(ProgressCategoryNode("res_offline_course", "현장 단과 강좌", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.COURSE_RESOURCE, 2, false, true, "학원 현장 수업", 0))

        // Ⅱ. 학습 자료 > 2. 교재
        list.add(ProgressCategoryNode("res_concept_book", "개념서", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.BOOK_RESOURCE, 1, false, true, "개념 확립 및 기본 교재", 0))
        list.add(ProgressCategoryNode("res_suheung_book", "수험서 / 연계교재", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.BOOK_RESOURCE, 2, false, true, "EBS 수능특강·수능완성 등", 0))

        // Ⅱ. 학습 자료 > 3. 문제 자료
        list.add(ProgressCategoryNode("res_past_exam", "기출문제집", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.PROBLEM_RESOURCE, 1, false, true, "평가원 및 교육청 기출 자료", 0))
        list.add(ProgressCategoryNode("res_mock_paper", "실전 모의고사", null, RootProgressCategory.LEARNING_RESOURCE, ProgressCategoryGroup.PROBLEM_RESOURCE, 2, false, true, "봉투 모의고사 및 회차별 시험지", 0))

        // Ⅲ. 학습 분류 > 1. 과목
        list.add(ProgressCategoryNode("subj_korean", "국어", null, RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.SUBJECT, 1, false, true, "국어 교과", 0))
        list.add(ProgressCategoryNode("subj_math", "수학", null, RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.SUBJECT, 2, false, true, "수학 교과", 0))
        list.add(ProgressCategoryNode("subj_english", "영어", null, RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.SUBJECT, 3, false, true, "영어 교과", 0))
        list.add(ProgressCategoryNode("subj_history", "한국사", null, RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.SUBJECT, 4, false, true, "한국사 교과", 0))
        list.add(ProgressCategoryNode("subj_science", "탐구(과학/사회)", null, RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.SUBJECT, 5, false, true, "선택 탐구 과목", 0))

        // Ⅲ. 학습 분류 > 2. 영역 (과목 하위 또는 영역 독립)
        list.add(ProgressCategoryNode("dom_reading", "독서", "subj_korean", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_DOMAIN, 1, false, true, "비문학 독해 영역", 1))
        list.add(ProgressCategoryNode("dom_lit", "문학", "subj_korean", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_DOMAIN, 2, false, true, "현대시·고전시가·산문 문학 영역", 1))
        list.add(ProgressCategoryNode("dom_math2", "수학Ⅱ", "subj_math", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_DOMAIN, 1, false, true, "함수의 극한, 미분, 적분", 1))
        list.add(ProgressCategoryNode("dom_calc", "미적분", "subj_math", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_DOMAIN, 2, false, true, "선택 심화 미적분", 1))

        // Ⅲ. 학습 분류 > 3. 단원 (다단계 트리: 수학Ⅱ -> 미분 -> 도함수)
        list.add(ProgressCategoryNode("ch_math2_limit", "1단원. 함수의 극한과 연속", "dom_math2", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_CHAPTER, 1, false, true, "대단원 1", 2))
        list.add(ProgressCategoryNode("ch_math2_diff", "2단원. 다항함수의 미분법", "dom_math2", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_CHAPTER, 2, false, true, "대단원 2", 2))
        list.add(ProgressCategoryNode("ch_math2_diff_sub1", "2-1. 미분계수와 도함수", "ch_math2_diff", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_CHAPTER, 1, false, true, "중단원 1", 3))
        list.add(ProgressCategoryNode("ch_math2_diff_sub2", "2-2. 도함수의 활용 (극대·극소, 그래프)", "ch_math2_diff", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_CHAPTER, 2, false, true, "중단원 2", 3))
        list.add(ProgressCategoryNode("ch_math2_int", "3단원. 다항함수의 적분법", "dom_math2", RootProgressCategory.LEARNING_TAXONOMY, ProgressCategoryGroup.LEARNING_CHAPTER, 3, false, true, "대단원 3", 2))

        // Ⅳ. 학습 방식 > 1. 유형 / 2. 단계 / 3. 목적
        list.add(ProgressCategoryNode("mth_lecture", "강의 수강", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_TYPE, 1, false, true, "인강 및 강의 청취", 0))
        list.add(ProgressCategoryNode("mth_problem", "문제 풀이", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_TYPE, 2, false, true, "문항 자율 풀이", 0))
        list.add(ProgressCategoryNode("mth_review", "오답 정리 및 복습", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_TYPE, 3, false, true, "오답 노트 및 취약점 분석", 0))

        list.add(ProgressCategoryNode("stg_concept", "개념 완성", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_STAGE, 1, false, true, "원리 및 기초 개념 이해", 0))
        list.add(ProgressCategoryNode("stg_advanced", "심화 학습", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_STAGE, 2, false, true, "고난도 및 킬러·준킬러 대비", 0))
        list.add(ProgressCategoryNode("stg_real", "실전 모의", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_STAGE, 3, false, true, "시간 안배 실전 연습", 0))

        list.add(ProgressCategoryNode("prp_understand", "개념 이해", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_PURPOSE, 1, false, true, "이론과 공식 증명 습득", 0))
        list.add(ProgressCategoryNode("prp_weak", "취약점 보완", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_PURPOSE, 2, false, true, "반복 오답 유형 극복", 0))
        list.add(ProgressCategoryNode("prp_exam", "수능 실전 대비", null, RootProgressCategory.LEARNING_METHOD, ProgressCategoryGroup.LEARNING_PURPOSE, 3, false, true, "대학수학능력시험 목표", 0))

        // Ⅴ. 평가 관리
        list.add(ProgressCategoryNode("ev_csat", "대학수학능력시험", null, RootProgressCategory.ASSESSMENT, ProgressCategoryGroup.EXAM_KIND, 1, false, true, "본수능 시험", 0))
        list.add(ProgressCategoryNode("ev_mock_eval", "평가원 모의평가 (6월·9월)", null, RootProgressCategory.ASSESSMENT, ProgressCategoryGroup.EXAM_KIND, 2, false, true, "한국교육과정평가원 주관", 0))
        list.add(ProgressCategoryNode("ev_hakpyung", "전국연합학력평가", null, RootProgressCategory.ASSESSMENT, ProgressCategoryGroup.EXAM_KIND, 3, false, true, "시도 교육청 주관", 0))

        return list
    }

    private fun createDefaultLearningItems(): List<LearningProgressItem> {
        val now = System.currentTimeMillis()
        val item1 = LearningProgressItem(
            id = "item_neuron_math2",
            title = "뉴런 수학Ⅱ (개념+심화)",
            itemType = ProgressItemType.COURSE,
            description = "실전 개념과 도함수 활용 집중 완성 강좌",
            customIdentifier = "MATH2-NEURON-2026",
            educationSourceIds = listOf("src_megastudy"),
            educationPersonIds = listOf("per_hyun"),
            subjectId = "subj_math",
            domainId = "dom_math2",
            chapterIds = listOf("ch_math2_diff", "ch_math2_diff_sub1", "ch_math2_diff_sub2"),
            learningTypeId = "mth_lecture",
            learningStageId = "stg_advanced",
            learningPurposeId = "prp_understand",
            priority = LearningPriority.HIGH,
            progressMode = ProgressMetricMode.QUANTITY,
            progressUnit = "강",
            totalAmount = 40.0,
            completedAmount = 18.0,
            completionCondition = "40강 전강 완강 및 필수 문제 2회 복습",
            targetStartDate = "2026-11-20",
            actualStartDate = "2026-11-20",
            targetEndDate = "2027-01-15",
            proficiencyLevel = ProficiencyLevel.GROWING,
            weakPoints = "삼차함수 비율 관계 및 접선의 개수 판정",
            status = LearningItemStatus.IN_PROGRESS,
            createdAt = now - 86400000L * 7,
            updatedAt = now,
            studyLogs = listOf(
                ProgressLogEntry("log_1", "2026-12-10", 2.0, 80, "미분계수의 정의 및 평균변화율", "개념 숙지 완료"),
                ProgressLogEntry("log_2", "2026-12-11", 3.0, 110, "도함수 공식과 곱의 미분법", "예제 풀이 완료"),
                ProgressLogEntry("log_3", "2026-12-12", 1.0, 40, "접선의 방정식 기초", "숙제 5문항 해결")
            )
        )

        val item2 = LearningProgressItem(
            id = "item_ebs_lit",
            title = "EBS 수능특강 문학",
            itemType = ProgressItemType.BOOK,
            description = "수능 필수 연계 교재 전 지문 분석 및 선지 분석",
            customIdentifier = "EBS-LIT-2026",
            educationSourceIds = listOf("src_ebsi"),
            educationPersonIds = listOf("per_kang"),
            subjectId = "subj_korean",
            domainId = "dom_lit",
            chapterIds = emptyList(),
            learningTypeId = "mth_problem",
            learningStageId = "stg_concept",
            learningPurposeId = "prp_exam",
            priority = LearningPriority.NORMAL,
            progressMode = ProgressMetricMode.QUANTITY,
            progressUnit = "쪽",
            totalAmount = 260.0,
            completedAmount = 145.0,
            completionCondition = "전 단원 수록 작품 주제 정리 완료",
            targetStartDate = "2026-11-25",
            actualStartDate = "2026-11-25",
            targetEndDate = "2027-01-31",
            proficiencyLevel = ProficiencyLevel.PROFICIENT,
            status = LearningItemStatus.IN_PROGRESS,
            createdAt = now - 86400000L * 10,
            updatedAt = now
        )

        val item3 = LearningProgressItem(
            id = "item_physics1_past",
            title = "물리학Ⅰ 5개년 기출 300제",
            itemType = ProgressItemType.WORKBOOK,
            description = "역학과 에너지, 전자기장 준킬러 집중 훈련",
            customIdentifier = "PHY1-PAST-300",
            educationSourceIds = listOf("src_daesung"),
            educationPersonIds = emptyList(),
            subjectId = "subj_science",
            domainId = null,
            chapterIds = emptyList(),
            learningTypeId = "mth_problem",
            learningStageId = "stg_real",
            learningPurposeId = "prp_weak",
            priority = LearningPriority.NORMAL,
            progressMode = ProgressMetricMode.QUANTITY,
            progressUnit = "문항",
            totalAmount = 300.0,
            completedAmount = 72.0,
            completionCondition = "틀린 문항 오답 노트 작성",
            proficiencyLevel = ProficiencyLevel.GROWING,
            status = LearningItemStatus.IN_PROGRESS,
            createdAt = now - 86400000L * 4,
            updatedAt = now
        )

        return listOf(item1, item2, item3)
    }

    companion object {
        @Volatile
        private var instance: ProgressManagementRepository? = null

        fun getInstance(context: Context): ProgressManagementRepository {
            return instance ?: synchronized(this) {
                instance ?: ProgressManagementRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
