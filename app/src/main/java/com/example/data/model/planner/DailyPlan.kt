package com.example.data.model.planner

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * 일일 플래너(Day Planner) 날짜별 저장 모델.
 *
 * - v23+: 시간표는 과목 인덱스 격자(`timeGrid`, 폐기) 대신 [timeBlocksJson]의 블록 리스트로 저장합니다.
 * - 하루 1장(`planIndex = 0`)을 기본으로 사용합니다.
 */
@Entity(
    tableName = "daily_plans",
    indices = [Index(value = ["year", "month", "day", "planIndex"], unique = true)]
)
data class DailyPlanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val year: Int,
    val month: Int,
    val day: Int,
    val planIndex: Int = 0,
    val ddayText: String = "",
    val playlist: String = "",
    val tasksJson: String = "[]",
    val timeGrid: String = "",
    val timeBlocksJson: String = "[]",
    val resolutionsJson: String = "[]",
    val memo: String = "",
    val updatedAt: Long = 0L
)

/**
 * 일일 플랜 할 일(TASK) 칸에 담긴 개별 항목의 데이터 레벨 구조화 정보.
 */
data class DayTaskEntry(
    val materialId: String = "",
    val linkedMaterialId: String? = null,
    val linkedMaterialIds: List<String> = emptyList(),
    val seasonId: String? = null,
    val linkedSeasonId: String? = null,
    val seasonName: String = "",
    val displayTitle: String = "",
    val materialType: String = "",
    val isCombinedCourseBook: Boolean = false
) {
    /** 연계된 모든 교재/자료 ID 목록 (단일 `linkedMaterialId`와 다중 `linkedMaterialIds` 통합) */
    val allLinkedMaterialIds: List<String>
        get() = (listOfNotNull(linkedMaterialId?.takeIf { it.isNotBlank() }) +
            linkedMaterialIds.filter { it.isNotBlank() }).distinct()

    /** 주 자료 + 모든 연계 자료 ID 집합 */
    val allMaterialIds: List<String>
        get() = (listOfNotNull(materialId.takeIf { it.isNotBlank() }) + allLinkedMaterialIds).distinct()
}

data class DayTask(
    val id: String = "",
    val category: String = "",
    val task: String = "",
    val done: Boolean = false,
    val entries: List<DayTaskEntry> = emptyList(),
    val chipColorHexes: Map<String, String> = emptyMap(),
    val chipColorTokenIds: Map<String, String> = emptyMap(),
    val chipColorUserFixed: Set<String> = emptySet(),
    val targetAmount: Int = 0,
    val targetUnit: String = "",
    val targetMinutes: Int = 0,
    val linkedRecordId: String? = null,
    val memo: String = "",
    val originRoutineId: Long? = null,
    val isImportant: Boolean = false
) {
    val isBlank: Boolean
        get() = category.isBlank() &&
            task.isBlank() &&
            !done &&
            !isImportant &&
            entries.isEmpty() &&
            targetAmount <= 0 &&
            targetMinutes <= 0 &&
            linkedRecordId.isNullOrBlank() &&
            memo.isBlank()

    val hasExtendedMeta: Boolean
        get() = targetAmount > 0 || targetMinutes > 0 || !linkedRecordId.isNullOrBlank() || memo.isNotBlank()
}

/**
 * 일일 플래너 CATEGORY/TASK에서 파생된 시간표 칠하기용 칩 (U1: TASK 항목마다 생성, 연계 강좌+교재는 1개).
 */
data class StudyChip(
    val chipKey: String,
    val taskId: String,
    val chipIndex: Int,
    val label: String,
    val categoryName: String = "",
    val colorHex: String = "#3578C7",
    val entry: DayTaskEntry? = null,
    val colorTokenId: String? = null,
    val isUserFixedColor: Boolean = false
)

/**
 * 시간표(05:00~다음 날 05:00, 10분 단위 0..143)에 배정된 연속 학습 블록 = 학습 플랜 1개.
 */
data class StudyBlock(
    val id: String,
    val taskId: String,
    val chipIndex: Int,
    val label: String,
    val categoryName: String = "",
    val colorHex: String = "#3578C7",
    val startCell: Int,
    val lengthCells: Int,
    val done: Boolean = false,
    val entry: DayTaskEntry? = null,
    val colorTokenId: String? = null,
    val isUserFixedColor: Boolean = false,
    val originRoutineId: Long? = null
) {
    val chipKey: String get() = "${taskId}::${chipIndex}"
    val endCellExclusive: Int get() = (startCell + lengthCells).coerceAtMost(DayPlan.GRID_SIZE)
    val targetMinutes: Int get() = lengthCells.coerceAtLeast(1) * DayPlan.MINUTES_PER_CELL
    val targetSeconds: Long get() = targetMinutes * 60L

    fun containsCell(cell: Int): Boolean = cell in startCell until endCellExclusive

    fun toStudyChip(): StudyChip = StudyChip(
        chipKey = chipKey,
        taskId = taskId,
        chipIndex = chipIndex,
        label = label,
        categoryName = categoryName,
        colorHex = colorHex,
        entry = entry,
        colorTokenId = colorTokenId,
        isUserFixedColor = isUserFixedColor
    )
}

data class DayResolution(
    val text: String = "",
    val done: Boolean = false
) {
    val isBlank: Boolean get() = text.isBlank() && !done
}

/**
 * 화면/뷰모델이 다루는 일일 플래너 도메인 모델.
 */
data class DayPlan(
    val date: PlannerDate,
    val planIndex: Int = 0,
    val ddayText: String = "",
    val playlist: String = "",
    val tasks: List<DayTask> = List(TASK_ROWS) { DayTask() },
    val blocks: List<StudyBlock> = emptyList(),
    val resolutions: List<DayResolution> = List(RESOLUTION_ROWS) { DayResolution() },
    val memo: String = ""
) {
    val isBlank: Boolean
        get() = ddayText.isBlank() &&
            playlist.isBlank() &&
            memo.isBlank() &&
            tasks.all { it.isBlank } &&
            resolutions.all { it.isBlank } &&
            blocks.isEmpty()

    /** 배정된 블록 칸 수 합계 × 10분 */
    val studyMinutes: Int
        get() = blocks.sumOf { it.lengthCells.coerceAtLeast(0) } * MINUTES_PER_CELL

    /** 실제 내용이 입력된 할 일 목록 */
    val nonBlankTasks: List<DayTask>
        get() = tasks.filter { !it.isBlank }

    val nonBlankTaskCount: Int
        get() = nonBlankTasks.size

    val completedTaskCount: Int
        get() = nonBlankTasks.count { it.done }

    /** 일일 항목 중 별표(중요 일정)가 켜진 항목이 1건 이상 있는지 여부 */
    val hasImportantTask: Boolean
        get() = tasks.any { it.isImportant && (!it.category.isBlank() || !it.task.isBlank() || it.isImportant) }

    /**
     * 일일 플랜 달성률 (체크된 할 일 ÷ 전체 할 일 × 100).
     * 할 일이 0건이면 null을 반환해 달성률 표시를 숨깁니다.
     */
    val achievementPercent: Int?
        get() {
            val total = nonBlankTaskCount
            if (total <= 0) return null
            return ((completedTaskCount * 100f) / total.toFloat()).toInt().coerceIn(0, 100)
        }

    fun minutesForChip(chipKey: String): Int =
        blocks.filter { it.chipKey == chipKey }.sumOf { it.lengthCells.coerceAtLeast(0) } * MINUTES_PER_CELL

    fun minutesForCategory(categoryName: String): Int {
        val target = categoryName.trim()
        if (target.isEmpty()) return 0
        return blocks.filter { it.categoryName.equals(target, ignoreCase = true) }
            .sumOf { it.lengthCells.coerceAtLeast(0) } * MINUTES_PER_CELL
    }

    fun toEntity(id: Long = 0L, now: Long = System.currentTimeMillis()): DailyPlanEntity =
        DailyPlanEntity(
            id = id,
            year = date.year,
            month = date.month,
            day = date.day,
            planIndex = planIndex,
            ddayText = ddayText,
            playlist = playlist,
            tasksJson = encodeTasks(tasks),
            timeGrid = "",
            timeBlocksJson = encodeBlocks(blocks),
            resolutionsJson = encodeResolutions(resolutions),
            memo = memo,
            updatedAt = now
        )

    companion object {
        const val TASK_ROWS = 15
        const val RESOLUTION_ROWS = 4
        const val GRID_HOURS = 24
        const val GRID_COLUMNS = 6
        const val GRID_SIZE = GRID_HOURS * GRID_COLUMNS
        const val GRID_START_HOUR = 5
        const val MINUTES_PER_CELL = 10

        fun blank(date: PlannerDate, planIndex: Int = 0): DayPlan = DayPlan(date = date, planIndex = planIndex)

        /** 격자 행(0..23)의 12시간제 표시값: 5,6,…,12,1,…,12,1,…,4 */
        fun hourLabel(row: Int): Int {
            val hour24 = (GRID_START_HOUR + row) % 24
            val h = hour24 % 12
            return if (h == 0) 12 else h
        }

        /** 셀 인덱스(0..143) -> 24시간 기준 시:분 포맷("HH:mm"), end=true이고 144이면 "다음날 05:00" 또는 "05:00" */
        fun formatCellTime(cellIndex: Int): String {
            val safe = cellIndex.coerceIn(0, GRID_SIZE)
            val totalMinutes = (GRID_START_HOUR * 60 + safe * MINUTES_PER_CELL) % (24 * 60)
            val h = totalMinutes / 60
            val m = totalMinutes % 60
            return String.format(java.util.Locale.US, "%02d:%02d", h, m)
        }

        fun formatBlockTimeRange(startCell: Int, lengthCells: Int): String {
            val end = (startCell + lengthCells.coerceAtLeast(1)).coerceAtMost(GRID_SIZE)
            return "${formatCellTime(startCell)} ~ ${formatCellTime(end)}"
        }

        fun formatBlockTimeRange(block: StudyBlock): String =
            formatBlockTimeRange(block.startCell, block.lengthCells)

        fun fromEntity(entity: DailyPlanEntity): DayPlan = DayPlan(
            date = PlannerDate(entity.year, entity.month, entity.day),
            planIndex = entity.planIndex,
            ddayText = entity.ddayText,
            playlist = entity.playlist,
            tasks = decodeTasks(entity.tasksJson),
            blocks = decodeBlocks(entity.timeBlocksJson),
            resolutions = decodeResolutions(entity.resolutionsJson),
            memo = entity.memo
        )

        fun encodeTaskEntry(entry: DayTaskEntry): JSONObject = JSONObject().apply {
            put("mid", entry.materialId)
            put("sn", entry.seasonName)
            put("dt", entry.displayTitle)
            put("mt", entry.materialType)
            put("cb", entry.isCombinedCourseBook)
            val allLinked = entry.allLinkedMaterialIds
            allLinked.firstOrNull()?.let { put("lmid", it) }
            if (allLinked.size > 1) {
                put("lmids", JSONArray(allLinked))
            }
            entry.seasonId?.takeIf { it.isNotBlank() }?.let { put("sid", it) }
            entry.linkedSeasonId?.takeIf { it.isNotBlank() }?.let { put("lsid", it) }
        }

        fun decodeTaskEntry(eo: JSONObject): DayTaskEntry {
            val primaryLinkedId = eo.optString("lmid", "").takeIf { it.isNotBlank() }
            val multiLinkedArr = eo.optJSONArray("lmids")
            val linkedIds = if (multiLinkedArr != null) {
                List(multiLinkedArr.length()) { j -> multiLinkedArr.optString(j, "") }
                    .filter { it.isNotBlank() }
            } else {
                listOfNotNull(primaryLinkedId)
            }
            return DayTaskEntry(
                materialId = eo.optString("mid", ""),
                linkedMaterialId = primaryLinkedId ?: linkedIds.firstOrNull(),
                linkedMaterialIds = linkedIds,
                seasonId = eo.optString("sid", "").takeIf { it.isNotBlank() },
                linkedSeasonId = eo.optString("lsid", "").takeIf { it.isNotBlank() },
                seasonName = eo.optString("sn", ""),
                displayTitle = eo.optString("dt", ""),
                materialType = eo.optString("mt", ""),
                isCombinedCourseBook = eo.optBoolean("cb", false)
            )
        }

        fun encodeTasks(tasks: List<DayTask>): String {
            val arr = JSONArray()
            tasks.forEach { t ->
                val obj = JSONObject()
                    .put("c", t.category)
                    .put("t", t.task)
                    .put("d", t.done)
                if (t.id.isNotBlank()) {
                    obj.put("i", t.id)
                }
                if (t.entries.isNotEmpty()) {
                    val entriesArr = JSONArray()
                    t.entries.forEach { entry -> entriesArr.put(encodeTaskEntry(entry)) }
                    obj.put("e", entriesArr)
                }
                if (t.chipColorHexes.isNotEmpty()) {
                    val cMap = JSONObject()
                    t.chipColorHexes.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) cMap.put(k, v) }
                    if (cMap.length() > 0) obj.put("cMap", cMap)
                }
                if (t.chipColorTokenIds.isNotEmpty()) {
                    val tMap = JSONObject()
                    t.chipColorTokenIds.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) tMap.put(k, v) }
                    if (tMap.length() > 0) obj.put("tMap", tMap)
                }
                if (t.chipColorUserFixed.isNotEmpty()) {
                    obj.put("uSet", JSONArray(t.chipColorUserFixed.filter { it.isNotBlank() }))
                }
                if (t.targetAmount > 0) obj.put("ta", t.targetAmount)
                if (t.targetUnit.isNotBlank()) obj.put("tu", t.targetUnit)
                if (t.targetMinutes > 0) obj.put("tm", t.targetMinutes)
                t.linkedRecordId?.takeIf { it.isNotBlank() }?.let { obj.put("lr", it) }
                if (t.memo.isNotBlank()) obj.put("m", t.memo)
                t.originRoutineId?.let { obj.put("ori", it) }
                if (t.isImportant) obj.put("imp", true)
                arr.put(obj)
            }
            return arr.toString()
        }

        fun decodeTasks(json: String): List<DayTask> {
            val parsed = runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    val entriesArr = o.optJSONArray("e")
                    val entries = if (entriesArr != null) {
                        List(entriesArr.length()) { idx -> decodeTaskEntry(entriesArr.getJSONObject(idx)) }
                    } else {
                        emptyList()
                    }
                    val cMapObj = o.optJSONObject("cMap")
                    val cMap = if (cMapObj != null) {
                        buildMap {
                            val keys = cMapObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = cMapObj.optString(k, "")
                                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                            }
                        }
                    } else {
                        emptyMap()
                    }
                    val tMapObj = o.optJSONObject("tMap")
                    val tMap = if (tMapObj != null) {
                        buildMap {
                            val keys = tMapObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = tMapObj.optString(k, "")
                                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                            }
                        }
                    } else {
                        emptyMap()
                    }
                    val uSetArr = o.optJSONArray("uSet")
                    val uSet = if (uSetArr != null) {
                        buildSet {
                            for (idx in 0 until uSetArr.length()) {
                                val key = uSetArr.optString(idx, "")
                                if (key.isNotBlank()) add(key)
                            }
                        }
                    } else {
                        emptySet()
                    }
                    val originRoutineId = if (o.has("ori") && !o.isNull("ori")) o.optLong("ori", -1L).takeIf { it > 0L } else null
                    DayTask(
                        id = o.optString("i", ""),
                        category = o.optString("c", ""),
                        task = o.optString("t", ""),
                        done = o.optBoolean("d", false),
                        entries = entries,
                        chipColorHexes = cMap,
                        chipColorTokenIds = tMap,
                        chipColorUserFixed = uSet,
                        targetAmount = o.optInt("ta", 0).coerceAtLeast(0),
                        targetUnit = o.optString("tu", ""),
                        targetMinutes = o.optInt("tm", 0).coerceAtLeast(0),
                        linkedRecordId = o.optString("lr", "").takeIf { it.isNotBlank() },
                        memo = o.optString("m", ""),
                        originRoutineId = originRoutineId,
                        isImportant = o.optBoolean("imp", false)
                    )
                }
            }.getOrDefault(emptyList())
            return if (parsed.size >= TASK_ROWS) {
                parsed
            } else {
                parsed + List(TASK_ROWS - parsed.size) { DayTask() }
            }
        }

        fun encodeBlocks(blocks: List<StudyBlock>): String {
            val arr = JSONArray()
            blocks.forEach { b ->
                val obj = JSONObject()
                    .put("id", b.id)
                    .put("taskId", b.taskId)
                    .put("chipIndex", b.chipIndex)
                    .put("label", b.label)
                    .put("cat", b.categoryName)
                    .put("col", b.colorHex)
                    .put("start", b.startCell)
                    .put("len", b.lengthCells)
                    .put("done", b.done)
                b.colorTokenId?.takeIf { it.isNotBlank() }?.let { obj.put("colTok", it) }
                if (b.isUserFixedColor) obj.put("colFix", true)
                b.entry?.let { obj.put("e", encodeTaskEntry(it)) }
                b.originRoutineId?.let { obj.put("ori", it) }
                arr.put(obj)
            }
            return arr.toString()
        }

        fun decodeBlocks(json: String): List<StudyBlock> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id", "").trim()
                        val start = o.optInt("start", -1)
                        val len = o.optInt("len", 0)
                        if (id.isEmpty() || start !in 0 until GRID_SIZE || len <= 0) continue
                        val safeLen = len.coerceAtMost(GRID_SIZE - start)
                        val entryObj = o.optJSONObject("e")
                        val originRoutineId = if (o.has("ori") && !o.isNull("ori")) o.optLong("ori", -1L).takeIf { it > 0L } else null
                        add(
                            StudyBlock(
                                id = id,
                                taskId = o.optString("taskId", ""),
                                chipIndex = o.optInt("chipIndex", 0),
                                label = o.optString("label", ""),
                                categoryName = o.optString("cat", ""),
                                colorHex = o.optString("col", "#3578C7"),
                                startCell = start,
                                lengthCells = safeLen,
                                done = o.optBoolean("done", false),
                                entry = entryObj?.let(::decodeTaskEntry),
                                colorTokenId = o.optString("colTok", "").takeIf { it.isNotBlank() },
                                isUserFixedColor = o.optBoolean("colFix", false),
                                originRoutineId = originRoutineId
                            )
                        )
                    }
                }.sortedBy { it.startCell }
            }.getOrDefault(emptyList())
        }

        fun encodeResolutions(items: List<DayResolution>): String {
            val arr = JSONArray()
            items.forEach { r ->
                arr.put(JSONObject().put("t", r.text).put("d", r.done))
            }
            return arr.toString()
        }

        fun decodeResolutions(json: String): List<DayResolution> {
            val parsed = runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    DayResolution(text = o.optString("t", ""), done = o.optBoolean("d", false))
                }
            }.getOrDefault(emptyList())
            return padOrTrim(parsed, RESOLUTION_ROWS) { DayResolution() }
        }

        private fun <T> padOrTrim(list: List<T>, size: Int, blank: () -> T): List<T> = when {
            list.size == size -> list
            list.size > size -> list.take(size)
            else -> list + List(size - list.size) { blank() }
        }
    }
}
