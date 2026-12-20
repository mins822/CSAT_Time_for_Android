package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.DailyPlanDao
import com.example.data.model.planner.BlockConflictResolution
import com.example.data.model.planner.BlockPlacementMode
import com.example.data.model.planner.CrossDateImportResult
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.GoalOverlapAction
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.applyGoalTruncateToNext
import com.example.data.model.planner.evaluateGoalEdit
import com.example.data.model.planner.executeCrossDateBlockTransfer
import com.example.data.model.planner.withBlockDone

class DailyPlanRepository(
    private val dao: DailyPlanDao,
    private val db: AppDatabase? = null
) {

    suspend fun load(date: PlannerDate): DayPlan =
        dao.getForDateAndIndex(date.year, date.month, date.day, 0)
            ?.let(DayPlan::fromEntity)
            ?: DayPlan.blank(date, planIndex = 0)

    /** 해당 날짜의 일일 플랜을 불러옵니다 (v23+: 하루 1장 전제). */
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

    suspend fun markBlockDone(date: PlannerDate, blockId: String, done: Boolean): DayPlan {
        val current = load(date)
        val updated = current.withBlockDone(blockId, done)
        if (updated != current) {
            save(updated)
        }
        return updated
    }

    suspend fun executeImportBlocks(
        sourceDate: PlannerDate,
        targetDate: PlannerDate,
        selectedBlockIds: Set<String>,
        isMove: Boolean,
        placementMode: BlockPlacementMode,
        conflictResolution: BlockConflictResolution? = null
    ): CrossDateImportResult {
        val sourcePlan = load(sourceDate)
        val targetPlan = load(targetDate)
        val result = executeCrossDateBlockTransfer(
            sourcePlan = sourcePlan,
            targetPlan = targetPlan,
            selectedBlockIds = selectedBlockIds,
            isMove = isMove,
            placementMode = placementMode,
            conflictResolution = conflictResolution
        )
        if (!result.needsConflictChoice && result.importedCount > 0) {
            val persistBlock: suspend () -> Unit = {
                save(result.updatedTargetPlan)
                if (isMove) {
                    save(result.updatedSourcePlan)
                }
            }
            if (db != null) {
                db.withTransaction { persistBlock() }
            } else {
                persistBlock()
            }
        }
        return result
    }

    suspend fun executeGoalExtension(
        todayDate: PlannerDate,
        blockId: String,
        newTargetMinutes: Int,
        action: GoalOverlapAction,
        currentGridCell: Int = 0
    ): DayPlan {
        val todayPlan = load(todayDate)
        if (action == GoalOverlapAction.CANCEL) return todayPlan

        val tomorrowDate = PlannerDate.fromEpochDay(todayDate.epochDay + 1)
        val tomorrowPlan = load(tomorrowDate)
        val eval = todayPlan.evaluateGoalEdit(
            blockId = blockId,
            newTargetMinutes = newTargetMinutes,
            tomorrowPlan = tomorrowPlan,
            currentGridCell = currentGridCell
        )

        if (eval.appliedImmediately) {
            save(eval.updatedTodayPlan)
            return eval.updatedTodayPlan
        }

        return when (action) {
            GoalOverlapAction.PUSH_ALL -> {
                save(eval.updatedTodayPlan)
                eval.updatedTodayPlan
            }
            GoalOverlapAction.PUSH_AND_ROLLOVER -> {
                if (eval.rolloverBlocks.isNotEmpty()) {
                    val rolloverResult = executeCrossDateBlockTransfer(
                        sourcePlan = todayPlan,
                        targetPlan = tomorrowPlan,
                        selectedBlockIds = eval.rolloverBlocks.map { it.id }.toSet(),
                        isMove = true,
                        placementMode = BlockPlacementMode.AUTO_EMPTY_SLOTS,
                        conflictResolution = BlockConflictResolution.MOVE_TO_EMPTY
                    )
                    val persistBoth: suspend () -> Unit = {
                        save(eval.updatedTodayPlan)
                        save(rolloverResult.updatedTargetPlan)
                    }
                    if (db != null) {
                        db.withTransaction { persistBoth() }
                    } else {
                        persistBoth()
                    }
                } else {
                    save(eval.updatedTodayPlan)
                }
                eval.updatedTodayPlan
            }
            GoalOverlapAction.TRUNCATE_TO_NEXT -> {
                val truncated = todayPlan.applyGoalTruncateToNext(blockId)
                save(truncated)
                truncated
            }
            GoalOverlapAction.CANCEL -> todayPlan
        }
    }
}
