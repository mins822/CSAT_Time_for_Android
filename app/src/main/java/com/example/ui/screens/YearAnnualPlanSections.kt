package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.planner.AnnualPlanLevel
import com.example.data.model.planner.AnnualPlanProgressSummary
import com.example.data.model.planner.AnnualPlanStatus
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.planner.computeAnnualGoalProgress
import com.example.data.model.planner.computeSinglePlanProgress
import com.example.data.model.planner.parseIsoPlannerDateOrNull
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningRecordEntity
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.ClothTier
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.UUID

internal data class AnnualPlanSubjectChoice(
    val id: String,
    val name: String
)

internal data class AnnualPlanMaterialChoice(
    val id: String,
    val title: String,
    val subjectIds: List<String>
)

/**
 * 연간 탭 상단 A. 연간 목표 섹션.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnnualGoalsSection(
    year: Int,
    annualGoals: List<AnnualStudyPlanEntity>,
    monthlyPlansByParentId: Map<String, List<AnnualStudyPlanEntity>>,
    milestonesByPlanId: Map<String, List<AnnualStudyMilestoneEntity>>,
    learningRecords: List<LearningRecordEntity>,
    contentHorizontalPadding: Dp,
    onAddGoal: () -> Unit,
    onEditGoal: (AnnualStudyPlanEntity) -> Unit,
    onToggleMilestone: (String, Boolean) -> Unit,
    onOpenDayPlanner: ((PlannerDate) -> Unit)?
) {
    val isKo = isKoreanLocale()
    SettingsClothCard(
        id = "year_annual_goals_card",
        shape = AppDesignDimensions.MediumCardShape,
        clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
        lift = ClothTier.LIFT_CARD,
        verticalArrangement = Arrangement.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentHorizontalPadding)
            .testTag("year_annual_goals_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = tr("연간 목표", "Annual Goals"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "${year}년 큰 목표 · 마일스톤 ${annualGoals.size}건",
                                "$year goals · ${annualGoals.size} item(s)"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onAddGoal,
                    shape = CircleShape,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("year_add_annual_goal_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("목표 추가", "Add Goal"), maxLines = 1)
                }
            }

            if (annualGoals.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onAddGoal)
                        .testTag("year_annual_goals_empty")
                ) {
                    Text(
                        text = tr(
                            "아직 등록된 연간 목표가 없습니다. 눌러서 시험·교재 완독 등 연간 목표를 추가하세요.",
                            "No annual goals yet. Tap to add a yearly study goal or milestone."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    annualGoals.forEach { goal ->
                        val ownMilestones = milestonesByPlanId[goal.id].orEmpty()
                        val children = monthlyPlansByParentId[goal.id].orEmpty()
                        val summary = remember(goal, ownMilestones, children, milestonesByPlanId, learningRecords) {
                            computeAnnualGoalProgress(
                                goal = goal,
                                ownMilestones = ownMilestones,
                                childMonthlyPlans = children,
                                milestonesByPlanId = milestonesByPlanId,
                                learningRecords = learningRecords
                            )
                        }
                        AnnualPlanItemCard(
                            plan = goal,
                            parentTitle = null,
                            milestones = ownMilestones,
                            summary = summary,
                            linkedRoutineCount = 0,
                            isKo = isKo,
                            onEdit = { onEditGoal(goal) },
                            onToggleMilestone = onToggleMilestone,
                            onOpenDayPlanner = onOpenDayPlanner,
                            onLinkRoutine = null
                        )
                    }
                }
            }
        }
    }
}

/**
 * 연간 탭 B. 월별 학습 계획 섹션 (1월~12월 전환 + 월별 계획 + 주요 일정 요약 + 일일/주간 연결).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthlyPlansSection(
    year: Int,
    selectedMonth: Int,
    onSelectMonth: (Int) -> Unit,
    monthlyPlansByMonth: Map<Int, List<AnnualStudyPlanEntity>>,
    annualGoalsById: Map<String, AnnualStudyPlanEntity>,
    milestonesByPlanId: Map<String, List<AnnualStudyMilestoneEntity>>,
    learningRecords: List<LearningRecordEntity>,
    routinesByAnnualPlanId: Map<String, List<WeeklyRoutineItem>>,
    monthPlannerItems: Map<Int, PlannerItem>,
    contentHorizontalPadding: Dp,
    onAddMonthlyPlan: (Int) -> Unit,
    onEditMonthlyPlan: (AnnualStudyPlanEntity) -> Unit,
    onToggleMilestone: (String, Boolean) -> Unit,
    onLinkRoutine: (AnnualStudyPlanEntity) -> Unit,
    onOpenDayPlanner: ((PlannerDate) -> Unit)?
) {
    val isKo = isKoreanLocale()
    val monthPlans = monthlyPlansByMonth[selectedMonth].orEmpty()
    val highlightedEvents = remember(monthPlannerItems) {
        monthPlannerItems.values
            .filter { it.isEffectiveHighlighted || it.hasManualContent }
            .sortedBy { it.day }
            .take(4)
    }

    SettingsClothCard(
        id = "year_monthly_plans_card",
        shape = AppDesignDimensions.MediumCardShape,
        clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
        lift = ClothTier.LIFT_CARD,
        verticalArrangement = Arrangement.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = contentHorizontalPadding)
            .testTag("year_monthly_plans_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = tr("월별 학습 계획", "Monthly Study Plans"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "${selectedMonth}월 계획 ${monthPlans.size}건 · 일일·주간 연결",
                                "Month $selectedMonth · ${monthPlans.size} plan(s)"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onAddMonthlyPlan(selectedMonth) },
                    shape = CircleShape,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("year_add_monthly_plan_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("${selectedMonth}월 추가", "Add Plan"), maxLines = 1)
                }
            }

            // 1월~12월 가로 월 선택 바
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                (1..12).forEach { m ->
                    val count = monthlyPlansByMonth[m]?.size ?: 0
                    val label = if (isKo) {
                        if (count > 0) "${m}월 ($count)" else "${m}월"
                    } else {
                        if (count > 0) "M$m ($count)" else "M$m"
                    }
                    FilterChip(
                        selected = selectedMonth == m,
                        onClick = { onSelectMonth(m) },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("year_monthly_tab_$m")
                    )
                }
            }

            // 선택 월 주요 일정 요약
            if (highlightedEvents.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    highlightedEvents.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (item.isEffectiveHighlighted) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = onOpenDayPlanner != null) {
                                    onOpenDayPlanner?.invoke(item.toPlannerDate())
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                if (item.isEffectiveHighlighted) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = "${item.month}/${item.day} ${item.content.ifBlank { tr("중요 일정", "Important") }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (monthPlans.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onAddMonthlyPlan(selectedMonth) }
                        .testTag("year_monthly_plans_empty_$selectedMonth")
                ) {
                    Text(
                        text = tr(
                            "${year}년 ${selectedMonth}월 학습 계획이 없습니다. 눌러서 과목·교재별 월간 계획을 등록하세요.",
                            "No plans for month $selectedMonth. Tap to add a monthly study plan."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    monthPlans.forEach { plan ->
                        val milestones = milestonesByPlanId[plan.id].orEmpty()
                        val summary = remember(plan, milestones, learningRecords) {
                            computeSinglePlanProgress(
                                plan = plan,
                                milestones = milestones,
                                learningRecords = learningRecords
                            )
                        }
                        val parentTitle = plan.parentPlanId?.let { annualGoalsById[it]?.title }
                        val linkedCount = routinesByAnnualPlanId[plan.id]?.size ?: 0
                        AnnualPlanItemCard(
                            plan = plan,
                            parentTitle = parentTitle,
                            milestones = milestones,
                            summary = summary,
                            linkedRoutineCount = linkedCount,
                            isKo = isKo,
                            onEdit = { onEditMonthlyPlan(plan) },
                            onToggleMilestone = onToggleMilestone,
                            onOpenDayPlanner = onOpenDayPlanner,
                            onLinkRoutine = { onLinkRoutine(plan) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnualPlanItemCard(
    plan: AnnualStudyPlanEntity,
    parentTitle: String?,
    milestones: List<AnnualStudyMilestoneEntity>,
    summary: AnnualPlanProgressSummary,
    linkedRoutineCount: Int,
    isKo: Boolean,
    onEdit: () -> Unit,
    onToggleMilestone: (String, Boolean) -> Unit,
    onOpenDayPlanner: ((PlannerDate) -> Unit)?,
    onLinkRoutine: (() -> Unit)?
) {
    var expanded by rememberSaveable(plan.id) { mutableStateOf(false) }
    val statusLabel = if (isKo) {
        AnnualPlanStatus.labelKo(summary.derivedStatus)
    } else {
        AnnualPlanStatus.labelEn(summary.derivedStatus)
    }
    val statusContainerColor = when (summary.derivedStatus) {
        AnnualPlanStatus.COMPLETED -> MaterialTheme.colorScheme.primaryContainer
        AnnualPlanStatus.IN_PROGRESS -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusContentColor = when (summary.derivedStatus) {
        AnnualPlanStatus.COMPLETED -> MaterialTheme.colorScheme.onPrimaryContainer
        AnnualPlanStatus.IN_PROGRESS -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val jumpDate: PlannerDate = remember(plan) {
        parseIsoPlannerDateOrNull(plan.startDate)
            ?: parseIsoPlannerDateOrNull(plan.endDate)
            ?: PlannerDate(plan.year, (plan.targetMonth ?: 1).coerceIn(1, 12), 1)
    }

    SettingsClothSubTile(
        id = "annual_plan_item_${plan.id}",
        shape = RoundedCornerShape(18.dp),
        clothShape = ClothLiftShape.RoundedRect(18.dp),
        lift = ClothTier.LIFT_ROW_RESTING,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("annual_plan_card_${plan.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!parentTitle.isNullOrBlank()) {
                        Text(
                            text = tr("연간 목표 · $parentTitle", "Goal · $parentTitle"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plan.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusContainerColor
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = statusContentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("annual_plan_edit_${plan.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = tr("계획 편집", "Edit plan"),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.testTag("annual_plan_expand_${plan.id}")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) tr("접기", "Collapse") else tr("자세히 보기", "Expand"),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // 기간 · 과목 · 교재 · 목표량 · 목표시간 메타 태그
            val metaTokens = remember(plan, linkedRoutineCount, isKo) {
                buildList {
                    if (plan.startDate.isNotBlank() || plan.endDate.isNotBlank()) {
                        add("${plan.startDate.ifBlank { "?" }} ~ ${plan.endDate.ifBlank { "?" }}")
                    }
                    if (plan.subjectNameSnapshot.isNotBlank()) {
                        add(plan.subjectNameSnapshot)
                    }
                    if (plan.materialTitleSnapshot.isNotBlank()) {
                        add(plan.materialTitleSnapshot)
                    }
                    if (plan.targetAmount > 0) {
                        val unit = plan.targetUnit.ifBlank { if (isKo) "개" else "" }
                        add(if (isKo) "목표 ${plan.targetAmount}$unit" else "Target ${plan.targetAmount}$unit")
                    }
                    if (plan.targetMinutes > 0) {
                        add(if (isKo) "예정 ${plan.targetMinutes}분" else "Est. ${plan.targetMinutes}m")
                    }
                    if (linkedRoutineCount > 0) {
                        add(if (isKo) "루틴 ${linkedRoutineCount}건 연결" else "$linkedRoutineCount routine(s)")
                    }
                }
            }
            if (metaTokens.isNotEmpty()) {
                Text(
                    text = metaTokens.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 실제 진행률 표시 (예정 시간만으로 가짜 진행률을 표시하지 않음)
            if (summary.progressPercent != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val detailParts = buildList {
                            if (summary.totalMilestones > 0) {
                                add(
                                    if (isKo) "세부 목표 ${summary.completedMilestones}/${summary.totalMilestones}"
                                    else "Milestones ${summary.completedMilestones}/${summary.totalMilestones}"
                                )
                            }
                            if (summary.totalChildPlans > 0) {
                                add(
                                    if (isKo) "월별 계획 ${summary.completedChildPlans}/${summary.totalChildPlans}"
                                    else "Monthly ${summary.completedChildPlans}/${summary.totalChildPlans}"
                                )
                            }
                            if (summary.recordedMinutes > 0) {
                                add(
                                    if (isKo) "실제 학습 ${summary.recordedMinutes}분"
                                    else "Logged ${summary.recordedMinutes}m"
                                )
                            }
                        }
                        Text(
                            text = detailParts.joinToString(" · ").ifBlank { tr("진행률", "Progress") },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${summary.progressPercent}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (summary.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }

            if (expanded) {
                if (plan.description.isNotBlank() || plan.memo.isNotBlank()) {
                    val noteText = listOf(plan.description, plan.memo)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString("\n")
                    Text(
                        text = noteText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (milestones.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = tr("세부 목표 / 마일스톤", "Milestones"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        milestones.forEach { ms ->
                            val msDate = parseIsoPlannerDateOrNull(ms.targetDate)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleMilestone(ms.id, !ms.isCompleted) }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (ms.isCompleted) {
                                        Icons.Default.CheckCircle
                                    } else {
                                        Icons.Default.RadioButtonUnchecked
                                    },
                                    contentDescription = if (ms.isCompleted) tr("완료 해제", "Mark incomplete") else tr("완료 표시", "Mark complete"),
                                    tint = if (ms.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = ms.title,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        textDecoration = if (ms.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (ms.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (msDate != null && onOpenDayPlanner != null) {
                                    TextButton(
                                        onClick = { onOpenDayPlanner(msDate) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("${msDate.month}/${msDate.day}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenDayPlanner != null) {
                        OutlinedButton(
                            onClick = { onOpenDayPlanner(jumpDate) },
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("annual_plan_jump_day_${plan.id}")
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("일일 플래너 (${jumpDate.month}/${jumpDate.day})", "Day (${jumpDate.month}/${jumpDate.day})"),
                                maxLines = 1
                            )
                        }
                    }
                    if (onLinkRoutine != null) {
                        OutlinedButton(
                            onClick = onLinkRoutine,
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("annual_plan_link_routine_${plan.id}")
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("주간 루틴 연결", "Link Routine"), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private data class DraftMilestone(
    val id: String,
    val title: String,
    val targetDate: String,
    val isCompleted: Boolean
)

/**
 * 연간 목표 / 월별 학습 계획 생성·편집 다이얼로그.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnnualPlanEditorDialog(
    year: Int,
    planLevel: String,
    initialMonth: Int?,
    initialPlan: AnnualStudyPlanEntity?,
    initialMilestones: List<AnnualStudyMilestoneEntity>,
    annualGoals: List<AnnualStudyPlanEntity>,
    subjects: List<AnnualPlanSubjectChoice>,
    materials: List<AnnualPlanMaterialChoice>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (AnnualStudyPlanEntity, List<AnnualStudyMilestoneEntity>) -> Unit,
    onDelete: (() -> Unit)?
) {
    val isKo = isKoreanLocale()
    val isMonthly = planLevel == AnnualPlanLevel.MONTHLY_PLAN
    val editingId = remember(initialPlan?.id) {
        initialPlan?.id ?: "asp_${UUID.randomUUID().toString().take(12)}"
    }

    var title by rememberSaveable(editingId) { mutableStateOf(initialPlan?.title ?: "") }
    var targetMonth by rememberSaveable(editingId) {
        mutableIntStateOf((initialPlan?.targetMonth ?: initialMonth ?: 1).coerceIn(1, 12))
    }
    var parentPlanId by rememberSaveable(editingId) { mutableStateOf(initialPlan?.parentPlanId) }
    var status by rememberSaveable(editingId) { mutableStateOf(initialPlan?.status ?: AnnualPlanStatus.PLANNED) }
    var startDate by rememberSaveable(editingId) {
        mutableStateOf(
            initialPlan?.startDate?.takeIf { it.isNotBlank() }
                ?: if (isMonthly) {
                    "%04d-%02d-01".format(year, targetMonth)
                } else {
                    "%04d-01-01".format(year)
                }
        )
    }
    var endDate by rememberSaveable(editingId) {
        mutableStateOf(
            initialPlan?.endDate?.takeIf { it.isNotBlank() }
                ?: if (isMonthly) {
                    "%04d-%02d-%02d".format(year, targetMonth, PlannerDate.daysInMonth(year, targetMonth))
                } else {
                    "%04d-12-31".format(year)
                }
        )
    }
    var selectedSubjectId by rememberSaveable(editingId) { mutableStateOf(initialPlan?.subjectId) }
    var selectedMaterialId by rememberSaveable(editingId) { mutableStateOf(initialPlan?.materialId) }
    var targetAmountText by rememberSaveable(editingId) {
        mutableStateOf(initialPlan?.targetAmount?.takeIf { it > 0 }?.toString() ?: "")
    }
    var targetUnit by rememberSaveable(editingId) {
        mutableStateOf(initialPlan?.targetUnit?.ifBlank { if (isKo) "강" else "ep" } ?: if (isKo) "강" else "ep")
    }
    var targetMinutesText by rememberSaveable(editingId) {
        mutableStateOf(initialPlan?.targetMinutes?.takeIf { it > 0 }?.toString() ?: "")
    }
    var description by rememberSaveable(editingId) { mutableStateOf(initialPlan?.description ?: "") }
    var memo by rememberSaveable(editingId) { mutableStateOf(initialPlan?.memo ?: "") }
    var titleError by remember { mutableStateOf(false) }

    val draftMilestones = remember(editingId) {
        mutableStateListOf<DraftMilestone>().apply {
            initialMilestones.forEach {
                add(
                    DraftMilestone(
                        id = it.id,
                        title = it.title,
                        targetDate = it.targetDate.orEmpty(),
                        isCompleted = it.isCompleted
                    )
                )
            }
        }
    }
    var newMilestoneTitle by remember { mutableStateOf("") }
    var newMilestoneDate by remember { mutableStateOf("") }

    val visibleMaterials = remember(materials, selectedSubjectId) {
        if (selectedSubjectId.isNullOrBlank()) {
            materials.take(12)
        } else {
            val matched = materials.filter { selectedSubjectId in it.subjectIds }
            (matched.ifEmpty { materials }).take(12)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("annual_plan_editor_dialog"),
        title = {
            Text(
                text = when {
                    initialPlan == null && isMonthly -> tr("월별 학습 계획 추가", "Add Monthly Plan")
                    initialPlan != null && isMonthly -> tr("월별 학습 계획 편집", "Edit Monthly Plan")
                    initialPlan == null -> tr("연간 목표 추가", "Add Annual Goal")
                    else -> tr("연간 목표 편집", "Edit Annual Goal")
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (titleError) titleError = false
                    },
                    isError = titleError,
                    label = {
                        Text(if (isMonthly) tr("월별 계획 이름", "Monthly plan title") else tr("연간 목표 이름", "Annual goal title"))
                    },
                    placeholder = {
                        Text(
                            if (isMonthly) tr("예: 수학 기출 1회독", "e.g. Math past exams")
                            else tr("예: 6월 모평 전 기출 완독", "e.g. Finish core textbooks")
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("annual_plan_title_input")
                )

                if (isMonthly) {
                    Text(
                        text = tr("대상 월", "Target Month"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..12).forEach { m ->
                            FilterChip(
                                selected = targetMonth == m,
                                onClick = {
                                    targetMonth = m
                                    startDate = "%04d-%02d-01".format(year, m)
                                    endDate = "%04d-%02d-%02d".format(year, m, PlannerDate.daysInMonth(year, m))
                                },
                                label = { Text(if (isKo) "${m}월" else "M$m") }
                            )
                        }
                    }

                    if (annualGoals.isNotEmpty()) {
                        Text(
                            text = tr("상위 연간 목표 연결 (선택)", "Parent Annual Goal (Optional)"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = parentPlanId == null,
                                onClick = { parentPlanId = null },
                                label = { Text(tr("연결 안 함", "None")) }
                            )
                            annualGoals.forEach { goal ->
                                FilterChip(
                                    selected = parentPlanId == goal.id,
                                    onClick = { parentPlanId = goal.id },
                                    label = { Text(goal.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                // 상태 선택
                Text(
                    text = tr("상태", "Status"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        AnnualPlanStatus.PLANNED,
                        AnnualPlanStatus.IN_PROGRESS,
                        AnnualPlanStatus.COMPLETED
                    ).forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = {
                                Text(if (isKo) AnnualPlanStatus.labelKo(st) else AnnualPlanStatus.labelEn(st))
                            }
                        )
                    }
                }

                // 시작일 / 마감일
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it },
                        label = { Text(tr("시작일", "Start")) },
                        placeholder = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDate,
                        onValueChange = { endDate = it },
                        label = { Text(tr("마감일", "End")) },
                        placeholder = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 과목 선택
                if (subjects.isNotEmpty()) {
                    Text(
                        text = tr("관련 과목 (선택)", "Subject (Optional)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedSubjectId == null,
                            onClick = { selectedSubjectId = null },
                            label = { Text(tr("없음", "None")) }
                        )
                        subjects.take(12).forEach { subj ->
                            FilterChip(
                                selected = selectedSubjectId == subj.id,
                                onClick = { selectedSubjectId = subj.id },
                                label = { Text(subj.name, maxLines = 1) }
                            )
                        }
                    }
                }

                // 교재/강좌 선택
                if (visibleMaterials.isNotEmpty()) {
                    Text(
                        text = tr("관련 강좌·교재 (선택)", "Material (Optional)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedMaterialId == null,
                            onClick = { selectedMaterialId = null },
                            label = { Text(tr("없음", "None")) }
                        )
                        visibleMaterials.forEach { mat ->
                            FilterChip(
                                selected = selectedMaterialId == mat.id,
                                onClick = { selectedMaterialId = mat.id },
                                label = { Text(mat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }

                // 목표량 / 단위 / 목표 시간
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = targetAmountText,
                        onValueChange = { targetAmountText = it.filter(Char::isDigit) },
                        label = { Text(tr("목표량", "Amount")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = targetUnit,
                        onValueChange = { targetUnit = it },
                        label = { Text(tr("단위", "Unit")) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.8f)
                    )
                    OutlinedTextField(
                        value = targetMinutesText,
                        onValueChange = { targetMinutesText = it.filter(Char::isDigit) },
                        label = { Text(tr("목표(분)", "Mins")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(tr("설명 / 메모", "Description / Memo")) },
                    minLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // 세부 목표 / 마일스톤
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Text(
                    text = tr("세부 목표 / 마일스톤", "Milestones"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                draftMilestones.forEachIndexed { idx, ms ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (ms.targetDate.isNotBlank()) "${ms.title} (${ms.targetDate})" else ms.title,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = { draftMilestones.removeAt(idx) }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = tr("마일스톤 삭제", "Remove milestone"),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newMilestoneTitle,
                        onValueChange = { newMilestoneTitle = it },
                        label = { Text(tr("세부 목표 추가", "Add milestone")) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = newMilestoneDate,
                        onValueChange = { newMilestoneDate = it },
                        label = { Text(tr("목표일", "Date")) },
                        placeholder = { Text("MM-DD") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.9f)
                    )
                    IconButton(
                        onClick = {
                            val cleanTitle = newMilestoneTitle.trim()
                            if (cleanTitle.isNotEmpty()) {
                                val normalizedDate = newMilestoneDate.trim().let { raw ->
                                    when {
                                        raw.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) -> raw
                                        raw.matches(Regex("\\d{2}-\\d{2}")) -> "$year-$raw"
                                        else -> ""
                                    }
                                }
                                draftMilestones.add(
                                    DraftMilestone(
                                        id = "asm_${UUID.randomUUID().toString().take(12)}",
                                        title = cleanTitle,
                                        targetDate = normalizedDate,
                                        isCompleted = false
                                    )
                                )
                                newMilestoneTitle = ""
                                newMilestoneDate = ""
                            }
                        },
                        modifier = Modifier.testTag("annual_plan_add_milestone_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = tr("세부 목표 추가", "Add milestone")
                        )
                    }
                }

                if (titleError) {
                    Text(
                        text = tr("제목을 입력해 주세요.", "Please enter a title."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (initialPlan != null && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("annual_plan_delete_btn")
                    ) {
                        Text(tr("삭제", "Delete"))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isEmpty()) {
                        titleError = true
                        return@Button
                    }
                    val now = System.currentTimeMillis()
                    val subjName = subjects.firstOrNull { it.id == selectedSubjectId }?.name.orEmpty()
                    val matTitle = materials.firstOrNull { it.id == selectedMaterialId }?.title.orEmpty()
                    val entity = AnnualStudyPlanEntity(
                        id = editingId,
                        year = year,
                        planLevel = planLevel,
                        parentPlanId = if (isMonthly) parentPlanId else null,
                        targetMonth = if (isMonthly) targetMonth else null,
                        title = cleanTitle,
                        description = description.trim(),
                        startDate = startDate.trim(),
                        endDate = endDate.trim(),
                        subjectId = selectedSubjectId,
                        subjectNameSnapshot = subjName,
                        materialId = selectedMaterialId,
                        materialTitleSnapshot = matTitle,
                        targetAmount = targetAmountText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        targetUnit = targetUnit.trim(),
                        targetMinutes = targetMinutesText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        status = status,
                        memo = memo.trim(),
                        sortOrder = initialPlan?.sortOrder ?: 0,
                        createdAt = initialPlan?.createdAt ?: now,
                        updatedAt = now
                    )
                    val milestoneEntities = draftMilestones.mapIndexed { idx, draft ->
                        AnnualStudyMilestoneEntity(
                            id = draft.id,
                            planId = editingId,
                            title = draft.title,
                            targetDate = draft.targetDate.takeIf { it.isNotBlank() },
                            isCompleted = draft.isCompleted,
                            subjectId = selectedSubjectId,
                            materialId = selectedMaterialId,
                            sortOrder = idx,
                            createdAt = now,
                            updatedAt = now
                        )
                    }
                    onSave(entity, milestoneEntities)
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("annual_plan_save_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        }
    )
}

/**
 * 월별 학습 계획 ↔ 주간 루틴 연결 다이얼로그.
 * - 기존 주간 루틴의 내용/시간은 절대 덮어쓰지 않고, 연결 ID만 설정/해제하거나 새 루틴을 추가합니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinkMonthlyPlanToRoutineDialog(
    plan: AnnualStudyPlanEntity,
    routines: List<WeeklyRoutineItem>,
    onToggleLink: (WeeklyRoutineItem) -> Unit,
    onCreateLinkedRoutine: (content: String, dayOfWeek: Int, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val isKo = isKoreanLocale()
    var newContent by rememberSaveable(plan.id) { mutableStateOf(plan.title) }
    var selectedDow by rememberSaveable(plan.id) { mutableIntStateOf(PlannerDate.today().dayOfWeekIso) }
    var startHour by rememberSaveable(plan.id) { mutableIntStateOf(20) }
    var endHour by rememberSaveable(plan.id) { mutableIntStateOf(21) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("link_monthly_plan_routine_dialog"),
        title = {
            Text(
                text = tr("주간 루틴 연결", "Link to Weekly Routines"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr(
                        "\"${plan.title}\" 월별 계획을 기존 주간 루틴에 연결하거나 새 루틴으로 추가하세요. 기존 루틴의 내용과 시간은 변경되지 않습니다.",
                        "Link \"${plan.title}\" to existing weekly routines or create a new routine without overwriting existing ones."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (routines.isNotEmpty()) {
                    Text(
                        text = tr("기존 주간 루틴 선택", "Existing Weekly Routines"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    routines.forEach { routine ->
                        val isLinked = routine.linkedAnnualPlanId == plan.id
                        val dowLabel = PlannerDate.isoDayLabel(routine.dayOfWeek, isKo)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleLink(routine) }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isLinked,
                                onCheckedChange = { onToggleLink(routine) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = routine.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$dowLabel · %02d:%02d – %02d:%02d".format(
                                        routine.startHour, routine.startMinute,
                                        routine.endHour, routine.endMinute
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }

                Text(
                    text = tr("새 연결 루틴 추가", "Add New Linked Routine"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = newContent,
                    onValueChange = { newContent = it },
                    label = { Text(tr("루틴 이름", "Routine title")) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { dow ->
                        FilterChip(
                            selected = selectedDow == dow,
                            onClick = { selectedDow = dow },
                            label = { Text(PlannerDate.isoDayLabel(dow, isKo)) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("시작", "Start"), style = MaterialTheme.typography.labelMedium)
                        IconButton(onClick = { startHour = (startHour + 23) % 24 }) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = tr("시작 시각 감소", "Decrease start hour"))
                        }
                        Text("%02d:00".format(startHour), fontWeight = FontWeight.Bold)
                        IconButton(onClick = { startHour = (startHour + 1) % 24 }) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = tr("시작 시각 증가", "Increase start hour"))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("종료", "End"), style = MaterialTheme.typography.labelMedium)
                        IconButton(onClick = { endHour = (endHour + 23) % 24 }) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = tr("종료 시각 감소", "Decrease end hour"))
                        }
                        Text("%02d:00".format(endHour), fontWeight = FontWeight.Bold)
                        IconButton(onClick = { endHour = (endHour + 1) % 24 }) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = tr("종료 시각 증가", "Increase end hour"))
                        }
                    }
                }
                Button(
                    onClick = {
                        if (newContent.isNotBlank() && endHour > startHour) {
                            onCreateLinkedRoutine(newContent, selectedDow, startHour, 0, endHour, 0)
                        }
                    },
                    enabled = newContent.isNotBlank() && endHour > startHour,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("link_monthly_plan_create_routine_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("이 계획으로 루틴 추가", "Create Linked Routine"))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("닫기", "Done"))
            }
        }
    )
}
