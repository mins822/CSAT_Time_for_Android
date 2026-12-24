package com.example.data.model.schedule

/**
 * 시험 영역별 세부 출제범위 항목.
 */
data class OfficialExamSubjectScope(
    val areaKo: String,
    val areaEn: String,
    val subjectKo: String,
    val subjectEn: String,
    val scopeKo: String,
    val scopeEn: String,
    val isNotConducted: Boolean = false
)

/**
 * 공식 시험(2028학년도 수능 등) 영역별 문항 수 · 시험 시간 · 배점 정보.
 */
data class OfficialExamSectionSpec(
    val periodKo: String,
    val periodEn: String,
    val areaKo: String,
    val areaEn: String,
    val questionCountKo: String,
    val questionCountEn: String,
    val durationKo: String,
    val durationEn: String,
    val pointsKo: String,
    val pointsEn: String,
    val noteKo: String,
    val noteEn: String
)

/**
 * 공식 학력평가 · 모의평가 · 대학수학능력시험 일정 데이터 모델.
 * - HTML/WebView 없이 순수 구조화 날짜 데이터로 앱 내부(시험 일정 화면 · 연간 달력 마커 · D-Day)에서 사용합니다.
 */
data class OfficialExamScheduleItem(
    val id: String,
    val academicYear: Int,
    val year: Int,
    val month: Int,
    val day: Int,
    val dayOfWeekKo: String,
    val dayOfWeekEn: String,
    val titleKo: String,
    val titleEn: String,
    val organizerKo: String,
    val organizerEn: String,
    val scopeKo: String,
    val scopeEn: String,
    val isExpected: Boolean = false,
    val isCsat: Boolean = false,
    val detailedScopes: List<OfficialExamSubjectScope> = emptyList(),
    val scoreReleaseDateKo: String? = null,
    val scoreReleaseDateEn: String? = null,
    val sectionSpecs: List<OfficialExamSectionSpec> = emptyList(),
    val extraNotesKo: List<String> = emptyList(),
    val extraNotesEn: List<String> = emptyList()
) {
    val isoDate: String
        get() = "%04d-%02d-%02d".format(year, month, day)

    fun formattedDate(isKo: Boolean): String = if (isKo) {
        "%04d.%02d.%02d (%s)".format(year, month, day, dayOfWeekKo)
    } else {
        "%04d.%02d.%02d (%s)".format(year, month, day, dayOfWeekEn)
    }

    fun calendarMarkerLabel(isKo: Boolean): String {
        val base = if (isKo) titleKo else titleEn
        return if (isExpected) {
            if (isKo) "$base (예정)" else "$base (Tentative)"
        } else {
            base
        }
    }
}

/**
 * 2028학년도(2027년 시행, 고3 기준) 모의고사 및 대학수학능력시험 공식 일정.
 */
object OfficialExamSchedules {
    const val ACADEMIC_YEAR_2028 = 2028
    const val EXECUTION_YEAR_2028 = 2027

    private fun commonCoreScopes(
        mathScopeKo: String,
        mathScopeEn: String,
        vocationalConducted: Boolean,
        secondLangKo: String,
        secondLangEn: String,
        secondLangScopeKo: String,
        secondLangScopeEn: String,
        secondLangNotConducted: Boolean,
        excludedSecondLangKo: String? = null,
        excludedSecondLangEn: String? = null
    ): List<OfficialExamSubjectScope> = buildList {
        add(
            OfficialExamSubjectScope(
                areaKo = "국어",
                areaEn = "Korean",
                subjectKo = "공통",
                subjectEn = "Common",
                scopeKo = "화법과 언어, 독서와 작문, 문학 전 범위",
                scopeEn = "Speech & Language, Reading & Writing, Literature (Full)"
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "수학",
                areaEn = "Math",
                subjectKo = "공통",
                subjectEn = "Common",
                scopeKo = mathScopeKo,
                scopeEn = mathScopeEn
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "영어",
                areaEn = "English",
                subjectKo = "공통",
                subjectEn = "Common",
                scopeKo = "영어Ⅰ, 영어Ⅱ 전 범위",
                scopeEn = "English I, English II (Full)"
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "한국사",
                areaEn = "Korean History",
                subjectKo = "공통",
                subjectEn = "Common",
                scopeKo = "한국사1, 2 전 범위",
                scopeEn = "Korean History 1, 2 (Full)"
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "탐구",
                areaEn = "Inquiry",
                subjectKo = "사회(통합사회)",
                subjectEn = "Social (Integrated)",
                scopeKo = "통합사회1, 2 전 범위",
                scopeEn = "Integrated Social Studies 1, 2 (Full)"
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "탐구",
                areaEn = "Inquiry",
                subjectKo = "과학(통합과학)",
                subjectEn = "Science (Integrated)",
                scopeKo = "통합과학1, 2 전 범위",
                scopeEn = "Integrated Science 1, 2 (Full)"
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "탐구",
                areaEn = "Inquiry",
                subjectKo = "직업(성공적인 직업생활)",
                subjectEn = "Vocational",
                scopeKo = if (vocationalConducted) "전 범위" else "미실시",
                scopeEn = if (vocationalConducted) "Full" else "Not Conducted",
                isNotConducted = !vocationalConducted
            )
        )
        add(
            OfficialExamSubjectScope(
                areaKo = "제2외국어/한문",
                areaEn = "2nd Lang / Hanja",
                subjectKo = secondLangKo,
                subjectEn = secondLangEn,
                scopeKo = secondLangScopeKo,
                scopeEn = secondLangScopeEn,
                isNotConducted = secondLangNotConducted
            )
        )
        if (excludedSecondLangKo != null && excludedSecondLangEn != null) {
            add(
                OfficialExamSubjectScope(
                    areaKo = "제2외국어/한문",
                    areaEn = "2nd Lang / Hanja",
                    subjectKo = excludedSecondLangKo,
                    subjectEn = excludedSecondLangEn,
                    scopeKo = "미실시",
                    scopeEn = "Not Conducted",
                    isNotConducted = true
                )
            )
        }
    }

    private const val SECOND_LANG_ALL_KO = "독일어, 프랑스어, 스페인어, 중국어, 일본어, 러시아어, 베트남어, 아랍어, 한문"
    private const val SECOND_LANG_ALL_EN = "German, French, Spanish, Chinese, Japanese, Russian, Vietnamese, Arabic, Hanja"
    private const val SECOND_LANG_ALL_MAY_KO = "독일어, 프랑스어, 스페인어, 중국어, 일본어, 러시아어, 베트남어Ⅰ, 아랍어Ⅰ, 한문Ⅰ"
    private const val SECOND_LANG_ALL_MAY_EN = "German, French, Spanish, Chinese, Japanese, Russian, Vietnamese I, Arabic I, Hanja I"

    val csat2028SectionSpecs: List<OfficialExamSectionSpec> = listOf(
        OfficialExamSectionSpec(
            periodKo = "1교시",
            periodEn = "Period 1",
            areaKo = "국어",
            areaEn = "Korean",
            questionCountKo = "45문항",
            questionCountEn = "45 items",
            durationKo = "80분",
            durationEn = "80 min",
            pointsKo = "100점 (2, 3점)",
            pointsEn = "100 pts (2, 3)",
            noteKo = "5지선다형 · 상대평가(표준점수/백분위/등급)",
            noteEn = "Multiple choice · Norm-referenced"
        ),
        OfficialExamSectionSpec(
            periodKo = "2교시",
            periodEn = "Period 2",
            areaKo = "수학",
            areaEn = "Math",
            questionCountKo = "30문항",
            questionCountEn = "30 items",
            durationKo = "100분",
            durationEn = "100 min",
            pointsKo = "100점 (2, 3, 4점)",
            pointsEn = "100 pts (2, 3, 4)",
            noteKo = "5지선다형 + 단답형 30%(9문항) · 상대평가",
            noteEn = "MCQ + 30% short answer (9 items) · Norm-referenced"
        ),
        OfficialExamSectionSpec(
            periodKo = "3교시",
            periodEn = "Period 3",
            areaKo = "영어",
            areaEn = "English",
            questionCountKo = "45문항",
            questionCountEn = "45 items",
            durationKo = "70분",
            durationEn = "70 min",
            pointsKo = "100점 (2, 3점)",
            pointsEn = "100 pts (2, 3)",
            noteKo = "5지선다형 (듣기 17문항 포함) · 절대평가(9등급)",
            noteEn = "MCQ (incl. 17 listening) · Absolute grading"
        ),
        OfficialExamSectionSpec(
            periodKo = "4교시",
            periodEn = "Period 4",
            areaKo = "한국사 (필수)",
            areaEn = "Korean History (Req.)",
            questionCountKo = "20문항",
            questionCountEn = "20 items",
            durationKo = "30분",
            durationEn = "30 min",
            pointsKo = "50점 (2, 3점)",
            pointsEn = "50 pts (2, 3)",
            noteKo = "5지선다형 · 필수 응시 · 절대평가(9등급)",
            noteEn = "MCQ · Required · Absolute grading"
        ),
        OfficialExamSectionSpec(
            periodKo = "4교시",
            periodEn = "Period 4",
            areaKo = "탐구 (사회/과학)",
            areaEn = "Inquiry (Social/Science)",
            questionCountKo = "과목당 25문항",
            questionCountEn = "25 items each",
            durationKo = "과목당 40분",
            durationEn = "40 min each",
            pointsKo = "과목당 50점 (1.5, 2, 2.5점)",
            pointsEn = "50 pts each (1.5, 2, 2.5)",
            noteKo = "통합사회·통합과학 모두 응시 필수, 점수 분리 산출 · 상대평가",
            noteEn = "Both Social & Science required, scored separately"
        ),
        OfficialExamSectionSpec(
            periodKo = "4교시",
            periodEn = "Period 4",
            areaKo = "탐구 (직업)",
            areaEn = "Inquiry (Vocational)",
            questionCountKo = "25문항",
            questionCountEn = "25 items",
            durationKo = "40분",
            durationEn = "40 min",
            pointsKo = "50점 (1.5, 2, 2.5점)",
            pointsEn = "50 pts (1.5, 2, 2.5)",
            noteKo = "성공적인 직업생활 · 상대평가",
            noteEn = "Successful Vocational Life · Norm-referenced"
        ),
        OfficialExamSectionSpec(
            periodKo = "5교시",
            periodEn = "Period 5",
            areaKo = "제2외국어/한문",
            areaEn = "2nd Lang / Hanja",
            questionCountKo = "20문항",
            questionCountEn = "20 items",
            durationKo = "30분",
            durationEn = "30 min",
            pointsKo = "50점 (2, 3점)",
            pointsEn = "50 pts (2, 3)",
            noteKo = "9개 과목 중 택 1 · 절대평가(9등급)",
            noteEn = "Choose 1 of 9 · Absolute grading"
        )
    )

    val schedules2028: List<OfficialExamScheduleItem> = listOf(
        OfficialExamScheduleItem(
            id = "exam_2028_03_24",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 3,
            day = 24,
            dayOfWeekKo = "수",
            dayOfWeekEn = "Wed",
            titleKo = "3월 학력평가",
            titleEn = "March Mock Exam",
            organizerKo = "서울특별시교육청",
            organizerEn = "Seoul Metropolitan Office of Education",
            scopeKo = "국/수/영/한/탐(직업 제외)",
            scopeEn = "Kor / Math / Eng / History / Inquiry (excl. Vocational)",
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ 전 범위\n확률과 통계: Ⅰ. 경우의 수 - 1. 순열과 조합 [12확통01-02]",
                mathScopeEn = "Algebra, Calculus I (Full)\nProb. & Stats: I. Counting - 1. Permutations & Combinations [12확통01-02]",
                vocationalConducted = false,
                secondLangKo = SECOND_LANG_ALL_KO,
                secondLangEn = SECOND_LANG_ALL_EN,
                secondLangScopeKo = "미실시",
                secondLangScopeEn = "Not Conducted",
                secondLangNotConducted = true
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_05_11",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 5,
            day = 11,
            dayOfWeekKo = "화",
            dayOfWeekEn = "Tue",
            titleKo = "5월 학력평가",
            titleEn = "May Mock Exam",
            organizerKo = "경기도교육청",
            organizerEn = "Gyeonggi Provincial Office of Education",
            scopeKo = "국/수/영/한/탐(직업 제외)",
            scopeEn = "Kor / Math / Eng / History / Inquiry (excl. Vocational)",
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ 전 범위\n확률과 통계: Ⅱ. 확률 - 1. 확률의 뜻과 활용 [12확통02-03]",
                mathScopeEn = "Algebra, Calculus I (Full)\nProb. & Stats: II. Probability - 1. Meaning & Use [12확통02-03]",
                vocationalConducted = false,
                secondLangKo = SECOND_LANG_ALL_MAY_KO,
                secondLangEn = SECOND_LANG_ALL_MAY_EN,
                secondLangScopeKo = "미실시",
                secondLangScopeEn = "Not Conducted",
                secondLangNotConducted = true
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_06_03",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 6,
            day = 3,
            dayOfWeekKo = "목",
            dayOfWeekEn = "Thu",
            titleKo = "6월 모의평가",
            titleEn = "June KICE Mock Evaluation",
            organizerKo = "한국교육과정평가원",
            organizerEn = "KICE",
            scopeKo = "전영역",
            scopeEn = "All Subjects",
            isExpected = true,
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ 전 범위\n확률과 통계: Ⅱ. 확률 [12확통02-06]",
                mathScopeEn = "Algebra, Calculus I (Full)\nProb. & Stats: II. Probability [12확통02-06]",
                vocationalConducted = true,
                secondLangKo = SECOND_LANG_ALL_KO,
                secondLangEn = SECOND_LANG_ALL_EN,
                secondLangScopeKo = "전 범위",
                secondLangScopeEn = "Full",
                secondLangNotConducted = false
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_07_08",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 7,
            day = 8,
            dayOfWeekKo = "목",
            dayOfWeekEn = "Thu",
            titleKo = "7월 학력평가",
            titleEn = "July Mock Exam",
            organizerKo = "인천광역시교육청",
            organizerEn = "Incheon Metropolitan Office of Education",
            scopeKo = "국/수/영/한/탐(직업 제외)",
            scopeEn = "Kor / Math / Eng / History / Inquiry (excl. Vocational)",
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ 전 범위\n확률과 통계: Ⅲ. 통계 - 1. 확률분포 [12확통03-04]",
                mathScopeEn = "Algebra, Calculus I (Full)\nProb. & Stats: III. Statistics - 1. Probability Distributions [12확통03-04]",
                vocationalConducted = false,
                secondLangKo = SECOND_LANG_ALL_KO,
                secondLangEn = SECOND_LANG_ALL_EN,
                secondLangScopeKo = "미실시",
                secondLangScopeEn = "Not Conducted",
                secondLangNotConducted = true
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_08_25",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 8,
            day = 25,
            dayOfWeekKo = "수",
            dayOfWeekEn = "Wed",
            titleKo = "8월 모의평가",
            titleEn = "August KICE Mock Evaluation",
            organizerKo = "한국교육과정평가원",
            organizerEn = "KICE",
            scopeKo = "전영역",
            scopeEn = "All Subjects",
            isExpected = true,
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ, 확률과 통계 전 범위",
                mathScopeEn = "Algebra, Calculus I, Probability & Statistics (Full)",
                vocationalConducted = true,
                secondLangKo = SECOND_LANG_ALL_KO,
                secondLangEn = SECOND_LANG_ALL_EN,
                secondLangScopeKo = "전 범위",
                secondLangScopeEn = "Full",
                secondLangNotConducted = false
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_10_19",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 10,
            day = 19,
            dayOfWeekKo = "화",
            dayOfWeekEn = "Tue",
            titleKo = "10월 학력평가",
            titleEn = "October Mock Exam",
            organizerKo = "서울특별시교육청",
            organizerEn = "Seoul Metropolitan Office of Education",
            scopeKo = "전영역(베트남어, 아랍어 제외)",
            scopeEn = "All Subjects (excl. Vietnamese, Arabic)",
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ, 확률과 통계 전 범위",
                mathScopeEn = "Algebra, Calculus I, Probability & Statistics (Full)",
                vocationalConducted = true,
                secondLangKo = "독일어, 프랑스어, 스페인어, 중국어, 일본어, 러시아어, 한문",
                secondLangEn = "German, French, Spanish, Chinese, Japanese, Russian, Hanja",
                secondLangScopeKo = "전 범위",
                secondLangScopeEn = "Full",
                secondLangNotConducted = false,
                excludedSecondLangKo = "베트남어, 아랍어",
                excludedSecondLangEn = "Vietnamese, Arabic"
            )
        ),
        OfficialExamScheduleItem(
            id = "exam_2028_11_18_csat",
            academicYear = ACADEMIC_YEAR_2028,
            year = 2027,
            month = 11,
            day = 18,
            dayOfWeekKo = "목",
            dayOfWeekEn = "Thu",
            titleKo = "2028학년도 대학수학능력시험",
            titleEn = "2028 CSAT (College Scholastic Ability Test)",
            organizerKo = "대학수학능력시험",
            organizerEn = "KICE / CSAT",
            scopeKo = "전영역",
            scopeEn = "All Subjects",
            isCsat = true,
            scoreReleaseDateKo = "2027.12.10 (금)",
            scoreReleaseDateEn = "2027.12.10 (Fri)",
            detailedScopes = commonCoreScopes(
                mathScopeKo = "대수, 미적분Ⅰ, 확률과 통계 전 범위",
                mathScopeEn = "Algebra, Calculus I, Probability & Statistics (Full)",
                vocationalConducted = true,
                secondLangKo = SECOND_LANG_ALL_KO,
                secondLangEn = SECOND_LANG_ALL_EN,
                secondLangScopeKo = "전 범위",
                secondLangScopeEn = "Full",
                secondLangNotConducted = false
            ),
            sectionSpecs = csat2028SectionSpecs,
            extraNotesKo = listOf(
                "2028학년도 대입제도 개편안에 따른 통합형 수능체제 적용(국어·수학·탐구 선택과목 폐지)",
                "제2외국어/한문 영역만 9개 과목 중 1과목 선택 응시",
                "사회·과학탐구 선택자는 반드시 통합사회·통합과학 모두 응시해야 함 (점수 분리 산출)"
            ),
            extraNotesEn = listOf(
                "Integrated CSAT format (no electives in Korean, Math, or Inquiry).",
                "2nd Language/Hanja: choose 1 out of 9 subjects.",
                "Social/Science Inquiry applicants must take both Integrated Social Studies and Integrated Science."
            )
        )
    )

    val notes2028Ko: List<String> = listOf(
        "6월, 8월 모의평가는 한국교육과정평가원에서 주관하며, 추후 범위가 달라질 수 있음",
        "출제 범위는 교육과정 순서에 의한 최종 단원을 나타내며, 처음부터 누적임",
        "출제 과목 및 범위는 추후 조정될 수 있음"
    )

    val notes2028En: List<String> = listOf(
        "June and August mock evaluations are hosted by KICE; test scope is subject to change.",
        "Scope represents cumulative curriculum coverage up to the final unit.",
        "Tested subjects and scope may be adjusted later."
    )

    /**
     * 연간 플래너 캘린더용 월 -> 일 -> 공식 시험 라벨 맵을 반환합니다.
     */
    fun markersForCalendarYear(year: Int, isKo: Boolean): Map<Int, Map<Int, List<String>>> {
        val matching = schedules2028.filter { it.year == year }
        if (matching.isEmpty()) return emptyMap()
        val result = mutableMapOf<Int, MutableMap<Int, MutableList<String>>>()
        matching.forEach { exam ->
            val dayMap = result.getOrPut(exam.month) { mutableMapOf() }
            val list = dayMap.getOrPut(exam.day) { mutableListOf() }
            val label = exam.calendarMarkerLabel(isKo)
            if (label !in list) list.add(label)
        }
        return result
    }
}
