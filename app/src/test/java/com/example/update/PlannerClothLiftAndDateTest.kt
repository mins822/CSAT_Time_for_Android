package com.example.update

import com.example.data.model.planner.PlannerDate
import com.example.ui.screens.weeklyRoutineTargetIndex
import com.example.ui.screens.yearPlannerTargetIndex
import com.example.ui.theme.ClothTier
import org.junit.Assert.assertEquals
import org.junit.Test

class PlannerClothLiftAndDateTest {

    @Test
    fun clothTierRestingConstants_areQuarterOfActiveLift() {
        assertEquals(0.40f, ClothTier.LIFT_ROW_SELECTED, 0.0001f)
        assertEquals(0.10f, ClothTier.LIFT_ROW_RESTING, 0.0001f)
        assertEquals(ClothTier.LIFT_ROW_SELECTED * 0.25f, ClothTier.LIFT_ROW_RESTING, 0.0001f)

        assertEquals(0.98f, ClothTier.LIFT_CARD, 0.0001f)
        assertEquals(0.245f, ClothTier.LIFT_CARD_RESTING, 0.0001f)
        assertEquals(ClothTier.LIFT_CARD * 0.25f, ClothTier.LIFT_CARD_RESTING, 0.0001f)
    }

    @Test
    fun yearPlannerTargetIndex_matchesSpecExamples() {
        assertEquals(11, yearPlannerTargetIndex(2026, PlannerDate(2026, 12, 19)))
        assertEquals(0, yearPlannerTargetIndex(2027, PlannerDate(2027, 1, 4)))
        assertEquals(5, yearPlannerTargetIndex(2027, PlannerDate(2027, 6, 17)))
        assertEquals(10, yearPlannerTargetIndex(2027, PlannerDate(2027, 11, 28)))

        // 과거/미래 연도를 조회할 때는 1월(0)으로 정렬
        assertEquals(0, yearPlannerTargetIndex(2025, PlannerDate(2026, 12, 19)))
        assertEquals(0, yearPlannerTargetIndex(2027, PlannerDate(2026, 12, 19)))
    }

    @Test
    fun weeklyRoutineTargetIndex_matchesSpecExamples() {
        val sat = PlannerDate(2026, 12, 19)
        assertEquals(6, sat.dayOfWeekIso)
        assertEquals(5, weeklyRoutineTargetIndex(sat))

        val mon = PlannerDate(2027, 1, 4)
        assertEquals(1, mon.dayOfWeekIso)
        assertEquals(0, weeklyRoutineTargetIndex(mon))

        val thu = PlannerDate(2027, 6, 17)
        assertEquals(4, thu.dayOfWeekIso)
        assertEquals(3, weeklyRoutineTargetIndex(thu))

        val sun = PlannerDate(2027, 11, 28)
        assertEquals(7, sun.dayOfWeekIso)
        assertEquals(6, weeklyRoutineTargetIndex(sun))
    }

    @Test
    fun currentWeekDateForIsoDay_usesExplicitBaseDate() {
        val sat = PlannerDate(2026, 12, 19)
        assertEquals(PlannerDate(2026, 12, 14), PlannerDate.currentWeekDateForIsoDay(1, sat))
        assertEquals(PlannerDate(2026, 12, 19), PlannerDate.currentWeekDateForIsoDay(6, sat))
        assertEquals(PlannerDate(2026, 12, 20), PlannerDate.currentWeekDateForIsoDay(7, sat))
    }
}
