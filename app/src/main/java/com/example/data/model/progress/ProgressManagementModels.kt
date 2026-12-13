package com.example.data.model.progress

/**
 * 진도 관리 5대 최상위 범주 (독립적인 분류 및 재사용 체계)
 */
enum class RootProgressCategory(
    val titleKo: String,
    val titleEn: String,
    val numberRoman: String,
    val descriptionKo: String,
    val descriptionEn: String
) {
    EDUCATION_INFO(
        titleKo = "교육 정보",
        titleEn = "Education Info",
        numberRoman = "Ⅰ",
        descriptionKo = "학습 자료의 출처 및 관계자 관리 (플랫폼, 교육 기관, 강사, 저자)",
        descriptionEn = "Manage sources and educators (platforms, institutions, instructors, authors)"
    ),
    LEARNING_RESOURCE(
        titleKo = "학습 자료",
        titleEn = "Learning Resource",
        numberRoman = "Ⅱ",
        descriptionKo = "실제 학습 대상 관리 (강좌, 교재, 문제집, 모의고사, 기타 자료)",
        descriptionEn = "Manage actual materials (courses, books, workbooks, exams, files)"
    ),
    LEARNING_TAXONOMY(
        titleKo = "학습 분류",
        titleEn = "Learning Taxonomy",
        numberRoman = "Ⅲ",
        descriptionKo = "학습 내용의 체계적 분류 (과목, 학습 영역, 다단계 학습 단원)",
        descriptionEn = "Systematic syllabus classification (subjects, domains, multi-level chapters)"
    ),
    LEARNING_METHOD(
        titleKo = "학습 방식",
        titleEn = "Learning Method",
        numberRoman = "Ⅳ",
        descriptionKo = "학습 방법과 목적 분류 (학습 유형, 학습 단계, 학습 목적)",
        descriptionEn = "Classification of methods and goals (types, stages, purposes)"
    ),
    ASSESSMENT(
        titleKo = "평가 관리",
        titleEn = "Assessment",
        numberRoman = "Ⅴ",
        descriptionKo = "시험 및 학습 결과 관리 (시험 종류, 시행 정보, 평가 결과)",
        descriptionEn = "Exam and outcome management (exam types, administration, results)"
    )
}

/**
 * 5대 최상위 범주 산하의 세부 기능 그룹
 */
enum class ProgressCategoryGroup(
    val root: RootProgressCategory,
    val groupNumber: Int,
    val titleKo: String,
    val titleEn: String
) {
    // Ⅰ. 교육 정보
    EDUCATION_SOURCE(RootProgressCategory.EDUCATION_INFO, 1, "교육 출처", "Education Source"),
    EDUCATION_PERSON(RootProgressCategory.EDUCATION_INFO, 2, "교육 인력", "Education Personnel"),

    // Ⅱ. 학습 자료
    COURSE_RESOURCE(RootProgressCategory.LEARNING_RESOURCE, 1, "강좌", "Courses"),
    BOOK_RESOURCE(RootProgressCategory.LEARNING_RESOURCE, 2, "교재", "Textbooks"),
    PROBLEM_RESOURCE(RootProgressCategory.LEARNING_RESOURCE, 3, "문제 자료", "Problem Materials"),
    OTHER_RESOURCE(RootProgressCategory.LEARNING_RESOURCE, 4, "기타 자료", "Other Materials"),

    // Ⅲ. 학습 분류
    SUBJECT(RootProgressCategory.LEARNING_TAXONOMY, 1, "과목", "Subjects"),
    LEARNING_DOMAIN(RootProgressCategory.LEARNING_TAXONOMY, 2, "학습 영역", "Learning Domains"),
    LEARNING_CHAPTER(RootProgressCategory.LEARNING_TAXONOMY, 3, "학습 단원", "Syllabus Chapters"),

    // Ⅳ. 학습 방식
    LEARNING_TYPE(RootProgressCategory.LEARNING_METHOD, 1, "학습 유형", "Learning Types"),
    LEARNING_STAGE(RootProgressCategory.LEARNING_METHOD, 2, "학습 단계", "Learning Stages"),
    LEARNING_PURPOSE(RootProgressCategory.LEARNING_METHOD, 3, "학습 목적", "Learning Purposes"),

    // Ⅴ. 평가 관리
    EXAM_KIND(RootProgressCategory.ASSESSMENT, 1, "시험 종류", "Exam Kinds"),
    EXAM_ADMINISTRATION(RootProgressCategory.ASSESSMENT, 2, "시행 정보", "Exam Administration"),
    EVALUATION_METRIC(RootProgressCategory.ASSESSMENT, 3, "평가 결과/지표", "Evaluation Metrics")
}

/**
 * 다단계 계층형 범주 노드 (Tree Node)
 * - depth 제한 없는 무한 계층 지원 (과목 -> 영역 -> 대단원 -> 중단원 -> 소단원 등)
 * - 독립적으로 관리되어 여러 학습 항목에서 공통 참조 및 롤업 연결
 */
data class ProgressCategoryNode(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val rootCategory: RootProgressCategory,
    val group: ProgressCategoryGroup,
    val sortOrder: Int = 0,
    val isUserDefined: Boolean = false,
    val isActive: Boolean = true,
    val description: String = "",
    val depth: Int = 0,
    val iconKey: String? = null
)

/**
 * 학습 항목 유형 (Type of Learning Item)
 */
enum class ProgressItemType(
    val titleKo: String,
    val titleEn: String,
    val defaultUnitKo: String,
    val defaultUnitEn: String
) {
    COURSE("강좌", "Course", "강", "Lectures"),
    BOOK("교재", "Textbook", "쪽", "Pages"),
    WORKBOOK("문제집", "Workbook", "문항", "Problems"),
    MOCK_EXAM("모의고사", "Mock Exam", "회", "Rounds"),
    SELF_STUDY("자율 학습", "Self Study", "단원", "Units"),
    OTHER("기타 자료", "Other Resource", "항목", "Items")
}

/**
 * 진도 측정 방식 (Progress Measurement Mode)
 */
enum class ProgressMetricMode(
    val titleKo: String,
    val titleEn: String,
    val descriptionKo: String
) {
    QUANTITY("수량 기반", "Quantity Based", "완료 수량 / 전체 수량으로 진도율 자동 계산"),
    SECTION("구간 기반", "Section Based", "완료된 단원·구간 수로 진도율 자동 계산"),
    MANUAL("수동 입력", "Manual Input", "사용자가 직접 진도율(%) 입력")
}

/**
 * 학습 항목 우선순위
 */
enum class LearningPriority(val titleKo: String, val titleEn: String) {
    HIGH("높음", "High"),
    NORMAL("보통", "Normal"),
    LOW("낮음", "Low")
}

/**
 * 학습 상태 (Learning Status)
 */
enum class LearningItemStatus(val titleKo: String, val titleEn: String) {
    PLANNED("예정", "Planned"),
    IN_PROGRESS("진행 중", "In Progress"),
    COMPLETED("완료", "Completed"),
    ON_HOLD("보류", "On Hold")
}

/**
 * 숙련도 수준 (Proficiency Level - 진도율과 별개로 관리)
 */
enum class ProficiencyLevel(
    val stars: Int,
    val titleKo: String,
    val titleEn: String
) {
    NOT_SET(0, "미설정", "Not Set"),
    BEGINNER(1, "입문", "Beginner"),
    GROWING(2, "성장", "Growing"),
    PROFICIENT(3, "숙련", "Proficient"),
    MASTERED(4, "완성", "Mastered")
}

/**
 * 강좌 차시 상세 (강의별 완료 여부 등)
 */
data class CourseEpisodeDetail(
    val episodeNumber: Int,
    val title: String,
    val durationMinutes: Int = 0,
    val isCompleted: Boolean = false,
    val completedDate: String? = null
)

/**
 * 교재 목차 상세
 */
data class BookChapterDetail(
    val chapterNumber: String,
    val title: String,
    val pageRange: String = "",
    val isCompleted: Boolean = false
)

/**
 * 누적 학습 기록 (하나의 학습 항목에 여러 날짜별로 누적 보존)
 */
data class ProgressLogEntry(
    val id: String,
    val date: String, // YYYY-MM-DD
    val amountStudied: Double = 0.0,
    val studyDurationMinutes: Int = 0,
    val studyContent: String = "",
    val resultSummary: String = "",
    val memo: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 개별 학습 항목 (9개 데이터 그룹 완벽 보유)
 */
data class LearningProgressItem(
    // 1. 기본 정보
    val id: String,
    val title: String,
    val itemType: ProgressItemType = ProgressItemType.COURSE,
    val description: String = "",
    val customIdentifier: String = "",

    // 2. 교육 정보 (다중 연결 지원)
    val educationSourceIds: List<String> = emptyList(), // 교육 출처(플랫폼, 기관, 지점) ID 목록
    val educationPersonIds: List<String> = emptyList(), // 교육 인력(강사, 저자 등) ID 목록

    // 3. 학습 분류 (계층 연결)
    val subjectId: String? = null,
    val domainId: String? = null,
    val chapterIds: List<String> = emptyList(), // 대단원, 중단원, 소단원 ID 목록

    // 4. 학습 설정
    val learningTypeId: String? = null,
    val learningStageId: String? = null,
    val learningPurposeId: String? = null,
    val priority: LearningPriority = LearningPriority.NORMAL,
    val customCategory: String = "",

    // 5. 진도 정보
    val progressMode: ProgressMetricMode = ProgressMetricMode.QUANTITY,
    val progressUnit: String = "강",
    val totalAmount: Double = 40.0,
    val completedAmount: Double = 0.0,
    val manualProgressPercent: Int = 0,
    val completionCondition: String = "",

    // 6. 일정 정보
    val targetStartDate: String? = null,
    val actualStartDate: String? = null,
    val targetEndDate: String? = null,
    val actualEndDate: String? = null,
    val reviewDate: String? = null,

    // 7. 누적 학습 기록
    val studyLogs: List<ProgressLogEntry> = emptyList(),

    // 8. 평가 정보 (진도율과 별개인 숙련도 및 시험 결과)
    val relatedExamId: String? = null,
    val score: Double? = null,
    val correctRatePercent: Int? = null,
    val proficiencyLevel: ProficiencyLevel = ProficiencyLevel.NOT_SET,
    val weakPoints: String = "",

    // 9. 관리 정보
    val status: LearningItemStatus = LearningItemStatus.IN_PROGRESS,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isArchived: Boolean = false,
    val memo: String = "",

    // 유형별 확장 데이터
    val episodes: List<CourseEpisodeDetail> = emptyList(),
    val chapters: List<BookChapterDetail> = emptyList(),
    val relatedItemIds: List<String> = emptyList() // Notion 관계형 링크 (다른 학습 항목과 양방향 연결)
) {
    /**
     * 최종 진도율 계산 (0 ~ 100%)
     */
    val progressRatePercent: Int
        get() = when (progressMode) {
            ProgressMetricMode.MANUAL -> manualProgressPercent.coerceIn(0, 100)
            ProgressMetricMode.SECTION -> {
                if (chapters.isNotEmpty()) {
                    val completed = chapters.count { it.isCompleted }
                    ((completed.toDouble() / chapters.size.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                } else if (totalAmount > 0.0) {
                    ((completedAmount / totalAmount) * 100.0).toInt().coerceIn(0, 100)
                } else {
                    0
                }
            }
            ProgressMetricMode.QUANTITY -> {
                if (episodes.isNotEmpty() && itemType == ProgressItemType.COURSE) {
                    val completed = episodes.count { it.isCompleted }
                    ((completed.toDouble() / episodes.size.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                } else if (totalAmount > 0.0) {
                    ((completedAmount / totalAmount) * 100.0).toInt().coerceIn(0, 100)
                } else {
                    0
                }
            }
        }

    val remainingAmount: Double
        get() = (totalAmount - completedAmount).coerceAtLeast(0.0)

    val isEffectivelyCompleted: Boolean
        get() = status == LearningItemStatus.COMPLETED || progressRatePercent >= 100
}
