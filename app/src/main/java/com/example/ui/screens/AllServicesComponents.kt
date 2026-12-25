package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.ClothLiftShape
import com.example.ui.features.schedule.ScheduleViewModel
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.ViscoelasticRippleIndication
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.utils.DDayCalculator
import com.example.utils.tr
import java.util.Locale

/**
 * 전체 서비스 상단 헤더:
 * - 좌측: 제목('전체 서비스') 및 설명
 * - 우측: 설정(⚙) + 예약(📅) 바로가기
 */
@Composable
internal fun AllServicesHeader(
    title: String,
    subtitle: String?,
    onOpenSettings: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val buttonBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                AllServicesCompactShortcutButton(
                    id = "all_services_header_settings_btn",
                    testTag = "all_services_header_settings_btn",
                    icon = Icons.Default.Settings,
                    contentDescription = tr("설정 열기", "Open Settings"),
                    containerColor = buttonBg,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onOpenSettings
                )

                AllServicesCompactShortcutButton(
                    id = "all_services_header_reservation_btn",
                    testTag = "all_services_header_reservation_btn",
                    icon = Icons.AutoMirrored.Filled.EventNote,
                    contentDescription = tr("예약 열기", "Open Schedules"),
                    containerColor = buttonBg,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onOpenReservation
                )
            }
        }

        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AllServicesCompactShortcutButton(
    id: String,
    testTag: String,
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier
                .size(36.dp)
                .settingsClothPill(
                    id = id,
                    lift = 0.58f,
                    shape = ClothLiftShape.Circle
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .indication(interactionSource, ViscoelasticRippleIndication),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * 전체 서비스 하위 세부 화면 헤더 (모바일 단일 화면 / 태블릿 우측 배너 공용).
 */
@Composable
internal fun AllServicesSubDetailHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    showBackButton: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val iconSurfaceBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)

    SettingsClothCard(
        id = "all_services_detail_header_$title",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = com.example.ui.theme.ClothTier.LIFT_CARD,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (showBackButton) 12.dp else 22.dp, vertical = if (showBackButton) 10.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                FilledTonalIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = iconSurfaceBg,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .settingsClothPill(
                            id = "all_services_subdetail_back_btn",
                            lift = com.example.ui.theme.ClothTier.LIFT_BUTTON,
                            shape = ClothLiftShape.Circle
                        )
                        .testTag("all_services_subdetail_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = tr("전체 서비스로 돌아가기", "Back to All Services")
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .settingsClothPill(
                            id = "all_services_detail_header_icon_$title",
                            lift = 0.52f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(iconSurfaceBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = title,
                    style = if (showBackButton) {
                        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                    } else {
                        MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 전체 서비스의 최상위 범주 카드 (시험 운영 / 학습 관리 / 일정 관리).
 * - 접힘 상태: 설정 탭의 대분류 알약 카드(CircleShape / ClothLiftShape.Pill, min 74.dp) 형태 + 낮은 높이 ClothLift 원형 아이콘
 * - 펼침 상태: 기존 40.dp 라운드 카드 및 내부 하위 타일 계층 유지 + 높은 높이(0.50f) ClothLift 원형 아이콘으로 자연스럽게 상승
 */
private const val ALL_SERVICES_SECTION_ICON_EXPANDED_LIFT = 0.50f
private const val ALL_SERVICES_SECTION_ICON_COLLAPSED_LIFT = 0.14f

@Composable
internal fun AllServicesSectionCard(
    category: ServiceCategoryId,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    cardShape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val expandProgress by rememberViscoelasticFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        visibilityThreshold = 0.004f,
        label = "allServicesSectionExpand_${category.name}"
    )
    val isSettledCollapsed = !isExpanded && expandProgress <= 0.008f
    val resolvedShape = if (isSettledCollapsed) CircleShape else cardShape
    val resolvedClothShape = if (isSettledCollapsed) {
        ClothLiftShape.Pill
    } else {
        ClothLiftShape.RoundedRect(40.dp)
    }

    val cardVerticalPadding by animateDpAsState(
        targetValue = if (isExpanded) 18.dp else 15.dp,
        animationSpec = tween(220),
        label = "allServicesCardVerticalPadding_${category.name}"
    )
    val headerRowVerticalPadding by animateDpAsState(
        targetValue = if (isExpanded) 4.dp else 0.dp,
        animationSpec = tween(220),
        label = "allServicesHeaderRowVerticalPadding_${category.name}"
    )
    val titleSubtitleGap by animateDpAsState(
        targetValue = if (isExpanded) 2.dp else 3.dp,
        animationSpec = tween(220),
        label = "allServicesTitleSubtitleGap_${category.name}"
    )
    val iconClothLift = if (isExpanded) {
        ALL_SERVICES_SECTION_ICON_EXPANDED_LIFT
    } else {
        ALL_SERVICES_SECTION_ICON_COLLAPSED_LIFT
    }
    val iconCircleBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)
    val iconTint by animateColorAsState(
        targetValue = if (isExpanded) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "allServicesIconTint_${category.name}"
    )

    SettingsClothCard(
        id = "all_services_section_${category.name}",
        onClick = if (!isExpanded) onToggleExpand else null,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .testTag("all_services_section_${category.name}"),
        shape = resolvedShape,
        clothShape = resolvedClothShape,
        lift = com.example.ui.theme.ClothTier.LIFT_CARD,
        verticalSplitStretch = !isSettledCollapsed,
        verticalArrangement = if (isSettledCollapsed) Arrangement.Center else Arrangement.Top
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = cardVerticalPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isExpanded) {
                            Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(onClick = onToggleExpand)
                                .padding(vertical = headerRowVerticalPadding)
                        } else {
                            Modifier.padding(vertical = headerRowVerticalPadding)
                        }
                    )
                    .testTag("all_services_section_header_${category.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .settingsClothPill(
                                id = "all_services_section_icon_${category.name}",
                                lift = iconClothLift,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(iconCircleBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = category.localizedTitle(),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (isExpanded) FontWeight.ExtraBold else FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(titleSubtitleGap))
                        Text(
                            text = category.localizedShortDescription(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ViscoelasticAnimatedVisibility(
                visible = isExpanded,
                expandHeight = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * 전체 서비스 카드 내부 하위 항목 타일 (Tier-2 ClothLift).
 */
@Composable
internal fun AllServicesChildTile(
    id: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean = false,
    isExternalRoute: Boolean = false,
    badgeText: String? = null,
    testTag: String,
    onClick: () -> Unit
) {
    SettingsClothSubTile(
        id = id,
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        clothShape = ClothLiftShape.RoundedRect(24.dp),
        lift = com.example.ui.theme.ClothTier.LIFT_ROW_RESTING,
        selectedLift = com.example.ui.theme.ClothTier.LIFT_ROW_SELECTED,
        isSelected = isSelected,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!badgeText.isNullOrBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isExternalRoute) {
                    Icons.AutoMirrored.Filled.OpenInNew
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = tr("$title 열기", "Open $title"),
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 학습 관리 하위 구조 진입 시 표시되는 패널.
 * - 진도 관리(PROGRESS_MANAGEMENT): 독립적 5대 범주 및 9개 데이터 그룹 학습 항목 진도 관리 패널
 * - 그 외 항목: 구조 안내 패널
 */
@Composable
internal fun LearningManagementPlaceholderPane(
    item: LearningManagementItemId,
    cardShape: Shape,
    contentHorizontalPadding: Dp = 0.dp,
    progressAllDisplayMode: com.example.data.model.progress.ProgressAllDisplayMode = com.example.data.model.progress.ProgressAllDisplayMode.SIDE_BY_SIDE,
    progressPrimaryFirstType: com.example.data.model.progress.MaterialType = com.example.data.model.progress.MaterialType.COURSE,
    pendingProgressMaterialId: String? = null,
    onConsumedProgressMaterialId: () -> Unit = {},
    pendingSubjectId: String? = null,
    onConsumedSubjectId: () -> Unit = {},
    onOpenProgressMaterial: (String) -> Unit = {},
    onOpenProgressManagement: () -> Unit = {},
    onOpenSubjectManagement: (String?) -> Unit = {},
    onOpenStudyRecords: () -> Unit = {},
    onRequestScrollToTop: () -> Unit = {}
) {
    when (item) {
        LearningManagementItemId.STUDY_PLAN -> {
            val hostContext = androidx.compose.ui.platform.LocalContext.current
            StudyPlanPane(
                cardShape = cardShape,
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onOpenProgressManagement = onOpenProgressManagement,
                onOpenStudyRecords = onOpenStudyRecords,
                onOpenYearPlanner = { com.example.ui.AllServicesActivityLauncher.launchYearPlanner(hostContext) },
                onOpenWeeklyRoutine = { com.example.ui.AllServicesActivityLauncher.launchWeeklyRoutine(hostContext) }
            )
        }
        LearningManagementItemId.SUBJECT_MANAGEMENT -> {
            SubjectManagementPane(
                cardShape = cardShape,
                contentHorizontalPadding = contentHorizontalPadding,
                initialSubjectId = pendingSubjectId,
                onConsumedInitialSubjectId = onConsumedSubjectId,
                onOpenProgressMaterial = onOpenProgressMaterial,
                onOpenProgressManagement = onOpenProgressManagement,
                onRequestScrollToTop = onRequestScrollToTop
            )
        }
        LearningManagementItemId.PROGRESS_MANAGEMENT -> {
            ProgressManagementPane(
                cardShape = cardShape,
                contentHorizontalPadding = contentHorizontalPadding,
                progressAllDisplayMode = progressAllDisplayMode,
                progressPrimaryFirstType = progressPrimaryFirstType,
                initialMaterialId = pendingProgressMaterialId,
                onConsumedInitialMaterialId = onConsumedProgressMaterialId,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onRequestScrollToTop = onRequestScrollToTop
            )
        }
        LearningManagementItemId.STUDY_RECORD -> {
            StudyRecordPane(
                cardShape = cardShape,
                contentHorizontalPadding = contentHorizontalPadding,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onOpenProgressManagement = onOpenProgressManagement
            )
        }
    }
}

/**
 * 일정 관리 하위 구조 진입 시 표시되는 1단계 실데이터 연동 패널.
 * - D-Day: 기존 `sound_groups` 중 `cardDisplayMode == "D_DAY"` 항목과 공용 `DDayCalculator`를 표시
 * - 일정 알림: 기존 `sound_schedules` 목록과 활성 상태를 표시
 * - 시험·모의고사 일정: `reservationType == "BELL"`이면서 단발 날짜(`oneTimeDate`)가 지정된 예약을 표시
 * - 수업·학원 / 개인 일정: 1단계 구조 안내 + 예약 관리 바로가기 제공
 */
@Composable
internal fun ScheduleManagementPlaceholderPane(
    item: ScheduleManagementItemId,
    cardShape: Shape,
    onOpenReservation: () -> Unit,
    scheduleViewModel: ScheduleViewModel = viewModel()
) {
    when (item) {
        ScheduleManagementItemId.EXAM_MOCK_SCHEDULE -> ExamSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
        ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE -> ClassSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
        ScheduleManagementItemId.PERSONAL_SCHEDULE -> PersonalSchedulePane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
        ScheduleManagementItemId.D_DAY -> DdayPane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
        ScheduleManagementItemId.SCHEDULE_ALERTS -> ScheduleNotificationPane(
            cardShape = cardShape,
            onOpenReservation = onOpenReservation,
            scheduleViewModel = scheduleViewModel
        )
    }
}

@Composable
private fun StructuredServicePlaceholderPane(
    id: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    descriptionText: String,
    cardShape: Shape,
    actionLabel: String?,
    onActionClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    SettingsClothCard(
        id = id,
        modifier = modifier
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
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val isDarkCard = MaterialTheme.colorScheme.background.luminance() < 0.5f
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDarkCard) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.035f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = descriptionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }

            if (actionLabel != null && onActionClick != null) {
                SettingsClothSubTile(
                    id = "${id}_action_btn",
                    onClick = onActionClick,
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
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
