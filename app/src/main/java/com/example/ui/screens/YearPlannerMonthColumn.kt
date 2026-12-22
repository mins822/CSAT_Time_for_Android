package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.ClothTier
import com.example.ui.theme.TaskChipColorResolver
import com.example.ui.theme.TaskColorNode
import com.example.ui.theme.UnifiedServiceColors
import com.example.utils.isKoreanLocale
import com.example.utils.tr

private data class PlannerDayInfo(
    val date: PlannerDate,
    val isWeekend: Boolean,
    val dayOfWeekLabel: String
)

/**
 * 연간 플래너 단일 월(Month) 열 컴포넌트.
 * - 12개 월 카드를 모두 ClothLift(`SettingsClothCard`)로 통일하고 외곽 테두리를 제거합니다.
 * - 표시 연도가 올해이고 오늘이 속한 월([isCurrentMonth] == true)은 `ClothTier.LIFT_CARD`,
 *   나머지 월(및 다른 연도 전체)은 `ClothTier.LIFT_CARD_RESTING`(1/4) 상승량을 적용합니다.
 * - 월·일 구분선(`HorizontalDivider`), 날짜 행 구분선, 중요 일정 배지 테두리는 유지합니다.
 * - 날짜 행 탭: Day Planner 훅이 있으면 이동, 없으면 메모 편집 Dialog.
 * - 날짜 행 길게 누르기: 항상 메모 편집 Dialog.
 */
/**
 * 연간 달력의 '이번 달'에서 오늘 날짜를 뷰포트 최상단에 맞추기 위한 목표 스크롤 위치(px)를 계산합니다.
 * - 한 달 전체가 이미 보이면([maxScrollPx] == 0) 0을 반환해 스크롤하지 않습니다.
 * - 말일(28~31일)이 화면 맨 아래에 닿으면 [maxScrollPx]에서 멈춰 과도한 공백 스크롤을 방지합니다.
 */
internal fun computeTodayScrollTargetPx(todayTopPx: Int, maxScrollPx: Int): Int {
    if (maxScrollPx <= 0) return 0
    return todayTopPx.coerceIn(0, maxScrollPx)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YearPlannerMonthColumn(
    year: Int,
    month: Int,
    plans: Map<Int, PlannerItem>,
    columnWidth: Dp,
    isCurrentMonth: Boolean,
    today: PlannerDate,
    onDateTap: (PlannerDate, PlannerItem?) -> Unit,
    onDateLongPress: (PlannerDate, PlannerItem?) -> Unit,
    todayScrollTrigger: Int = 0,
    annualDateMarkers: Map<Int, List<String>> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val isKo = isKoreanLocale()
    val daysInMonth = remember(year, month) { PlannerDate.daysInMonth(year, month) }
    val dayInfos = remember(year, month, isKo) {
        (1..daysInMonth).map { day ->
            val date = PlannerDate(year = year, month = month, day = day)
            PlannerDayInfo(
                date = date,
                isWeekend = date.isWeekend,
                dayOfWeekLabel = PlannerDate.isoDayLabel(date.dayOfWeekIso, isKo)
            )
        }
    }

    val monthTitle = if (isKo) "${month}월" else monthEnglishShort(month)
    val cardShape = AppDesignDimensions.MediumCardShape

    val innerContent: @Composable () -> Unit = {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        var todayRowTopPx by remember(year, month, today) { mutableStateOf<Int?>(null) }
        var hasAutoScrolledToday by remember(year, month, today) { mutableStateOf(false) }

        LaunchedEffect(isCurrentMonth, todayRowTopPx, scrollState.maxValue, todayScrollTrigger) {
            val topPx = todayRowTopPx ?: return@LaunchedEffect
            val maxPx = scrollState.maxValue
            if (!isCurrentMonth || maxPx == Int.MAX_VALUE) return@LaunchedEffect
            if (!hasAutoScrolledToday || todayScrollTrigger > 0) {
                val target = computeTodayScrollTargetPx(topPx, maxPx)
                if (!hasAutoScrolledToday) {
                    scrollState.scrollTo(target)
                    hasAutoScrolledToday = true
                } else {
                    scrollState.animateScrollTo(target)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isCurrentMonth) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                if (isCurrentMonth) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = tr("이번 달", "Now"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                thickness = 1.dp
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                dayInfos.forEach { info ->
                    val date = info.date
                    val planItem = plans[date.day]
                    val isToday = date == today

                    val dateMarkers = annualDateMarkers[date.day].orEmpty()
                    val rowBackgroundColor = when {
                        isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        planItem?.isEffectiveHighlighted == true -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                        info.isWeekend -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        else -> Color.Transparent
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .then(
                                if (isToday) {
                                    Modifier.onGloballyPositioned { coords ->
                                        val topY = coords.positionInParent().y.roundToInt().coerceAtLeast(0)
                                        if (todayRowTopPx != topY) {
                                            todayRowTopPx = topY
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .background(rowBackgroundColor)
                            .combinedClickable(
                                onClick = { onDateTap(date, planItem) },
                                onLongClick = { onDateLongPress(date, planItem) }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("year_planner_day_${year}_${month}_${date.day}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${date.day}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isToday || info.isWeekend) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = if (isToday) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.width(24.dp),
                            textAlign = TextAlign.End
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = info.dayOfWeekLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (isToday || info.isWeekend) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp
                            ),
                            color = if (isToday) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.width(if (isKo) 18.dp else 28.dp)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val hasPlannerContent = planItem != null && planItem.hasAnyContent
                            val isEffectiveHighlight = planItem?.isEffectiveHighlighted == true
                            if (hasPlannerContent || dateMarkers.isNotEmpty()) {
                                val manualContent = planItem?.content?.trim().orEmpty()
                                val manualSubjectChips = remember(manualContent) {
                                    if (manualContent.isNotEmpty()) parseYearPlannerSubjects(manualContent) else emptyList()
                                }
                                val autoSubjectChips = remember(planItem?.autoSyncedContent) {
                                    parseAutoSyncedYearSubjects(planItem?.autoSyncedContent.orEmpty())
                                }
                                val combinedChips = remember(manualSubjectChips, autoSubjectChips) {
                                    (manualSubjectChips + autoSubjectChips).distinct()
                                }
                                val hasSingleManualText = manualContent.isNotEmpty() && manualSubjectChips.isEmpty()

                                if (combinedChips.isNotEmpty() || dateMarkers.isNotEmpty()) {
                                    val fallbackColor = MaterialTheme.colorScheme.primary
                                    val surfaceColor = MaterialTheme.colorScheme.surface
                                    val isDark = surfaceColor.luminance() < 0.5f
                                    val resolvedChipColors = remember(combinedChips, isDark) {
                                        if (combinedChips.isEmpty()) {
                                            emptyList()
                                        } else {
                                            val keys = combinedChips.indices.map { idx -> "yr_$idx" }
                                            val neighbors = TaskChipColorResolver.buildLinearNeighborMap(keys)
                                            val nodes = combinedChips.mapIndexed { idx, label ->
                                                val key = keys[idx]
                                                TaskColorNode(
                                                    taskId = key,
                                                    subject = label,
                                                    neighborIds = neighbors[key].orEmpty()
                                                )
                                            }
                                            val assigned = TaskChipColorResolver.assignColors(nodes, darkTheme = isDark)
                                            keys.map { key -> assigned[key]?.colorHex }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (hasSingleManualText) {
                                            if (isEffectiveHighlight) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                                                    border = BorderStroke(
                                                        0.5.dp,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                    )
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Star,
                                                            contentDescription = tr("중요", "Important"),
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = manualContent,
                                                            style = MaterialTheme.typography.bodySmall.copy(
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 12.sp
                                                            ),
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            } else {
                                                Text(
                                                    text = manualContent,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 12.sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1
                                                )
                                            }
                                        } else if (isEffectiveHighlight) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = tr("중요", "Important"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                        combinedChips.forEachIndexed { idx, chip ->
                                            val chipHex = resolvedChipColors.getOrNull(idx)
                                            val chipColor = if (!chipHex.isNullOrBlank()) {
                                                UnifiedServiceColors.parseColor(chipHex, fallbackColor)
                                            } else {
                                                subjectColorForName(chip, fallbackColor)
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = UnifiedServiceColors.softContainer(
                                                    surface = surfaceColor,
                                                    accent = chipColor,
                                                    darkTheme = isDark,
                                                    selected = false
                                                )
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(chipColor)
                                                    )
                                                    Text(
                                                        text = chip,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 11.sp
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                        dateMarkers.forEach { marker ->
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                                border = BorderStroke(
                                                    0.5.dp,
                                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                                                )
                                            ) {
                                                Text(
                                                    text = marker,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 10.5.sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                } else if (isEffectiveHighlight) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                                        border = BorderStroke(
                                            0.5.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = tr("중요", "Important"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = manualContent.ifBlank { tr("중요 일정", "Important") },
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = manualContent,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        thickness = 0.5.dp
                    )
                }
            }
        }
    }

    SettingsClothCard(
        id = "year_planner_month_${year}_${month}",
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(AppDesignDimensions.MediumCardCorner),
        lift = if (isCurrentMonth) ClothTier.LIFT_CARD else ClothTier.LIFT_CARD_RESTING,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .width(columnWidth)
            .fillMaxHeight()
            .testTag("year_planner_month_card_${month}")
    ) {
        innerContent()
    }
}

private fun monthEnglishShort(month: Int): String = when (month) {
    1 -> "Jan"
    2 -> "Feb"
    3 -> "Mar"
    4 -> "Apr"
    5 -> "May"
    6 -> "Jun"
    7 -> "Jul"
    8 -> "Aug"
    9 -> "Sep"
    10 -> "Oct"
    11 -> "Nov"
    12 -> "Dec"
    else -> "$month"
}
