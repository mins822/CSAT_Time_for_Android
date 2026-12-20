package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.backup.BackupOperationStatus
import com.example.data.backup.BackupProgress
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.utils.tr

@Composable
fun BackupProgressDialog(
    state: BackupProgress,
    onDismiss: () -> Unit = {}
) {
    val canDismiss = state.isFinished
    Dialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = canDismiss,
            dismissOnClickOutside = canDismiss
        )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val result = state.result
                if (state.isFinished && result != null) {
                    val (icon, tint) = when (result.status) {
                        BackupOperationStatus.SUCCESS -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
                        BackupOperationStatus.SUCCESS_WITH_WARNINGS -> Icons.Default.Warning to MaterialTheme.colorScheme.tertiary
                        BackupOperationStatus.FAILED -> Icons.Default.ErrorOutline to MaterialTheme.colorScheme.error
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                if (!state.isFinished) {
                    val targetProgress = state.progress
                    if (targetProgress != null && targetProgress in 0f..1f) {
                        val animatedProgress by rememberViscoelasticFloatAsState(
                            targetValue = targetProgress,
                            profile = ViscoelasticProfilePresets.SMOOTH_PROGRESS,
                            label = "progress_animation"
                        )
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.statusText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (targetProgress != null && targetProgress in 0f..1f) {
                            Text(
                                text = "${(targetProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                } else if (result != null) {
                    val summaryLines = buildList {
                        if (!result.errorMessage.isNullOrBlank()) {
                            add(result.errorMessage)
                        } else if (result.isExport) {
                            add(
                                tr(
                                    "내보낸 항목: ${result.exportedDomains.size}개",
                                    "Exported domains: ${result.exportedDomains.size}"
                                )
                            )
                            result.destinationLabel?.let { dest ->
                                add(tr("저장 위치: $dest", "Saved to: $dest"))
                            }
                        } else {
                            add(
                                tr(
                                    "복원된 항목: ${result.restoredDomains.size}개",
                                    "Restored domains: ${result.restoredDomains.size}"
                                )
                            )
                            if (result.skippedCount > 0) {
                                add(tr("건너뛴 항목: ${result.skippedCount}개", "Skipped: ${result.skippedCount}"))
                            }
                            result.safetyBackupPath?.let { p ->
                                add(
                                    tr(
                                        "복원 전 안전 백업 저장됨: ${p.substringAfterLast('/')}",
                                        "Pre-restore backup saved: ${p.substringAfterLast('/')}"
                                    )
                                )
                            }
                        }
                        if (result.restartRecommended) {
                            add(
                                tr(
                                    "설정 변경 사항을 완전히 반영하려면 앱을 다시 시작해 주세요.",
                                    "Restarting the app is recommended to apply all settings."
                                )
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            summaryLines.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (result.warnings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = tr("경고 (${result.warnings.size})", "Warnings (${result.warnings.size})"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                result.warnings.forEach { w ->
                                    Text(
                                        text = "• ${w.itemName.ifBlank { w.domain }}: ${w.message}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = tr("처리 로그", "Progress Log"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                )

                val scrollState = rememberScrollState()
                LaunchedEffect(state.logs.size) {
                    if (state.logs.isNotEmpty()) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 140.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (state.logs.isEmpty()) {
                            Text(
                                text = tr("로그 기록 대기 중...", "Waiting for logs..."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        } else {
                            state.logs.forEach { log ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = log,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.isFinished) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_result_confirm_button")
                    ) {
                        Text(
                            text = tr("확인", "OK"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
