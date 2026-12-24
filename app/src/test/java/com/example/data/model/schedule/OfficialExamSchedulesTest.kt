package com.example.data.model.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2028학년도(2027년 시행) 모의고사 및 수능 공식 일정 · 출제범위 · 수능 영역별 구성 데이터 검증.
 */
class OfficialExamSchedulesTest {

    @Test
    fun schedules2028_hasSevenExamsWithCompleteDetailedScopes() {
        val exams = OfficialExamSchedules.schedules2028
        assertEquals(7, exams.size)

        exams.forEach { exam ->
            assertTrue("Missing detailed scopes for ${exam.id}", exam.detailedScopes.isNotEmpty())
            val areas = exam.detailedScopes.map { it.areaKo }.toSet()
            assertTrue("Missing 국어 in ${exam.id}", "국어" in areas)
            assertTrue("Missing 수학 in ${exam.id}", "수학" in areas)
            assertTrue("Missing 영어 in ${exam.id}", "영어" in areas)
            assertTrue("Missing 한국사 in ${exam.id}", "한국사" in areas)
            assertTrue("Missing 탐구 in ${exam.id}", "탐구" in areas)
            assertTrue("Missing 제2외국어/한문 in ${exam.id}", "제2외국어/한문" in areas)
        }
    }

    @Test
    fun schedules2028_matchesOfficialDatesAndSpecialRules() {
        val byId = OfficialExamSchedules.schedules2028.associateBy { it.id }

        val mar = byId["exam_2028_03_24"]!!
        assertEquals("2027-03-24", mar.isoDate)
        assertTrue(mar.detailedScopes.first { it.areaKo == "수학" }.scopeKo.contains("12확통01-02"))
        assertTrue(mar.detailedScopes.first { it.subjectKo.startsWith("직업") }.isNotConducted)

        val may = byId["exam_2028_05_11"]!!
        assertEquals("2027-05-11", may.isoDate)
        assertTrue(may.detailedScopes.first { it.areaKo == "수학" }.scopeKo.contains("12확통02-03"))
        assertTrue(may.detailedScopes.first { it.areaKo == "제2외국어/한문" }.subjectKo.contains("베트남어Ⅰ"))

        val jun = byId["exam_2028_06_03"]!!
        assertTrue(jun.isExpected)
        assertTrue(jun.detailedScopes.first { it.areaKo == "수학" }.scopeKo.contains("12확통02-06"))
        assertFalse(jun.detailedScopes.first { it.subjectKo.startsWith("직업") }.isNotConducted)

        val jul = byId["exam_2028_07_08"]!!
        assertEquals("2027-07-08", jul.isoDate)
        assertTrue(jul.detailedScopes.first { it.areaKo == "수학" }.scopeKo.contains("12확통03-04"))

        val aug = byId["exam_2028_08_25"]!!
        assertTrue(aug.isExpected)
        assertTrue(aug.detailedScopes.first { it.areaKo == "수학" }.scopeKo.contains("전 범위"))

        val oct = byId["exam_2028_10_19"]!!
        val octSecondLang = oct.detailedScopes.filter { it.areaKo == "제2외국어/한문" }
        assertEquals(2, octSecondLang.size)
        assertFalse(octSecondLang[0].isNotConducted)
        assertTrue(octSecondLang[1].isNotConducted)
        assertTrue(octSecondLang[1].subjectKo.contains("베트남어"))

        val csat = byId["exam_2028_11_18_csat"]!!
        assertTrue(csat.isCsat)
        assertEquals("2027-11-18", csat.isoDate)
        assertNotNull(csat.scoreReleaseDateKo)
        assertEquals("2027.12.10 (금)", csat.scoreReleaseDateKo)
        assertEquals(7, csat.sectionSpecs.size)
    }
}
