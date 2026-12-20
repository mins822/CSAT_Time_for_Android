package com.example.domain.alarm

import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.repository.MockExamLogRange
import com.example.ui.screens.timer.CsatEmbeddedData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 수능 실전 모의고사 타종 연동 7개 영역 매핑 (설계서 U4 · U5-1 · U5-2).
 */
enum class MockExamArea(
    val groupId: String,
    val startNodeId: String,
    val mainNodeId: String,
    val endNodeId: String,
    val titleKo: String,
    val titleEn: String
) {
    KOREAN("kor", "003", "005", "007", "국어 영역", "Korean"),
    MATH("math", "009", "011", "013", "수학 영역", "Mathematics"),
    ENGLISH("eng", "015", "ENG_1307", "018", "영어 영역", "English"),
    KOREAN_HISTORY("hist", "020", "022", "024", "한국사 영역", "Korean History"),
    INQUIRY_1("inq1", "025", "026", "028", "탐구 제1선택", "Inquiry (1st)"),
    INQUIRY_2("inq2", "025", "029", "031", "탐구 제2선택", "Inquiry (2nd)"),
    SECOND_LANG("lang", "033", "035", "037", "제2외국어 / 한문", "Second Lang / Hanja");

    fun title(isKorean: Boolean): String = if (isKorean) titleKo else titleEn
}

data class ActiveMockExamContext(
    val block: StudyBlock,
    val date: PlannerDate,
    val subjectIds: List<String>,
    val materialIds: List<String>,
    val baselineSeconds: Long,
    val area: MockExamArea,
    val logRange: MockExamLogRange,
    val startedAtEpochMs: Long,
    val mainBellReached: Boolean = false,
    val activeAccumulatedMs: Long = 0L
) {
    val recordedDurationSeconds: Long
        get() = (activeAccumulatedMs / 1000L).coerceAtLeast(1L)
}

/**
 * 학습 기록 화면에서 모의고사 타종을 시작했을 때, 타종 세션 동안 선택된 플랜/영역/누적시간을 보관하고
 * 해당 영역의 종료령 도달 시 결과 화면(`ENDED_PENDING`, `BELL_PRACTICE`)으로 인계하는 추적기.
 */
class MockExamBellSessionTracker {
    private val lock = Any()
    private val _activeContext = MutableStateFlow<ActiveMockExamContext?>(null)
    val activeContext: StateFlow<ActiveMockExamContext?> = _activeContext.asStateFlow()

    fun current(): ActiveMockExamContext? = _activeContext.value

    fun beginContext(
        block: StudyBlock,
        date: PlannerDate,
        subjectIds: List<String>,
        materialIds: List<String>,
        baselineSeconds: Long,
        area: MockExamArea,
        logRange: MockExamLogRange,
        startedAtEpochMs: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            _activeContext.value = ActiveMockExamContext(
                block = block,
                date = date,
                subjectIds = subjectIds.distinct(),
                materialIds = materialIds.distinct(),
                baselineSeconds = baselineSeconds.coerceAtLeast(0L),
                area = area,
                logRange = logRange,
                startedAtEpochMs = startedAtEpochMs,
                mainBellReached = false,
                activeAccumulatedMs = 0L
            )
        }
    }

    /**
     * 타종이 일시정지/드래그 중이 아닐 때 프레임 경과 시간([deltaMs])을 반영합니다.
     * - [MockExamLogRange.MAIN_TO_END]는 본령 도달 이후부터만 시간을 누적합니다.
     */
    fun onActiveTick(
        deltaMs: Long,
        currentNodeId: String?,
        currentClockSec: Double? = null
    ) {
        if (deltaMs <= 0L) return
        synchronized(lock) {
            val ctx = _activeContext.value ?: return
            val mainClockSec = CsatEmbeddedData.CUE_NODE_BY_ID[ctx.area.mainNodeId]?.defaultTimeSec?.toDouble()
            val reachedMain = ctx.mainBellReached ||
                currentNodeId == ctx.area.mainNodeId ||
                (mainClockSec != null && currentClockSec != null && currentClockSec >= mainClockSec - 0.05)

            val addMs = when (ctx.logRange) {
                MockExamLogRange.PRELIM_TO_END,
                MockExamLogRange.SESSION_START_TO_END -> deltaMs
                MockExamLogRange.MAIN_TO_END -> if (reachedMain) deltaMs else 0L
            }
            _activeContext.value = ctx.copy(
                mainBellReached = reachedMain,
                activeAccumulatedMs = (ctx.activeAccumulatedMs + addMs).coerceAtLeast(0L)
            )
        }
    }

    fun markMainBellReachedIfMatched(nodeId: String?) {
        if (nodeId.isNullOrBlank()) return
        synchronized(lock) {
            val ctx = _activeContext.value ?: return
            if (!ctx.mainBellReached && ctx.area.mainNodeId == nodeId) {
                _activeContext.value = ctx.copy(mainBellReached = true)
            }
        }
    }

    fun isAreaEndBell(nodeId: String?): Boolean {
        val ctx = _activeContext.value ?: return false
        return !nodeId.isNullOrBlank() && nodeId == ctx.area.endNodeId
    }

    fun completeAndConsume(): ActiveMockExamContext? {
        synchronized(lock) {
            val ctx = _activeContext.value ?: return null
            _activeContext.value = null
            return ctx
        }
    }

    fun clear() {
        synchronized(lock) {
            _activeContext.value = null
        }
    }
}

/**
 * 해당 학습 블록이 실전 모의고사 자료와 연결되어 있는지 판별합니다.
 */
fun isMockExamStudyBlock(
    block: StudyBlock,
    materialsById: Map<String, LearningMaterialItem>
): Boolean {
    val ids = block.entry?.allMaterialIds.orEmpty()
    if (ids.any { id ->
            val mat = materialsById[id]
            mat != null && (
                MaterialKindPreset.MOCK_EXAM in mat.presetKinds ||
                    mat.customKind.contains("모의고사") ||
                    mat.customKind.contains("mock", ignoreCase = true)
                )
        }
    ) {
        return true
    }
    return false
}

/**
 * U5-2: 학습 블록과 연결된 자료·과목에서 수능 영역을 자동 추론합니다.
 * - 탐구 제1선택 / 제2선택 구분 없이 포괄적인 '탐구/사탐/과탐'만 지정되었거나,
 *   추론할 수 없거나, 복수 영역이 혼재하면 `null`을 반환해 영역 선택 팝업을 띄웁니다.
 */
fun detectMockExamAreaFromBlock(
    block: StudyBlock,
    materialsById: Map<String, LearningMaterialItem>,
    subjectsById: Map<String, UserSubjectEntity>
): MockExamArea? {
    val detected = linkedSetOf<MockExamArea>()
    var hasGenericInquiryWithoutOrder = false

    val inspectText: (String) -> Unit = { raw ->
        val t = raw.trim()
        if (t.isNotEmpty()) {
            when {
                t.contains("제2외국어") || t.contains("한문") || t.contains("중국어") ||
                    t.contains("일본어") || t.contains("프랑스어") || t.contains("독일어") ||
                    t.contains("스페인어") || t.contains("러시아어") || t.contains("아랍어") ||
                    t.contains("베트남어") || t.contains("Second", ignoreCase = true) -> {
                    detected.add(MockExamArea.SECOND_LANG)
                }
                t.contains("한국사") || t.contains("Korean History", ignoreCase = true) -> {
                    detected.add(MockExamArea.KOREAN_HISTORY)
                }
                t.contains("탐구1") || t.contains("제1선택") || t.contains("1선택") ||
                    t.contains("Elective 1", ignoreCase = true) || t.contains("Inquiry (1st)", ignoreCase = true) -> {
                    detected.add(MockExamArea.INQUIRY_1)
                }
                t.contains("탐구2") || t.contains("제2선택") || t.contains("2선택") ||
                    t.contains("Elective 2", ignoreCase = true) || t.contains("Inquiry (2nd)", ignoreCase = true) -> {
                    detected.add(MockExamArea.INQUIRY_2)
                }
                t.contains("국어") || t.contains("화법") || t.contains("독서") ||
                    t.contains("언어와 매체") || t.contains("문학") || t.contains("Korean", ignoreCase = true) -> {
                    detected.add(MockExamArea.KOREAN)
                }
                t.contains("수학") || t.contains("미적분") || t.contains("기하") ||
                    t.contains("확률") || t.contains("대수") || t.contains("Math", ignoreCase = true) -> {
                    detected.add(MockExamArea.MATH)
                }
                t.contains("영어") || t.contains("English", ignoreCase = true) -> {
                    detected.add(MockExamArea.ENGLISH)
                }
                t.contains("탐구") || t.contains("사탐") || t.contains("과탐") || t.contains("직탐") ||
                    t.contains("물리") || t.contains("화학") || t.contains("생명") || t.contains("지구") ||
                    t.contains("윤리") || t.contains("지리") || t.contains("경제") || t.contains("정치") ||
                    t.contains("사회") || t.contains("세계사") || t.contains("동아시아") -> {
                    hasGenericInquiryWithoutOrder = true
                }
            }
        }
    }

    val linkedMats = block.entry?.allMaterialIds.orEmpty().mapNotNull { materialsById[it] }
    linkedMats.forEach { mat ->
        mat.selectedAreas.forEach { area ->
            when (area) {
                ExamAreaId.KOREAN -> detected.add(MockExamArea.KOREAN)
                ExamAreaId.MATH -> detected.add(MockExamArea.MATH)
                ExamAreaId.ENGLISH -> detected.add(MockExamArea.ENGLISH)
                ExamAreaId.KOREAN_HISTORY -> detected.add(MockExamArea.KOREAN_HISTORY)
                ExamAreaId.SOCIAL_INQUIRY,
                ExamAreaId.SCIENCE_INQUIRY,
                ExamAreaId.VOCATIONAL_INQUIRY -> hasGenericInquiryWithoutOrder = true
            }
        }
        mat.selectedSubjectIds.forEach { sid ->
            subjectsById[sid]?.let { subj ->
                inspectText(subj.effectiveName)
            }
        }
        inspectText(mat.title)
    }

    inspectText(block.categoryName)
    inspectText(block.label)

    if (hasGenericInquiryWithoutOrder &&
        MockExamArea.INQUIRY_1 !in detected &&
        MockExamArea.INQUIRY_2 !in detected
    ) {
        return null
    }
    return if (detected.size == 1) detected.first() else null
}
