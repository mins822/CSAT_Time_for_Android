package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SoundGroup
import com.example.utils.localizeCsat
import com.example.utils.tr

@Composable
fun GroupContextMenuDialog(
    group: SoundGroup,
    containedSchedulesCount: Int,
    onDismiss: () -> Unit,
    onEditGroup: () -> Unit,
    onToggleGroup: () -> Unit,
    onDeleteGroup: () -> Unit,
    onFilterGroup: (() -> Unit)? = null,
    onExportGroup: (() -> Unit)? = null,
    onImportToGroup: (() -> Unit)? = null,
    onBulkEditSchedules: (() -> Unit)? = null,
    onShiftAlarms: (() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f
    val accentColor = com.example.ui.theme.resolveAchromaticGroupColor(
        colorHex = group.colorHex,
        isDark = isDark,
        defaultColor = MaterialTheme.colorScheme.primary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentColor.copy(alpha = 0.2f),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = localizeCsat(group.name),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tr("포함된 예약 ${containedSchedulesCount}개", "$containedSchedulesCount schedules"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 각 섹션별로 카드를 나누어 가독성 향상
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(4.dp)) {
                        M3DialogOptionTile(
                            title = tr("그룹 정보 및 색상 수정", "Edit Group Info & Color"),
                            icon = Icons.Default.Edit,
                            trailingIcon = Icons.Default.ChevronRight,
                            onClick = {
                                onDismiss()
                                onEditGroup()
                            }
                        )

                        if (onBulkEditSchedules != null) {
                            M3DialogOptionTile(
                                title = tr("전체 예약 편집", "Bulk Edit Schedules"),
                                icon = Icons.Default.EditCalendar,
                                trailingIcon = Icons.Default.ChevronRight,
                                onClick = {
                                    onDismiss()
                                    onBulkEditSchedules()
                                }
                            )
                        }

                        if (onShiftAlarms != null) {
                            M3DialogOptionTile(
                                title = tr("그룹 내 전체 예약 미루기 / 당기기", "Shift All Schedule Times"),
                                icon = Icons.Default.AccessTime,
                                trailingIcon = Icons.Default.ChevronRight,
                                onClick = {
                                    onDismiss()
                                    onShiftAlarms()
                                }
                            )
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(4.dp)) {
                        M3DialogOptionTile(
                            title = if (group.isEnabled) tr("그룹 전체 끄기", "Turn Off Group") else tr("그룹 전체 켜기", "Turn On Group"),
                            icon = if (group.isEnabled) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                            trailingIcon = Icons.Default.ChevronRight,
                            onClick = {
                                onDismiss()
                                onToggleGroup()
                            }
                        )

                        if (onFilterGroup != null) {
                            M3DialogOptionTile(
                                title = tr("이 그룹만 필터링", "Filter by This Group"),
                                icon = Icons.Default.FilterList,
                                trailingIcon = Icons.Default.ChevronRight,
                                onClick = {
                                    onDismiss()
                                    onFilterGroup()
                                }
                            )
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(4.dp)) {
                        if (onExportGroup != null) {
                            M3DialogOptionTile(
                                title = tr("그룹 내보내기", "Export Group"),
                                icon = Icons.Default.Download,
                                trailingIcon = Icons.Default.ChevronRight,
                                onClick = {
                                    onDismiss()
                                    onExportGroup()
                                }
                            )
                        }

                        if (onImportToGroup != null) {
                            M3DialogOptionTile(
                                title = tr("백업에서 이 그룹에 예약 추가", "Import Schedules into Group"),
                                icon = Icons.Default.Publish,
                                trailingIcon = Icons.Default.ChevronRight,
                                onClick = {
                                    onDismiss()
                                    onImportToGroup()
                                }
                            )
                        }
                    }
                }

                // 🔴 그룹 삭제 (독립된 붉은 계열 카드로 강조)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    M3DialogOptionTile(
                        title = tr("그룹 삭제", "Delete Group"),
                        icon = Icons.Default.Delete,
                        trailingIcon = Icons.Default.Delete,
                        isDestructive = true,
                        onClick = {
                            onDismiss()
                            onDeleteGroup()
                        }
                    )
                }
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = tr("닫기", "Close"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    )
}
