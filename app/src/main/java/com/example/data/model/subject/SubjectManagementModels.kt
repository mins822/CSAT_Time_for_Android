package com.example.data.model.subject

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType

/**
 * 지원 교육과정 버전 (신규 교육과정은 기존 데이터를 덮어쓰지 않고 버전으로 분리 관리)
 */
enum class CurriculumVersionId(
    val id: String,
    val titleKo: String,
    val titleEn: String
) {
    KR_2015("kr_2015", "2015 개정 교육과정", "2015 Revised Curriculum"),
    KR_2022("kr_2022", "2022 개정 교육과정", "2022 Revised Curriculum");

    companion object {
        fun fromId(id: String?): CurriculumVersionId? =
            entries.firstOrNull { it.id == id }
    }
}

/**
 * 단원별 학습 상태 (자료별 진도율과 분리하여 관리)
 */
enum class ChapterStudyStatus(
    val titleKo: String,
    val titleEn: String
) {
    NOT_STARTED("미학습", "Not Started"),
    PLANNED("학습 예정", "Planned"),
    IN_PROGRESS("학습 중", "In Progress"),
    COMPLETED("학습 완료", "Completed"),
    NEEDS_REVIEW("복습 필요", "Needs Review");

    companion object {
        fun fromKey(key: String?): ChapterStudyStatus =
            entries.firstOrNull { it.name == key } ?: NOT_STARTED
    }
}

/**
 * 과목 전체 학습 상태 요약
 */
enum class SubjectStudyStatus(
    val titleKo: String,
    val titleEn: String
) {
    UNSTUDIED("미학습", "Unstudied"),
    IN_PROGRESS("진행 중", "In Progress"),
    COMPLETED("완료", "Completed")
}

/**
 * 학습 자료 ↔ 과목·단원 연결 유형
 */
enum class MaterialRelationType {
    SUBJECT,
    CHAPTER;

    companion object {
        fun fromKey(key: String?): MaterialRelationType =
            entries.firstOrNull { it.name == key } ?: SUBJECT
    }
}

/**
 * A. 사용자가 실제로 관리하는 과목 (표준 교육과정 CurriculumSubjectSpec과 분리)
 */
@Entity(
    tableName = "user_subjects",
    indices = [
        Index(value = ["areaId"]),
        Index(value = ["curriculumSubjectId"]),
        Index(value = ["sortOrder"]),
        Index(value = ["isActive"])
    ]
)
data class UserSubjectEntity(
    @PrimaryKey
    val id: String,
    val curriculumSubjectId: String? = null,
    val areaId: String,
    val name: String,
    val displayName: String? = null,
    val curriculumId: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val effectiveName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: name

    val isCustomSubject: Boolean
        get() = curriculumSubjectId.isNullOrBlank()

    val examArea: ExamAreaId?
        get() = ExamAreaId.entries.firstOrNull { it.name == areaId }
}

/**
 * B. 사용자 과목에서 실제로 사용하는 단원 계층 구조 (parentId 기반 대·중·소단원 확장 가능)
 */
@Entity(
    tableName = "subject_chapters",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["parentId"]),
        Index(value = ["curriculumChapterId"]),
        Index(value = ["subjectId", "sortOrder"])
    ]
)
data class SubjectChapterEntity(
    @PrimaryKey
    val id: String,
    val subjectId: String,
    val curriculumChapterId: String? = null,
    val parentId: String? = null,
    val name: String,
    val level: Int = 1,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
) {
    val isCustomChapter: Boolean
        get() = curriculumChapterId.isNullOrBlank()
}

/**
 * C. 과목별 학습 목표
 */
@Entity(
    tableName = "subject_goals",
    indices = [Index(value = ["subjectId"])]
)
data class SubjectGoalEntity(
    @PrimaryKey
    val id: String,
    val subjectId: String,
    val targetDate: Long? = null,
    val targetDescription: String? = null,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * D. 학습 자료 ↔ 과목·단원 연결 정보 (공통 연동 영역, 고유 ID로 중복 방지)
 */
@Entity(
    tableName = "learning_material_relations",
    indices = [
        Index(value = ["materialId"]),
        Index(value = ["subjectId"]),
        Index(value = ["chapterId"]),
        Index(value = ["materialId", "subjectId"])
    ]
)
data class LearningMaterialRelationEntity(
    @PrimaryKey
    val id: String,
    val materialId: String,
    val subjectId: String,
    val chapterId: String? = null,
    val relationType: String = MaterialRelationType.SUBJECT.name,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        fun buildId(
            materialId: String,
            subjectId: String,
            chapterId: String?,
            relationType: MaterialRelationType
        ): String {
            val chPart = chapterId?.takeIf { it.isNotBlank() } ?: "ALL"
            return "${materialId}__${subjectId}__${relationType.name}__${chPart}"
        }
    }
}

/**
 * E. 과목의 단원별 학습 상태 (자료별 진도율과 분리)
 */
@Entity(
    tableName = "subject_chapter_progress",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["chapterId"]),
        Index(value = ["subjectId", "chapterId"], unique = true)
    ]
)
data class SubjectChapterProgressEntity(
    @PrimaryKey
    val id: String,
    val subjectId: String,
    val chapterId: String,
    val status: String = ChapterStudyStatus.NOT_STARTED.name,
    val memo: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val studyStatus: ChapterStudyStatus
        get() = ChapterStudyStatus.fromKey(status)

    companion object {
        fun buildId(subjectId: String, chapterId: String): String = "${subjectId}__${chapterId}"
    }
}

/**
 * F. 실제 학습 활동 기록 (원본 학습 시간은 1건만 저장하고, 복수 과목 연결 시 linkedSubjectIdsCsv로 참조)
 */
@Entity(
    tableName = "learning_records",
    indices = [
        Index(value = ["materialId"]),
        Index(value = ["subjectId"]),
        Index(value = ["chapterId"]),
        Index(value = ["createdAt"])
    ]
)
data class LearningRecordEntity(
    @PrimaryKey
    val id: String,
    val materialId: String? = null,
    val materialTitleSnapshot: String = "",
    val subjectId: String? = null,
    val linkedSubjectIdsCsv: String = "",
    val chapterId: String? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val durationSeconds: Long = 0L,
    val amountStudied: Int = 0,
    val content: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val allSubjectIds: Set<String>
        get() = buildSet {
            subjectId?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            linkedSubjectIdsCsv
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach(::add)
        }

    val isMultiSubjectRecord: Boolean
        get() = allSubjectIds.size > 1
}

/**
 * 표준 교육과정 카탈로그 단원 템플릿 (대·중·소단원 계층 확장 지원)
 */
data class StandardChapterTemplate(
    val id: String,
    val parentId: String? = null,
    val nameKo: String,
    val nameEn: String = nameKo,
    val level: Int = 1
)

/**
 * 표준 교육과정 과목 템플릿 (2015 개정 / 2022 개정 구분)
 */
data class StandardCurriculumSubjectTemplate(
    val curriculumVersion: CurriculumVersionId,
    val subjectId: String,
    val area: ExamAreaId,
    val titleKo: String,
    val titleEn: String,
    val chapters: List<StandardChapterTemplate>
)

/**
 * 계층형 단원 트리 노드 (UI 표시 및 하위 단원 일괄 선택용)
 */
data class SubjectChapterTreeNode(
    val chapter: SubjectChapterEntity,
    val progress: SubjectChapterProgressEntity?,
    val linkedMaterialCount: Int,
    val children: List<SubjectChapterTreeNode> = emptyList()
)

/**
 * 과목별 통합 학습 현황 (진도율 단순 평균 금지: 명확한 지표 기반 집계)
 */
data class SubjectStatistics(
    val subjectId: String,
    val courseCount: Int,
    val bookCount: Int,
    val selfStudyCount: Int,
    val totalMaterialCount: Int,
    val inProgressMaterialCount: Int,
    val completedMaterialCount: Int,
    val totalDurationSeconds: Long,
    val hasSharedMultiSubjectRecords: Boolean,
    val latestRecord: LearningRecordEntity?,
    val completedChapterCount: Int,
    val totalActiveChapterCount: Int,
    val studyStatus: SubjectStudyStatus
)

/**
 * 과목 관리 메인 전체 요약 (명확한 수치 지표만 집계)
 */
data class SubjectManagementSummary(
    val totalSubjectCount: Int,
    val activeSubjectCount: Int,
    val linkedCourseCount: Int,
    val linkedBookCount: Int,
    val linkedSelfStudyCount: Int,
    val totalStudyDurationSeconds: Long,
    val latestRecord: LearningRecordEntity?
) {
    val totalLinkedMaterialCount: Int
        get() = linkedCourseCount + linkedBookCount + linkedSelfStudyCount
}

/**
 * 진도 관리에서 과목 관리로 가져올 수 있는 과목 후보
 */
data class ImportableProgressSubjectCandidate(
    val subjectId: String,
    val area: ExamAreaId,
    val titleKo: String,
    val titleEn: String,
    val curriculumVersion: CurriculumVersionId,
    val linkedMaterialCount: Int,
    val sampleMaterialTitles: List<String>
)

/**
 * 과목 삭제 가능성 및 영향도 진단 결과
 */
data class SubjectDeleteImpact(
    val subjectId: String,
    val linkedCourseCount: Int,
    val linkedBookCount: Int,
    val linkedSelfStudyCount: Int,
    val linkedRecordCount: Int
) {
    val hasDependencies: Boolean
        get() = linkedCourseCount > 0 || linkedBookCount > 0 || linkedSelfStudyCount > 0 || linkedRecordCount > 0
}

/**
 * 과목 삭제 실행 결과
 */
enum class SubjectDeleteResult {
    DELETED_PERMANENTLY,
    DEACTIVATED_WITH_DEPENDENCIES
}

/**
 * 교육과정 버전별 표준 카탈로그 확장 (2015 개정 기존 CurriculumCatalog 재사용 + 2022 개정 추가)
 */
object ExtendedCurriculumCatalog {

    private fun sub(
        subjectId: String,
        majorIndex: Int,
        subIndex: Int,
        ko: String
    ): StandardChapterTemplate = StandardChapterTemplate(
        id = "${subjectId}_ch_${majorIndex}_$subIndex",
        parentId = "${subjectId}_ch_$majorIndex",
        nameKo = ko,
        nameEn = ko,
        level = 2
    )

    // 2015 개정 주요 과목의 대표 중단원 보강 (기존 대단원 ID 100% 보존)
    private val extraSubChapters2015: Map<String, List<StandardChapterTemplate>> = mapOf(
        "math_1" to listOf(
            sub("math_1", 1, 1, "지수와 로그"),
            sub("math_1", 1, 2, "지수함수와 로그함수의 그래프"),
            sub("math_1", 2, 1, "삼각함수의 뜻과 그래프"),
            sub("math_1", 2, 2, "사인법칙과 코사인법칙"),
            sub("math_1", 3, 1, "등차수열과 등비수열"),
            sub("math_1", 3, 2, "수열의 합과 수학적 귀납법")
        ),
        "math_2" to listOf(
            sub("math_2", 1, 1, "함수의 극한"),
            sub("math_2", 1, 2, "함수의 연속"),
            sub("math_2", 2, 1, "미분계수와 도함수"),
            sub("math_2", 2, 2, "도함수의 활용"),
            sub("math_2", 3, 1, "부정적분과 정적분"),
            sub("math_2", 3, 2, "정적분의 활용")
        ),
        "math_calculus" to listOf(
            sub("math_calculus", 1, 1, "수열의 극한과 급수"),
            sub("math_calculus", 2, 1, "여러 가지 함수의 미분"),
            sub("math_calculus", 2, 2, "여러 가지 미분법과 도함수의 활용"),
            sub("math_calculus", 3, 1, "여러 가지 적분법과 정적분의 활용")
        ),
        "sci_phys_1" to listOf(
            sub("sci_phys_1", 1, 1, "힘과 운동"),
            sub("sci_phys_1", 1, 2, "에너지와 열"),
            sub("sci_phys_1", 2, 1, "물질의 전기적·자기적 특성"),
            sub("sci_phys_1", 3, 1, "파동의 성질과 빛의 이중성")
        )
    )

    val subjects2015: List<StandardCurriculumSubjectTemplate> by lazy {
        CurriculumCatalog.allSubjects.map { spec ->
            val majors = spec.chapters.map { ch ->
                StandardChapterTemplate(
                    id = ch.id,
                    parentId = null,
                    nameKo = ch.titleKo,
                    nameEn = ch.titleEn,
                    level = 1
                )
            }
            val subs = extraSubChapters2015[spec.id].orEmpty()
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2015,
                subjectId = spec.id,
                area = spec.area,
                titleKo = spec.titleKo,
                titleEn = spec.titleEn,
                chapters = majors + subs
            )
        }
    }

    private fun ch22(subjectId: String, index: Int, ko: String): StandardChapterTemplate =
        StandardChapterTemplate(
            id = "${subjectId}_ch_$index",
            parentId = null,
            nameKo = ko,
            nameEn = ko,
            level = 1
        )

    val subjects2022: List<StandardCurriculumSubjectTemplate> by lazy {
        listOf(
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_kor_speech_lang",
                area = ExamAreaId.KOREAN,
                titleKo = "화법과 언어",
                titleEn = "Speech & Language (2022)",
                chapters = listOf(
                    ch22("kr22_kor_speech_lang", 1, "화법과 언어의 본질"),
                    ch22("kr22_kor_speech_lang", 2, "담화와 의사소통"),
                    ch22("kr22_kor_speech_lang", 3, "국어의 구조와 규범")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_kor_reading_writing",
                area = ExamAreaId.KOREAN,
                titleKo = "독서와 작문",
                titleEn = "Reading & Writing (2022)",
                chapters = listOf(
                    ch22("kr22_kor_reading_writing", 1, "독서와 작문의 본질"),
                    ch22("kr22_kor_reading_writing", 2, "주제 통합적 독서와 글쓰기"),
                    ch22("kr22_kor_reading_writing", 3, "비판적·창의적 독서와 작문")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_kor_literature",
                area = ExamAreaId.KOREAN,
                titleKo = "문학 (2022)",
                titleEn = "Literature (2022)",
                chapters = listOf(
                    ch22("kr22_kor_literature", 1, "문학의 본질과 갈래"),
                    ch22("kr22_kor_literature", 2, "한국 문학의 흐름"),
                    ch22("kr22_kor_literature", 3, "문학의 수용과 생산")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_math_algebra",
                area = ExamAreaId.MATH,
                titleKo = "대수",
                titleEn = "Algebra (2022)",
                chapters = listOf(
                    ch22("kr22_math_algebra", 1, "지수함수와 로그함수"),
                    ch22("kr22_math_algebra", 2, "삼각함수"),
                    ch22("kr22_math_algebra", 3, "수열")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_math_calc_1",
                area = ExamAreaId.MATH,
                titleKo = "미적분Ⅰ",
                titleEn = "Calculus I (2022)",
                chapters = listOf(
                    ch22("kr22_math_calc_1", 1, "함수의 극한과 연속"),
                    ch22("kr22_math_calc_1", 2, "미분"),
                    ch22("kr22_math_calc_1", 3, "적분")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_math_prob_stat",
                area = ExamAreaId.MATH,
                titleKo = "확률과 통계 (2022)",
                titleEn = "Probability & Statistics (2022)",
                chapters = listOf(
                    ch22("kr22_math_prob_stat", 1, "경우의 수"),
                    ch22("kr22_math_prob_stat", 2, "확률"),
                    ch22("kr22_math_prob_stat", 3, "통계")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_eng_1",
                area = ExamAreaId.ENGLISH,
                titleKo = "영어Ⅰ (2022)",
                titleEn = "English I (2022)",
                chapters = listOf(
                    ch22("kr22_eng_1", 1, "이해와 표현"),
                    ch22("kr22_eng_1", 2, "맥락과 추론"),
                    ch22("kr22_eng_1", 3, "논리 전개와 요약")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_eng_2",
                area = ExamAreaId.ENGLISH,
                titleKo = "영어Ⅱ (2022)",
                titleEn = "English II (2022)",
                chapters = listOf(
                    ch22("kr22_eng_2", 1, "심화 독해와 비판적 이해"),
                    ch22("kr22_eng_2", 2, "학술·실용 지문 분석"),
                    ch22("kr22_eng_2", 3, "통합 추론 및 간접 쓰기")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_soc_integrated",
                area = ExamAreaId.SOCIAL_INQUIRY,
                titleKo = "통합사회",
                titleEn = "Integrated Social Studies (2022)",
                chapters = listOf(
                    ch22("kr22_soc_integrated", 1, "인간·사회·환경과 행복"),
                    ch22("kr22_soc_integrated", 2, "자연환경과 인간"),
                    ch22("kr22_soc_integrated", 3, "생활 공간과 사회"),
                    ch22("kr22_soc_integrated", 4, "인권 보장과 헌법"),
                    ch22("kr22_soc_integrated", 5, "시장경제와 지속가능발전")
                )
            ),
            StandardCurriculumSubjectTemplate(
                curriculumVersion = CurriculumVersionId.KR_2022,
                subjectId = "kr22_sci_integrated",
                area = ExamAreaId.SCIENCE_INQUIRY,
                titleKo = "통합과학",
                titleEn = "Integrated Science (2022)",
                chapters = listOf(
                    ch22("kr22_sci_integrated", 1, "과학의 기초와 물질의 규칙성"),
                    ch22("kr22_sci_integrated", 2, "시스템과 상호작용"),
                    ch22("kr22_sci_integrated", 3, "변화와 다양성"),
                    ch22("kr22_sci_integrated", 4, "환경과 에너지")
                )
            )
        )
    }

    fun subjectsForVersion(version: CurriculumVersionId): List<StandardCurriculumSubjectTemplate> =
        when (version) {
            CurriculumVersionId.KR_2015 -> subjects2015
            CurriculumVersionId.KR_2022 -> subjects2022
        }

    fun findSubject(subjectId: String): StandardCurriculumSubjectTemplate? =
        subjects2015.firstOrNull { it.subjectId == subjectId }
            ?: subjects2022.firstOrNull { it.subjectId == subjectId }
}

/**
 * 단원 리스트를 parentId 기반 계층 트리로 변환합니다. (깊이 제한 없음)
 */
fun buildChapterTree(
    chapters: List<SubjectChapterEntity>,
    progressByChapterId: Map<String, SubjectChapterProgressEntity>,
    materialCountByChapterId: Map<String, Int>,
    includeInactive: Boolean = false
): List<SubjectChapterTreeNode> {
    val visible = if (includeInactive) chapters else chapters.filter { it.isActive }
    val validIds = visible.mapTo(hashSetOf()) { it.id }
    val byParent = visible.groupBy { ch ->
        val pid = ch.parentId
        if (pid != null && pid in validIds) pid else null
    }

    fun buildLevel(parentId: String?, visited: Set<String>): List<SubjectChapterTreeNode> {
        val list = byParent[parentId].orEmpty().sortedWith(
            compareBy<SubjectChapterEntity> { it.sortOrder }.thenBy { it.name }
        )
        return list.mapNotNull { ch ->
            if (ch.id in visited) return@mapNotNull null
            SubjectChapterTreeNode(
                chapter = ch,
                progress = progressByChapterId[ch.id],
                linkedMaterialCount = materialCountByChapterId[ch.id] ?: 0,
                children = buildLevel(ch.id, visited + ch.id)
            )
        }
    }

    return buildLevel(null, emptySet())
}

/**
 * 특정 단원의 모든 하위 단원 ID 집합을 반환합니다 (상위 단원 선택 시 하위 단원 함께 선택 지원).
 */
fun collectDescendantChapterIds(
    rootChapterId: String,
    chapters: List<SubjectChapterEntity>
): Set<String> {
    val byParent = chapters.groupBy { it.parentId }
    val result = linkedSetOf<String>()
    val queue = ArrayDeque<String>()
    queue.add(rootChapterId)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val children = byParent[current].orEmpty()
        for (child in children) {
            if (result.add(child.id)) {
                queue.add(child.id)
            }
        }
    }
    return result
}

/**
 * 과목별 통합 학습 현황 계산 (서로 다른 자료 진도율 평균 사용 금지)
 */
fun computeSubjectStatisticsFor(
    subjectId: String,
    chapters: List<SubjectChapterEntity>,
    chapterProgressList: List<SubjectChapterProgressEntity>,
    relations: List<LearningMaterialRelationEntity>,
    materialsById: Map<String, LearningMaterialItem>,
    records: List<LearningRecordEntity>
): SubjectStatistics {
    val linkedMaterialIds = relations
        .asSequence()
        .filter { it.subjectId == subjectId }
        .map { it.materialId }
        .toSet()

    val linkedMaterials = linkedMaterialIds.mapNotNull { materialsById[it] }
    val courseCount = linkedMaterials.count { it.materialType == MaterialType.COURSE }
    val bookCount = linkedMaterials.count { it.materialType == MaterialType.BOOK }
    val selfStudyCount = linkedMaterials.count { it.materialType == MaterialType.SELF_STUDY }
    val completedMaterialCount = linkedMaterials.count { it.isCompleted }
    val inProgressMaterialCount = linkedMaterials.count { !it.isCompleted && (it.headlineProgressPercent > 0 || it.studyLogs.isNotEmpty()) }

    val subjectRecords = records
        .filter { subjectId in it.allSubjectIds }
        .sortedByDescending { it.createdAt }
    val totalDurationSeconds = subjectRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
    val hasShared = subjectRecords.any { it.isMultiSubjectRecord }

    val activeChapters = chapters.filter { it.subjectId == subjectId && it.isActive }
    val progressByChapter = chapterProgressList
        .filter { it.subjectId == subjectId }
        .associateBy { it.chapterId }
    val completedChapterCount = activeChapters.count {
        progressByChapter[it.id]?.studyStatus == ChapterStudyStatus.COMPLETED
    }
    val anyChapterStarted = activeChapters.any {
        val st = progressByChapter[it.id]?.studyStatus
        st == ChapterStudyStatus.IN_PROGRESS || st == ChapterStudyStatus.COMPLETED || st == ChapterStudyStatus.NEEDS_REVIEW
    }

    val studyStatus = when {
        activeChapters.isNotEmpty() && completedChapterCount == activeChapters.size &&
            (linkedMaterials.isEmpty() || completedMaterialCount == linkedMaterials.size) -> SubjectStudyStatus.COMPLETED
        linkedMaterials.isNotEmpty() && completedMaterialCount == linkedMaterials.size &&
            (activeChapters.isEmpty() || completedChapterCount == activeChapters.size) -> SubjectStudyStatus.COMPLETED
        anyChapterStarted || inProgressMaterialCount > 0 || completedMaterialCount > 0 || subjectRecords.isNotEmpty() ->
            SubjectStudyStatus.IN_PROGRESS
        else -> SubjectStudyStatus.UNSTUDIED
    }

    return SubjectStatistics(
        subjectId = subjectId,
        courseCount = courseCount,
        bookCount = bookCount,
        selfStudyCount = selfStudyCount,
        totalMaterialCount = linkedMaterials.size,
        inProgressMaterialCount = inProgressMaterialCount,
        completedMaterialCount = completedMaterialCount,
        totalDurationSeconds = totalDurationSeconds,
        hasSharedMultiSubjectRecords = hasShared,
        latestRecord = subjectRecords.firstOrNull(),
        completedChapterCount = completedChapterCount,
        totalActiveChapterCount = activeChapters.size,
        studyStatus = studyStatus
    )
}

/**
 * 전체 과목 요약 계산 (복수 과목에 연결된 학습 기록의 시간 중복 합산 방지)
 */
fun computeOverallSubjectSummary(
    subjects: List<UserSubjectEntity>,
    relations: List<LearningMaterialRelationEntity>,
    materialsById: Map<String, LearningMaterialItem>,
    records: List<LearningRecordEntity>
): SubjectManagementSummary {
    val activeSubjectIds = subjects.filter { it.isActive }.mapTo(hashSetOf()) { it.id }
    val allSubjectIds = subjects.mapTo(hashSetOf()) { it.id }
    val linkedMaterialIds = relations
        .asSequence()
        .filter { it.subjectId in allSubjectIds }
        .map { it.materialId }
        .toSet()
    val linkedMaterials = linkedMaterialIds.mapNotNull { materialsById[it] }

    // 학습 기록은 고유 record.id 기준으로 1회만 합산 (중복 집계 방지)
    val distinctRecords = records
        .distinctBy { it.id }
        .filter { rec ->
            val recSubjs = rec.allSubjectIds
            recSubjs.isEmpty() || recSubjs.any { it in allSubjectIds }
        }
    val totalDuration = distinctRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) }
    val latest = distinctRecords.maxByOrNull { it.createdAt }

    return SubjectManagementSummary(
        totalSubjectCount = subjects.size,
        activeSubjectCount = activeSubjectIds.size,
        linkedCourseCount = linkedMaterials.count { it.materialType == MaterialType.COURSE },
        linkedBookCount = linkedMaterials.count { it.materialType == MaterialType.BOOK },
        linkedSelfStudyCount = linkedMaterials.count { it.materialType == MaterialType.SELF_STUDY },
        totalStudyDurationSeconds = totalDuration,
        latestRecord = latest
    )
}
