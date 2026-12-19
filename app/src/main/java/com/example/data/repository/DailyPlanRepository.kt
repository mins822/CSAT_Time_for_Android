package com.example.data.repository

import com.example.data.local.DailyPlanDao
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate

class DailyPlanRepository(private val dao: DailyPlanDao) {

    suspend fun load(date: PlannerDate): DayPlan =
        dao.getForDate(date.year, date.month, date.day)
            ?.let(DayPlan::fromEntity)
            ?: DayPlan.blank(date)

    /** 해당 날짜의 모든 일일 플랜을 순번 오름차순으로 불러오며, 없으면 빈 1장을 반환합니다. */
    suspend fun loadAll(date: PlannerDate): List<DayPlan> {
        val rows = dao.getAllForDate(date.year, date.month, date.day)
        return if (rows.isEmpty()) listOf(DayPlan.blank(date, planIndex = 0))
        else rows.map(DayPlan::fromEntity)
    }

    /** 완전히 빈 플랜은 해당 순번 행을 남기지 않고 삭제합니다. */
    suspend fun save(plan: DayPlan) {
        if (plan.isBlank) {
            dao.deleteByDateAndIndex(plan.date.year, plan.date.month, plan.date.day, plan.planIndex)
        } else {
            dao.upsertForDate(plan.toEntity())
        }
    }

    suspend fun delete(date: PlannerDate, planIndex: Int) {
        dao.deleteByDateAndIndex(date.year, date.month, date.day, planIndex)
    }
}
