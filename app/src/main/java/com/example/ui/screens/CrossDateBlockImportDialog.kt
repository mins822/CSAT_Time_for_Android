package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.planner.BlockConflictResolution
import com.example.data.model.planner.BlockPlacementMode
import com.example.data.model.planner.CrossDateImportResult
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.ui.theme.TaskColorPool
import com.example.ui.theme.UnifiedServiceColors
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * U6 확정: 다른 날짜 일정을 오늘로 이관/복사하는 공용 모달 + 겹침 처리 팝업.
 * - 이관: 원본 블록 + 원본 할 일 항목까지 삭제해 완전히 이동
 * - 복사: 원본 유지, 항상 미완수(done=false) 상태로 복사, 학습 기록은 가져오지 않음
 * - 배치: 원래 시간 유지 vs 빈 칸 배치 선택
 * - 겹침 시: 덮어쓰기 · 빈 칸 이동 · 제외 팝업 선택
 */
@Composable
internal fun CrossDateBlockImportDialog(
    sourcePlan: DayPlan,
    targetDate: PlannerDate,
    onExecuteTransfer: suspend (
        selectedBlockIds: Set<String>,
        isMove: Boolean,
        placementMode: BlockPlacementMode,
        conflictResolution: BlockConflictResolution?
    ) -> CrossDateImportResult,
    onCompleted: (CrossDateImportResult) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val scope = rememberCoroutineScope()

    val blocks = remember(sourcePlan.blocks) {
        sourcePlan.blocks.sortedBy { it.startCell }
    }
    var selectedIds by remember(blocks) {
        mutableStateOf(blocks.map { it.id }.toSet())
    }
    var isMove by remember { mutableStateOf(false) }
    var placementMode by remember { mutableStateOf(BlockPlacementMode.KEEP_ORIGINAL_TIME) }
    var isSubmitting by remember { mutableStateOf(false) }
    var conflictBlockCount by remember { mutableStateOf<Int?>(null) }

    val sourceDateLabel = remember(sourcePlan.date, isKo) {
        String.format(
            Locale.US,
            "%04d.%02d.%02d (%s)",
            sourcePlan.date.year,
            sourcePlan.date.month,
            sourcePlan.date.day,
            PlannerDate.isoDayLabel(sourcePlan.date.dayOfWeekIso, isKo)
        )
    }

    fun submit(conflictResolution: BlockConflictResolution?) {
        if (isSubmitting || selectedIds.isEmpty()) return
        scope.launch {
            isSubmitting = true
            val result = runCatching {
                onExecuteTransfer(selectedIds, isMove, placementMode, conflictResolution)
            }.getOrNull()
            isSubmitting = false
            if (result == null) {
                Toast.makeText(
                    context,
                    context.tr("일정을 가져오지 못했습니다.", "Failed to import plans."),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            if (result.needsConflictChoice) {
                conflictBlockCount = result.conflictingBlockIds.size
            } else {
                conflictBlockCount = null
                val msg = if (isKo) {
                    val actionText = if (isMove) "이관" else "복사"
                    if (result.skippedCount > 0) {
                        "${result.importedCount}개 ${actionText} 완료 (${result.skippedCount}개 제외)"
                    } else {
                        "${result.importedCount}개 일정이 오늘로 ${actionText}되었습니다."
                    }
                } else {
                    val actionText = if (isMove) "moved" else "copied"
                    "${result.importedCount} plan(s) $actionText to today."
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                onCompleted(result)
                onDismiss()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = tr("오늘로 일정 가져오기", "Import Plans to Today"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "$sourceDateLabel → ${
                        String.format(
                            Locale.US,
                            "%04d.%02d.%02d",
                            targetDate.year,
                            targetDate.month,
                            targetDate.day
                        )
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (blocks.isEmpty()) {
                Text(
                    text = tr(
                        "이 날짜의 시간표에 등록된 플랜 블록이 없습니다.",
                        "No timetable plan blocks found on this date."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. 방식 선택: 복사 vs 이관
                    Text(
                        text = tr("가져오기 방식", "Transfer Mode"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TransferOptionChip(
                            label = tr("복사 (원본 유지)", "Copy"),
                            icon = Icons.Default.ContentCopy,
                            selected = !isMove,
                            onClick = { isMove = false },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cross_date_mode_copy")
                        )
                        TransferOptionChip(
                            label = tr("이관 (원본 삭제)", "Move"),
                            icon = Icons.Default.DriveFileMove,
                            selected = isMove,
                            onClick = { isMove = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cross_date_mode_move")
                        )
                    }
                    Text(
                        text = if (isMove) {
                            tr(
                                "선택한 블록과 해당 날짜의 할 일 항목이 함께 오늘로 이동하고 원본에서 삭제됩니다.",
                                "Selected blocks and their source tasks move to today and are removed from source."
                            )
                        } else {
                            tr(
                                "항상 미완수 상태로 복사되며 기존 누적 학습 기록은 가져오지 않습니다.",
                                "Copied as incomplete without bringing previous learning logs."
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 2. 배치 규칙
                    Text(
                        text = tr("오늘 시간표 배치", "Today Placement"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PlacementRadioRow(
                            title = tr("원래 시간 유지", "Keep Original Time"),
                            subtitle = tr("기존 시간대 그대로 배치하고 겹치면 처리 방법을 고릅니다.", "Keep source times; resolve overlaps if any."),
                            selected = placementMode == BlockPlacementMode.KEEP_ORIGINAL_TIME,
                            onClick = { placementMode = BlockPlacementMode.KEEP_ORIGINAL_TIME },
                            modifier = Modifier.testTag("cross_date_place_keep")
                        )
                        PlacementRadioRow(
                            title = tr("빈 칸 자동 배치", "Fill Empty Slots"),
                            subtitle = tr("오늘 시간표의 가장 이른 빈 칸에 순서대로 배치합니다.", "Place into the earliest open slots today."),
                            selected = placementMode == BlockPlacementMode.AUTO_EMPTY_SLOTS,
                            onClick = { placementMode = BlockPlacementMode.AUTO_EMPTY_SLOTS },
                            modifier = Modifier.testTag("cross_date_place_empty")
                        )
                    }

                    HorizontalDivider()

                    // 3. 블록 다중 선택
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("가져올 플랜 (${selectedIds.size}/${blocks.size})", "Plans (${selectedIds.size}/${blocks.size})"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        TextButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == blocks.size) {
                                    emptySet()
                                } else {
                                    blocks.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (selectedIds.size == blocks.size) tr("전체 해제", "Unselect all")
                                else tr("전체 선택", "Select all")
                            )
                        }
                    }

                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    blocks.forEach { block ->
                        val checked = block.id in selectedIds
                        val themedHex = TaskColorPool.resolveTokenHex(block.colorTokenId, block.colorHex, isDark)
                        val color = UnifiedServiceColors.parseColor(themedHex, MaterialTheme.colorScheme.primary)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - block.id else selectedIds + block.id
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = block.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val timeDesc = "${DayPlan.formatBlockTimeRange(block)} · ${block.targetMinutes}분"
                                    val catPrefix = block.categoryName.takeIf { it.isNotBlank() }?.let { "$it · " } ?: ""
                                    Text(
                                        text = "$catPrefix$timeDesc",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (blocks.isNotEmpty()) {
                Button(
                    onClick = { submit(conflictResolution = null) },
                    enabled = selectedIds.isNotEmpty() && !isSubmitting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cross_date_confirm_button")
                ) {
                    Text(if (isMove) tr("오늘로 이관", "Move to Today") else tr("오늘로 복사", "Copy to Today"))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("취소", "Cancel"))
            }
        }
    )

    val conflicts = conflictBlockCount
    if (conflicts != null) {
        AlertDialog(
            onDismissRequest = { conflictBlockCount = null },
            title = { Text(tr("오늘 시간표와 일정이 겹칩니다", "Overlapping Plans Detected")) },
            text = {
                Text(
                    tr(
                        "가져오려는 일정 중 ${conflicts}개가 오늘 시간표의 기존 플랜과 겹칩니다. 어떻게 처리할까요?",
                        "$conflicts selected plan(s) overlap with today's schedule. How should conflicts be handled?"
                    )
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { submit(BlockConflictResolution.OVERWRITE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("conflict_resolve_overwrite")
                    ) {
                        Text(tr("덮어쓰기", "Overwrite Existing"))
                    }
                    OutlinedButton(
                        onClick = { submit(BlockConflictResolution.MOVE_TO_EMPTY) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("conflict_resolve_move_empty")
                    ) {
                        Text(tr("겹치는 일정만 빈 칸 이동", "Move Overlapping to Empty Slots"))
                    }
                    OutlinedButton(
                        onClick = { submit(BlockConflictResolution.EXCLUDE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("conflict_resolve_exclude")
                    ) {
                        Text(tr("겹치는 일정 제외", "Exclude Overlapping"))
                    }
                    TextButton(
                        onClick = { conflictBlockCount = null },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(tr("취소", "Cancel"))
                    }
                }
            }
        )
    }
}

@Composable
private fun TransferOptionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlacementRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
