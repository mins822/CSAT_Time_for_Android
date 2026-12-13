package com.example.update

import com.example.data.model.progress.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 학습 관리 > 진도 관리 5대 상위 범주 및 9개 데이터 그룹 데이터 모델 검증 단위 테스트.
 */
class ProgressManagementModelTest {

    @Test
    fun rootProgressCategory_hasAllFiveCategoriesAndRomanNumerals() {
        val entries = RootProgressCategory.entries
        assertEquals(5, entries.size)
        assertEquals(RootProgressCategory.EDUCATION_INFO, entries[0])
        assertEquals("Ⅰ", entries[0].numberRoman)
        assertEquals("교육 정보", entries[0].titleKo)

        assertEquals(RootProgressCategory.LEARNING_RESOURCE, entries[1])
        assertEquals("Ⅱ", entries[1].numberRoman)
        assertEquals("학습 자료", entries[1].titleKo)

        assertEquals(RootProgressCategory.LEARNING_TAXONOMY, entries[2])
        assertEquals("Ⅲ", entries[2].numberRoman)
        assertEquals("학습 분류", entries[2].titleKo)

        assertEquals(RootProgressCategory.LEARNING_METHOD, entries[3])
        assertEquals("Ⅳ", entries[3].numberRoman)
        assertEquals("학습 방식", entries[3].titleKo)

        assertEquals(RootProgressCategory.ASSESSMENT, entries[4])
        assertEquals("Ⅴ", entries[4].numberRoman)
        assertEquals("평가 관리", entries[4].titleKo)
    }

    @Test
    fun progressRatePercent_quantityModeCalculatesProportionAccurately() {
        val courseItem = LearningProgressItem(
            id = "test_course",
            title = "뉴런 수학Ⅱ",
            itemType = ProgressItemType.COURSE,
            progressMode = ProgressMetricMode.QUANTITY,
            totalAmount = 40.0,
            completedAmount = 18.0
        )
        assertEquals(45, courseItem.progressRatePercent)
        assertEquals(22.0, courseItem.remainingAmount, 0.001)
        assertFalse(courseItem.isEffectivelyCompleted)

        val completedCourse = courseItem.copy(completedAmount = 40.0)
        assertEquals(100, completedCourse.progressRatePercent)
        assertEquals(0.0, completedCourse.remainingAmount, 0.001)
        assertTrue(completedCourse.isEffectivelyCompleted)
    }

    @Test
    fun progressRatePercent_manualAndSectionModesWorkIndependently() {
        val manualItem = LearningProgressItem(
            id = "test_manual",
            title = "자율 학습",
            progressMode = ProgressMetricMode.MANUAL,
            manualProgressPercent = 65
        )
        assertEquals(65, manualItem.progressRatePercent)

        val sectionItem = LearningProgressItem(
            id = "test_section",
            title = "수능특강 단원별",
            progressMode = ProgressMetricMode.SECTION,
            chapters = listOf(
                BookChapterDetail("1", "1단원", isCompleted = true),
                BookChapterDetail("2", "2단원", isCompleted = true),
                BookChapterDetail("3", "3단원", isCompleted = false),
                BookChapterDetail("4", "4단원", isCompleted = false)
            )
        )
        assertEquals(50, sectionItem.progressRatePercent)
    }

    @Test
    fun proficiencyLevel_isIndependentFromProgressRate() {
        // 진도율 100%여도 숙련도는 입문이나 성장 단계일 수 있음
        val item = LearningProgressItem(
            id = "test_item",
            title = "기출 1회독 완강",
            totalAmount = 20.0,
            completedAmount = 20.0,
            proficiencyLevel = ProficiencyLevel.GROWING
        )
        assertEquals(100, item.progressRatePercent)
        assertEquals(ProficiencyLevel.GROWING, item.proficiencyLevel)
        assertEquals(2, item.proficiencyLevel.stars)
        assertTrue(item.isEffectivelyCompleted)
    }

    @Test
    fun progressLogEntry_accumulatesHistoryProperly() {
        val log1 = ProgressLogEntry(
            id = "log_1",
            date = "2026-12-10",
            amountStudied = 2.0,
            studyDurationMinutes = 80,
            studyContent = "미분계수와 평균변화율"
        )
        val log2 = ProgressLogEntry(
            id = "log_2",
            date = "2026-12-11",
            amountStudied = 3.0,
            studyDurationMinutes = 110,
            studyContent = "도함수 공식"
        )

        val item = LearningProgressItem(
            id = "test_item",
            title = "수학Ⅱ",
            completedAmount = 5.0,
            totalAmount = 30.0,
            studyLogs = listOf(log1, log2)
        )

        assertEquals(2, item.studyLogs.size)
        assertEquals(5.0, item.studyLogs.sumOf { it.amountStudied }, 0.001)
        assertEquals(190, item.studyLogs.sumOf { it.studyDurationMinutes })
    }

    @Test
    fun categoryHierarchy_supportsUnlimitedDepthAndParentChildRelationships() {
        val subject = ProgressCategoryNode(
            id = "subj_math",
            name = "수학",
            parentId = null,
            rootCategory = RootProgressCategory.LEARNING_TAXONOMY,
            group = ProgressCategoryGroup.SUBJECT,
            depth = 0
        )
        val domain = ProgressCategoryNode(
            id = "dom_math2",
            name = "수학Ⅱ",
            parentId = "subj_math",
            rootCategory = RootProgressCategory.LEARNING_TAXONOMY,
            group = ProgressCategoryGroup.LEARNING_DOMAIN,
            depth = 1
        )
        val chapter = ProgressCategoryNode(
            id = "ch_diff",
            name = "다항함수의 미분법",
            parentId = "dom_math2",
            rootCategory = RootProgressCategory.LEARNING_TAXONOMY,
            group = ProgressCategoryGroup.LEARNING_CHAPTER,
            depth = 2
        )
        val subChapter = ProgressCategoryNode(
            id = "ch_diff_sub",
            name = "도함수의 활용 (극대·극소)",
            parentId = "ch_diff",
            rootCategory = RootProgressCategory.LEARNING_TAXONOMY,
            group = ProgressCategoryGroup.LEARNING_CHAPTER,
            depth = 3
        )

        assertEquals(0, subject.depth)
        assertEquals("subj_math", domain.parentId)
        assertEquals(1, domain.depth)
        assertEquals("dom_math2", chapter.parentId)
        assertEquals(2, chapter.depth)
        assertEquals("ch_diff", subChapter.parentId)
        assertEquals(3, subChapter.depth)
    }
}
