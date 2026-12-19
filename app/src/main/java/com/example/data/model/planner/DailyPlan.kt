package com.example.data.model.planner

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * 일일 플래너(Day Planner) 날짜별 다중 플랜 저장 모델.
 *
 * - 날짜 + 플랜 순번(`year`,`month`,`day`,`planIndex`) 유일 인덱스로 같은 날짜에 여러 장의 일일 플랜을 보관합니다.
 * - 가변 길이 목록(할 일, 다짐)은 JSON 문자열로, 학습 시간 격자는 144자 문자열로 저장합니다.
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
    val resolutionsJson: String = "[]",
    val memo: String = "",
    val updatedAt: Long = 0L
)

/**
 * 일일 플랜 할 일(TASK) 칸에 담긴 개별 항목의 데이터 레벨 구조화 정보.
 *
 * 진도 관리에서는 시리즈·시즌을 한 자료 안에 묶어 관리하지만,
 * 일일 플랜에서는 시즌 단위(`seasonId`, `seasonName`)와 연계 강좌·교재
 * (`materialId`, `linkedMaterialId`, `isCombinedCourseBook`)를 개별 엔트리로 분리해 보관합니다.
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
}

data class DayTask(
    val category: String = "",
    val task: String = "",
    val done: Boolean = false,
    val entries: List<DayTaskEntry> = emptyList()
) {
    val isBlank: Boolean get() = category.isBlank() && task.isBlank() && !done && entries.isEmpty()
}

data class DayResolution(
    val text: String = "",
    val done: Boolean = false
) {
    val isBlank: Boolean get() = text.isBlank() && !done
}

/**
 * 화면/뷰모델이 다루는 일일 플래너 도메인 모델.
 *
 * 학습 시간 격자(`timeGrid`)는 [GRID_START_HOUR]시부터 24시간을 10분 단위 144칸으로 나눈 문자열이며,
 * 칸 하나가 [EMPTY_CELL]이면 비어 있고 `'0'..'5'`이면 해당 과목 인덱스로 칠해진 칸입니다.
 */
data class DayPlan(
    val date: PlannerDate,
    val planIndex: Int = 0,
    val ddayText: String = "",
    val playlist: String = "",
    val tasks: List<DayTask> = List(TASK_ROWS) { DayTask() },
    val timeGrid: String = EMPTY_GRID,
    val resolutions: List<DayResolution> = List(RESOLUTION_ROWS) { DayResolution() },
    val memo: String = ""
) {
    val isBlank: Boolean
        get() = ddayText.isBlank() &&
            playlist.isBlank() &&
            memo.isBlank() &&
            tasks.all { it.isBlank } &&
            resolutions.all { it.isBlank } &&
            timeGrid.all { it == EMPTY_CELL }

    /** 칠해진 칸 수 × 10분 */
    val studyMinutes: Int
        get() = timeGrid.count { it != EMPTY_CELL } * MINUTES_PER_CELL

    fun minutesForSubject(subjectIndex: Int): Int {
        val ch = subjectChar(subjectIndex)
        return timeGrid.count { it == ch } * MINUTES_PER_CELL
    }

    fun withCells(indices: Collection<Int>, value: Char): DayPlan {
        if (indices.isEmpty()) return this
        val chars = timeGrid.toCharArray()
        var changed = false
        indices.forEach { i ->
            if (i in chars.indices && chars[i] != value) {
                chars[i] = value
                changed = true
            }
        }
        return if (changed) copy(timeGrid = String(chars)) else this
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
            timeGrid = normalizeGrid(timeGrid),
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
        const val SUBJECT_COUNT = 6
        const val EMPTY_CELL = '.'
        val EMPTY_GRID: String = EMPTY_CELL.toString().repeat(GRID_SIZE)

        fun blank(date: PlannerDate, planIndex: Int = 0): DayPlan = DayPlan(date = date, planIndex = planIndex)

        fun subjectChar(subjectIndex: Int): Char = ('0' + subjectIndex.coerceIn(0, SUBJECT_COUNT - 1))

        /** 격자 행(0..23)의 12시간제 표시값: 5,6,…,12,1,…,12,1,…,4 */
        fun hourLabel(row: Int): Int {
            val hour24 = (GRID_START_HOUR + row) % 24
            val h = hour24 % 12
            return if (h == 0) 12 else h
        }

        fun normalizeGrid(raw: String): String = when {
            raw.length == GRID_SIZE -> raw
            raw.length > GRID_SIZE -> raw.substring(0, GRID_SIZE)
            else -> raw + EMPTY_CELL.toString().repeat(GRID_SIZE - raw.length)
        }

        fun fromEntity(entity: DailyPlanEntity): DayPlan = DayPlan(
            date = PlannerDate(entity.year, entity.month, entity.day),
            planIndex = entity.planIndex,
            ddayText = entity.ddayText,
            playlist = entity.playlist,
            tasks = decodeTasks(entity.tasksJson),
            timeGrid = normalizeGrid(entity.timeGrid),
            resolutions = decodeResolutions(entity.resolutionsJson),
            memo = entity.memo
        )

        fun encodeTasks(tasks: List<DayTask>): String {
            val arr = JSONArray()
            tasks.forEach { t ->
                val obj = JSONObject()
                    .put("c", t.category)
                    .put("t", t.task)
                    .put("d", t.done)
                if (t.entries.isNotEmpty()) {
                    val entriesArr = JSONArray()
                    t.entries.forEach { entry ->
                        val entryObj = JSONObject()
                            .put("mid", entry.materialId)
                            .put("sn", entry.seasonName)
                            .put("dt", entry.displayTitle)
                            .put("mt", entry.materialType)
                            .put("cb", entry.isCombinedCourseBook)
                        val allLinked = entry.allLinkedMaterialIds
                        allLinked.firstOrNull()?.let { entryObj.put("lmid", it) }
                        if (allLinked.size > 1) {
                            entryObj.put("lmids", JSONArray(allLinked))
                        }
                        entry.seasonId?.takeIf { it.isNotBlank() }?.let { entryObj.put("sid", it) }
                        entry.linkedSeasonId?.takeIf { it.isNotBlank() }?.let { entryObj.put("lsid", it) }
                        entriesArr.put(entryObj)
                    }
                    obj.put("e", entriesArr)
                }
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
                        List(entriesArr.length()) { idx ->
                            val eo = entriesArr.getJSONObject(idx)
                            val primaryLinkedId = eo.optString("lmid", "").takeIf { it.isNotBlank() }
                            val multiLinkedArr = eo.optJSONArray("lmids")
                            val linkedIds = if (multiLinkedArr != null) {
                                List(multiLinkedArr.length()) { j -> multiLinkedArr.optString(j, "") }
                                    .filter { it.isNotBlank() }
                            } else {
                                listOfNotNull(primaryLinkedId)
                            }
                            DayTaskEntry(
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
                    } else {
                        emptyList()
                    }
                    DayTask(
                        category = o.optString("c", ""),
                        task = o.optString("t", ""),
                        done = o.optBoolean("d", false),
                        entries = entries
                    )
                }
            }.getOrDefault(emptyList())
            return if (parsed.size >= TASK_ROWS) {
                parsed
            } else {
                parsed + List(TASK_ROWS - parsed.size) { DayTask() }
            }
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
