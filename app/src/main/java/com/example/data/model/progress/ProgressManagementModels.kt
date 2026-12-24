package com.example.data.model.progress

/**
 * Ⅰ. 자료 유형 선택 (강좌 / 교재 단일 선택)
 */
enum class MaterialType(
    val titleKo: String,
    val titleEn: String,
    val unitKo: String,
    val unitEn: String
) {
    COURSE(
        titleKo = "강좌",
        titleEn = "Course",
        unitKo = "강",
        unitEn = "Lectures"
    ),
    BOOK(
        titleKo = "교재",
        titleEn = "Textbook",
        unitKo = "쪽",
        unitEn = "Pages"
    ),
    SELF_STUDY(
        titleKo = "자율 학습",
        titleEn = "Self Study",
        unitKo = "항목",
        unitEn = "Items"
    );

    val opposite: MaterialType
        get() = when (this) {
            COURSE -> BOOK
            BOOK -> COURSE
            SELF_STUDY -> BOOK
        }
}

/**
 * 진도 현황 '전체' 필터 선택 시 강좌·교재 표시 레이아웃 방식
 */
enum class ProgressAllDisplayMode(
    val titleKo: String,
    val titleEn: String
) {
    COMBINED("같이 보기", "Combined"),
    VERTICAL_SPLIT("상하 분리", "Stacked"),
    SIDE_BY_SIDE("좌우 병렬", "Side by Side");

    companion object {
        fun fromKey(key: String?): ProgressAllDisplayMode =
            entries.firstOrNull { it.name == key } ?: SIDE_BY_SIDE
    }
}

/**
 * 개별 자료별 빠른 진도(+1) 버튼 대상
 */
enum class QuickProgressTarget(
    val titleKo: String,
    val titleEn: String
) {
    MAIN("강의/쪽", "Lectures/Pages"),
    PROBLEM("문제", "Problems"),
    EPISODE("회차/호", "Episodes");

    companion object {
        fun fromKey(key: String?): QuickProgressTarget? =
            entries.firstOrNull { it.name == key }
    }
}

/**
 * 시리즈/권 하위 회차·호 단위 명칭 프리셋
 */
enum class EpisodeUnitPreset(
    val labelKo: String,
    val labelEn: String,
    val suffixKo: String,
    val suffixEn: String,
    val samplePreviewKo: String,
    val samplePreviewEn: String
) {
    PROBLEM(
        labelKo = "문제",
        labelEn = "Problems",
        suffixKo = "문제",
        suffixEn = "Q",
        samplePreviewKo = "1문제 · 2문제 · 3문제",
        samplePreviewEn = "Q1 · Q2 · Q3"
    ),
    SET(
        labelKo = "세트",
        labelEn = "Set",
        suffixKo = "세트",
        suffixEn = "Set",
        samplePreviewKo = "1세트 · 2세트 · 3세트",
        samplePreviewEn = "Set 1 · Set 2 · Set 3"
    ),
    ROUND(
        labelKo = "회",
        labelEn = "Round",
        suffixKo = "회",
        suffixEn = "R",
        samplePreviewKo = "1회 · 2회 · 3회",
        samplePreviewEn = "R1 · R2 · R3"
    ),
    ROUND_STEP(
        labelKo = "회차",
        labelEn = "Session",
        suffixKo = "회차",
        suffixEn = "S",
        samplePreviewKo = "1회차 · 2회차 · 3회차",
        samplePreviewEn = "S1 · S2 · S3"
    ),
    ISSUE(
        labelKo = "호",
        labelEn = "Issue",
        suffixKo = "호",
        suffixEn = "No.",
        samplePreviewKo = "1호 · 2호 · 3호",
        samplePreviewEn = "No.1 · No.2 · No.3"
    ),
    ISSUE_STEP(
        labelKo = "호차",
        labelEn = "Issue #",
        suffixKo = "호차",
        suffixEn = "Issue",
        samplePreviewKo = "1호차 · 2호차 · 3호차",
        samplePreviewEn = "Issue 1 · Issue 2 · Issue 3"
    ),
    WEEK(
        labelKo = "주차",
        labelEn = "Week",
        suffixKo = "주차",
        suffixEn = "W",
        samplePreviewKo = "1주차 · 2주차 · 3주차",
        samplePreviewEn = "W1 · W2 · W3"
    ),
    VOLUME(
        labelKo = "권",
        labelEn = "Vol.",
        suffixKo = "권",
        suffixEn = "Vol.",
        samplePreviewKo = "1권 · 2권 · 3권",
        samplePreviewEn = "Vol.1 · Vol.2 · Vol.3"
    ),
    NUMBER_ONLY(
        labelKo = "없음",
        labelEn = "Number",
        suffixKo = "",
        suffixEn = "",
        samplePreviewKo = "1 · 2 · 3 / 독서 1 · 독서 2",
        samplePreviewEn = "1 · 2 · 3 / Set 1 · Set 2"
    ),
    CUSTOM(
        labelKo = "직접 지정",
        labelEn = "Custom",
        suffixKo = "",
        suffixEn = "",
        samplePreviewKo = "직접 입력한 단위명",
        samplePreviewEn = "Custom unit label"
    );

    companion object {
        fun fromKey(key: String?): EpisodeUnitPreset =
            entries.firstOrNull { it.name == key } ?: ROUND_STEP

        /**
         * 자료 유형 및 선택된 자료 종류에 맞는 내부 구성 단위 칩 목록을 반환합니다.
         * 사용자가 이미 선택한 단위([currentPreset])는 목록에서 사라지지 않도록 항상 보존합니다.
         */
        fun optionsFor(
            materialType: MaterialType,
            selectedKinds: Set<MaterialKindPreset>,
            currentPreset: EpisodeUnitPreset? = null
        ): List<EpisodeUnitPreset> {
            val base = linkedSetOf<EpisodeUnitPreset>()
            if (materialType == MaterialType.COURSE) {
                base.addAll(listOf(ROUND_STEP, WEEK, NUMBER_ONLY, CUSTOM))
            } else {
                val hasMockExam = MaterialKindPreset.MOCK_EXAM in selectedKinds
                val hasProblemDrill = MaterialKindPreset.N_JE in selectedKinds ||
                    MaterialKindPreset.PAST_QUESTIONS in selectedKinds
                when {
                    hasMockExam && hasProblemDrill -> {
                        base.addAll(listOf(ROUND_STEP, ROUND, PROBLEM, SET, VOLUME, WEEK, NUMBER_ONLY, CUSTOM))
                    }
                    hasMockExam -> {
                        base.addAll(listOf(ROUND_STEP, ROUND, NUMBER_ONLY, CUSTOM))
                    }
                    hasProblemDrill -> {
                        base.addAll(listOf(PROBLEM, SET, ROUND_STEP, VOLUME, WEEK, NUMBER_ONLY, CUSTOM))
                    }
                    else -> {
                        base.addAll(listOf(VOLUME, WEEK, ROUND_STEP, NUMBER_ONLY, CUSTOM))
                    }
                }
            }
            if (currentPreset != null && currentPreset !in base) {
                val list = base.toMutableList()
                val customIdx = list.indexOf(CUSTOM).takeIf { it >= 0 } ?: list.size
                list.add(customIdx, currentPreset)
                return list
            }
            return base.toList()
        }
    }
}

/**
 * 시리즈 > 시즌 단위 구성 정보 (예: 시즌 1 아래 1~6회차)
 */
data class SeriesSeasonSpec(
    val id: String,
    val name: String = "",
    val totalUnits: Int? = null,
    val completedUnitIndices: Set<Int> = emptySet(),
    val pageCount: Int = 0,
    val problemCount: Int = 0
) {
    val hasTotalUnits: Boolean
        get() = (totalUnits ?: 0) > 0

    val safeTotalUnits: Int
        get() = (totalUnits ?: 0).coerceAtLeast(0)

    val safeCompletedIndices: Set<Int>
        get() = if (!hasTotalUnits) {
            emptySet()
        } else {
            completedUnitIndices.filterTo(linkedSetOf()) { it in 1..safeTotalUnits }
        }

    val completedCount: Int
        get() = safeCompletedIndices.size

    val progressPercent: Int
        get() = if (hasTotalUnits) {
            ((completedCount.toDouble() / safeTotalUnits.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        } else {
            0
        }

    val isCompleted: Boolean
        get() = hasTotalUnits && completedCount >= safeTotalUnits
}

/**
 * 시리즈 · 시즌 · 회차/단위 체계 설정
 */
data class MaterialSeriesConfig(
    val enabled: Boolean = false,
    val seriesName: String = "",
    val unitPreset: EpisodeUnitPreset = EpisodeUnitPreset.ROUND_STEP,
    val customUnitLabel: String = "",
    val unitPrefix: String = "",
    val seasons: List<SeriesSeasonSpec> = emptyList()
) {
    /**
     * 시즌 설정이 켜져 있을 때 화면에 표시할 전체 시즌 목록.
     * 회차 수(`totalUnits`)가 비어 있는(`null`) 시즌도 묶음과 이름 슬롯을 유지합니다.
     */
    val activeSeasons: List<SeriesSeasonSpec>
        get() = if (!enabled) emptyList() else seasons

    /**
     * 진도율 합산 모수(`totalUnitsCount`, `seriesProgressPercent`)에 포함되는 시즌 목록.
     * `totalUnits`가 비어 있는 시즌은 모수에서 제외합니다.
     */
    val countedSeasons: List<SeriesSeasonSpec>
        get() = activeSeasons.filter { it.hasTotalUnits }

    val totalUnitsCount: Int
        get() = countedSeasons.sumOf { it.safeTotalUnits }

    val completedUnitsCount: Int
        get() = countedSeasons.sumOf { it.completedCount }

    val seriesProgressPercent: Int
        get() = if (totalUnitsCount > 0) {
            ((completedUnitsCount.toDouble() / totalUnitsCount.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        } else {
            0
        }

    val isSeriesCompleted: Boolean
        get() = totalUnitsCount > 0 && completedUnitsCount >= totalUnitsCount

    val totalPagesCount: Int
        get() = if (!enabled) 0 else seasons.sumOf { it.pageCount }

    val totalProblemsCount: Int
        get() = if (!enabled) 0 else seasons.sumOf {
            if (it.problemCount > 0) it.problemCount
            else if (unitPreset == EpisodeUnitPreset.PROBLEM) it.safeTotalUnits
            else 0
        }

    /**
     * 강좌/교재 추가·편집의 시즌 입력 영역 우측 수량 라벨을 반환합니다.
     * - 강좌: 항상 '강의 수'
     * - 교재: 사용자가 직접 입력한 단위 또는 선택한 프리셋 단위를 반영(미입력/없음 시 기본 '회차 수' 유지)
     */
    fun resolveCountFieldLabel(
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "강의 수" else "Lectures"
        }
        if (!enabled) {
            return if (isKo) "회차 수" else "Rounds"
        }
        val custom = customUnitLabel.trim()
        val prefix = unitPrefix.trim()
        return if (isKo) {
            when (unitPreset) {
                EpisodeUnitPreset.CUSTOM -> {
                    when {
                        custom.isBlank() -> "회차 수"
                        custom.endsWith("수") -> custom
                        else -> "$custom 수"
                    }
                }
                EpisodeUnitPreset.NUMBER_ONLY -> {
                    when {
                        prefix.isBlank() -> "회차 수"
                        prefix.endsWith("수") -> prefix
                        else -> "$prefix 수"
                    }
                }
                else -> {
                    val unit = unitPreset.suffixKo.ifBlank { unitPreset.labelKo }
                    if (unit.isBlank()) "회차 수" else if (unit.endsWith("수")) unit else "$unit 수"
                }
            }
        } else {
            when (unitPreset) {
                EpisodeUnitPreset.CUSTOM -> custom.ifBlank { "Rounds" }
                EpisodeUnitPreset.NUMBER_ONLY -> prefix.ifBlank { "Rounds" }
                EpisodeUnitPreset.PROBLEM -> "Problems"
                EpisodeUnitPreset.SET -> "Sets"
                EpisodeUnitPreset.ROUND -> "Rounds"
                EpisodeUnitPreset.ROUND_STEP -> "Rounds"
                EpisodeUnitPreset.ISSUE -> "Issues"
                EpisodeUnitPreset.ISSUE_STEP -> "Issues"
                EpisodeUnitPreset.WEEK -> "Weeks"
                EpisodeUnitPreset.VOLUME -> "Volumes"
            }
        }
    }

    fun resolvedUnitSuffix(
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "강" else "Lec"
        }
        return when (unitPreset) {
            EpisodeUnitPreset.CUSTOM -> customUnitLabel.trim()
            else -> if (isKo) unitPreset.suffixKo else unitPreset.suffixEn
        }
    }

    fun quickButtonUnitLabel(
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "강" else "Lec"
        }
        val suffix = resolvedUnitSuffix(isKo, materialType)
        if (suffix.isNotBlank()) return suffix
        val prefix = unitPrefix.trim()
        if (prefix.isNotBlank()) return prefix
        return if (isKo) "회차" else "Unit"
    }

    fun formatUnitLabel(
        index: Int,
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "${index}강" else "Lec $index"
        }
        val prefix = unitPrefix.trim()
        val suffix = resolvedUnitSuffix(isKo, materialType)
        return when {
            prefix.isNotEmpty() && suffix.isNotEmpty() -> "$prefix $index$suffix"
            prefix.isNotEmpty() -> "$prefix $index"
            suffix.isNotEmpty() -> "$index$suffix"
            else -> "$index"
        }
    }

    fun samplePreview(
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        return (1..3).joinToString(" · ") { formatUnitLabel(it, isKo, materialType) }
    }

    fun formatTotalCountText(
        total: Int = totalUnitsCount,
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "${total}강" else "$total Lec"
        }
        val prefix = unitPrefix.trim()
        val suffix = resolvedUnitSuffix(isKo, materialType)
        return when {
            prefix.isNotEmpty() && suffix.isNotEmpty() -> "$prefix $total$suffix"
            prefix.isNotEmpty() -> "$prefix $total"
            suffix.isNotEmpty() -> "$total$suffix"
            else -> "$total"
        }
    }

    fun formatProgressRatio(
        completed: Int,
        total: Int,
        isKo: Boolean = true,
        materialType: MaterialType = MaterialType.BOOK
    ): String {
        if (materialType == MaterialType.COURSE) {
            return if (isKo) "$completed / ${total}강" else "$completed / $total Lec"
        }
        val prefix = unitPrefix.trim()
        val suffix = resolvedUnitSuffix(isKo, materialType)
        return when {
            prefix.isNotEmpty() && suffix.isNotEmpty() -> "$prefix $completed / $total$suffix"
            prefix.isNotEmpty() -> "$prefix $completed / $total"
            suffix.isNotEmpty() -> "$completed / $total$suffix"
            else -> "$completed / $total"
        }
    }

    fun currentActiveSeason(): SeriesSeasonSpec? =
        countedSeasons.firstOrNull { !it.isCompleted }
            ?: countedSeasons.lastOrNull()
            ?: activeSeasons.firstOrNull()

    fun withSingleSeasonTotal(newTotal: Int, defaultSeasonName: String = ""): MaterialSeriesConfig {
        val normalizedTotal = newTotal.takeIf { it > 0 }
        val nextSeasons = when {
            seasons.isEmpty() -> listOf(
                SeriesSeasonSpec(
                    id = "season_1",
                    name = defaultSeasonName,
                    totalUnits = normalizedTotal
                )
            )
            seasons.size == 1 -> listOf(
                seasons[0].copy(
                    totalUnits = normalizedTotal,
                    completedUnitIndices = if (normalizedTotal != null) {
                        seasons[0].completedUnitIndices.filterTo(linkedSetOf()) { it in 1..normalizedTotal }
                    } else {
                        emptySet()
                    }
                )
            )
            else -> seasons
        }
        return copy(enabled = true, seasons = nextSeasons)
    }
}

/**
 * Ⅲ. 자료 종류 기본 제공 선택지 (다중 선택)
 * - 저장 키(enum name)는 기존 데이터·백업 호환을 위해 유지하며,
 *   표시 텍스트는 강좌/교재 유형별로 분리합니다.
 */
enum class MaterialKindPreset(
    val titleKo: String,
    val titleEn: String
) {
    CONCEPT_COURSE("개념 강좌", "Concept Lecture"),
    PAST_QUESTIONS("기출문제", "Past Exam Questions"),
    N_JE("N제", "N-Problem Sets"),
    MOCK_EXAM("실전 모의고사", "Mock Exam"),
    EBS_LINKED("EBS 수능 연계", "EBS Linked");

    fun localizedTitle(materialType: MaterialType, isKo: Boolean): String = when (materialType) {
        MaterialType.BOOK -> when (this) {
            CONCEPT_COURSE -> if (isKo) "개념서" else "Concept Book"
            PAST_QUESTIONS -> if (isKo) "기출문제" else "Past Exam Questions"
            N_JE -> if (isKo) "N제" else "N-Problem Sets"
            MOCK_EXAM -> if (isKo) "실전 모의고사" else "Mock Exam"
            EBS_LINKED -> if (isKo) "EBS 수능 연계 교재" else "EBS Linked Book"
        }
        MaterialType.COURSE, MaterialType.SELF_STUDY -> if (isKo) titleKo else titleEn
    }

    companion object {
        fun optionsFor(materialType: MaterialType): List<MaterialKindPreset> = when (materialType) {
            MaterialType.BOOK -> listOf(CONCEPT_COURSE, PAST_QUESTIONS, N_JE, MOCK_EXAM, EBS_LINKED)
            MaterialType.COURSE, MaterialType.SELF_STUDY -> listOf(
                CONCEPT_COURSE,
                PAST_QUESTIONS,
                N_JE,
                MOCK_EXAM,
                EBS_LINKED
            )
        }
    }
}

/**
 * Ⅳ. 학습 범위 - 수능 7대 영역
 */
enum class ExamAreaId(
    val titleKo: String,
    val shortTitleKo: String,
    val titleEn: String
) {
    KOREAN("국어 영역", "국어", "Korean"),
    MATH("수학 영역", "수학", "Mathematics"),
    ENGLISH("영어 영역", "영어", "English"),
    KOREAN_HISTORY("한국사 영역", "한국사", "Korean History"),
    SOCIAL_INQUIRY("사회탐구 영역", "사탐", "Social Studies"),
    SCIENCE_INQUIRY("과학탐구 영역", "과탐", "Science"),
    VOCATIONAL_INQUIRY("직업탐구 영역", "직탐", "Vocational Studies")
}

/**
 * 과목별 대표 대단원 정보
 */
data class CurriculumChapterSpec(
    val id: String,
    val titleKo: String,
    val titleEn: String
)

/**
 * 영역별 세부 과목 정보
 */
data class CurriculumSubjectSpec(
    val id: String,
    val area: ExamAreaId,
    val titleKo: String,
    val titleEn: String,
    val chapters: List<CurriculumChapterSpec>
)

/**
 * 누적 학습 기록 항목
 */
data class StudyLogEntry(
    val id: String,
    val date: String,
    val amountStudied: Int = 0,
    val studyDurationMinutes: Int = 0,
    val studyContent: String = "",
    val memo: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 독립적인 강좌 / 교재 학습 자료 엔티티
 * - 강좌와 교재는 각각 독립 데이터로 저장되며, 연계 시 양방향 ID 참조로만 연결
 * - 제목 연동 시 titleLinkedSourceId를 통해 원본 제목 변경 사항을 자동 동기화
 */
data class LearningMaterialItem(
    val id: String,
    val materialType: MaterialType,
    val title: String,
    val titleLinkedSourceId: String? = null,
    val institution: String = "",
    val instructor: String = "",
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val problemTotalCount: Int = 0,
    val problemCompletedCount: Int = 0,
    val quickActionTargets: Set<QuickProgressTarget> = setOf(QuickProgressTarget.MAIN),
    val seriesConfig: MaterialSeriesConfig? = null,
    val presetKinds: Set<MaterialKindPreset> = emptySet(),
    val customKind: String = "",
    val selectedAreas: Set<ExamAreaId> = emptySet(),
    val selectedSubjectIds: Set<String> = emptySet(),
    val selectedChapterIdsBySubject: Map<String, List<String>> = emptyMap(),
    val linkedMaterialIds: List<String> = emptyList(),
    val studyLogs: List<StudyLogEntry> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val safeTotalCount: Int
        get() = totalCount.coerceAtLeast(0)

    val safeCompletedCount: Int
        get() = completedCount.coerceIn(0, safeTotalCount.coerceAtLeast(0))

    val remainingCount: Int
        get() = (safeTotalCount - safeCompletedCount).coerceAtLeast(0)

    val hasMainCountProgress: Boolean
        get() = safeTotalCount > 0

    val progressPercent: Int
        get() = if (safeTotalCount > 0) {
            ((safeCompletedCount.toDouble() / safeTotalCount.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

    val supportsProblemCount: Boolean
        get() = materialType == MaterialType.BOOK && (
            MaterialKindPreset.PAST_QUESTIONS in presetKinds ||
                MaterialKindPreset.N_JE in presetKinds ||
                problemTotalCount > 0 ||
                QuickProgressTarget.PROBLEM in quickActionTargets
            )

    val safeProblemTotalCount: Int
        get() = problemTotalCount.coerceAtLeast(0)

    val safeProblemCompletedCount: Int
        get() = if (safeProblemTotalCount > 0) {
            problemCompletedCount.coerceIn(0, safeProblemTotalCount)
        } else {
            problemCompletedCount.coerceAtLeast(0)
        }

    val hasProblemProgress: Boolean
        get() = supportsProblemCount && safeProblemTotalCount > 0

    val problemProgressPercent: Int
        get() = if (safeProblemTotalCount > 0) {
            ((safeProblemCompletedCount.toDouble() / safeProblemTotalCount.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        } else {
            0
        }

    val hasSeriesConfigured: Boolean
        get() = seriesConfig?.enabled == true && seriesConfig.activeSeasons.isNotEmpty()

    val hasSeriesProgress: Boolean
        get() = seriesConfig?.enabled == true && seriesConfig.totalUnitsCount > 0

    /**
     * 교재에서 시즌별 진도 옵션이 켜져 있고 시즌 단위(회차/문제 등)가 설정된 경우,
     * 시즌 합산 전체 진도(페이지/문제 합산)를 함께 노출하지 않고 시즌별 진도만 단독 표시합니다.
     */
    val isBookSeasonOnlyProgress: Boolean
        get() = materialType == MaterialType.BOOK && hasSeriesProgress

    /**
     * 교재에서 시즌 옵션이 켜져 있고 N제이거나 시즌 단위가 '문제'인 경우,
     * 각 시즌 블록의 '+1 문제' 버튼이 문제 진도를 직접 관리하므로
     * 카드 하단의 중복 일반 '+1 문제' 버튼 및 일반 문제 요약을 비활성화합니다.
     */
    val isProblemTrackingHandledBySeasons: Boolean
        get() = isBookSeasonOnlyProgress || (
            materialType == MaterialType.BOOK &&
                hasSeriesProgress &&
                seriesConfig != null && (
                    MaterialKindPreset.N_JE in presetKinds ||
                        seriesConfig.unitPreset == EpisodeUnitPreset.PROBLEM ||
                        seriesConfig.resolvedUnitSuffix(isKo = true, materialType = materialType) == "문제"
                    )
            )

    val seriesDisplayName: String
        get() = if (hasSeriesProgress) title.trim() else ""

    val headlineProgressPercent: Int
        get() = when {
            isBookSeasonOnlyProgress -> seriesConfig?.seriesProgressPercent ?: 0
            hasMainCountProgress -> progressPercent
            hasSeriesProgress -> seriesConfig?.seriesProgressPercent ?: 0
            hasProblemProgress -> problemProgressPercent
            else -> 0
        }

    val availableQuickActionTargets: List<QuickProgressTarget>
        get() = buildList {
            if (isBookSeasonOnlyProgress) {
                add(QuickProgressTarget.EPISODE)
                return@buildList
            }
            if (hasMainCountProgress) add(QuickProgressTarget.MAIN)
            if (materialType == MaterialType.BOOK &&
                (hasProblemProgress || supportsProblemCount) &&
                !isProblemTrackingHandledBySeasons
            ) {
                add(QuickProgressTarget.PROBLEM)
            }
            if (hasSeriesProgress) add(QuickProgressTarget.EPISODE)
        }

    val effectiveQuickActionTargets: List<QuickProgressTarget>
        get() {
            val available = availableQuickActionTargets
            if (isBookSeasonOnlyProgress) {
                return if (QuickProgressTarget.EPISODE in quickActionTargets || quickActionTargets.isNotEmpty()) {
                    available
                } else {
                    emptyList()
                }
            }
            return available.filter { it in quickActionTargets }
        }

    val isCompleted: Boolean
        get() = when {
            isBookSeasonOnlyProgress -> seriesConfig?.isSeriesCompleted == true
            hasMainCountProgress -> safeCompletedCount >= safeTotalCount
            hasSeriesProgress -> seriesConfig?.isSeriesCompleted == true
            hasProblemProgress -> safeProblemCompletedCount >= safeProblemTotalCount
            else -> false
        }

    fun resolveCardProgressVisibility(): MaterialCardProgressVisibility {
        val selected = effectiveQuickActionTargets
        if (isBookSeasonOnlyProgress) {
            val showSeries = hasSeriesProgress && QuickProgressTarget.EPISODE in selected
            return MaterialCardProgressVisibility(
                showMain = false,
                showProblem = false,
                showSeries = showSeries,
                headlinePercent = seriesConfig?.seriesProgressPercent ?: 0
            )
        }
        val showMain = hasMainCountProgress && QuickProgressTarget.MAIN in selected
        val showProblem = !isProblemTrackingHandledBySeasons &&
            QuickProgressTarget.PROBLEM in selected &&
            (hasProblemProgress || safeProblemCompletedCount > 0)
        val showSeries = hasSeriesProgress && QuickProgressTarget.EPISODE in selected
        val headline = when {
            showMain -> progressPercent
            showSeries -> seriesConfig?.seriesProgressPercent ?: headlineProgressPercent
            showProblem && hasProblemProgress -> problemProgressPercent
            else -> headlineProgressPercent
        }
        return MaterialCardProgressVisibility(
            showMain = showMain,
            showProblem = showProblem,
            showSeries = showSeries,
            headlinePercent = headline
        )
    }

    companion object {
        fun buildSyncedTitle(sourceTitle: String, targetType: MaterialType): String {
            val cleaned = sourceTitle.trim()
            if (cleaned.isEmpty()) return ""
            return "$cleaned · ${targetType.titleKo}"
        }
    }
}

/**
 * 학습 자료 카드에서 표시할 개별 프로그래스 바 및 진도율 가시성
 */
data class MaterialCardProgressVisibility(
    val showMain: Boolean,
    val showProblem: Boolean,
    val showSeries: Boolean,
    val headlinePercent: Int
)

/**
 * 좌우 병렬 표시 모드에서 연계 강좌·교재를 동일 행 양 옆에 배치하기 위한 행 모델
 */
data class SideBySideMaterialRow(
    val left: LearningMaterialItem? = null,
    val right: LearningMaterialItem? = null,
    val isLinkedPair: Boolean = false
)

fun buildSideBySidePairedRows(
    materials: List<LearningMaterialItem>,
    primaryFirstType: MaterialType = MaterialType.COURSE
): List<SideBySideMaterialRow> {
    val leftType = if (primaryFirstType == MaterialType.SELF_STUDY) MaterialType.COURSE else primaryFirstType
    val rightType = leftType.opposite
    val leftItems = materials.filter { it.materialType == leftType }
    val rightItems = materials.filter { it.materialType == rightType }
    val selfStudyItems = materials.filter { it.materialType == MaterialType.SELF_STUDY }

    if (leftItems.isEmpty() && rightItems.isEmpty() && selfStudyItems.isEmpty()) return emptyList()

    fun areLinked(a: LearningMaterialItem, b: LearningMaterialItem): Boolean =
        b.id in a.linkedMaterialIds || a.id in b.linkedMaterialIds

    val reservedRightIds = rightItems
        .filter { r -> leftItems.any { l -> areLinked(l, r) } }
        .mapTo(hashSetOf()) { it.id }

    val unreservedRightsQueue = ArrayDeque(rightItems.filter { it.id !in reservedRightIds })
    val placedRightIds = hashSetOf<String>()
    val rows = mutableListOf<SideBySideMaterialRow>()

    for (left in leftItems) {
        val linkedRights = rightItems.filter { r ->
            r.id !in placedRightIds && areLinked(left, r)
        }
        if (linkedRights.isNotEmpty()) {
            val primaryRight = linkedRights.first()
            placedRightIds.add(primaryRight.id)
            rows.add(SideBySideMaterialRow(left = left, right = primaryRight, isLinkedPair = true))
            for (extra in linkedRights.drop(1)) {
                placedRightIds.add(extra.id)
                rows.add(SideBySideMaterialRow(left = null, right = extra, isLinkedPair = true))
            }
        } else {
            val freeRight = if (unreservedRightsQueue.isNotEmpty()) {
                unreservedRightsQueue.removeFirst().also { placedRightIds.add(it.id) }
            } else {
                null
            }
            rows.add(SideBySideMaterialRow(left = left, right = freeRight, isLinkedPair = false))
        }
    }

    for (right in rightItems) {
        if (right.id !in placedRightIds) {
            rows.add(SideBySideMaterialRow(left = null, right = right, isLinkedPair = false))
        }
    }

    var idx = 0
    while (idx < selfStudyItems.size) {
        val leftSelf = selfStudyItems[idx]
        val rightSelf = selfStudyItems.getOrNull(idx + 1)
        rows.add(SideBySideMaterialRow(left = leftSelf, right = rightSelf, isLinkedPair = false))
        idx += 2
    }

    return rows
}

/**
 * 강좌 제공처 / 강사 이름 이전 입력값 추천 필터:
 * - 입력창이 비어 있으면 빈 목록 반환
 * - 부분 일치(접두 일치 우선) 항목을 반환하며, 입력값과 완전히 동일한 항목은 제외
 */
fun filterAutocompleteSuggestions(
    query: String,
    candidates: List<String>,
    maxCount: Int = 5
): List<String> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || candidates.isEmpty()) return emptyList()

    val normalizedCandidates = candidates
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()

    val startsWithMatches = mutableListOf<String>()
    val containsMatches = mutableListOf<String>()

    for (candidate in normalizedCandidates) {
        if (candidate.equals(trimmed, ignoreCase = true)) continue
        when {
            candidate.startsWith(trimmed, ignoreCase = true) -> startsWithMatches.add(candidate)
            candidate.contains(trimmed, ignoreCase = true) -> containsMatches.add(candidate)
        }
    }

    return (startsWithMatches + containsMatches).take(maxCount)
}

/**
 * Ⅴ. 연계 자료 추가 시 기존 자료에서 전달되는 초기 초안 정보
 */
data class LinkedMaterialDraft(
    val sourceItem: LearningMaterialItem,
    val targetType: MaterialType = sourceItem.materialType.opposite,
    val suggestedKinds: Set<MaterialKindPreset> = suggestKindsForLinkedMaterial(sourceItem, sourceItem.materialType.opposite)
) {
    companion object {
        fun suggestKindsForLinkedMaterial(
            source: LearningMaterialItem,
            targetType: MaterialType
        ): Set<MaterialKindPreset> {
            val base = source.presetKinds
            if (base.isEmpty()) return emptySet()
            return when (targetType) {
                MaterialType.BOOK -> base.filterTo(linkedSetOf()) {
                    it == MaterialKindPreset.CONCEPT_COURSE ||
                        it == MaterialKindPreset.PAST_QUESTIONS ||
                        it == MaterialKindPreset.N_JE ||
                        it == MaterialKindPreset.MOCK_EXAM ||
                        it == MaterialKindPreset.EBS_LINKED
                }
                MaterialType.COURSE, MaterialType.SELF_STUDY -> base.filterTo(linkedSetOf()) {
                    it == MaterialKindPreset.CONCEPT_COURSE ||
                        it == MaterialKindPreset.PAST_QUESTIONS ||
                        it == MaterialKindPreset.N_JE ||
                        it == MaterialKindPreset.MOCK_EXAM ||
                        it == MaterialKindPreset.EBS_LINKED
                }
            }
        }
    }
}

/**
 * 수능 표준 교과 · 세부 과목 · 대표 대단원 마스터 카탈로그
 */
object CurriculumCatalog {

    private fun ch(subjectId: String, index: Int, ko: String, en: String = ko): CurriculumChapterSpec =
        CurriculumChapterSpec(id = "${subjectId}_ch_$index", titleKo = ko, titleEn = en)

    val allSubjects: List<CurriculumSubjectSpec> = listOf(
        // 1. 국어 영역 (4과목)
        CurriculumSubjectSpec(
            id = "kor_reading",
            area = ExamAreaId.KOREAN,
            titleKo = "독서",
            titleEn = "Reading",
            chapters = listOf(
                ch("kor_reading", 1, "독서의 본질과 독서 방법"),
                ch("kor_reading", 2, "인문·예술 영역의 글 읽기"),
                ch("kor_reading", 3, "사회·문화 영역의 글 읽기"),
                ch("kor_reading", 4, "과학·기술 영역의 글 읽기"),
                ch("kor_reading", 5, "주제 통합적 독서")
            )
        ),
        CurriculumSubjectSpec(
            id = "kor_literature",
            area = ExamAreaId.KOREAN,
            titleKo = "문학",
            titleEn = "Literature",
            chapters = listOf(
                ch("kor_literature", 1, "현대시"),
                ch("kor_literature", 2, "고전시가"),
                ch("kor_literature", 3, "현대소설"),
                ch("kor_literature", 4, "고전산문"),
                ch("kor_literature", 5, "극·수필 및 갈래 복합")
            )
        ),
        CurriculumSubjectSpec(
            id = "kor_speech_writing",
            area = ExamAreaId.KOREAN,
            titleKo = "화법과 작문",
            titleEn = "Speech & Writing",
            chapters = listOf(
                ch("kor_speech_writing", 1, "화법의 본질과 원리"),
                ch("kor_speech_writing", 2, "화법·작문 통합 담화"),
                ch("kor_speech_writing", 3, "작문의 맥락과 표현 전략")
            )
        ),
        CurriculumSubjectSpec(
            id = "kor_language_media",
            area = ExamAreaId.KOREAN,
            titleKo = "언어와 매체",
            titleEn = "Language & Media",
            chapters = listOf(
                ch("kor_language_media", 1, "음운과 단어"),
                ch("kor_language_media", 2, "문장과 담화"),
                ch("kor_language_media", 3, "국어의 역사와 규범"),
                ch("kor_language_media", 4, "매체 언어의 탐구와 활용")
            )
        ),

        // 2. 수학 영역 (5과목 - 수학 I, 수학 II, 확률과 통계, 미적분, 기하)
        CurriculumSubjectSpec(
            id = "math_1",
            area = ExamAreaId.MATH,
            titleKo = "수학 I",
            titleEn = "Mathematics I",
            chapters = listOf(
                ch("math_1", 1, "지수함수와 로그함수"),
                ch("math_1", 2, "삼각함수"),
                ch("math_1", 3, "수열")
            )
        ),
        CurriculumSubjectSpec(
            id = "math_2",
            area = ExamAreaId.MATH,
            titleKo = "수학 II",
            titleEn = "Mathematics II",
            chapters = listOf(
                ch("math_2", 1, "함수의 극한과 연속"),
                ch("math_2", 2, "다항함수의 미분법"),
                ch("math_2", 3, "다항함수의 적분법")
            )
        ),
        CurriculumSubjectSpec(
            id = "math_prob_stat",
            area = ExamAreaId.MATH,
            titleKo = "확률과 통계",
            titleEn = "Probability & Statistics",
            chapters = listOf(
                ch("math_prob_stat", 1, "경우의 수"),
                ch("math_prob_stat", 2, "확률"),
                ch("math_prob_stat", 3, "통계")
            )
        ),
        CurriculumSubjectSpec(
            id = "math_calculus",
            area = ExamAreaId.MATH,
            titleKo = "미적분",
            titleEn = "Calculus",
            chapters = listOf(
                ch("math_calculus", 1, "수열의 극한"),
                ch("math_calculus", 2, "미분법"),
                ch("math_calculus", 3, "적분법")
            )
        ),
        CurriculumSubjectSpec(
            id = "math_geometry",
            area = ExamAreaId.MATH,
            titleKo = "기하",
            titleEn = "Geometry",
            chapters = listOf(
                ch("math_geometry", 1, "이차곡선"),
                ch("math_geometry", 2, "평면벡터"),
                ch("math_geometry", 3, "공간도형과 공간좌표")
            )
        ),

        // 3. 영어 영역 (1과목)
        CurriculumSubjectSpec(
            id = "eng_main",
            area = ExamAreaId.ENGLISH,
            titleKo = "영어",
            titleEn = "English",
            chapters = listOf(
                ch("eng_main", 1, "영어 듣기 및 말하기"),
                ch("eng_main", 2, "대의 파악 및 세부 내용"),
                ch("eng_main", 3, "어법·어휘 및 함축 의미"),
                ch("eng_main", 4, "빈칸 추론"),
                ch("eng_main", 5, "간접 쓰기 (흐름·순서·삽입·요약)")
            )
        ),

        // 4. 한국사 영역 (1과목)
        CurriculumSubjectSpec(
            id = "hist_korea",
            area = ExamAreaId.KOREAN_HISTORY,
            titleKo = "한국사",
            titleEn = "Korean History",
            chapters = listOf(
                ch("hist_korea", 1, "전근대 한국사의 이해"),
                ch("hist_korea", 2, "근대 국민 국가 수립 운동"),
                ch("hist_korea", 3, "일제 식민지배와 민족 운동"),
                ch("hist_korea", 4, "대한민국의 발전")
            )
        ),

        // 5. 사회탐구 영역 (9과목)
        CurriculumSubjectSpec(
            id = "soc_life_ethics",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "생활과 윤리",
            titleEn = "Life & Ethics",
            chapters = listOf(
                ch("soc_life_ethics", 1, "현대 생활과 실천 윤리"),
                ch("soc_life_ethics", 2, "생명과 윤리"),
                ch("soc_life_ethics", 3, "사회와 윤리"),
                ch("soc_life_ethics", 4, "과학과 윤리"),
                ch("soc_life_ethics", 5, "문화와 윤리"),
                ch("soc_life_ethics", 6, "평화와 공존의 윤리")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_ethics_thought",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "윤리와 사상",
            titleEn = "Ethics & Thought",
            chapters = listOf(
                ch("soc_ethics_thought", 1, "인간과 윤리 사상"),
                ch("soc_ethics_thought", 2, "동양과 한국 윤리 사상"),
                ch("soc_ethics_thought", 3, "서양 윤리 사상"),
                ch("soc_ethics_thought", 4, "사회사상")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_kor_geo",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "한국지리",
            titleEn = "Korean Geography",
            chapters = listOf(
                ch("soc_kor_geo", 1, "국토 인식과 지리 정보"),
                ch("soc_kor_geo", 2, "지형 환경과 인간 생활"),
                ch("soc_kor_geo", 3, "기후 환경과 인간 생활"),
                ch("soc_kor_geo", 4, "거주 공간의 변화와 지역 개발"),
                ch("soc_kor_geo", 5, "생산과 소비의 공간"),
                ch("soc_kor_geo", 6, "인구 변화와 다문화 공간"),
                ch("soc_kor_geo", 7, "우리나라의 지역 이해")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_world_geo",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "세계지리",
            titleEn = "World Geography",
            chapters = listOf(
                ch("soc_world_geo", 1, "세계화와 지역 이해"),
                ch("soc_world_geo", 2, "세계의 자연환경과 인간 생활"),
                ch("soc_world_geo", 3, "세계의 인문환경과 인문경관"),
                ch("soc_world_geo", 4, "몬순 아시아와 오세아니아"),
                ch("soc_world_geo", 5, "건조 아시아와 북부 아프리카"),
                ch("soc_world_geo", 6, "유럽과 북부 아메리카"),
                ch("soc_world_geo", 7, "사하라 이남 아프리카와 중·남부 아메리카")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_east_asia_hist",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "동아시아사",
            titleEn = "East Asian History",
            chapters = listOf(
                ch("soc_east_asia_hist", 1, "동아시아 역사의 시작"),
                ch("soc_east_asia_hist", 2, "동아시아 세계의 성립과 변화"),
                ch("soc_east_asia_hist", 3, "동아시아의 사회 변동과 문화 교류"),
                ch("soc_east_asia_hist", 4, "동아시아의 근대화 운동과 반제국주의 민족 운동"),
                ch("soc_east_asia_hist", 5, "오늘날의 동아시아")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_world_hist",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "세계사",
            titleEn = "World History",
            chapters = listOf(
                ch("soc_world_hist", 1, "인류의 출현과 문명의 발생"),
                ch("soc_world_hist", 2, "동아시아 지역의 역사"),
                ch("soc_world_hist", 3, "서아시아·인도 지역의 역사"),
                ch("soc_world_hist", 4, "유럽·아메리카 지역의 역사"),
                ch("soc_world_hist", 5, "제국주의와 두 차례 세계 대전"),
                ch("soc_world_hist", 6, "현대 세계의 변화")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_economy",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "경제",
            titleEn = "Economics",
            chapters = listOf(
                ch("soc_economy", 1, "경제생활과 경제 문제"),
                ch("soc_economy", 2, "시장과 경제 활동"),
                ch("soc_economy", 3, "국가와 경제 활동"),
                ch("soc_economy", 4, "세계 시장과 교역"),
                ch("soc_economy", 5, "경제생활과 금융")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_politics_law",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "정치와 법",
            titleEn = "Politics & Law",
            chapters = listOf(
                ch("soc_politics_law", 1, "민주주의와 헌법"),
                ch("soc_politics_law", 2, "민주 국가와 정부"),
                ch("soc_politics_law", 3, "정치 과정과 참여"),
                ch("soc_politics_law", 4, "개인 생활과 법"),
                ch("soc_politics_law", 5, "사회생활과 법"),
                ch("soc_politics_law", 6, "국제 관계와 한반도")
            )
        ),
        CurriculumSubjectSpec(
            id = "soc_culture",
            area = ExamAreaId.SOCIAL_INQUIRY,
            titleKo = "사회·문화",
            titleEn = "Society & Culture",
            chapters = listOf(
                ch("soc_culture", 1, "사회·문화 현상의 탐구"),
                ch("soc_culture", 2, "개인과 사회 구조"),
                ch("soc_culture", 3, "문화와 일상생활"),
                ch("soc_culture", 4, "사회 계층과 불평등"),
                ch("soc_culture", 5, "현대의 사회 변동")
            )
        ),

        // 6. 과학탐구 영역 (8과목)
        CurriculumSubjectSpec(
            id = "sci_phys_1",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "물리학 I",
            titleEn = "Physics I",
            chapters = listOf(
                ch("sci_phys_1", 1, "역학과 에너지"),
                ch("sci_phys_1", 2, "물질과 전자기장"),
                ch("sci_phys_1", 3, "파동과 정보 통신")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_phys_2",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "물리학 II",
            titleEn = "Physics II",
            chapters = listOf(
                ch("sci_phys_2", 1, "역학적 상호작용"),
                ch("sci_phys_2", 2, "전자기장"),
                ch("sci_phys_2", 3, "파동과 물질의 성질")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_chem_1",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "화학 I",
            titleEn = "Chemistry I",
            chapters = listOf(
                ch("sci_chem_1", 1, "화학의 첫걸음"),
                ch("sci_chem_1", 2, "원자의 세계"),
                ch("sci_chem_1", 3, "화학 결합과 분자의 세계"),
                ch("sci_chem_1", 4, "역동적인 화학 반응")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_chem_2",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "화학 II",
            titleEn = "Chemistry II",
            chapters = listOf(
                ch("sci_chem_2", 1, "물질의 세 가지 상태와 용액"),
                ch("sci_chem_2", 2, "반응 엔탈피와 화학 평형"),
                ch("sci_chem_2", 3, "반응 속도와 촉매"),
                ch("sci_chem_2", 4, "전기 화학과 이용")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_bio_1",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "생명과학 I",
            titleEn = "Biology I",
            chapters = listOf(
                ch("sci_bio_1", 1, "생명 과학의 이해"),
                ch("sci_bio_1", 2, "사람의 물질대사"),
                ch("sci_bio_1", 3, "항상성과 몸의 조절"),
                ch("sci_bio_1", 4, "유전"),
                ch("sci_bio_1", 5, "생태계와 상호작용")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_bio_2",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "생명과학 II",
            titleEn = "Biology II",
            chapters = listOf(
                ch("sci_bio_2", 1, "생명 과학의 역사"),
                ch("sci_bio_2", 2, "세포의 특성"),
                ch("sci_bio_2", 3, "세포 호흡과 광합성"),
                ch("sci_bio_2", 4, "유전자의 발현과 조절"),
                ch("sci_bio_2", 5, "생물의 진화와 다양성"),
                ch("sci_bio_2", 6, "생명 공학 기술과 인간 생활")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_earth_1",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "지구과학 I",
            titleEn = "Earth Science I",
            chapters = listOf(
                ch("sci_earth_1", 1, "고체 지구"),
                ch("sci_earth_1", 2, "대기와 해양"),
                ch("sci_earth_1", 3, "우주")
            )
        ),
        CurriculumSubjectSpec(
            id = "sci_earth_2",
            area = ExamAreaId.SCIENCE_INQUIRY,
            titleKo = "지구과학 II",
            titleEn = "Earth Science II",
            chapters = listOf(
                ch("sci_earth_2", 1, "지구의 형성과 역장"),
                ch("sci_earth_2", 2, "지구 구성 물질과 자원"),
                ch("sci_earth_2", 3, "한반도의 지질"),
                ch("sci_earth_2", 4, "해수의 운동과 순환"),
                ch("sci_earth_2", 5, "대기의 운동과 순환"),
                ch("sci_earth_2", 6, "행성의 운동"),
                ch("sci_earth_2", 7, "우리 은하와 우주의 구조")
            )
        ),

        // 7. 직업탐구 영역 (공통 + 선택 5과목 = 6과목)
        CurriculumSubjectSpec(
            id = "voc_career",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "성공적인 직업생활",
            titleEn = "Successful Career Life",
            chapters = listOf(
                ch("voc_career", 1, "일과 직업 세계의 이해"),
                ch("voc_career", 2, "진로 설계와 취업 준비"),
                ch("voc_career", 3, "근로 관계와 산업 안전")
            )
        ),
        CurriculumSubjectSpec(
            id = "voc_agri",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "농업 기초 기술",
            titleEn = "Basic Agricultural Technology",
            chapters = listOf(
                ch("voc_agri", 1, "농업의 이해와 재배 기초"),
                ch("voc_agri", 2, "생물 자원의 생산과 활용"),
                ch("voc_agri", 3, "농업 기술과 환경")
            )
        ),
        CurriculumSubjectSpec(
            id = "voc_industry",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "공업 일반",
            titleEn = "General Industry",
            chapters = listOf(
                ch("voc_industry", 1, "산업 구조와 기술 발달"),
                ch("voc_industry", 2, "제품 설계와 생산 공정"),
                ch("voc_industry", 3, "품질·안전 및 환경 관리")
            )
        ),
        CurriculumSubjectSpec(
            id = "voc_commerce",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "상업 경제",
            titleEn = "Commercial Economy",
            chapters = listOf(
                ch("voc_commerce", 1, "경제 활동과 상업"),
                ch("voc_commerce", 2, "기업 경영과 유통·마케팅"),
                ch("voc_commerce", 3, "금융·무역과 글로벌 경제")
            )
        ),
        CurriculumSubjectSpec(
            id = "voc_marine",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "수산·해운 산업 기초",
            titleEn = "Fisheries & Shipping Basics",
            chapters = listOf(
                ch("voc_marine", 1, "수산·해운 산업의 이해"),
                ch("voc_marine", 2, "해양 자원과 어업 기술"),
                ch("voc_marine", 3, "해상 운송과 안전 관리")
            )
        ),
        CurriculumSubjectSpec(
            id = "voc_human_dev",
            area = ExamAreaId.VOCATIONAL_INQUIRY,
            titleKo = "인간 발달",
            titleEn = "Human Development",
            chapters = listOf(
                ch("voc_human_dev", 1, "인간 발달의 이해와 태내기·영아기"),
                ch("voc_human_dev", 2, "유아기·아동기·청년기 발달"),
                ch("voc_human_dev", 3, "성인기·노년기와 가족 돌봄")
            )
        )
    )

    private val subjectMap: Map<String, CurriculumSubjectSpec> = allSubjects.associateBy { it.id }

    fun subjectsForAreas(areas: Set<ExamAreaId>): List<CurriculumSubjectSpec> =
        if (areas.isEmpty()) emptyList() else allSubjects.filter { it.area in areas }

    fun findSubject(subjectId: String): CurriculumSubjectSpec? = subjectMap[subjectId]

    fun findChapter(subjectId: String, chapterId: String): CurriculumChapterSpec? =
        subjectMap[subjectId]?.chapters?.firstOrNull { it.id == chapterId }

    /**
     * 사용자가 단원을 선택하지 않은 표준 과목에 대해서는 해당 과목의 전체 단원을 자동으로 선택하며,
     * 사용자 정의 과목이나 사용자 정의 단원 ID도 누락 없이 보존합니다.
     */
    fun resolveChaptersToSave(
        selectedSubjectIds: Set<String>,
        rawSelectedChapterIdsBySubject: Map<String, List<String>>
    ): Map<String, List<String>> {
        val resolved = linkedMapOf<String, List<String>>()
        for (subjectId in selectedSubjectIds) {
            val rawExplicit = rawSelectedChapterIdsBySubject[subjectId]
                .orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val spec = subjectMap[subjectId]
            if (spec != null) {
                resolved[subjectId] = if (rawExplicit.isEmpty()) {
                    spec.chapters.map { it.id }
                } else {
                    rawExplicit
                }
            } else {
                if (rawExplicit.isNotEmpty()) {
                    resolved[subjectId] = rawExplicit
                }
            }
        }
        return resolved
    }
}
