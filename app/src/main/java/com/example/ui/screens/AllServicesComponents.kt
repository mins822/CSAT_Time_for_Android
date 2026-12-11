package com.example.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClothLiftShape
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.utils.tr

/**
 * 전체 서비스 상단 헤더:
 * - 좌측: 뒤로가기(←) + 제목('전체 서비스')
 * - 우측: 설정(⚙) + 예약(📅) 바로가기 (점 세 개 메뉴 제거)
 */
@Composable
internal fun AllServicesHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                FilledTonalIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = buttonBg,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .settingsClothPill(
                            id = "all_services_header_back_btn",
                            lift = 0.58f,
                            shape = ClothLiftShape.Circle
                        )
                        .testTag("all_services_header_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = tr("이전 화면으로 돌아가기", "Back")
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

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
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 60.dp)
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
                    .indication(interactionSource, LocalIndication.current),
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
    onBack: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val circleBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)

    SettingsClothCard(
        id = "all_services_detail_header_$title",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.98f,
        modifier = Modifier.fillMaxWidth()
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
                        containerColor = circleBg,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .settingsClothPill(
                            id = "all_services_subdetail_back_btn",
                            lift = 0.58f,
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
                            id = "all_services_banner_icon",
                            lift = 0.52f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(circleBg),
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
 * 전체 서비스의 상위 서비스 영역 카드 (타종 관리 / 학습 관리).
 */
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
    val iconCircleBg = if (isDark) Color(0xFF181818) else Color(0xFFFFFFFF)

    SettingsClothCard(
        id = "all_services_section_${category.name}",
        modifier = modifier
            .fillMaxWidth()
            .testTag("all_services_section_${category.name}"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalSplitStretch = true,
        verticalArrangement = Arrangement.Top
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onToggleExpand)
                    .padding(vertical = 4.dp)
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
                                lift = 0.52f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(iconCircleBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = category.localizedTitle(),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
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
        lift = if (isSelected) 0.66f else 0.56f,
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
 * 학습 관리 하위 구조 진입 시 표시되는 구조 안내 패널 (실제 기능은 별도 작업 범위).
 */
@Composable
internal fun LearningManagementPlaceholderPane(
    item: LearningManagementItemId,
    cardShape: Shape
) {
    SettingsClothCard(
        id = "learning_placeholder_${item.name}",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("learning_placeholder_${item.name}"),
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
                            id = "learning_placeholder_icon_${item.name}",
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

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr(
                        "현재 단계에서는 학습 관리 서비스 진입 구조만 제공됩니다. 세부 기능은 이후 작업에서 연결됩니다.",
                        "This area currently defines the navigation entry structure for Learning Management. Detailed features will be added in a separate task."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
