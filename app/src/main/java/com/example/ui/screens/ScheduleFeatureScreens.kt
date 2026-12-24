package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.schedule.OfficialExamSchedules
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageLayout
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.components.fadingVerticalScrollEdges
import com.example.ui.features.schedule.ScheduleViewModel
import com.example.ui.findActivity
import com.example.ui.rememberIsActivityEmbeddedInSplit
import com.example.utils.DDayCalculator
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Locale

// ============================================================================
// 일정 관리 하위 5개 독립 Activity 전용 화면
// 1. ExamScheduleStandaloneScreen         (ExamScheduleActivity)
// 2. ClassScheduleStandaloneScreen        (ClassScheduleActivity)
// 3. PersonalScheduleStandaloneScreen     (PersonalScheduleActivity)
// 4. DdayStandaloneScreen                 (DdayActivity)
// 5. ScheduleNotificationStandaloneScreen (ScheduleNotificationActivity)
// ============================================================================

@Composable
fun ExamScheduleStandaloneScreen(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    ScheduleFeatureActivityScaffold(
        item = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE,
        screenTestTag = "standalone_exam_schedule_screen",
        onBack = onBack,
        modifier = modifier
    ) {
        ExamSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

@Composable
fun ClassScheduleStandaloneScreen(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    ScheduleFeatureActivityScaffold(
        item = ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE,
        screenTestTag = "standalone_class_schedule_screen",
        onBack = onBack,
        modifier = modifier
    ) {
        ClassSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

@Composable
fun PersonalScheduleStandaloneScreen(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    ScheduleFeatureActivityScaffold(
        item = ScheduleManagementItemId.PERSONAL_SCHEDULE,
        screenTestTag = "standalone_personal_schedule_screen",
        onBack = onBack,
        modifier = modifier
    ) {
        PersonalSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

@Composable
fun DdayStandaloneScreen(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    ScheduleFeatureActivityScaffold(
        item = ScheduleManagementItemId.D_DAY,
        screenTestTag = "standalone_dday_screen",
        onBack = onBack,
        modifier = modifier
    ) {
        DdayPane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

@Composable
fun ScheduleNotificationStandaloneScreen(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    ScheduleFeatureActivityScaffold(
        item = ScheduleManagementItemId.SCHEDULE_ALERTS,
        screenTestTag = "standalone_schedule_notification_screen",
        onBack = onBack,
        modifier = modifier
    ) {
        ScheduleNotificationPane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

// ----------------------------------------------------------------------------
// 공통 스캐폴드 및 카드 컨테이너
// ----------------------------------------------------------------------------

@Composable
private fun ScheduleFeatureActivityScaffold(
    item: ScheduleManagementItemId,
    screenTestTag: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val localContext = LocalContext.current
    val hostActivity = remember(localContext) { localContext.findActivity() }
    val isEmbeddedInSplit = rememberIsActivityEmbeddedInSplit(hostActivity)
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(
        horizontalPadding = 0.dp,
        modifier = modifier
            .fillMaxSize()
            .testTag(screenTestTag)
    ) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = horizontalPadding, vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = item.localizedTitle(),
                subtitle = item.localizedShortDescription(),
                icon = item.icon,
                showBackButton = !isEmbeddedInSplit,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(18.dp))
            content()
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
private fun ScheduleSectionCardShell(
    item: ScheduleManagementItemId,
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    content: @Composable ColumnScope.(rowSurfaceColor: Color) -> Unit
) {
    val id = "schedule_placeholder_${item.name}"
    val isDarkCard = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val rowSurfaceColor = if (isDarkCard) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f)

    SettingsClothCard(
        id = id,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(id),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .settingsClothPill(
                            id = "${id}_icon",
                            lift = 0.50f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = item.localizedTitle(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.localizedShortDescription(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            content(rowSurfaceColor)

            SettingsClothSubTile(
                id = "${id}_action_btn",
                onClick = onOpenReservation,
                shape = CircleShape,
                clothShape = ClothLiftShape.Pill,
                lift = 0.58f,
                isSelected = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("${id}_action_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("예약 관리 화면 열기", "Open Schedule Manager"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 1. 시험 및 모의고사 일정 (ExamSchedulePane)
// ----------------------------------------------------------------------------

@Composable
internal fun ExamSchedulePane(
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    val examBellSchedules by scheduleViewModel.examBellSchedules.collectAsStateWithLifecycle()
    val isKo = isKoreanLocale()
    val official2028 = OfficialExamSchedules.schedules2028
    val notes2028 = if (isKo) OfficialExamSchedules.notes2028Ko else OfficialExamSchedules.notes2028En
    val expandedExamIds = remember { mutableStateMapOf<String, Boolean>() }

    ScheduleSectionCardShell(
        item = ScheduleManagementItemId.EXAM_MOCK_SCHEDULE,
        cardShape = cardShape,
        onOpenReservation = onOpenReservation
    ) { rowSurfaceColor ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("schedule_exam_2028_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("2028학년도 모의고사 · 수능 일정", "2028 CSAT & Mock Exam Schedule"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
            ) {
                Text(
                    text = tr("총 6회 · 수능 포함 7회", "6 Mocks · 7 incl. CSAT"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Text(
            text = tr(
                "각 시험 일정을 터치하면 자세한 출제범위와 시험 구성을 확인할 수 있습니다.",
                "Tap any exam schedule to view its detailed subject scope and format."
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        official2028.forEach { exam ->
            val dDay = remember(exam.isoDate) { DDayCalculator.compute(exam.isoDate) }
            val isExpanded = expandedExamIds[exam.id] == true
            val containerBg = if (exam.isCsat) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                rowSurfaceColor
            }
            SettingsClothSubTile(
                id = "schedule_official_exam_${exam.id}",
                onClick = { expandedExamIds[exam.id] = !isExpanded },
                shape = RoundedCornerShape(20.dp),
                clothShape = ClothLiftShape.RoundedRect(20.dp),
                lift = 0.1f,
                selectedLift = 0.1f,
                isSelected = isExpanded,
                containerColor = containerBg,
                verticalArrangement = Arrangement.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("schedule_official_exam_${exam.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isKo) exam.titleKo else exam.titleEn,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (exam.isCsat) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (exam.isExpected) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                ) {
                                    Text(
                                        text = tr("예정", "Tentative"),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${exam.formattedDate(isKo)} · ${if (isKo) exam.organizerKo else exam.organizerEn}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isKo) exam.scopeKo else exam.scopeEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (exam.isCsat) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            }
                        ) {
                            Text(
                                text = dDay.badgeText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = if (exam.isCsat) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) tr("접기", "Collapse") else tr("출제범위 펼치기", "Expand scope"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                ViscoelasticAnimatedVisibility(visible = isExpanded, expandHeight = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                            .testTag("schedule_official_exam_detail_${exam.id}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )

                        Text(
                            text = tr("출제범위", "Exam Scope"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        exam.detailedScopes.forEach { scopeItem ->
                            val areaLabel = if (isKo) scopeItem.areaKo else scopeItem.areaEn
                            val subjectLabel = if (isKo) scopeItem.subjectKo else scopeItem.subjectEn
                            val scopeLabel = if (isKo) scopeItem.scopeKo else scopeItem.scopeEn
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surface.copy(
                                            alpha = if (scopeItem.isNotConducted) 0.35f else 0.72f
                                        )
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.width(96.dp)) {
                                    Text(
                                        text = areaLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (scopeItem.isNotConducted) {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = subjectLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = scopeLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (scopeItem.isNotConducted) FontWeight.Normal else FontWeight.Medium
                                    ),
                                    color = if (scopeItem.isNotConducted) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (!exam.scoreReleaseDateKo.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("성적 통지일", "Score Release"),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = if (isKo) exam.scoreReleaseDateKo else (exam.scoreReleaseDateEn ?: exam.scoreReleaseDateKo),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (exam.sectionSpecs.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr("영역별 문항 수 · 시험 시간 · 배점", "Sections, Timing & Scoring"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            exam.sectionSpecs.forEach { spec ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${if (isKo) spec.periodKo else spec.periodEn} · ${if (isKo) spec.areaKo else spec.areaEn}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${if (isKo) spec.questionCountKo else spec.questionCountEn} · ${if (isKo) spec.durationKo else spec.durationEn}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "${if (isKo) spec.pointsKo else spec.pointsEn} | ${if (isKo) spec.noteKo else spec.noteEn}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        val extraNotes = if (isKo) exam.extraNotesKo else exam.extraNotesEn
                        if (extraNotes.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                extraNotes.forEach { note ->
                                    Text(
                                        text = "• $note",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = rowSurfaceColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                notes2028.forEach { note ->
                    Text(
                        text = "• $note",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (examBellSchedules.isNotEmpty()) {
            Text(
                text = tr("내 시험 타종 예약", "My Exam Bell Reservations"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
            examBellSchedules.forEach { schedule ->
                val dateStr = schedule.oneTimeDate.orEmpty()
                val dDay = remember(dateStr) { DDayCalculator.compute(dateStr) }
                val timeLabel = String.format(Locale.US, "%02d:%02d", schedule.hour, schedule.minute)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = rowSurfaceColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsClothRounded(
                            id = "schedule_exam_item_${schedule.id}",
                            cornerRadius = 20.dp,
                            lift = 0.1f
                        )
                        .testTag("schedule_exam_item_${schedule.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = schedule.title.ifBlank { tr("시험 타종 예약", "Exam Bell Schedule") },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$dateStr · $timeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = dDay.badgeText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 2. 수업 및 학원 일정 (ClassSchedulePane)
// ----------------------------------------------------------------------------

@Composable
internal fun ClassSchedulePane(
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    val allSchedules by scheduleViewModel.allSchedules.collectAsStateWithLifecycle()
    val isKo = isKoreanLocale()
    val recurringSchedules = remember(allSchedules) {
        allSchedules.filter { it.activeDays.isNotEmpty() }
    }

    ScheduleSectionCardShell(
        item = ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE,
        cardShape = cardShape,
        onOpenReservation = onOpenReservation
    ) { rowSurfaceColor ->
        if (recurringSchedules.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = rowSurfaceColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr(
                        "등록된 요일 반복 수업·학원 일정이 없습니다. 아래 버튼으로 예약 관리에서 요일 반복 알림을 추가해 보세요.",
                        "No recurring class or academy schedules yet. Open Schedule Manager below to add weekday repeating alerts."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            recurringSchedules.forEach { schedule ->
                val timeLabel = String.format(Locale.US, "%02d:%02d", schedule.hour, schedule.minute)
                val dayLabels = remember(schedule.activeDays, isKo) {
                    formatScheduleActiveDays(schedule.activeDays, isKo)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = rowSurfaceColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("schedule_class_item_${schedule.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = schedule.title.ifBlank { tr("수업 · 학원 일정", "Class / Academy") },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$dayLabels · $timeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (schedule.isEnabled) tr("활성", "ON") else tr("꺼짐", "OFF"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (schedule.isEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 3. 개인 일정 (PersonalSchedulePane)
// ----------------------------------------------------------------------------

@Composable
internal fun PersonalSchedulePane(
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    val allSchedules by scheduleViewModel.allSchedules.collectAsStateWithLifecycle()
    val personalDatedSchedules = remember(allSchedules) {
        allSchedules
            .filter { !it.oneTimeDate.isNullOrBlank() && it.reservationType != "BELL" }
            .sortedWith(compareBy({ it.oneTimeDate }, { it.hour }, { it.minute }))
    }

    ScheduleSectionCardShell(
        item = ScheduleManagementItemId.PERSONAL_SCHEDULE,
        cardShape = cardShape,
        onOpenReservation = onOpenReservation
    ) { rowSurfaceColor ->
        if (personalDatedSchedules.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = rowSurfaceColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr(
                        "등록된 날짜 지정 개인 일정이 없습니다. 아래 버튼으로 예약 관리에서 날짜 지정 알림을 추가해 보세요.",
                        "No dated personal schedules yet. Open Schedule Manager below to create dated reminders."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            personalDatedSchedules.forEach { schedule ->
                val dateStr = schedule.oneTimeDate.orEmpty()
                val dDay = remember(dateStr) { DDayCalculator.compute(dateStr) }
                val timeLabel = String.format(Locale.US, "%02d:%02d", schedule.hour, schedule.minute)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = rowSurfaceColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("schedule_personal_item_${schedule.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = schedule.title.ifBlank { tr("개인 일정", "Personal Schedule") },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$dateStr · $timeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = dDay.badgeText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 4. D-Day (DdayPane)
// ----------------------------------------------------------------------------

@Composable
internal fun DdayPane(
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    val dDayGroups by scheduleViewModel.dDayGroups.collectAsStateWithLifecycle()

    ScheduleSectionCardShell(
        item = ScheduleManagementItemId.D_DAY,
        cardShape = cardShape,
        onOpenReservation = onOpenReservation
    ) { rowSurfaceColor ->
        if (dDayGroups.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = rowSurfaceColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr(
                        "등록된 D-Day 그룹이 없습니다. 예약·그룹 관리에서 카드 표시 모드를 D-Day로 설정하면 이 화면에 자동 연동됩니다.",
                        "No D-Day groups yet. Set a group's display mode to D-Day in Schedule Manager and it will appear here automatically."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            dDayGroups.forEach { group ->
                val targetDate = group.targetDate.orEmpty()
                val dDay = remember(targetDate) { DDayCalculator.compute(targetDate) }
                val displayTitle = group.dDayTitle?.takeIf { it.isNotBlank() } ?: group.name
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = rowSurfaceColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("schedule_dday_item_${group.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dDay.formattedDate,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = dDay.badgeText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 5. 일정 알림 (ScheduleNotificationPane)
// ----------------------------------------------------------------------------

@Composable
internal fun ScheduleNotificationPane(
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    val allSchedules by scheduleViewModel.allSchedules.collectAsStateWithLifecycle()
    val activeCount = remember(allSchedules) { allSchedules.count { it.isEnabled } }

    ScheduleSectionCardShell(
        item = ScheduleManagementItemId.SCHEDULE_ALERTS,
        cardShape = cardShape,
        onOpenReservation = onOpenReservation
    ) { rowSurfaceColor ->
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = rowSurfaceColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (allSchedules.isEmpty()) {
                    tr(
                        "등록된 예약 알림이 없습니다. 아래 버튼으로 사운드·타종 예약을 추가해 보세요.",
                        "No scheduled alerts yet. Open Schedule Manager below to add sound or bell alerts."
                    )
                } else {
                    tr(
                        "등록된 예약 ${allSchedules.size}건 중 ${activeCount}건이 활성화되어 있습니다.",
                        "$activeCount of ${allSchedules.size} scheduled alerts are active."
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }

        allSchedules.forEach { schedule ->
            val timeLabel = String.format(Locale.US, "%02d:%02d", schedule.hour, schedule.minute)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = rowSurfaceColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("schedule_alert_item_${schedule.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = schedule.title.ifBlank { tr("예약 알림", "Scheduled Alert") },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(timeLabel)
                                if (!schedule.oneTimeDate.isNullOrBlank()) {
                                    append(" · ")
                                    append(schedule.oneTimeDate)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (schedule.isEnabled) tr("활성", "ON") else tr("꺼짐", "OFF"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (schedule.isEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

private fun formatScheduleActiveDays(activeDays: List<Int>, isKo: Boolean): String {
    val labels = if (isKo) {
        mapOf(1 to "일", 2 to "월", 3 to "화", 4 to "수", 5 to "목", 6 to "금", 7 to "토")
    } else {
        mapOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri", 7 to "Sat")
    }
    return activeDays.sorted().mapNotNull { labels[it] }.joinToString(if (isKo) "·" else ", ")
}
