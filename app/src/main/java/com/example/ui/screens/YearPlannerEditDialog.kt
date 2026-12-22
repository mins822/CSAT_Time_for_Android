package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.utils.isKoreanLocale
import com.example.utils.tr

/**
 * 연간 플래너 일정 등록·편집 Dialog (`StudyPlanEditorDialog`와 동일한 AlertDialog 계열).
 * - 빈 내용 저장 시 삭제되지 않고 안내 오류를 표시하며 입력을 보존합니다.
 * - 삭제는 기존 항목이 있을 때 명시적 삭제 버튼으로만 수행합니다.
 */
@Composable
internal fun YearPlannerEditDialog(
    date: PlannerDate,
    initialItem: PlannerItem?,
    isSaving: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (content: String, isHighlighted: Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val isKo = isKoreanLocale()
    val hasExistingPersisted = initialItem != null && initialItem.id != 0L && initialItem.hasManualContent
    val autoSubjects = parseAutoSyncedYearSubjects(initialItem?.autoSyncedContent.orEmpty())
    var content by rememberSaveable(date.epochDay, initialItem?.id) {
        mutableStateOf(initialItem?.content ?: "")
    }
    var isHighlighted by rememberSaveable(date.epochDay, initialItem?.id) {
        mutableStateOf(initialItem?.isHighlighted ?: false)
    }

    val dayLabel = PlannerDate.isoDayLabel(date.dayOfWeekIso, isKo)
    val titleText = if (isKo) {
        "${date.year}년 ${date.month}월 ${date.day}일 ($dayLabel)"
    } else {
        "${date.year}-${date.month.toString().padStart(2, '0')}-${date.day.toString().padStart(2, '0')} ($dayLabel)"
    }

    val resolvedErrorText = when (errorMessage) {
        null -> null
        "EMPTY_CONTENT" -> tr("일정 내용을 입력해 주세요. 삭제는 삭제 버튼을 사용하세요.", "Please enter a plan. Use Delete to remove it.")
        "SAVE_FAILED" -> tr("일정을 저장하지 못했습니다. 다시 시도해 주세요.", "Failed to save plan. Please try again.")
        "DELETE_FAILED" -> tr("일정을 삭제하지 못했습니다. 다시 시도해 주세요.", "Failed to delete plan. Please try again.")
        else -> errorMessage
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("year_planner_edit_dialog"),
        title = {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        if (errorMessage != null) onClearError()
                    },
                    enabled = !isSaving,
                    label = { Text(tr("플랜 / 중요 일정", "Plan / Key Event")) },
                    placeholder = { Text(tr("예: 6월 모의평가, 방학, 시험...", "e.g. Mock exam, finals...")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("year_planner_content_input"),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isHighlighted) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !isSaving) { isHighlighted = !isHighlighted }
                        .testTag("year_planner_highlight_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isHighlighted) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("중요 일정으로 강조", "Highlight as key event"),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Switch(
                            checked = isHighlighted,
                            enabled = !isSaving,
                            onCheckedChange = { isHighlighted = it }
                        )
                    }
                }

                if (initialItem?.isDailyStarHighlighted == true) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = tr(
                                    "일일 계획에서 별표로 표시된 중요 일정이 있습니다.",
                                    "Marked as important from Daily Plan."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (autoSubjects.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = tr("일일 계획에서 자동 반영된 과목", "Auto-synced from Daily Plan"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = autoSubjects.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (resolvedErrorText != null) {
                    Text(
                        text = resolvedErrorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("year_planner_dialog_error")
                    )
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasExistingPersisted) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("year_planner_delete_btn")
                    ) {
                        Text(tr("삭제", "Delete"))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("year_planner_cancel_btn")
                ) {
                    Text(tr("취소", "Cancel"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(content, isHighlighted) },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("year_planner_save_btn")
            ) {
                Text(tr("저장", "Save"))
            }
        }
    )
}
