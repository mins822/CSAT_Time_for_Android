package com.example.data.model.planner

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.subject.LearningRecordEntity
import java.util.UUID

/**
 * 연간 목표 / 월별 학습 계획 계층 구분.
 */
object AnnualPlanLevel {
    const val ANNUAL_GOAL = "ANNUAL_GOAL"
    const val MONTHLY_PLAN = "MONTHLY_PLAN"

    fun normalize(raw: String?): String = when (raw?.trim()?.uppercase()) {
        MONTHLY_PLAN -> MONTHLY_PLAN
        else -> ANNUAL_GOAL
    }
}

/**
 * 연간 목표 / 월별 계획 진행 상태.
 */
object AnnualPlanStatus {
    const val PLANNED = "PLANNED"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETED = "COMPLETED"

    fun normalize(raw: String?): String = when (raw?.trim()?.uppercase()) {
        IN_PROGRESS -> IN_PROGRESS
        COMPLETED -> COMPLETED
        else -> PLANNED
    }

    fun labelKo(status: String): String = when (normalize(status)) {
        IN_PROGRESS -> "진행 중"
        COMPLETED -> "완료"
        else -> "예정"
    }

    fun labelEn(status: String): String = when (normalize(status)) {
        IN_PROGRESS -> "In Progress"
        COMPLETED -> "Completed"
        else -> "Planned"
    }
}

/**
 * 연간 목표 및 월별 학습 계획 통합 계층 엔티티.
 * - `planLevel == ANNUAL_GOAL`: 연간 목표 (상위 목표, `parentPlanId = null`, `targetMonth = null`)
 * - `planLevel == MONTHLY_PLAN`: 월별 학습 계획 (`targetMonth = 1..12`, `parentPlanId`로 상위 연간 목표 ID 연결 가능)
 */
@Entity(
    tableName = "annual_study_plans",
    indices = [
        Index(value = ["year"]),
        Index(value = ["parentPlanId"]),
        Index(value = ["year", "planLevel", "targetMonth"])
    ]
)
data class AnnualStudyPlanEntity(
    @PrimaryKey
    val id: String = "asp_${UUID.randomUUID().toString().take(12)}",
    val year: Int,
    val planLevel: String = AnnualPlanLevel.ANNUAL_GOAL,
    val parentPlanId: String? = null,
    val targetMonth: Int? = null,
    val title: String,
    val description: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val subjectId: String? = null,
    val subjectNameSnapshot: String = "",
    val materialId: String? = null,
    val materialTitleSnapshot: String = "",
    val targetAmount: Int = 0,
    val targetUnit: String = "",
    val targetMinutes: Int = 0,
    val status: String = AnnualPlanStatus.PLANNED,
    val memo: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isAnnualGoal: Boolean get() = planLevel == AnnualPlanLevel.ANNUAL_GOAL
    val isMonthlyPlan: Boolean get() = planLevel == AnnualPlanLevel.MONTHLY_PLAN
}

/**
 * 연간 목표 또는 월별 계획을 구성하는 세부 목표/마일스톤 엔티티.
 */
@Entity(
    tableName = "annual_study_milestones",
    foreignKeys = [
        ForeignKey(
            entity = AnnualStudyPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["planId"]),
        Index(value = ["targetDate"])
    ]
)
data class AnnualStudyMilestoneEntity(
    @PrimaryKey
    val id: String = "asm_${UUID.randomUUID().toString().take(12)}",
    val planId: String,
    val title: String,
    val targetDate: String? = null,
    val targetAmount: Int = 0,
    val targetUnit: String = "",
    val targetMinutes: Int = 0,
    val isCompleted: Boolean = false,
    val subjectId: String? = null,
    val materialId: String? = null,
    val chapterId: String? = null,
    val memo: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 연간 목표 / 월별 계획의 진행률 집계 결과.
 * - 실제 완료된 세부 목표 또는 실제 학습 기록(LearningRecordEntity)을 기반으로 계산합니다.
 * - 예정 시간(targetMinutes)만으로 가짜 달성률을 산출하지 않습니다([progressPercent] == null 가능).
 */
data class AnnualPlanProgressSummary(
    val progressPercent: Int?,
    val completedMilestones: Int,
    val totalMilestones: Int,
    val completedChildPlans: Int,
    val totalChildPlans: Int,
    val recordedMinutes: Int,
    val recordedAmount: Int,
    val derivedStatus: String
)

private fun LearningRecordEntity.matchesPlanRange(plan: AnnualStudyPlanEntity): Boolean {
    val start = plan.startDate.trim()
    val end = plan.endDate.trim()
    val date = logDate.trim()
    if (date.length >= 10) {
        if (start.length >= 10 && date < start.take(10)) return false
        if (end.length >= 10 && date > end.take(10)) return false
        if (start.isEmpty() && end.isEmpty() && plan.targetMonth != null) {
            val expectedPrefix = "%04d-%02d".format(plan.year, plan.targetMonth)
            if (!date.startsWith(expectedPrefix)) return false
        }
    }
    return when {
        !plan.materialId.isNullOrBlank() -> materialId == plan.materialId
        !plan.subjectId.isNullOrBlank() -> subjectId == plan.subjectId ||
            linkedSubjectIdsCsv.split(",").any { it.trim() == plan.subjectId }
        else -> false
    }
}

/**
 * 단일 계획(월별 계획 또는 하위 계획 없는 연간 목표)의 실제 진행률을 집계합니다.
 * 예정 시간만 설정되어 있고 세부 목표·학습 기록·완료 상태가 없으면 null을 반환합니다.
 */
fun computeSinglePlanProgress(
    plan: AnnualStudyPlanEntity,
    milestones: List<AnnualStudyMilestoneEntity>,
    learningRecords: List<LearningRecordEntity> = emptyList()
): AnnualPlanProgressSummary {
    val totalM = milestones.size
    val doneM = milestones.count { it.isCompleted }
    val matchedRecords = if (!plan.materialId.isNullOrBlank() || !plan.subjectId.isNullOrBlank()) {
        learningRecords.filter { it.matchesPlanRange(plan) }
    } else {
        emptyList()
    }
    val recordedMinutes = (matchedRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) } / 60L).toInt()
    val recordedAmount = matchedRecords.sumOf { it.amountStudied.coerceAtLeast(0) }

    val percent: Int? = when {
        totalM > 0 -> ((doneM * 100f) / totalM.toFloat()).toInt().coerceIn(0, 100)
        plan.targetAmount > 0 && recordedAmount > 0 ->
            ((recordedAmount.coerceAtMost(plan.targetAmount) * 100f) / plan.targetAmount.toFloat())
                .toInt()
                .coerceIn(0, 100)
        plan.targetMinutes > 0 && recordedMinutes > 0 ->
            ((recordedMinutes.coerceAtMost(plan.targetMinutes) * 100f) / plan.targetMinutes.toFloat())
                .toInt()
                .coerceIn(0, 100)
        plan.status == AnnualPlanStatus.COMPLETED -> 100
        else -> null
    }

    val derivedStatus = when {
        plan.status == AnnualPlanStatus.COMPLETED -> AnnualPlanStatus.COMPLETED
        percent != null && percent >= 100 -> AnnualPlanStatus.COMPLETED
        doneM > 0 || recordedMinutes > 0 || recordedAmount > 0 || plan.status == AnnualPlanStatus.IN_PROGRESS ->
            AnnualPlanStatus.IN_PROGRESS
        else -> AnnualPlanStatus.PLANNED
    }

    return AnnualPlanProgressSummary(
        progressPercent = percent,
        completedMilestones = doneM,
        totalMilestones = totalM,
        completedChildPlans = 0,
        totalChildPlans = 0,
        recordedMinutes = recordedMinutes,
        recordedAmount = recordedAmount,
        derivedStatus = derivedStatus
    )
}

/**
 * 상위 연간 목표의 진행률을 자체 세부 목표, 연결된 하위 월별 계획, 실제 학습 기록에서 종합 집계합니다.
 */
fun computeAnnualGoalProgress(
    goal: AnnualStudyPlanEntity,
    ownMilestones: List<AnnualStudyMilestoneEntity>,
    childMonthlyPlans: List<AnnualStudyPlanEntity>,
    milestonesByPlanId: Map<String, List<AnnualStudyMilestoneEntity>>,
    learningRecords: List<LearningRecordEntity> = emptyList()
): AnnualPlanProgressSummary {
    if (childMonthlyPlans.isEmpty()) {
        return computeSinglePlanProgress(goal, ownMilestones, learningRecords)
    }

    val childSummaries = childMonthlyPlans.map { child ->
        computeSinglePlanProgress(
            plan = child,
            milestones = milestonesByPlanId[child.id].orEmpty(),
            learningRecords = learningRecords
        )
    }

    val totalChildPlans = childMonthlyPlans.size
    val completedChildPlans = childSummaries.count { it.derivedStatus == AnnualPlanStatus.COMPLETED }
    val allMilestones = ownMilestones + childMonthlyPlans.flatMap { milestonesByPlanId[it.id].orEmpty() }
    val totalM = allMilestones.size
    val doneM = allMilestones.count { it.isCompleted }

    val matchedGoalRecords = if (!goal.materialId.isNullOrBlank() || !goal.subjectId.isNullOrBlank()) {
        learningRecords.filter { it.matchesPlanRange(goal) }
    } else {
        emptyList()
    }
    val recordedMinutes = maxOf(
        (matchedGoalRecords.sumOf { it.durationSeconds.coerceAtLeast(0L) } / 60L).toInt(),
        childSummaries.sumOf { it.recordedMinutes }
    )
    val recordedAmount = maxOf(
        matchedGoalRecords.sumOf { it.amountStudied.coerceAtLeast(0) },
        childSummaries.sumOf { it.recordedAmount }
    )

    val percent: Int? = when {
        totalM > 0 -> ((doneM * 100f) / totalM.toFloat()).toInt().coerceIn(0, 100)
        childSummaries.any { it.progressPercent != null } -> {
            val childPercentSum = childSummaries.sumOf { it.progressPercent ?: 0 }
            (childPercentSum / totalChildPlans).coerceIn(0, 100)
        }
        goal.targetAmount > 0 && recordedAmount > 0 ->
            ((recordedAmount.coerceAtMost(goal.targetAmount) * 100f) / goal.targetAmount.toFloat())
                .toInt()
                .coerceIn(0, 100)
        goal.targetMinutes > 0 && recordedMinutes > 0 ->
            ((recordedMinutes.coerceAtMost(goal.targetMinutes) * 100f) / goal.targetMinutes.toFloat())
                .toInt()
                .coerceIn(0, 100)
        goal.status == AnnualPlanStatus.COMPLETED -> 100
        else -> null
    }

    val derivedStatus = when {
        goal.status == AnnualPlanStatus.COMPLETED -> AnnualPlanStatus.COMPLETED
        percent != null && percent >= 100 -> AnnualPlanStatus.COMPLETED
        doneM > 0 || completedChildPlans > 0 ||
            childSummaries.any { it.derivedStatus == AnnualPlanStatus.IN_PROGRESS } ||
            recordedMinutes > 0 || recordedAmount > 0 ||
            goal.status == AnnualPlanStatus.IN_PROGRESS -> AnnualPlanStatus.IN_PROGRESS
        else -> AnnualPlanStatus.PLANNED
    }

    return AnnualPlanProgressSummary(
        progressPercent = percent,
        completedMilestones = doneM,
        totalMilestones = totalM,
        completedChildPlans = completedChildPlans,
        totalChildPlans = totalChildPlans,
        recordedMinutes = recordedMinutes,
        recordedAmount = recordedAmount,
        derivedStatus = derivedStatus
    )
}

/**
 * ISO 날짜 문자열(`YYYY-MM-DD`)을 [PlannerDate]로 안전하게 파싱합니다.
 */
fun parseIsoPlannerDateOrNull(raw: String?): PlannerDate? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.length < 10) return null
    val parts = trimmed.take(10).split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    if (y !in 1970..2200 || m !in 1..12) return null
    val maxDay = PlannerDate.daysInMonth(y, m)
    if (d !in 1..maxDay) return null
    return PlannerDate(y, m, d)
}

/**
 * 연간 목표의 시작·마감일 및 세부 목표 날짜를 월별 날짜 마커(`month -> day -> labels`)로 추출합니다.
 */
fun buildAnnualCalendarDateMarkers(
    year: Int,
    plans: List<AnnualStudyPlanEntity>,
    milestones: List<AnnualStudyMilestoneEntity>,
    isKo: Boolean
): Map<Int, Map<Int, List<String>>> {
    val byMonth = mutableMapOf<Int, MutableMap<Int, MutableList<String>>>()
    fun addMarker(date: PlannerDate?, label: String) {
        if (date == null || date.year != year || label.isBlank()) return
        val dayMap = byMonth.getOrPut(date.month) { mutableMapOf() }
        val list = dayMap.getOrPut(date.day) { mutableListOf() }
        if (label !in list) list.add(label)
    }

    plans.filter { it.year == year }.forEach { plan ->
        val start = parseIsoPlannerDateOrNull(plan.startDate)
        val end = parseIsoPlannerDateOrNull(plan.endDate)
        if (start != null) {
            val tag = if (isKo) "시작 · ${plan.title}" else "Start · ${plan.title}"
            addMarker(start, tag)
        }
        if (end != null && end != start) {
            val tag = if (isKo) "마감 · ${plan.title}" else "Due · ${plan.title}"
            addMarker(end, tag)
        }
    }
    milestones.forEach { ms ->
        val date = parseIsoPlannerDateOrNull(ms.targetDate)
        if (date != null) {
            addMarker(date, ms.title)
        }
    }
    return byMonth
}
