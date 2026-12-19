package com.example.data.repository

import com.example.data.local.DailyPlanDao
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate

class DailyPlanRepository(private val dao: DailyPlanDao) {

    suspend fun load(date: PlannerDate): DayPlan =
        dao.getForDate(date.year, date.month, date.day)
            ?.let(DayPlan::fromEntity)
            ?: DayPlan.blank(date)

    /** 완전히 빈 하루는 행을 남기지 않고 삭제합니다. */
    suspend fun save(plan: DayPlan) {
        if (plan.isBlank) {
            dao.deleteByDate(plan.date.year, plan.date.month, plan.date.day)
        } else {
            dao.upsertForDate(plan.toEntity())
        }
    }
}
