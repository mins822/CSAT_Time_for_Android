package com.example.ui.theme

import kotlin.math.abs

/**
 * 그래프 기반 자동 색상 배정 입력 노드.
 */
data class TaskColorNode(
    val taskId: String,
    val subject: String,
    val neighborIds: Set<String> = emptySet(),
    val savedColorHex: String? = null,
    val savedColorId: String? = null,
    val isUserFixed: Boolean = false
)

/**
 * 자동 색상 배정 결과 토큰.
 */
data class ResolvedTaskColor(
    val colorHex: String,
    val colorTokenId: String?,
    val isUserFixed: Boolean
)

/**
 * 사용자 지정 영역별 OKLCH 선호 범위.
 * - 국어: 노란색 계열
 * - 수학: 초록색 계열
 * - 영어: 주황 계열
 * - 한국사: 보라색 계열
 * - 과학탐구: 파란색 계열
 * - 사회탐구: 갈색 계열
 * - 제2외국어: 붉은 계열
 */
enum class SubjectColorFamily(
    val hueCenters: List<Double>,
    val representativeHex: String,
    val preferredMinChroma: Double = 0.07,
    val preferredMaxChroma: Double = 0.25,
    val preferredToneIndices: Set<Int> = setOf(0, 1, 2, 3)
) {
    KOREAN(
        hueCenters = listOf(92.0, 102.0),
        representativeHex = UnifiedServiceColors.SUBJECT_KOREAN_HEX,
        preferredMinChroma = 0.12,
        preferredMaxChroma = 0.22,
        preferredToneIndices = setOf(2, 3) // 밝고 선명한 노란색 (올리브·갈색 쏠림 방지)
    ),
    MATH(
        hueCenters = listOf(145.0, 162.0),
        representativeHex = UnifiedServiceColors.SUBJECT_MATH_HEX,
        preferredMinChroma = 0.11,
        preferredMaxChroma = 0.25,
        preferredToneIndices = setOf(0, 1, 2)
    ),
    ENGLISH(
        hueCenters = listOf(56.0, 68.0),
        representativeHex = UnifiedServiceColors.SUBJECT_ENGLISH_HEX,
        preferredMinChroma = 0.13,
        preferredMaxChroma = 0.25,
        preferredToneIndices = setOf(1, 2, 3) // 주황색 (어두운 갈색과 분리)
    ),
    KOREAN_HISTORY(
        hueCenters = listOf(296.0, 314.0),
        representativeHex = UnifiedServiceColors.SUBJECT_KOREAN_HISTORY_HEX,
        preferredMinChroma = 0.11,
        preferredMaxChroma = 0.25,
        preferredToneIndices = setOf(0, 1, 2)
    ),
    SCIENCE(
        hueCenters = listOf(244.0, 260.0),
        representativeHex = UnifiedServiceColors.SUBJECT_SCIENCE_HEX,
        preferredMinChroma = 0.11,
        preferredMaxChroma = 0.25,
        preferredToneIndices = setOf(0, 1, 2)
    ),
    SOCIAL(
        hueCenters = listOf(42.0, 56.0),
        representativeHex = UnifiedServiceColors.SUBJECT_SOCIAL_HEX,
        preferredMinChroma = 0.06,
        preferredMaxChroma = 0.11,
        preferredToneIndices = setOf(0, 1) // 차분한 갈색 (주황색과 분리)
    ),
    FOREIGN(
        hueCenters = listOf(16.0, 28.0),
        representativeHex = UnifiedServiceColors.SUBJECT_FOREIGN_HEX,
        preferredMinChroma = 0.13,
        preferredMaxChroma = 0.25,
        preferredToneIndices = setOf(0, 1, 2)
    )
}

/**
 * OKLCH 1,157개 후보 풀과 OKLab 색차를 활용한 TASK 칩 색상 자동 배정기.
 *
 * - 인접 색상과의 최소 거리(75%)와 상위 3개 평균 거리(25%)를 최우선 평가합니다.
 * - 과목 계열 보너스는 소량 가중치로만 부여하여, 같은 과목이 인접해도 명도·채도·보색/무채색을 활용해 확실히 구분합니다.
 * - 사용자 지정 색상(`isUserFixed = true`)과 충돌 없는 기존 저장 색상은 보존합니다.
 */
object TaskChipColorResolver {

    const val MIN_DISTANCE: Double = 0.055

    private const val NEAREST_WEIGHT = 0.75
    private const val AVERAGE_WEIGHT = 0.25
    private const val CONFLICT_PENALTY_FACTOR = 1.5
    private const val SUBJECT_BONUS_WEIGHT = 0.032
    private const val PREVIOUS_COLOR_BONUS = 0.015
    private const val STABLE_TIE_WEIGHT = 0.0001
    private const val MAX_REPAIR_PASSES = 2

    private val pool: List<TaskColorCandidate>
        get() = TaskColorPool.all()

    /**
     * 과목/할 일 텍스트에서 수능 영역 색상 계열을 판별합니다.
     * 주의: `한국사`는 `사회` 계열 키워드보다 먼저 검사해야 합니다.
     */
    fun matchSubjectFamily(rawText: String): SubjectColorFamily? {
        val n = rawText.trim()
        if (n.isEmpty()) return null
        return when {
            n.contains("한국사") || n.contains("Korean History", ignoreCase = true) ||
                n.contains("History", ignoreCase = true) -> SubjectColorFamily.KOREAN_HISTORY

            n.contains("제2외국어") || n.contains("외국어") || n.contains("한문") ||
                n.contains("중국어") || n.contains("일본어") || n.contains("프랑스어") ||
                n.contains("독일어") || n.contains("스페인어") || n.contains("러시아어") ||
                n.contains("아랍어") || n.contains("베트남어") || n.contains("Foreign", ignoreCase = true) ||
                n.contains("Hanja", ignoreCase = true) -> SubjectColorFamily.FOREIGN

            n.contains("국어") || n.contains("화법") || n.contains("독서") ||
                n.contains("언어와 매체") || n.contains("언매") || n.contains("문학") ||
                n.contains("비문학") || n.contains("Korean", ignoreCase = true) -> SubjectColorFamily.KOREAN

            n.contains("수학") || n.contains("미적분") || n.contains("기하") ||
                n.contains("확률") || n.contains("확통") || n.contains("수1") || n.contains("수2") ||
                n.contains("대수") || n.contains("Math", ignoreCase = true) -> SubjectColorFamily.MATH

            n.contains("영어") || n.contains("영독") || n.contains("듣기") ||
                n.contains("English", ignoreCase = true) -> SubjectColorFamily.ENGLISH

            n.contains("과학") || n.contains("과탐") || n.contains("탐구1") ||
                n.contains("물리") || n.contains("화학") || n.contains("생명") ||
                n.contains("생물") || n.contains("지구") || n.contains("Science", ignoreCase = true) ||
                n.contains("Physics", ignoreCase = true) || n.contains("Chemistry", ignoreCase = true) ||
                n.contains("Biology", ignoreCase = true) || n.contains("Elective 1", ignoreCase = true) ->
                SubjectColorFamily.SCIENCE

            n.contains("사회") || n.contains("사탐") || n.contains("탐구2") ||
                n.contains("윤리") || n.contains("생윤") || n.contains("윤사") ||
                n.contains("지리") || n.contains("한지") || n.contains("세지") ||
                n.contains("동아시아") || n.contains("세계사") || n.contains("정치") ||
                n.contains("정법") || n.contains("경제") || n.contains("사문") ||
                n.contains("사회문화") || n.contains("법과") || n.contains("Social", ignoreCase = true) ||
                n.contains("Elective 2", ignoreCase = true) -> SubjectColorFamily.SOCIAL

            else -> null
        }
    }

    /**
     * 단일 과목명 기준 대표 HEX를 반환합니다. 인식되지 않으면 빈 문자열을 반환합니다.
     */
    fun representativeHexForSubject(name: String): String =
        matchSubjectFamily(name)?.representativeHex.orEmpty()

    private fun subjectPreferenceScore(
        candidate: TaskColorCandidate,
        family: SubjectColorFamily?
    ): Double {
        if (family == null || candidate.hue == null) return 0.0
        val hue = candidate.hue
        val nearestHueDiff = family.hueCenters.minOf { center ->
            val diff = abs(hue - center)
            minOf(diff, 360.0 - diff)
        }
        val hueScore = (1.0 - nearestHueDiff / 180.0).coerceIn(0.0, 1.0)
        // 너무 먼 색상환은 보너스를 빠르게 줄여 영역 정체성을 더 분명히 구분
        val focusedHueScore = hueScore * hueScore * hueScore
        val chromaFit = when {
            candidate.chroma in family.preferredMinChroma..family.preferredMaxChroma -> 1.0
            else -> 0.25
        }
        val toneFit = if (candidate.toneIndex in family.preferredToneIndices) 1.0 else 0.45
        return focusedHueScore * (0.60 + 0.22 * chromaFit + 0.18 * toneFit)
    }

    /**
     * 인접 색상 목록과 과목 정보, 이전 토큰 ID를 바탕으로 최적의 색상 후보를 선택합니다.
     */
    fun choose(
        taskId: String,
        subject: String,
        neighborHexes: List<String>,
        darkTheme: Boolean,
        previousColorId: String? = null
    ): TaskColorCandidate {
        val neighborLabs = neighborHexes.map { OklabColor.fromHex(it) }
        val family = matchSubjectFamily(subject)
        val taskHash = taskId.hashCode()

        return pool.maxByOrNull { candidate ->
            val lab = candidate.lab(darkTheme)
            val nearest: Double
            val averageNearest: Double
            val conflictPenalty: Double

            if (neighborLabs.isEmpty()) {
                nearest = 0.20
                averageNearest = 0.20
                conflictPenalty = 0.0
            } else {
                val distances = DoubleArray(neighborLabs.size) { i ->
                    lab.distanceTo(neighborLabs[i])
                }
                distances.sort()
                nearest = distances[0]
                val takeCount = minOf(3, distances.size)
                var topSum = 0.0
                var penalty = 0.0
                for (i in distances.indices) {
                    val d = distances[i]
                    if (i < takeCount) topSum += d
                    if (d < MIN_DISTANCE) {
                        penalty += (MIN_DISTANCE - d) * CONFLICT_PENALTY_FACTOR
                    }
                }
                averageNearest = topSum / takeCount
                conflictPenalty = penalty
            }

            val preferenceBonus = subjectPreferenceScore(candidate, family) * SUBJECT_BONUS_WEIGHT
            val previousBonus = if (candidate.id == previousColorId) PREVIOUS_COLOR_BONUS else 0.0
            val stableBonus = (Math.floorMod(taskHash xor candidate.id.hashCode(), 997) / 997.0) * STABLE_TIE_WEIGHT

            nearest * NEAREST_WEIGHT +
                averageNearest * AVERAGE_WEIGHT -
                conflictPenalty +
                preferenceBonus +
                previousBonus +
                stableBonus
        } ?: pool.first()
    }

    /**
     * `FlowRow`와 유사한 줄바꿈 배치를 고려해 칩 목록의 인접 관계(같은 행 좌우 + 위아래 행)를 구성합니다.
     *
     * @param keys 칩 식별자 목록
     * @param estimatedRowCapacity 한 행에 평균적으로 들어가는 칩 수(기본 3개)
     */
    fun buildFlowNeighborMap(
        keys: List<String>,
        estimatedRowCapacity: Int = 3
    ): Map<String, Set<String>> {
        val cols = estimatedRowCapacity.coerceAtLeast(1)
        val result = keys.associateWith { linkedSetOf<String>() }
        keys.forEachIndexed { idx, key ->
            val neighbors = result.getValue(key)
            val row = idx / cols
            val col = idx % cols
            // 같은 행 좌우
            if (col > 0) neighbors.add(keys[idx - 1])
            if (col + 1 < cols && idx + 1 < keys.size) neighbors.add(keys[idx + 1])
            // 위 행 같은 열 및 인접 열
            if (row > 0) {
                val upCenter = (row - 1) * cols + col
                if (upCenter in keys.indices) neighbors.add(keys[upCenter])
            }
            // 아래 행 같은 열
            val downCenter = (row + 1) * cols + col
            if (downCenter in keys.indices) neighbors.add(keys[downCenter])
        }
        return result
    }

    /**
     * 일렬 리스트(예: 가로 스크롤 칩 목록)의 인접 관계(앞/뒤 + 한 칸 건너 약한 간선 대용)를 구성합니다.
     */
    fun buildLinearNeighborMap(keys: List<String>): Map<String, Set<String>> {
        val result = keys.associateWith { linkedSetOf<String>() }
        keys.forEachIndexed { idx, key ->
            val neighbors = result.getValue(key)
            if (idx > 0) neighbors.add(keys[idx - 1])
            if (idx + 1 < keys.size) neighbors.add(keys[idx + 1])
        }
        return result
    }

    /**
     * 전체 TASK 노드에 대해 그래프 색칠(DSATUR 계열 + 최소 변경 보존 + 충돌 완화 패스)을 수행합니다.
     */
    fun assignColors(
        nodes: List<TaskColorNode>,
        darkTheme: Boolean
    ): Map<String, ResolvedTaskColor> {
        if (nodes.isEmpty()) return emptyMap()

        val nodeById = nodes.associateBy { it.taskId }
        // 무방향 대칭 인접 그래프 보장
        val adjacency: Map<String, Set<String>> = buildMap {
            nodes.forEach { n -> put(n.taskId, linkedSetOf()) }
            nodes.forEach { n ->
                val selfSet = getValue(n.taskId) as MutableSet<String>
                n.neighborIds.forEach { otherId ->
                    if (otherId != n.taskId && otherId in nodeById) {
                        selfSet.add(otherId)
                        (getValue(otherId) as MutableSet<String>).add(n.taskId)
                    }
                }
            }
        }

        val assigned = LinkedHashMap<String, ResolvedTaskColor>(nodes.size)
        val preservedIds = HashSet<String>()

        // 1. 사용자 지정 색상 최우선 고정
        nodes.forEach { node ->
            if (node.isUserFixed) {
                val fixedHex = node.savedColorHex?.takeIf { OklabColor.parseRgbOrNull(it) != null }
                    ?: TaskColorPool.findById(node.savedColorId)?.hex(darkTheme)
                    ?: representativeHexForSubject(node.subject).ifEmpty { UnifiedServiceColors.SUBJECT_SCIENCE_HEX }
                assigned[node.taskId] = ResolvedTaskColor(
                    colorHex = fixedHex,
                    colorTokenId = node.savedColorId,
                    isUserFixed = true
                )
            }
        }

        // 2. 기존 저장 색상 중 인접 고정/보존 색상과 충돌하지 않는 항목 보호
        val orderedExisting = nodes.filter { !it.isUserFixed && hasUsableSavedColor(it) }
            .sortedBy { it.taskId }
        for (node in orderedExisting) {
            val savedHex = resolveSavedHex(node, darkTheme) ?: continue
            val conflictsWithAssigned = adjacency.getValue(node.taskId).any { nId ->
                val neighborHex = assigned[nId]?.colorHex ?: return@any false
                hasConflict(savedHex, neighborHex)
            }
            if (!conflictsWithAssigned) {
                assigned[node.taskId] = ResolvedTaskColor(
                    colorHex = savedHex,
                    colorTokenId = node.savedColorId,
                    isUserFixed = false
                )
                preservedIds.add(node.taskId)
            }
        }

        // 3. 미배정 노드를 DSATUR 순서(인접 고유 색상 수 ↓ -> 총 인접 수 ↓ -> taskId ↑)로 배정
        val unassigned = nodes.map { it.taskId }.filter { it !in assigned }.toMutableSet()
        while (unassigned.isNotEmpty()) {
            val nextId = unassigned.minWith(
                compareByDescending<String> { id ->
                    adjacency.getValue(id).mapNotNull { assigned[it]?.colorHex }.toSet().size
                }.thenByDescending { id ->
                    adjacency.getValue(id).size
                }.thenBy { it }
            )
            val node = nodeById.getValue(nextId)
            val neighborHexes = adjacency.getValue(nextId).mapNotNull { assigned[it]?.colorHex }
            val picked = choose(
                taskId = node.taskId,
                subject = node.subject,
                neighborHexes = neighborHexes,
                darkTheme = darkTheme,
                previousColorId = node.savedColorId
            )
            assigned[nextId] = ResolvedTaskColor(
                colorHex = picked.hex(darkTheme),
                colorTokenId = picked.id,
                isUserFixed = false
            )
            unassigned.remove(nextId)
        }

        // 4. 남은 충돌이 있는 비고정 노드만 최소한으로 재평가 (새 배정 노드 우선 수정)
        repeat(MAX_REPAIR_PASSES) {
            val conflicting = nodes
                .filter { !it.isUserFixed }
                .mapNotNull { node ->
                    val myHex = assigned[node.taskId]?.colorHex ?: return@mapNotNull null
                    val conflictCount = adjacency.getValue(node.taskId).count { nId ->
                        val otherHex = assigned[nId]?.colorHex ?: return@count false
                        hasConflict(myHex, otherHex)
                    }
                    if (conflictCount > 0) Triple(node, conflictCount, node.taskId in preservedIds) else null
                }
                .sortedWith(
                    compareBy<Triple<TaskColorNode, Int, Boolean>> { it.third } // 보존되지 않은 새 노드 먼저
                        .thenByDescending { it.second }
                        .thenBy { it.first.taskId }
                )

            if (conflicting.isEmpty()) return@repeat

            var improvedAny = false
            for ((node, prevConflicts, _) in conflicting) {
                val neighborHexes = adjacency.getValue(node.taskId).mapNotNull { assigned[it]?.colorHex }
                val currentHex = assigned[node.taskId]?.colorHex ?: continue
                val currentMinDist = neighborHexes.minOfOrNull { OklabColor.distance(currentHex, it) } ?: 1.0
                val candidate = choose(
                    taskId = node.taskId,
                    subject = node.subject,
                    neighborHexes = neighborHexes,
                    darkTheme = darkTheme,
                    previousColorId = node.savedColorId
                )
                val newHex = candidate.hex(darkTheme)
                val newMinDist = neighborHexes.minOfOrNull { OklabColor.distance(newHex, it) } ?: 1.0
                val newConflicts = neighborHexes.count { hasConflict(newHex, it) }
                if (newConflicts < prevConflicts || (newConflicts == prevConflicts && newMinDist > currentMinDist + 0.005)) {
                    assigned[node.taskId] = ResolvedTaskColor(
                        colorHex = newHex,
                        colorTokenId = candidate.id,
                        isUserFixed = false
                    )
                    preservedIds.remove(node.taskId)
                    improvedAny = true
                }
            }
            if (!improvedAny) return@repeat
        }

        return assigned
    }

    fun hasConflict(firstHex: String, secondHex: String): Boolean =
        OklabColor.distance(firstHex, secondHex) < MIN_DISTANCE

    private fun hasUsableSavedColor(node: TaskColorNode): Boolean =
        TaskColorPool.findById(node.savedColorId) != null ||
            (!node.savedColorHex.isNullOrBlank() && OklabColor.parseRgbOrNull(node.savedColorHex) != null)

    private fun resolveSavedHex(node: TaskColorNode, darkTheme: Boolean): String? {
        TaskColorPool.findById(node.savedColorId)?.let { return it.hex(darkTheme) }
        return node.savedColorHex?.takeIf { OklabColor.parseRgbOrNull(it) != null }
    }
}
