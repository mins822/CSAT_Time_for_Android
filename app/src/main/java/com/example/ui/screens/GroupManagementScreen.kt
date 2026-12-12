package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageHeader
import com.example.ui.components.BasePageLayout
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.M3DialogOptionTile
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.components.clothLiftElement
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.utils.localizeCsat
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GroupManagementScreen(
    groups: List<SoundGroup>,
    schedules: List<SoundSchedule>,
    onToggleGroup: (SoundGroup) -> Unit,
    onClickEditGroup: (SoundGroup) -> Unit,
    onClickAddGroup: () -> Unit,
    onDeleteGroup: (SoundGroup) -> Unit,
    onDeleteGroupOnly: (SoundGroup) -> Unit = onDeleteGroup,
    onDeleteGroupAndSchedules: (SoundGroup) -> Unit = onDeleteGroup,
    modifier: Modifier = Modifier
) {
    var contextGroup by remember { mutableStateOf<SoundGroup?>(null) }
    var groupPendingDelete by remember { mutableStateOf<SoundGroup?>(null) }

    val schedulesByGroup = remember(schedules) {
        schedules.groupBy { it.groupId }
    }

    // Group Context Menu Floating Dialog
    if (contextGroup != null) {
        val targetGroup = contextGroup!!
        val groupSchedules = schedulesByGroup[targetGroup.id] ?: emptyList()

        com.example.ui.components.GroupContextMenuDialog(
            group = targetGroup,
            containedSchedulesCount = groupSchedules.size,
            onDismiss = { contextGroup = null },
            onEditGroup = { onClickEditGroup(targetGroup) },
            onToggleGroup = { onToggleGroup(targetGroup) },
            onDeleteGroup = { groupPendingDelete = targetGroup }
        )
    }

    // Group Delete Options Dialog
    if (groupPendingDelete != null) {
        val targetGroup = groupPendingDelete!!
        val containedCount = schedules.count { it.groupId == targetGroup.id }

        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            shape = AppDesignDimensions.MediumCardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("'${targetGroup.name}' 그룹 삭제", "Delete '${localizeCsat(targetGroup.name)}'"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr("소속된 사운드 예약 처리 방식을 선택하세요", "Choose how to handle schedules in this group"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    M3DialogOptionTile(
                        title = tr("그룹만 삭제 (예약은 미지정 상태로 유지)", "Delete group only (keep schedules ungrouped)"),
                        icon = Icons.Default.Folder,
                        onClick = {
                            val g = groupPendingDelete
                            groupPendingDelete = null
                            if (g != null) onDeleteGroupOnly(g)
                        }
                    )

                    M3DialogOptionTile(
                        title = tr("그룹 및 소속 예약(${containedCount}개) 전체 삭제", "Delete group & all $containedCount schedules"),
                        icon = Icons.Default.DeleteForever,
                        isDestructive = true,
                        onClick = {
                            val g = groupPendingDelete
                            groupPendingDelete = null
                            if (g != null) onDeleteGroupAndSchedules(g)
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text(tr("취소", "Cancel"), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val fabBottomPadding = if (isWideScreen) {
        (configuration.screenHeightDp.dp * 0.04f).coerceAtLeast(24.dp)
    } else {
        (configuration.screenHeightDp.dp * 0.12f).coerceAtLeast(112.dp)
    }
    val fabEndPadding = if (isWideScreen) (configuration.screenHeightDp.dp * 0.04f).coerceAtLeast(16.dp) else 4.dp
    val isDarkCloth = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fabBg = if (isDarkCloth) Color(0xE61C1E24) else Color(0xF6FFFFFF)
    val fabBorder = if (isDarkCloth) Color(0x36FFFFFF) else Color(0x1E000000)

    val listState = rememberLazyListState()
    BindScrollToClothTracker(listState.isScrollInProgress)

    BasePageLayout(
        floatingActionButton = {
            Box(
                modifier = Modifier
                    .padding(bottom = fabBottomPadding, end = fabEndPadding)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .graphicsLayer {
                            clip = false
                            compositingStrategy = CompositingStrategy.Auto
                        }
                        .clothLiftElement(
                            id = "group_mgmt_main_fab",
                            shape = ClothLiftShape.Circle,
                            lift = 1.08f,
                            clipOutInterior = true
                        )
                        .clip(CircleShape)
                        .background(fabBg)
                        .clickable { onClickAddGroup() }
                        .testTag("group_mgmt_add_fab"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = tr("새 그룹 생성", "Create new group"),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("group_mgmt_list"),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = AppDesignDimensions.BottomNavContentPadding, top = 0.dp)
        ) {
            item {
                TopSafeZoneSpacer()
                BasePageHeader(
                    title = tr("그룹 관리", "Groups"),
                    description = tr("예약을 그룹별로 관리하고 길게 눌러 옵션을 엽니다.", "Organize schedules by group and long-press for options.")
                )
            }

            if (groups.isEmpty()) {
                item {
                    SettingsClothCard(
                        id = "group_mgmt_empty_card",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .testTag("group_mgmt_empty_card"),
                        shape = RoundedCornerShape(36.dp),
                        clothShape = ClothLiftShape.RoundedRect(36.dp),
                        lift = 0.96f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .settingsClothPill(
                                        id = "group_mgmt_empty_icon",
                                        lift = 0.62f,
                                        shape = ClothLiftShape.Circle
                                    )
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkCloth) 0.86f else 0.94f))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkCloth) 0.24f else 0.32f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = tr("생성된 사운드 그룹이 없습니다", "No sound groups yet"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = tr("하단 [+] 버튼을 눌러 새 사운드 그룹을 만들어보세요.", "Tap the [+] button below to create a new group."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }
            } else {
                items(groups, key = { it.id }) { group ->
                    GroupManagementListModule(
                        group = group,
                        schedules = schedulesByGroup[group.id] ?: emptyList(),
                        onToggleGroup = onToggleGroup,
                        onClickEditGroup = onClickEditGroup,
                        onLongClickGroup = { contextGroup = group }
                    )
                }
            }
        }
    }
}

/**
 * ClothLift UI가 적용된 사운드 그룹 관리 리스트 카드 모듈
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupManagementListModule(
    group: SoundGroup,
    schedules: List<SoundSchedule>,
    onToggleGroup: (SoundGroup) -> Unit,
    onClickEditGroup: (SoundGroup) -> Unit,
    onLongClickGroup: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val activeCount = schedules.count { it.isEnabled }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val expandedCorner = 37.dp
    val cardShape = if (isExpanded) RoundedCornerShape(expandedCorner) else CircleShape
    val cardClothShape = if (isExpanded) ClothLiftShape.RoundedRect(expandedCorner) else ClothLiftShape.Pill
    val cardContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
        alpha = if (isDark) {
            if (isExpanded) 0.88f else 0.80f
        } else {
            if (isExpanded) 0.94f else 0.86f
        }
    )
    val cardBorder = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.24f else 0.32f)
    )
    val cardLift = if (isExpanded) 1.06f else 0.98f
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
            .clothLiftElement(
                id = "group_mgmt_card_${group.id}",
                shape = cardClothShape,
                lift = cardLift,
                clipOutInterior = true
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { isExpanded = !isExpanded },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClickGroup()
                }
            )
            .testTag("group_mgmt_card_${group.id}"),
        propagateMinConstraints = true
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(cardShape)
                .background(cardContainerColor)
                .border(cardBorder, cardShape)
                .indication(interactionSource, LocalIndication.current)
        )
        Column(verticalArrangement = Arrangement.Center) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    val groupColor = com.example.ui.theme.resolveAchromaticGroupColor(
                        colorHex = group.colorHex,
                        isDark = isDark,
                        defaultColor = MaterialTheme.colorScheme.primary
                    )
                    val folderBgColor = if (group.isEnabled) {
                        groupColor.copy(alpha = if (isDark) 0.24f else 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                    val folderIconTint = if (group.isEnabled) groupColor else MaterialTheme.colorScheme.onSurfaceVariant

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .settingsClothPill(
                                id = "group_mgmt_folder_${group.id}",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(folderBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = folderIconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizeCsat(group.name),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tr("소속 예약 ${schedules.size}개 (${activeCount}개 켜짐)", "${schedules.size} schedules ($activeCount active)"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .minimumInteractiveComponentSize()
                            .settingsClothPill(
                                id = "group_mgmt_edit_${group.id}",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { onClickEditGroup(group) }
                            .testTag("group_mgmt_edit_btn_${group.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = tr("수정", "Edit"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Switch(
                        checked = group.isEnabled,
                        onCheckedChange = { onToggleGroup(group) },
                        modifier = Modifier.testTag("group_mgmt_switch_${group.id}"),
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }
            }

            // Expandable Belonging Sound Schedules Section (Tier-2 Cloth Sub-Tiles)
            ViscoelasticAnimatedVisibility(
                visible = isExpanded,
                expandHeight = true
            ) {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.36f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = tr("소속 예약 항목", "Schedules in Group"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (schedules.isEmpty()) {
                        SettingsClothSubTile(
                            id = "group_mgmt_empty_sched_${group.id}",
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            clothShape = ClothLiftShape.RoundedRect(22.dp),
                            lift = 0.54f
                        ) {
                            Text(
                                text = tr("이 그룹에 속한 예약이 없습니다.", "No schedules in this group."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            schedules.take(20).forEach { sched ->
                                SettingsClothSubTile(
                                    id = "group_mgmt_sched_${group.id}_${sched.id}",
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    clothShape = ClothLiftShape.RoundedRect(22.dp),
                                    lift = 0.56f
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MusicNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${localizeCsat(sched.title)} (${sched.hour}:${String.format("%02d", sched.minute)})",
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))
                                        StatusChip(
                                            id = "group_mgmt_status_${group.id}_${sched.id}",
                                            isEnabled = sched.isEnabled
                                        )
                                    }
                                }
                            }
                            if (schedules.size > 20) {
                                Text(
                                    text = tr("+ ${schedules.size - 20}개 더 있음", "+ ${schedules.size - 20} more"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 6.dp, bottom = 2.dp)
                                        .align(Alignment.CenterHorizontally)
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StatusChip(
    id: String,
    isEnabled: Boolean
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val chipBg = if (isEnabled) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.85f else 0.92f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.78f else 0.88f)
    }
    val chipBorder = if (isEnabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.35f else 0.26f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.24f else 0.32f)
    }

    Box(
        modifier = Modifier
            .settingsClothPill(id = id, lift = 0.44f, shape = ClothLiftShape.Pill)
            .clip(CircleShape)
            .background(chipBg)
            .border(1.dp, chipBorder, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isEnabled) "ON" else "OFF",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
            color = if (isEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
