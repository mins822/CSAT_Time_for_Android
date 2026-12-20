package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoNotDisturbAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.alarm.CsatLiveUpdateBuilder
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.GoalEditPlanResult
import com.example.data.model.planner.GoalOverlapAction
import com.example.data.model.planner.StudyBlock
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.StudyAppEntity
import com.example.data.repository.StudyAppRepository
import com.example.domain.alarm.MockExamArea
import com.example.domain.alarm.StudySessionState
import com.example.domain.alarm.StudySessionStatus
import com.example.ui.components.ClothLiftShape
import com.example.ui.theme.TaskColorPool
import com.example.ui.theme.UnifiedServiceColors
import com.example.utils.isKoreanLocale
import com.example.utils.tr

@Composable
internal fun DayBlockPlanCard(
    block: StudyBlock,
    blockAccumulatedSeconds: Long,
    isToday: Boolean,
    isSelected: Boolean,
    isPrepared: Boolean,
    sessionState: StudySessionState,
    onToggleSelect: () -> Unit,
    onPressPrepare: () -> Unit,
    cardShape: Shape
) {
    val isKo = isKoreanLocale()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val themedHex = TaskColorPool.resolveTokenHex(block.colorTokenId, block.colorHex, isDark)
    val blockColor = UnifiedServiceColors.parseColor(themedHex, MaterialTheme.colorScheme.primary)
    val isActiveSessionBlock = sessionState.blockId == block.id && sessionState.isLiveUpdateVisible
    val statusText = when {
        isActiveSessionBlock && sessionState.status == StudySessionStatus.RUNNING -> tr("진행 중", "Running")
        isActiveSessionBlock && sessionState.status == StudySessionStatus.PAUSED -> tr("일시정지", "Paused")
        isActiveSessionBlock && sessionState.status == StudySessionStatus.PREPARED -> tr("준비됨", "Ready")
        block.done -> tr("완료", "Done")
        isPrepared -> tr("준비됨", "Prepared")
        else -> tr("대기", "Pending")
    }
    val statusBg = when {
        isActiveSessionBlock -> MaterialTheme.colorScheme.primaryContainer
        block.done -> MaterialTheme.colorScheme.tertiaryContainer
        isPrepared -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusFg = when {
        isActiveSessionBlock -> MaterialTheme.colorScheme.onPrimaryContainer
        block.done -> MaterialTheme.colorScheme.onTertiaryContainer
        isPrepared -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    SettingsClothSubTile(
        id = "study_plan_block_${block.id}",
        onClick = onToggleSelect,
        shape = RoundedCornerShape(24.dp),
        clothShape = ClothLiftShape.RoundedRect(24.dp),
        lift = if (isSelected || isPrepared) 0.4f else 0.1f,
        isSelected = false,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("study_plan_block_card_${block.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(blockColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = block.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(shape = CircleShape, color = statusBg) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                val catPrefix = block.categoryName.takeIf { it.isNotBlank() }?.let { "$it · " } ?: ""
                Text(
                    text = "$catPrefix${DayPlan.formatBlockTimeRange(block)} · 목표 ${block.targetMinutes}분 · 누적 ${
                        formatStudyDurationSeconds(blockAccumulatedSeconds, isKo)
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isToday) {
                Button(
                    onClick = onPressPrepare,
                    shape = CircleShape,
                    enabled = sessionState.status != StudySessionStatus.ENDED_PENDING,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("study_plan_block_prepare_${block.id}")
                ) {
                    Text(
                        text = if (isPrepared) tr("접기", "Hide") else tr("준비", "Prepare"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
internal fun StudyPreparePanel(
    block: StudyBlock,
    blockAccumulatedSeconds: Long,
    todayTotalSeconds: Long,
    linkedMaterials: List<LearningMaterialItem>,
    isMockExam: Boolean,
    sessionState: StudySessionState,
    studyAppRepository: StudyAppRepository,
    onRequestGoalMinutesChange: (Int) -> Unit,
    onOpenAppPicker: () -> Unit,
    onStartMockExam: () -> Unit,
    onStartPrepared: () -> Unit,
    onPauseSession: () -> Unit,
    onResumeSession: () -> Unit,
    onCancelPrepared: () -> Unit,
    onFinishSession: () -> Unit,
    cardShape: Shape
) {
    val isKo = isKoreanLocale()
    var showCustomGoalDialog by remember { mutableStateOf(false) }

    val isSessionForThisBlock = sessionState.blockId == block.id && sessionState.isLiveUpdateVisible
    val canEditGoal = !isSessionForThisBlock || sessionState.status == StudySessionStatus.PREPARED
    val displayTargetMin = if (isSessionForThisBlock) {
        (sessionState.targetSeconds / 60L).toInt().coerceAtLeast(10)
    } else {
        block.targetMinutes
    }

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("study_prepare_panel_${block.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("학습 준비 · ${block.label}", "Prepare · ${block.label}"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val matLine = linkedMaterials.joinToString(" · ") { it.title }
                    if (matLine.isNotBlank()) {
                        Text(
                            text = matLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = tr(
                        "플랜 누적 ${formatStudyDurationSeconds(blockAccumulatedSeconds, isKo)}",
                        "Plan ${formatStudyDurationSeconds(blockAccumulatedSeconds, isKo)}"
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // 목표 시간 조절 (U8)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = tr("목표 시간", "Target Duration"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = tr(
                            "오늘 전체 ${formatStudyDurationSeconds(todayTotalSeconds, isKo)}",
                            "Today total ${formatStudyDurationSeconds(todayTotalSeconds, isKo)}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { onRequestGoalMinutesChange((displayTargetMin - 10).coerceAtLeast(10)) },
                        enabled = canEditGoal && displayTargetMin > 10,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_prepare_goal_minus_btn")
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = tr("10분 줄이기", "Minus 10 min"), modifier = Modifier.size(16.dp))
                    }

                    OutlinedButton(
                        onClick = { showCustomGoalDialog = true },
                        enabled = canEditGoal,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_prepare_goal_edit_btn")
                    ) {
                        Text(
                            text = tr("${displayTargetMin}분", "${displayTargetMin}m"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Default.Edit, contentDescription = tr("목표 시간 입력", "Edit duration"), modifier = Modifier.size(14.dp))
                    }

                    OutlinedButton(
                        onClick = { onRequestGoalMinutesChange(displayTargetMin + 10) },
                        enabled = canEditGoal,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_prepare_goal_plus_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = tr("10분 늘리기", "Plus 10 min"), modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (isSessionForThisBlock) {
                val liveLabel = sessionState.launchPackage?.let { pkg ->
                    studyAppRepository.resolveAppLabel(pkg, pkg)
                } ?: tr("앱 이동 안 함", "Stay in App")

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = tr("Live Update 실행 대기/측정", "Live Update Session"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = liveLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = CsatLiveUpdateBuilder.formatStudyClock(sessionState.totalElapsedSeconds),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (sessionState.status) {
                                StudySessionStatus.PREPARED -> {
                                    Button(
                                        onClick = onStartPrepared,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_start_btn")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("시작", "Start"), fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = onCancelPrepared,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_cancel_prep_btn")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("종료", "Cancel"))
                                    }
                                }
                                StudySessionStatus.RUNNING -> {
                                    OutlinedButton(
                                        onClick = onPauseSession,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_pause_btn")
                                    ) {
                                        Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("일시 정지", "Pause"))
                                    }
                                    Button(
                                        onClick = onFinishSession,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_finish_btn")
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("종료", "Finish"), fontWeight = FontWeight.Bold)
                                    }
                                }
                                StudySessionStatus.PAUSED -> {
                                    Button(
                                        onClick = onResumeSession,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_resume_btn")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("계속", "Resume"), fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = onFinishSession,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("study_live_finish_btn")
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("종료", "Finish"))
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }

            if (isMockExam) {
                Button(
                    onClick = onStartMockExam,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("study_prepare_mock_exam_btn")
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("모의고사 타종으로 시작", "Start with Mock Exam Bell"), fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onOpenAppPicker,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("study_prepare_open_app_btn")
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSessionForThisBlock) {
                            tr("앱 다시 선택 / 실행", "Change or Open App")
                        } else {
                            tr("앱 열기", "Open App")
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showCustomGoalDialog) {
        var text by remember(displayTargetMin) { mutableStateOf(displayTargetMin.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomGoalDialog = false },
            title = { Text(tr("목표 시간 설정", "Set Target Duration"), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text(tr("목표 시간 (10분 단위 권장)", "Minutes")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = text.toIntOrNull()?.coerceIn(10, 720)
                        if (parsed != null) {
                            onRequestGoalMinutesChange(parsed)
                        }
                        showCustomGoalDialog = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("적용", "Apply"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCustomGoalDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("취소", "Cancel"))
                }
            },
            shape = RoundedCornerShape(28.dp)
        )
    }
}

@Composable
internal fun StudyAppPickerDialog(
    repository: StudyAppRepository,
    registeredApps: List<StudyAppEntity>,
    isBookOnlyDefault: Boolean,
    onSelectApp: (StudyAppEntity) -> Unit,
    onSelectStayInApp: () -> Unit,
    onOpenConnectedAppsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = tr("학습 앱 선택", "Choose Study App"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = if (isBookOnlyDefault) {
                        tr(
                            "교재 전용 플랜이므로 '앱 이동 안 함'이 기본 권장됩니다.",
                            "Book-only plan: 'Stay without switching' is recommended."
                        )
                    } else {
                        tr(
                            "선택한 앱을 열면 상단 Live Update 알림이 준비됩니다.",
                            "Choosing an app prepares the Live Update session."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 300.dp)
                ) {
                    item(key = "__no_app__") {
                        Surface(
                            color = if (isBookOnlyDefault) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = if (isBookOnlyDefault) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .semantics(mergeDescendants = true) {}
                                .clickable { onSelectStayInApp() }
                                .testTag("study_app_picker_none")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.DoNotDisturbAlt,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = tr("앱 이동 안 함", "Stay Here"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (isBookOnlyDefault) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    items(registeredApps, key = { it.packageName }) { app ->
                        val label = remember(app.packageName, app.labelSnapshot) {
                            repository.resolveAppLabel(app.packageName, app.labelSnapshot)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .semantics(mergeDescendants = true) {}
                                .clickable { onSelectApp(app) }
                                .testTag("study_app_picker_${app.packageName}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                StudyAppIconAvatar(
                                    repository = repository,
                                    packageName = app.packageName,
                                    contentDescription = null,
                                    size = 42.dp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenConnectedAppsSettings,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("study_app_picker_manage_btn")
                ) {
                    Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("앱 연결 관리", "Manage Apps"),
                        maxLines = 1,
                        softWrap = false
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = tr("닫기", "Close"),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

@Composable
internal fun MockExamAreaPickerDialog(
    onSelectArea: (MockExamArea) -> Unit,
    onDismiss: () -> Unit
) {
    val isKo = isKoreanLocale()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("모의고사 영역 선택", "Choose Mock Exam Area"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "플랜에서 수능 영역을 자동으로 구분할 수 없습니다. 시작할 영역을 선택하세요.",
                        "Please choose the exam section to start with."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MockExamArea.entries.forEach { area ->
                    OutlinedButton(
                        onClick = { onSelectArea(area) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("mock_exam_area_pick_${area.name}")
                    ) {
                        Text(
                            text = area.title(isKo),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("취소", "Cancel"))
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

@Composable
internal fun GoalOverlapResolutionDialog(
    evalResult: GoalEditPlanResult,
    onChooseAction: (GoalOverlapAction) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("목표 시간 연장 시 일정이 겹칩니다", "Schedule Overlap Detected"), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = tr(
                    "목표 시간을 연장하면 이후 계획과 겹치거나 하루 범위를 넘깁니다. 적용 방식을 선택하세요.",
                    "Extending this block overlaps subsequent plans or day end. Choose an option."
                ),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (GoalOverlapAction.PUSH_ALL in evalResult.availableActions) {
                    Button(
                        onClick = { onChooseAction(GoalOverlapAction.PUSH_ALL) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("goal_overlap_push_all")
                    ) {
                        Text(
                            tr(
                                "이후 계획 모두 미루기 (예상 종료 ${evalResult.lastBlockEndTimeText})",
                                "Push Subsequent Plans (Ends ${evalResult.lastBlockEndTimeText})"
                            )
                        )
                    }
                }
                if (GoalOverlapAction.PUSH_AND_ROLLOVER in evalResult.availableActions) {
                    Button(
                        onClick = { onChooseAction(GoalOverlapAction.PUSH_AND_ROLLOVER) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("goal_overlap_rollover")
                    ) {
                        Text(
                            tr(
                                "이월+미루기 (${evalResult.rolloverBlocks.size}개 내일로 이동)",
                                "Push & Rollover (${evalResult.rolloverBlocks.size} to Tomorrow)"
                            )
                        )
                    }
                }
                if (GoalOverlapAction.TRUNCATE_TO_NEXT in evalResult.availableActions) {
                    OutlinedButton(
                        onClick = { onChooseAction(GoalOverlapAction.TRUNCATE_TO_NEXT) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("goal_overlap_truncate")
                    ) {
                        Text(
                            tr(
                                "다음 계획 시작 직전(${evalResult.truncatedMaxMinutes}분)까지만 연장",
                                "Extend Until Next Plan (${evalResult.truncatedMaxMinutes}m)"
                            )
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(tr("연장 취소", "Cancel Extension"))
                }
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

@Composable
internal fun StudyRecordResultView(
    cardShape: Shape,
    sessionState: StudySessionState,
    onSave: (memo: String) -> Unit,
    onDiscard: () -> Unit
) {
    val isKo = isKoreanLocale()
    var memoText by remember(sessionState.sessionId) { mutableStateOf("") }
    val currentSessionSec = (sessionState.currentSessionElapsedMs.coerceAtLeast(0L) / 1000L)

    SettingsClothCard(
        id = "study_record_result_card",
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("study_record_result_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = tr("학습 기록 결과", "Study Session Result"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    val badge = if (sessionState.sourceType == LearningRecordSourceType.BELL_PRACTICE) {
                        tr("모의고사 타종", "Mock Exam")
                    } else {
                        tr("학습 플랜", "Study Plan")
                    }
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = sessionState.label.ifBlank { tr("학습 플랜", "Study Plan") },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            if (sessionState.rebootTruncatedSessionId != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = tr(
                                "기기 재부팅으로 인해 세션이 안전 중단되어 재부팅 이전까지의 시간만 복구되었습니다.",
                                "Device reboot detected; only elapsed time before reboot was recovered."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResultMetricRow(
                        label = tr("이번 측정 시간", "This Session"),
                        value = CsatLiveUpdateBuilder.formatStudyClock(currentSessionSec),
                        highlight = true
                    )
                    ResultMetricRow(
                        label = tr("기존 누적", "Previous Total"),
                        value = formatStudyDurationSeconds(sessionState.baselineSeconds, isKo)
                    )
                    ResultMetricRow(
                        label = tr("합산 누적", "Combined Total"),
                        value = formatStudyDurationSeconds(sessionState.totalElapsedSeconds, isKo)
                    )
                    ResultMetricRow(
                        label = tr("목표 시간", "Target"),
                        value = formatStudyDurationSeconds(sessionState.targetSeconds, isKo)
                    )
                    if (sessionState.overtimeSeconds > 0L) {
                        ResultMetricRow(
                            label = tr("목표 초과", "Overtime"),
                            value = "+${CsatLiveUpdateBuilder.formatStudyClock(sessionState.overtimeSeconds)}",
                            isOvertime = true
                        )
                    }
                }
            }

            OutlinedTextField(
                value = memoText,
                onValueChange = { memoText = it },
                label = { Text(tr("메모 (선택)", "Memo (optional)")) },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_result_memo_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDiscard,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("study_result_discard_btn")
                ) {
                    Text(tr("취소", "Discard"))
                }
                Button(
                    onClick = { onSave(memoText) },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("study_result_save_btn")
                ) {
                    Text(tr("저장", "Save"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ResultMetricRow(
    label: String,
    value: String,
    highlight: Boolean = false,
    isOvertime: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (highlight || isOvertime) FontWeight.ExtraBold else FontWeight.SemiBold
            ),
            color = when {
                isOvertime -> MaterialTheme.colorScheme.error
                highlight -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}
