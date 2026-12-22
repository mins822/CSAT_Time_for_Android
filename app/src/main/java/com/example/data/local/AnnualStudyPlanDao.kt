package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AnnualStudyPlanDao {
    @Query("SELECT * FROM annual_study_plans WHERE year = :year ORDER BY planLevel ASC, targetMonth ASC, sortOrder ASC, createdAt ASC")
    fun observePlansForYear(year: Int): Flow<List<AnnualStudyPlanEntity>>

    @Query("SELECT * FROM annual_study_plans ORDER BY year ASC, planLevel ASC, targetMonth ASC, sortOrder ASC, createdAt ASC")
    fun observeAllPlans(): Flow<List<AnnualStudyPlanEntity>>

    @Query("SELECT * FROM annual_study_plans ORDER BY year ASC, planLevel ASC, targetMonth ASC, sortOrder ASC, createdAt ASC")
    suspend fun getAllPlansOnce(): List<AnnualStudyPlanEntity>

    @Query("SELECT * FROM annual_study_plans WHERE id = :id LIMIT 1")
    suspend fun getPlanById(id: String): AnnualStudyPlanEntity?

    @Query(
        """
        SELECT m.* FROM annual_study_milestones m
        INNER JOIN annual_study_plans p ON p.id = m.planId
        WHERE p.year = :year
        ORDER BY m.sortOrder ASC, m.createdAt ASC
        """
    )
    fun observeMilestonesForYear(year: Int): Flow<List<AnnualStudyMilestoneEntity>>

    @Query("SELECT * FROM annual_study_milestones ORDER BY planId ASC, sortOrder ASC, createdAt ASC")
    suspend fun getAllMilestonesOnce(): List<AnnualStudyMilestoneEntity>

    @Query("SELECT * FROM annual_study_milestones WHERE planId = :planId ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getMilestonesForPlanOnce(planId: String): List<AnnualStudyMilestoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: AnnualStudyPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlans(plans: List<AnnualStudyPlanEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMilestone(milestone: AnnualStudyMilestoneEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMilestones(milestones: List<AnnualStudyMilestoneEntity>)

    @Query("UPDATE annual_study_milestones SET isCompleted = :isCompleted, updatedAt = :updatedAt WHERE id = :milestoneId")
    suspend fun setMilestoneCompleted(milestoneId: String, isCompleted: Boolean, updatedAt: Long)

    @Query("UPDATE annual_study_plans SET parentPlanId = NULL WHERE parentPlanId = :parentId")
    suspend fun detachChildMonthlyPlans(parentId: String)

    @Query("DELETE FROM annual_study_milestones WHERE planId = :planId")
    suspend fun deleteMilestonesForPlan(planId: String)

    @Query("DELETE FROM annual_study_milestones WHERE id = :milestoneId")
    suspend fun deleteMilestoneById(milestoneId: String)

    @Query("DELETE FROM annual_study_plans WHERE id = :planId")
    suspend fun deletePlanById(planId: String)

    @Transaction
    suspend fun savePlanWithMilestones(
        plan: AnnualStudyPlanEntity,
        milestones: List<AnnualStudyMilestoneEntity>
    ) {
        upsertPlan(plan)
        deleteMilestonesForPlan(plan.id)
        if (milestones.isNotEmpty()) {
            upsertMilestones(
                milestones.mapIndexed { idx, m ->
                    m.copy(planId = plan.id, sortOrder = idx)
                }
            )
        }
    }

    @Transaction
    suspend fun deletePlanSafely(planId: String) {
        detachChildMonthlyPlans(planId)
        deleteMilestonesForPlan(planId)
        deletePlanById(planId)
    }

    @Query("DELETE FROM annual_study_milestones")
    suspend fun deleteAllMilestones()

    @Query("DELETE FROM annual_study_plans")
    suspend fun deleteAllPlans()
}
