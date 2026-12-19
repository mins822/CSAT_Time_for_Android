package com.example.ui.screens

import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.progress.MaterialType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayPlannerAutocompleteTest {

    private val subjects = listOf(
        DayPlannerSubjectOption("sub_kor", "국어"),
        DayPlannerSubjectOption("sub_math1", "수학Ⅰ"),
        DayPlannerSubjectOption("sub_math2", "수학Ⅱ"),
        DayPlannerSubjectOption("sub_calc", "미적분"),
        DayPlannerSubjectOption("sub_eng", "영어")
    )

    private fun linkedDrillNoSeason(): List<DayPlannerMaterialOption> = listOf(
        DayPlannerMaterialOption(
            id = "c_drill",
            title = "드릴",
            materialType = MaterialType.COURSE,
            institution = "메가스터디",
            instructor = "현우진",
            subjectIds = setOf("sub_calc"),
            linkedMaterialIds = listOf("b_drill")
        ),
        DayPlannerMaterialOption(
            id = "b_drill",
            title = "드릴",
            materialType = MaterialType.BOOK,
            institution = "메가스터디",
            instructor = "현우진",
            subjectIds = setOf("sub_calc"),
            linkedMaterialIds = listOf("c_drill")
        )
    )

    private fun linkedDrillWithSeasons(): List<DayPlannerMaterialOption> = listOf(
        DayPlannerMaterialOption(
            id = "c_drill",
            title = "드릴",
            materialType = MaterialType.COURSE,
            institution = "메가스터디",
            instructor = "현우진",
            subjectIds = setOf("sub_calc"),
            linkedMaterialIds = listOf("b_drill"),
            seasons = listOf(
                DayPlannerSeasonOption(id = "s1", name = "시즌 1", totalUnits = 10),
                DayPlannerSeasonOption(id = "s2", name = "시즌 2", totalUnits = 12)
            )
        ),
        DayPlannerMaterialOption(
            id = "b_drill",
            title = "드릴",
            materialType = MaterialType.BOOK,
            institution = "메가스터디",
            instructor = "현우진",
            subjectIds = setOf("sub_calc"),
            linkedMaterialIds = listOf("c_drill"),
            seasons = listOf(
                DayPlannerSeasonOption(id = "bs1", name = "시즌 1", totalUnits = 10),
                DayPlannerSeasonOption(id = "bs2", name = "시즌 2", totalUnits = 12)
            )
        )
    )

    @Test
    fun linkedCourseAndBook_areGroupedAsCombinedSuggestionWithoutDuplicates() {
        val suggestions = filterMaterialSuggestions(
            query = "드릴",
            categoryText = "미적분",
            subjects = subjects,
            materials = linkedDrillNoSeason(),
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals(1, suggestions.size)
        assertEquals("드릴·강좌·교재", suggestions[0].value)
        assertEquals(true, suggestions[0].entry?.isCombinedCourseBook)
        assertEquals("c_drill", suggestions[0].entry?.materialId)
        assertEquals("b_drill", suggestions[0].entry?.linkedMaterialId)
    }

    @Test
    fun seasons_areSeparatedAtSuggestionAndDataLevel() {
        val suggestions = filterMaterialSuggestions(
            query = "드릴",
            categoryText = "미적분",
            subjects = subjects,
            materials = linkedDrillWithSeasons(),
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals(2, suggestions.size)
        assertEquals("드릴 시즌 1·강좌·교재", suggestions[0].value)
        assertEquals("시즌 1", suggestions[0].seasonBadge)
        assertEquals("s1", suggestions[0].entry?.seasonId)
        assertEquals("드릴 시즌 2·강좌·교재", suggestions[1].value)
        assertEquals("시즌 2", suggestions[1].seasonBadge)
        assertEquals("s2", suggestions[1].entry?.seasonId)
    }

    @Test
    fun commaMultiEntry_allowsSelectingMultipleSubjectsInSingleCategoryCell() {
        val firstSuggestions = filterSubjectSuggestions("국", subjects)
        assertEquals("국어", firstSuggestions.first().value)
        val afterFirst = applyCategorySuggestion("국", firstSuggestions.first())
        assertEquals("국어", afterFirst)

        val secondSuggestions = filterSubjectSuggestions("국어, 수", subjects)
        assertTrue(secondSuggestions.any { it.value == "수학Ⅰ" })
        assertFalse(secondSuggestions.any { it.value == "국어" })

        val afterSecond = applyCategorySuggestion("국어, 수", secondSuggestions.first { it.value == "수학Ⅰ" })
        assertEquals("국어, 수학Ⅰ", afterSecond)
    }

    @Test
    fun commaMultiEntry_allowsAddingAnotherLinkedItemOrSeasonInSameTaskCell() {
        val materials = linkedDrillWithSeasons()
        val firstList = filterMaterialSuggestions(
            query = "드",
            categoryText = "미적분",
            subjects = subjects,
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        val step1 = applyTaskSuggestion(
            currentText = "드",
            currentEntries = emptyList(),
            suggestion = firstList[0],
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴 시즌 1·강좌·교재", step1.text)
        assertEquals(listOf("s1"), step1.entries.map { it.seasonId })

        // 같은 칸에서 쉼표 뒤에 또 다른 시즌 추가 가능 (아직 넣지 않은 시즌 2가 먼저 노출되고 시즌 1도 유지됨)
        val secondList = filterMaterialSuggestions(
            query = "${step1.text}, 드",
            categoryText = "미적분",
            subjects = subjects,
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals(2, secondList.size)
        assertEquals("s2", secondList[0].entry?.seasonId)
        assertEquals("bs2", secondList[0].entry?.linkedSeasonId)
        assertEquals("s1", secondList[1].entry?.seasonId)

        val step2 = applyTaskSuggestion(
            currentText = "${step1.text}, 드",
            currentEntries = step1.entries,
            suggestion = secondList[0],
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴 시즌 1·강좌·교재, 드릴 시즌 2·강좌·교재", step2.text)
        assertEquals(listOf("s1", "s2"), step2.entries.map { it.seasonId })
    }

    @Test
    fun alreadyAddedLinkedMaterial_canStillBeAddedAgainInSameCell() {
        val materials = linkedDrillNoSeason()
        val first = filterMaterialSuggestions("드", "미적분", subjects, materials, "강좌", "교재").single()
        val afterFirst = applyTaskSuggestion("드", emptyList(), first, materials, "강좌", "교재")
        assertEquals("드릴·강좌·교재", afterFirst.text)

        // 이미 드릴이 추가된 상태에서도 같은 칸에 하나 더 추가 가능
        val secondSuggestions = filterMaterialSuggestions("드릴·강좌·교재, 드", "미적분", subjects, materials, "강좌", "교재")
        assertEquals(1, secondSuggestions.size)
        val afterSecond = applyTaskSuggestion(
            currentText = "드릴·강좌·교재, 드",
            currentEntries = afterFirst.entries,
            suggestion = secondSuggestions.single(),
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴·강좌·교재, 드릴·강좌·교재", afterSecond.text)
        assertEquals(2, afterSecond.entries.size)
    }

    @Test
    fun separateManualLinkedCourseAndBook_consolidatesOnCommit() {
        // 교재가 목록 앞에 있어도 강좌+교재 연계가 정확히 묶여야 함
        val reversedMaterials = linkedDrillNoSeason().reversed()
        val consolidated = consolidateTaskCellFromText(
            currentText = "드릴, 드릴·교재",
            currentEntries = emptyList(),
            materials = reversedMaterials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴·강좌·교재", consolidated.text)
        assertEquals(1, consolidated.entries.size)
        assertTrue(consolidated.entries.single().isCombinedCourseBook)
    }

    @Test
    fun seasonalLinkedPair_consolidatesMatchingSeasonOnly_andKeepsDifferentSeasonsSeparate() {
        val materials = linkedDrillWithSeasons()

        // S-7: 같은 시즌 1의 강좌·교재를 직접 입력하면 묶임
        val sameSeason = consolidateTaskCellFromText(
            currentText = "드릴 시즌 1, 드릴 시즌 1·교재",
            currentEntries = emptyList(),
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴 시즌 1·강좌·교재", sameSeason.text)
        assertEquals(1, sameSeason.entries.size)
        assertTrue(sameSeason.entries.single().isCombinedCourseBook)
        assertEquals("s1", sameSeason.entries.single().seasonId)
        assertEquals("bs1", sameSeason.entries.single().linkedSeasonId)

        // 서로 다른 시즌(시즌 1 강좌 + 시즌 2 교재)은 합치지 않고 분리 유지
        val diffSeason = consolidateTaskCellFromText(
            currentText = "드릴 시즌 1, 드릴 시즌 2·교재",
            currentEntries = emptyList(),
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴 시즌 1, 드릴 시즌 2·교재", diffSeason.text)
        assertEquals(2, diffSeason.entries.size)
        assertFalse(diffSeason.entries[0].isCombinedCourseBook)
        assertFalse(diffSeason.entries[1].isCombinedCourseBook)
    }

    @Test
    fun existingCourseEntry_mergesWhenLinkedBookAddedLaterInSameCell() {
        val materials = linkedDrillNoSeason()
        val step1 = consolidateTaskCellFromText(
            currentText = "드릴",
            currentEntries = emptyList(),
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴", step1.text)
        assertEquals(1, step1.entries.size)
        assertFalse(step1.entries.single().isCombinedCourseBook)

        // 강좌가 이미 저장된 칸 뒤에 교재를 직접 추가하고 완료하면 묶음으로 병합
        val step2 = consolidateTaskCellFromText(
            currentText = "${step1.text}, 드릴·교재",
            currentEntries = step1.entries,
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("드릴·강좌·교재", step2.text)
        assertEquals(1, step2.entries.size)
        assertTrue(step2.entries.single().isCombinedCourseBook)
    }

    @Test
    fun syncTaskEntriesWithText_keepsValidEntriesAndDropsEditedOrClearedOnes() {
        val materials = linkedDrillWithSeasons()
        val firstSuggestion = filterMaterialSuggestions("드", "미적분", subjects, materials, "강좌", "교재").first()
        val afterSelect = applyTaskSuggestion("드", emptyList(), firstSuggestion, materials, "강좌", "교재")

        // 쉼표와 다음 입력 시작 중에는 앞 항목 엔트리 유지
        val whileTypingNext = syncTaskEntriesWithText("${afterSelect.text}, 수", afterSelect.entries)
        assertEquals(1, whileTypingNext.size)
        assertEquals("s1", whileTypingNext.single().seasonId)

        // 사용자가 제목 텍스트를 임의로 고치면 오래된 엔트리는 제거
        val afterEdit = syncTaskEntriesWithText("드릴 직접수정", afterSelect.entries)
        assertTrue(afterEdit.isEmpty())

        // 칸을 비우면 엔트리도 비어짐
        assertTrue(syncTaskEntriesWithText("", afterSelect.entries).isEmpty())
    }

    @Test
    fun blankSeasonNames_fallbackToNumberedSeasonLabels() {
        val materials = listOf(
            DayPlannerMaterialOption(
                id = "m_blank_season",
                title = "수분감",
                materialType = MaterialType.BOOK,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_math1"),
                seasons = listOf(
                    DayPlannerSeasonOption(id = "bs1", name = "", totalUnits = 8),
                    DayPlannerSeasonOption(id = "bs2", name = "   ", totalUnits = 8)
                )
            )
        )
        val suggestions = filterMaterialSuggestions("수분", "수학Ⅰ", subjects, materials, "강좌", "교재", isKo = true)
        assertEquals(2, suggestions.size)
        assertEquals("수분감 시즌 1", suggestions[0].value)
        assertEquals("시즌 1", suggestions[0].seasonBadge)
        assertEquals("수분감 시즌 2", suggestions[1].value)
        assertEquals("시즌 2", suggestions[1].seasonBadge)
    }

    @Test
    fun sameTitleDifferentMaterials_areDisambiguatedAndBothSuggested() {
        val materials = listOf(
            DayPlannerMaterialOption(
                id = "c_hyun",
                title = "드릴",
                materialType = MaterialType.COURSE,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("b_hyun")
            ),
            DayPlannerMaterialOption(
                id = "b_hyun",
                title = "드릴",
                materialType = MaterialType.BOOK,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("c_hyun")
            ),
            DayPlannerMaterialOption(
                id = "c_kim",
                title = "드릴",
                materialType = MaterialType.COURSE,
                institution = "메가스터디",
                instructor = "김기현",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("b_kim")
            ),
            DayPlannerMaterialOption(
                id = "b_kim",
                title = "드릴",
                materialType = MaterialType.BOOK,
                institution = "메가스터디",
                instructor = "김기현",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("c_kim")
            )
        )

        val suggestions = filterMaterialSuggestions("드릴", "미적분", subjects, materials, "강좌", "교재")
        assertEquals(2, suggestions.size)
        assertTrue(suggestions.any { it.value == "드릴 (현우진)·강좌·교재" && it.entry?.materialId == "c_hyun" })
        assertTrue(suggestions.any { it.value == "드릴 (김기현)·강좌·교재" && it.entry?.materialId == "c_kim" })
    }

    @Test
    fun materialTitlesContainingCourseOrBookKeywords_areNotMisclassified() {
        val materials = listOf(
            DayPlannerMaterialOption(
                id = "b_lecture_note",
                title = "강의노트",
                materialType = MaterialType.BOOK,
                institution = "EBS",
                instructor = "",
                subjectIds = setOf("sub_kor")
            )
        )
        val resolved = consolidateTaskCellFromText(
            currentText = "강의노트",
            currentEntries = emptyList(),
            materials = materials,
            lectureLabel = "강좌",
            bookLabel = "교재"
        )
        assertEquals("강의노트", resolved.text)
        assertEquals(1, resolved.entries.size)
        assertEquals("b_lecture_note", resolved.entries.single().materialId)
        assertEquals("BOOK", resolved.entries.single().materialType)
    }

    @Test
    fun courseWithMultipleLinkedBooks_preservesAllLinkedBookIds() {
        val materials = listOf(
            DayPlannerMaterialOption(
                id = "c_drill",
                title = "드릴",
                materialType = MaterialType.COURSE,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("b_main", "b_workbook")
            ),
            DayPlannerMaterialOption(
                id = "b_main",
                title = "드릴 본교재",
                materialType = MaterialType.BOOK,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("c_drill")
            ),
            DayPlannerMaterialOption(
                id = "b_workbook",
                title = "드릴 워크북",
                materialType = MaterialType.BOOK,
                institution = "메가스터디",
                instructor = "현우진",
                subjectIds = setOf("sub_calc"),
                linkedMaterialIds = listOf("c_drill")
            )
        )

        val suggestions = filterMaterialSuggestions("드릴", "미적분", subjects, materials, "강좌", "교재")
        assertEquals(1, suggestions.size)
        assertEquals("드릴·강좌·교재", suggestions.single().value)
        assertEquals(listOf("b_main", "b_workbook"), suggestions.single().entry?.allLinkedMaterialIds)
    }

    @Test
    fun yearPlannerSync_splitsCommaSeparatedSubjects() {
        val plan = DayPlan.blank(PlannerDate(2026, 12, 20)).copy(
            tasks = listOf(
                DayTask(category = "국어, 수학Ⅰ", task = "드릴 시즌 1·강좌·교재"),
                DayTask(category = "영어", task = "수능특강")
            )
        )
        val ordered = extractOrderedSubjectsForYear(plan, listOf("국어", "수학", "영어"))
        assertEquals(listOf("국어", "수학Ⅰ", "영어"), ordered)
    }
}
