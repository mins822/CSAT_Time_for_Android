package com.example.data.repository

import com.example.data.local.AnnualStudyPlanDao
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import kotlinx.coroutines.flow.Flow

class AnnualStudyPlanRepository(private val dao: AnnualStudyPlanDao) {
    fun observePlansForYear(year: Int): Flow<List<AnnualStudyPlanEntity>> =
        dao.observePlansForYear(year)

    fun observeAllPlans(): Flow<List<AnnualStudyPlanEntity>> =
        dao.observeAllPlans()

    fun observeMilestonesForYear(year: Int): Flow<List<AnnualStudyMilestoneEntity>> =
        dao.observeMilestonesForYear(year)

    suspend fun getAllPlansOnce(): List<AnnualStudyPlanEntity> =
        dao.getAllPlansOnce()

    suspend fun getAllMilestonesOnce(): List<AnnualStudyMilestoneEntity> =
        dao.getAllMilestonesOnce()

    suspend fun savePlanWithMilestones(
        plan: AnnualStudyPlanEntity,
        milestones: List<AnnualStudyMilestoneEntity>
    ) {
        val now = System.currentTimeMillis()
        dao.savePlanWithMilestones(
            plan = plan.copy(updatedAt = now),
            milestones = milestones.map { it.copy(updatedAt = now) }
        )
    }

    suspend fun toggleMilestoneCompleted(milestoneId: String, isCompleted: Boolean) {
        dao.setMilestoneCompleted(
            milestoneId = milestoneId,
            isCompleted = isCompleted,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun deletePlan(planId: String) {
        dao.deletePlanSafely(planId)
    }
}
