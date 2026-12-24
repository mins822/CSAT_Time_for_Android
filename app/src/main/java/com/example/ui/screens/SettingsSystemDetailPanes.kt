package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomSound
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.ui.components.ClothLiftShape
import com.example.ui.findActivity
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.update.PlayUpdateStatus
import com.example.update.PlayUpdateUiState
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun ConvenienceSettingsDetailPane(
    cardShape: Shape,
    globalSearchEnabled: Boolean,
    onGlobalSearchToggle: (Boolean) -> Unit,
    gestureSearchEnabled: Boolean,
    onGestureSearchToggle: (Boolean) -> Unit,
    enableTempSaveSettings: Boolean,
    onEnableTempSaveSettingsToggle: (Boolean) -> Unit,
    rememberGroupTimeoutMinutes: Int,
    onRememberGroupTimeoutChange: (Int) -> Unit,
    progressAllDisplayMode: ProgressAllDisplayMode = ProgressAllDisplayMode.SIDE_BY_SIDE,
    onProgressAllDisplayModeChange: (ProgressAllDisplayMode) -> Unit = {},
    progressPrimaryFirstType: MaterialType = MaterialType.COURSE,
    onProgressPrimaryFirstTypeChange: (MaterialType) -> Unit = {},
    studyGoalReachedAlertEnabled: Boolean = false,
    onStudyGoalReachedAlertToggle: (Boolean) -> Unit = {},
    mockExamLogRange: com.example.data.repository.MockExamLogRange = com.example.data.repository.MockExamLogRange.PRELIM_TO_END,
    onMockExamLogRangeChange: (com.example.data.repository.MockExamLogRange) -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 1. 전체 검색 카드
        SettingsClothCard(
            id = "settings_conv_global_search_card",
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            clothShape = ClothLiftShape.RoundedRect(30.dp),
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("전체 검색", "Global Search"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (globalSearchEnabled)
                                tr("켜짐: 알람, 그룹, 사운드 전체 항목을 통합 검색합니다.", "On: Searches schedules, groups, and sounds together.")
                            else
                                tr("꺼짐: 현재 선택한 탭 영역의 항목만 검색합니다.", "Off: Searches only within the current tab."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Switch(
                    checked = globalSearchEnabled,
                    onCheckedChange = onGlobalSearchToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }

        // 2. 제스처로 검색창 열기 카드
        SettingsClothCard(
            id = "settings_conv_gesture_search_card",
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            clothShape = ClothLiftShape.RoundedRect(30.dp),
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("제스처로 검색창 열기", "Gesture Search"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (gestureSearchEnabled)
                                tr("켜짐: 화면을 아래로 당기거나 검색창을 드래그하여 검색을 엽니다.", "On: Pull down or drag the search bar to open search.")
                            else
                                tr("꺼짐: 검색창을 터치하여 클릭할 때만 검색을 엽니다.", "Off: Tap the search bar directly to open search."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Switch(
                    checked = gestureSearchEnabled,
                    onCheckedChange = onGestureSearchToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline
                    )
                )
            }
        }

        // 3. 최근 사용 설정 기억 카드
        SettingsClothCard(
            id = "settings_conv_remember_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("최근 사용 설정 기억 시간", "Remember Recent Settings"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "새 알람 추가 시 최근 지정한 설정(그룹, 요일, 음향기기, 볼륨 등)을 자동으로 불러옵니다.",
                                "Auto-fills your recent schedule options (group, days, audio device, volume) when creating a new schedule."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                SettingsClothSubTile(
                    id = "settings_conv_temp_save_tile",
                    onClick = { onEnableTempSaveSettingsToggle(!enableTempSaveSettings) },
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.56f,
                    isSelected = enableTempSaveSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("알람 설정 기억하기", "Remember Schedule Settings"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = enableTempSaveSettings,
                            onCheckedChange = onEnableTempSaveSettingsToggle
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val timeLabel = if (rememberGroupTimeoutMinutes == 0) {
                    tr("사용 안 함", "Disabled")
                } else {
                    tr("${rememberGroupTimeoutMinutes}분 동안 유지", "Keep for ${rememberGroupTimeoutMinutes}m")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("기억 시간:", "Retention:"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_conv_timeout_badge",
                            lift = 0.52f
                        )
                    ) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                SettingsClothSlider(
                    value = rememberGroupTimeoutMinutes.toFloat(),
                    onValueChange = { onRememberGroupTimeoutChange(it.roundToInt()) },
                    valueRange = 0f..30f,
                    steps = 29
                )
            }
        }

        // 4. 진도 관리 '전체' 보기 방식 카드
        SettingsClothCard(
            id = "settings_conv_progress_layout_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_conv_progress_layout_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f
        ) {
            val isKo = isKoreanLocale()
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("진도 관리 전체 보기 방식", "Progress All View Layout"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "전체 탭에서 강좌와 교재를 함께 보거나 상하·좌우로 분리하여 표시합니다.",
                                "Choose how courses and textbooks are arranged under All."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProgressAllDisplayMode.entries.forEach { modeOption ->
                        val isSelected = progressAllDisplayMode == modeOption
                        SettingsClothSubTile(
                            id = "settings_conv_progress_mode_${modeOption.name}",
                            onClick = { onProgressAllDisplayModeChange(modeOption) },
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = if (isSelected) 0.72f else 0.48f,
                            isSelected = isSelected,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_conv_progress_mode_${modeOption.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isKo) modeOption.titleKo else modeOption.titleEn,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                ViscoelasticAnimatedVisibility(
                    visible = progressAllDisplayMode != ProgressAllDisplayMode.COMBINED
                ) {
                    Column(modifier = Modifier.padding(top = 14.dp)) {
                        Text(
                            text = if (progressAllDisplayMode == ProgressAllDisplayMode.VERTICAL_SPLIT) {
                                tr("상하 배치 순서", "Top / Bottom Order")
                            } else {
                                tr("좌우 배치 순서", "Left / Right Order")
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(MaterialType.COURSE, MaterialType.BOOK).forEach { primaryCandidate ->
                                val isSelected = progressPrimaryFirstType == primaryCandidate
                                val orderLabel = if (progressAllDisplayMode == ProgressAllDisplayMode.VERTICAL_SPLIT) {
                                    if (primaryCandidate == MaterialType.COURSE) {
                                        tr("위: 강좌 · 아래: 교재", "Top: Course · Bottom: Book")
                                    } else {
                                        tr("위: 교재 · 아래: 강좌", "Top: Book · Bottom: Course")
                                    }
                                } else {
                                    if (primaryCandidate == MaterialType.COURSE) {
                                        tr("좌: 강좌 · 우: 교재", "Left: Course · Right: Book")
                                    } else {
                                        tr("좌: 교재 · 우: 강좌", "Left: Book · Right: Course")
                                    }
                                }
                                SettingsClothSubTile(
                                    id = "settings_conv_progress_order_${primaryCandidate.name}",
                                    onClick = { onProgressPrimaryFirstTypeChange(primaryCandidate) },
                                    shape = CircleShape,
                                    clothShape = ClothLiftShape.Pill,
                                    lift = if (isSelected) 0.70f else 0.46f,
                                    isSelected = isSelected,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_conv_progress_order_${primaryCandidate.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = orderLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. 학습 목표 시간 도달 시 알림 스위치 카드 (기본값: OFF)
        SettingsClothCard(
            id = "settings_conv_study_goal_alert_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_conv_study_goal_alert_card"),
            shape = RoundedCornerShape(30.dp),
            clothShape = ClothLiftShape.RoundedRect(30.dp),
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("학습 목표 시간 도달 시 알림", "Alert on Study Goal Reached"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (studyGoalReachedAlertEnabled) {
                                tr(
                                    "켜짐: 학습 목표 시간에 처음 도달하면 소리·진동으로 1회 안내합니다(시스템 무음·진동 모드 준수).",
                                    "On: Alerts once when reaching your study goal (respects system ringer mode)."
                                )
                            } else {
                                tr(
                                    "꺼짐: 목표 시간에 도달해도 조용히 초과 시간을 이어서 측정합니다.",
                                    "Off: Continues counting overtime silently without an alert."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Switch(
                    checked = studyGoalReachedAlertEnabled,
                    onCheckedChange = onStudyGoalReachedAlertToggle,
                    modifier = Modifier.testTag("settings_conv_study_goal_alert_switch"),
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }

        // 6. 모의고사 학습 기록 시간 범위 3옵션 카드 (U3)
        SettingsClothCard(
            id = "settings_conv_mock_exam_log_range_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_conv_mock_exam_log_range_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f
        ) {
            val isKo = isKoreanLocale()
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("모의고사 학습 기록 시간 범위", "Mock Exam Record Time Range"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "모의고사 플랜을 타종으로 진행할 때 학습 기록에 저장할 시간 구간을 선택합니다.",
                                "Choose which portion of a mock exam bell run is saved to study logs."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.data.repository.MockExamLogRange.entries.forEach { rangeOption ->
                        val isSelected = mockExamLogRange == rangeOption
                        SettingsClothSubTile(
                            id = "settings_conv_mock_range_${rangeOption.name}",
                            onClick = { onMockExamLogRangeChange(rangeOption) },
                            shape = RoundedCornerShape(20.dp),
                            clothShape = ClothLiftShape.RoundedRect(20.dp),
                            lift = if (isSelected) 0.72f else 0.48f,
                            isSelected = isSelected,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_conv_mock_range_${rangeOption.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isKo) rangeOption.titleKo else rangeOption.titleEn,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = if (isKo) rangeOption.descKo else rangeOption.descEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
internal fun PermissionsSettingsDetailPane(
    cardShape: Shape,
    isExactAlarmAllowed: Boolean,
    liveNotificationsEnabled: Boolean,
    onLiveNotificationsToggle: (Boolean) -> Unit,
    blockNotificationSettingsRedirect: Boolean,
    onBlockNotificationSettingsRedirectToggle: (Boolean) -> Unit,
    onOpenLiveActivityDiagnostic: () -> Unit
) {
    val localContext = LocalContext.current
    val needsExactAlarmAction = !isExactAlarmAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val exactCardCorner = if (needsExactAlarmAction) 40.dp else 30.dp
    val unifiedSwitchColors = SwitchDefaults.colors(
        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
        checkedThumbColor = MaterialTheme.colorScheme.primary,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        checkedBorderColor = Color.Transparent,
        uncheckedBorderColor = Color.Transparent
    )

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 1. 정확한 시각 알람 권한 카드
        SettingsClothCard(
            id = "settings_perm_exact_alarm_card",
            modifier = Modifier.fillMaxWidth(),
            shape = if (needsExactAlarmAction) cardShape else RoundedCornerShape(exactCardCorner),
            clothShape = ClothLiftShape.RoundedRect(exactCardCorner),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .settingsClothPill(
                                    id = "settings_perm_exact_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("정확한 시각 알람 권한", "Exact Alarm Permission"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tr(
                                    "지정한 시각에 정확히 소리를 재생하기 위한 시스템 권한입니다.",
                                    "Required to trigger bells and sounds at exact scheduled times."
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    AssistChip(
                        onClick = {
                            if (needsExactAlarmAction) {
                                try {
                                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    localContext.startActivity(intent)
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.settingsClothPill(
                            id = "settings_perm_exact_chip",
                            lift = 0.56f
                        ),
                        label = {
                            Text(
                                if (isExactAlarmAllowed) tr("허용됨", "Allowed") else tr("권한 필요", "Required"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isExactAlarmAllowed) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (isExactAlarmAllowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                if (needsExactAlarmAction) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                localContext.startActivity(intent)
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.settingsClothPill(
                            id = "settings_perm_exact_btn",
                            lift = 0.58f
                        )
                    ) {
                        Text(tr("권한 설정 이동", "Open Permission Settings"), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 2. 앱 알림 허용 상태 카드
        SettingsClothCard(
            id = "settings_perm_notif_status_card",
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            clothShape = ClothLiftShape.RoundedRect(30.dp),
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .settingsClothPill(
                                id = "settings_perm_notif_icon",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("앱 알림 허용 상태", "App Notifications"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tr("알람 패널 및 상태바 안내 알림을 받습니다.", "Receive schedule controls and status bar alerts."),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                OutlinedButton(
                    onClick = {
                        if (blockNotificationSettingsRedirect) {
                            Toast.makeText(
                                localContext,
                                localContext.tr(
                                    "알림 설정 리디렉션 차단 옵션이 켜져 있어 이동하지 않습니다.",
                                    "Notification redirect blocking is enabled."
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                            return@OutlinedButton
                        }
                        try {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, localContext.packageName)
                            }
                            localContext.startActivity(intent)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.settingsClothPill(
                        id = "settings_perm_notif_btn",
                        lift = 0.58f
                    )
                ) {
                    Text(tr("알림 설정", "Notifications"), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }

        // 3. Android 16 & 17 라이브 액티비티 (실시간 알림) 카드
        SettingsClothCard(
            id = "settings_perm_live_activity_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .settingsClothPill(
                                    id = "settings_perm_live_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (liveNotificationsEnabled) Icons.Default.CheckCircle else Icons.Default.NotificationsOff,
                                contentDescription = null,
                                tint = if (liveNotificationsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("Android 16 & 17 라이브 액티비티 (실시간 알림)", "Android 16 & 17 Live Updates"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (liveNotificationsEnabled)
                                    tr(
                                        "켜짐: Android 16 & 17 표준 실시간 업데이트(상태 표시줄 칩, AOD, 잠금화면 위젯, Metric/Progress 스타일)를 제공합니다.",
                                        "On: Shows live status bar chips, AOD, and lockscreen progress updates on Android 16/17."
                                    )
                                else
                                    tr(
                                        "꺼짐: 실시간 승격 및 프로그레스 칩을 끄고 기본 백그라운드 알림으로만 동작합니다.",
                                        "Off: Uses standard background notifications without live progress chips."
                                    ),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = liveNotificationsEnabled,
                        onCheckedChange = onLiveNotificationsToggle,
                        colors = unifiedSwitchColors
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenLiveActivityDiagnostic,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .settingsClothPill(
                                id = "settings_perm_live_diag_btn",
                                lift = 0.58f
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("실시간 알림 진단", "Diagnostics"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (blockNotificationSettingsRedirect) {
                                Toast.makeText(
                                    localContext,
                                    localContext.tr(
                                        "알림 설정 리디렉션 차단 옵션이 켜져 있어 이동하지 않습니다.",
                                        "Notification redirect blocking is enabled."
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@OutlinedButton
                            }
                            val launchResult = com.example.alarm.LiveUpdateSettingsLauncher.openWithResult(localContext)
                            if (launchResult == com.example.alarm.LiveUpdateSettingsLauncher.LaunchTarget.APP_NOTIFICATION_SETTINGS &&
                                com.example.alarm.LiveUpdateSupport.canRequestPromotion
                            ) {
                                val profile = com.example.alarm.LiveUpdateLogcatInspector.collectDeviceSystemProfile(localContext)
                                if (com.example.alarm.SamsungLiveUpdateGuide.isSamsung(profile)) {
                                    Toast.makeText(
                                        localContext,
                                        com.example.alarm.SamsungLiveUpdateGuide.fallbackToastText(localContext),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .settingsClothPill(
                                id = "settings_perm_live_sys_btn",
                                lift = 0.58f
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("시스템 알림 설정", "System Settings"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 4. 알림 설정으로의 리디렉션 방지 카드 (3줄 설명에도 좌우 곡률 왜곡 없는 라운드 카드 + 일관된 배지/스위치)
        SettingsClothCard(
            id = "settings_perm_block_redirect_card",
            onClick = { onBlockNotificationSettingsRedirectToggle(!blockNotificationSettingsRedirect) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_perm_block_redirect_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            isSelected = blockNotificationSettingsRedirect,
            verticalArrangement = Arrangement.Top
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .settingsClothPill(
                                id = "settings_perm_block_redirect_icon",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(
                                if (blockNotificationSettingsRedirect)
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else
                                    MaterialTheme.colorScheme.surface
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = if (blockNotificationSettingsRedirect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tr("알림 리디렉션 방지", "Block Notification Redirects"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (blockNotificationSettingsRedirect)
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                else
                                    MaterialTheme.colorScheme.surface,
                                modifier = Modifier.settingsClothPill(
                                    id = "settings_perm_block_redirect_badge",
                                    lift = 0.46f
                                )
                            ) {
                                Text(
                                    text = if (blockNotificationSettingsRedirect) tr("차단 중", "Blocking") else tr("꺼짐", "Off"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (blockNotificationSettingsRedirect)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = tr(
                                "실시간 알림이 꺼져 있거나 알림 권한이 없더라도 시스템 알림 설정 화면으로 자동 이동하는 리디렉션을 막습니다.",
                                "Prevents automatic redirects to system notification settings when notifications are disabled."
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = blockNotificationSettingsRedirect,
                    onCheckedChange = onBlockNotificationSettingsRedirectToggle,
                    modifier = Modifier.testTag("settings_perm_block_redirect_switch"),
                    colors = unifiedSwitchColors
                )
            }
        }
    }
}

@Composable
internal fun DataManagementDetailPane(
    cardShape: Shape,
    customSounds: List<CustomSound>,
    isTestingSound: Boolean,
    testingSoundUri: String? = null,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit,
    onImportAudioFile: () -> Unit,
    onDeleteCustomSound: (CustomSound) -> Unit,
    onExportCustomSounds: () -> Unit,
    backupExportPath: String?,
    onSetBackupExportPath: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onImportBackup: () -> Unit,
    onRestoreFileSelected: (Uri) -> Unit,
    managedStorageSnapshot: com.example.data.local.AppStorageManager.ManagedStorageSnapshot = com.example.data.local.AppStorageManager.ManagedStorageSnapshot(),
    onRefreshManagedStorage: () -> Unit = {},
    onCleanupOrphanedStorage: () -> Unit = {}
) {
    LaunchedEffect(Unit) {
        onRefreshManagedStorage()
    }
    var soundSearchQuery by remember { mutableStateOf("") }
    var showSoundLibrarySection by remember { mutableStateOf(true) }

    val filteredSounds by remember(customSounds, soundSearchQuery) {
        derivedStateOf {
            val q = soundSearchQuery.trim()
            if (q.isEmpty()) {
                customSounds
            } else {
                customSounds.filter { it.name.contains(q, ignoreCase = true) }
            }
        }
    }

    var showBackupSubFeature by remember { mutableStateOf(true) }
    val backupChevronRotation by animateFloatAsState(
        targetValue = if (showBackupSubFeature) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "backupChevronRot"
    )

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // 1. 상단 사운드 목록 아코디언 카드 (음원 추가 · 라이브러리 백업 · 사운드 이름 검색 바 · 추가된 음원 목록 접기/펼치기)
        SoundLibraryAccordionCard(
            cardShape = cardShape,
            customSounds = customSounds,
            filteredSounds = filteredSounds,
            soundSearchQuery = soundSearchQuery,
            onSoundSearchQueryChange = { soundSearchQuery = it },
            isExpanded = showSoundLibrarySection,
            onToggleExpanded = { showSoundLibrarySection = !showSoundLibrarySection },
            isTestingSound = isTestingSound,
            testingSoundUri = testingSoundUri,
            onTestPlaySound = onTestPlaySound,
            onStopTestSound = onStopTestSound,
            onImportAudioFile = onImportAudioFile,
            onExportCustomSounds = onExportCustomSounds,
            onDeleteCustomSound = onDeleteCustomSound
        )

        // 2. 하위 기능: 데이터 백업 및 복구 섹션 카드 (상·하 절반 분할 합성으로 닫힘/펼침 모서리 곡률 100% 동일 유지)
        SettingsClothCard(
            id = "settings_data_backup_subfeature_card",
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .testTag("settings_data_backup_subfeature_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalSplitStretch = true,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Surface(
                    onClick = { showBackupSubFeature = !showBackupSubFeature },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .settingsClothPill(
                                        id = "settings_backup_subfeature_icon",
                                        lift = 0.50f,
                                        shape = ClothLiftShape.Circle
                                    )
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = tr("데이터 백업 및 복구", "Backup & Restore"),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tr(
                                        "백업 저장 폴더를 지정하고 알람·그룹·음원·설정 데이터를 내보내거나 복원합니다.",
                                        "Choose a backup folder and export or restore schedules, groups, sounds, and settings."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .settingsClothPill(
                                    id = "settings_backup_accordion_btn",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = if (showBackupSubFeature) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.graphicsLayer { rotationZ = backupChevronRotation }
                            )
                        }
                    }
                }

                ViscoelasticAnimatedVisibility(
                    visible = showBackupSubFeature,
                    expandHeight = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        // 2-1. 백업 폴더 지정 알약 타일
                        SettingsClothSubTile(
                            id = "settings_backup_folder_card",
                            onClick = { onSetBackupExportPath() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp),
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("백업 폴더 지정", "Backup Folder"),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val pathText = if (backupExportPath.isNullOrEmpty()) {
                                        tr("기본 (Download 폴더)", "Default (Downloads folder)")
                                    } else {
                                        tr("사용자 지정 폴더", "Custom folder")
                                    }
                                    Text(
                                        text = pathText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = tr("폴더 선택", "Select folder"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 2-2. 데이터 내보내기 알약 타일
                        SettingsClothSubTile(
                            id = "settings_backup_export_card",
                            onClick = { onOpenExportDialog() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp),
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("데이터 내보내기", "Export Data"),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr("알람, 그룹, 음원 데이터 백업", "Back up schedules, groups, and sounds"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = tr("내보내기", "Export"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 2-3. 데이터 불러오기 알약 타일
                        SettingsClothSubTile(
                            id = "settings_backup_import_card",
                            onClick = { onImportBackup() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp),
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("데이터 불러오기", "Import Data"),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr("내보낸 JSON/ZIP 파일에서 복원", "Restore from an exported JSON/ZIP file"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Upload,
                                    contentDescription = tr("불러오기", "Import"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 2-4. 드래그 앤 드롭 복원 알약 영역
                        DragAndDropUploadZone(
                            onFileSelected = { uri ->
                                if (uri == Uri.EMPTY) {
                                    onImportBackup()
                                } else {
                                    onRestoreFileSelected(uri)
                                }
                            },
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        // 3. 저장공간 최적화 및 미디어 데이터 관리 카드
        SettingsClothCard(
            id = "settings_data_storage_opt_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_data_storage_opt_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .settingsClothPill(
                                    id = "settings_storage_opt_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("앱 저장공간 및 최적화", "App Storage & Optimization"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "삭제한 음원·이미지는 즉시 파일에서 제거되며, 중복 음원은 자동으로 재사용됩니다.",
                                    "Deleted audio and images are purged immediately, and duplicate imports are deduplicated."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefreshManagedStorage,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_storage_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = tr("저장공간 다시 계산", "Recalculate storage"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SettingsClothSubTile(
                    id = "settings_storage_summary_tile",
                    shape = RoundedCornerShape(24.dp),
                    clothShape = ClothLiftShape.RoundedRect(24.dp),
                    lift = 0.54f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("사용자 음원 (${managedStorageSnapshot.audioFileCount}개)", "Audio Files (${managedStorageSnapshot.audioFileCount})"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.audioBytes),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("배경 이미지 (${managedStorageSnapshot.imageFileCount}개)", "Card Images (${managedStorageSnapshot.imageFileCount})"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.imageBytes),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("데이터베이스", "Database"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.databaseBytes),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (managedStorageSnapshot.orphanedFileCount > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tr("정리 가능한 미참조 파일 (${managedStorageSnapshot.orphanedFileCount}개)", "Unused Orphan Files (${managedStorageSnapshot.orphanedFileCount})"),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.orphanedBytes),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                SettingsClothSubTile(
                    id = "settings_storage_cleanup_btn",
                    onClick = onCleanupOrphanedStorage,
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.60f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_storage_cleanup_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (managedStorageSnapshot.orphanedFileCount > 0) {
                                tr(
                                    "불필요한 파일 정리 (${com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.orphanedBytes)})",
                                    "Clean Unused Files (${com.example.data.local.AppStorageManager.formatBytes(managedStorageSnapshot.orphanedBytes)})"
                                )
                            } else {
                                tr("미참조 잔여 파일 검사 및 정리", "Scan & Clean Unused Files")
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SoundLibraryAccordionCard(
    cardShape: Shape,
    customSounds: List<CustomSound>,
    filteredSounds: List<CustomSound>,
    soundSearchQuery: String,
    onSoundSearchQueryChange: (String) -> Unit,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    isTestingSound: Boolean,
    testingSoundUri: String?,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit,
    onImportAudioFile: () -> Unit,
    onExportCustomSounds: () -> Unit,
    onDeleteCustomSound: (CustomSound) -> Unit,
    modifier: Modifier = Modifier
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "soundLibChevronRot"
    )

    SettingsClothCard(
        id = "settings_data_sound_library_card",
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .testTag("settings_data_sound_library_card"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalSplitStretch = true,
        verticalArrangement = Arrangement.Top
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // 상단 아코디언 헤더: 접히는 중에도 항상 상단에 견고하게 고정되며 반원 돔 클리핑이 발생하지 않음
            Surface(
                onClick = onToggleExpanded,
                color = Color.Transparent,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("settings_sound_lib_accordion_header")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .settingsClothPill(
                                    id = "settings_sound_lib_header_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("사운드 목록", "Sound Library"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "내 기기의 .mp3, .wav 파일이나 기본 프리셋 음원을 재생·추가·관리합니다.",
                                    "Play, add, and manage local .mp3/.wav files and built-in sounds."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .settingsClothPill(
                                id = "settings_sound_lib_accordion_btn",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .testTag("settings_sound_lib_accordion_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) tr("사운드 목록 접기", "Collapse sound library") else tr("사운드 목록 펼치기", "Expand sound library"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                        )
                    }
                }
            }

            // 아코디언 본문: 상단 기준(Top Origin) 정밀 수축/전개 및 하단 클리핑으로 빈 공백 없이 매끄럽게 접힘
            ViscoelasticAnimatedVisibility(
                visible = isExpanded,
                expandHeight = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 4.dp)
                ) {
                    // 1) 액션 알약 버튼 행: 음원 파일 추가 / 라이브러리 백업
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsClothSubTile(
                            id = "settings_sound_lib_add_btn",
                            onClick = onImportAudioFile,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.60f,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_sound_lib_add_btn")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = tr("음원 추가", "Add audio"),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("음원 파일 추가", "Add Audio"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        SettingsClothSubTile(
                            id = "settings_sound_lib_export_btn",
                            onClick = onExportCustomSounds,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.60f,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_sound_lib_export_btn")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = tr("라이브러리 백업", "Export library"),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("라이브러리 백업", "Export Library"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 2) 사운드 이름 검색 알약 바 (수직 중앙 정렬 및 검색/지우기 버튼 UI 최적화)
                    Spacer(modifier = Modifier.height(14.dp))
                    SoundLibrarySearchBarPill(
                        query = soundSearchQuery,
                        onQueryChange = onSoundSearchQueryChange
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // 3) 추가된 음원 목록 (정지 없이 다른 음원 클릭 시 즉시 전환 재생)
                    if (filteredSounds.isEmpty()) {
                        SettingsClothSubTile(
                            id = "settings_sound_lib_empty_pill",
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.54f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (soundSearchQuery.isBlank()) {
                                        tr("등록된 음원이 없습니다.", "No sounds registered.")
                                    } else {
                                        tr("'$soundSearchQuery' 검색 결과가 없습니다.", "No results for '$soundSearchQuery'.")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                            filteredSounds.forEach { sound ->
                                val isThisSoundPlaying = isTestingSound && testingSoundUri == sound.uriPath
                                SoundLibraryPillItem(
                                    sound = sound,
                                    isPlaying = isThisSoundPlaying,
                                    onTogglePlay = {
                                        if (isThisSoundPlaying) {
                                            onStopTestSound()
                                        } else {
                                            // 다른 음원이 재생 중이더라도 중단 후 선택한 음원을 즉시 재생
                                            onTestPlaySound(sound.uriPath, 0.8f)
                                        }
                                    },
                                    onDelete = { onDeleteCustomSound(sound) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundLibrarySearchBarPill(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    SettingsClothSubTile(
        id = "settings_sound_lib_search_pill",
        onClick = { focusRequester.requestFocus() },
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = 0.58f,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("settings_sound_lib_search_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .clickable { focusRequester.requestFocus() }
                    .testTag("settings_sound_lib_search_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = tr("사운드 이름 검색", "Search sounds"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(focusRequester)
                    .testTag("settings_sound_lib_search_input"),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = tr("사운드 이름 검색...", "Search sound name..."),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.5.sp,
                                    lineHeight = 20.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )

            if (query.isNotEmpty()) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .clickable { onQueryChange("") }
                        .testTag("settings_sound_lib_search_clear_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = tr("검색어 지우기", "Clear search"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(6.dp))
            }
        }
    }
}

@Composable
internal fun SoundLibraryPillItem(
    sound: CustomSound,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsClothSubTile(
        id = "settings_sound_pill_${sound.id}",
        shape = CircleShape,
        clothShape = ClothLiftShape.Pill,
        lift = if (isPlaying) 0.68f else 0.60f,
        isSelected = isPlaying,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .testTag("settings_sound_item_${sound.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .settingsClothPill(
                            id = "settings_sound_icon_${sound.id}",
                            lift = 0.48f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = sound.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape,
                            modifier = Modifier.settingsClothPill(
                                id = "settings_sound_badge_${sound.id}",
                                lift = 0.44f
                            )
                        ) {
                            Text(
                                text = if (sound.isBuiltIn) tr("기본", "Built-in") else tr("사용자", "Custom"),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (sound.isBuiltIn) tr("기본 프리셋 사운드", "Built-in preset sound") else sound.uriPath,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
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
                FilledTonalIconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .settingsClothPill(
                            id = "settings_sound_play_btn_${sound.id}",
                            lift = 0.54f,
                            shape = ClothLiftShape.Circle
                        ),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) tr("정지", "Stop") else tr("재생 테스트", "Preview sound"),
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (!sound.isBuiltIn) {
                    FilledTonalIconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .settingsClothPill(
                                id = "settings_sound_del_btn_${sound.id}",
                                lift = 0.52f,
                                shape = ClothLiftShape.Circle
                            ),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = tr("삭제", "Delete"),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppInfoSettingsDetailPane(
    cardShape: Shape,
    displayVersion: String,
    playUpdateUiState: PlayUpdateUiState = PlayUpdateUiState(),
    onCheckForPlayUpdate: () -> Unit = {},
    onStartPlayUpdate: () -> Unit = {},
    onCompletePlayUpdate: () -> Unit = {},
    onOpenPlayStoreListing: () -> Unit = {},
    onOpenCsatInfoSection: (Int) -> Unit = {}
) {
    val localContext = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 7.01 수능 타종 정보 카드 (전체 시간표 / 타종 정보 / 타종·버전 정보)
        SettingsClothCard(
            id = "settings_appinfo_csat_info_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_appinfo_csat_info_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("수능 타종 정보", "CSAT Bell Information"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "대학수학능력시험 전체 시간표와 37개 기본 타종 음원 정보를 확인합니다.",
                                "Inspect the full CSAT timetable, 37 bell tracks, and bell version details."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val infoRows = listOf(
                    Triple(
                        0,
                        tr("전체 시간표", "Full Timetable"),
                        tr("1~5교시 전체 일정 확인 및 구간 바로 이동", "View Periods 1–5 schedule and jump to any stage")
                    ),
                    Triple(
                        1,
                        tr("타종 정보", "Bell Tracks Info"),
                        tr("37개 수능 기본 타종 음원 목록 및 미리듣기", "Browse and preview all 37 built-in CSAT bell tracks")
                    ),
                    Triple(
                        2,
                        tr("타종·버전 정보", "Bell & Version Info"),
                        tr("타종 런타임 구성, 영어 듣기 연결 및 버전 상태", "Bell runtime status, listening track, and version")
                    )
                )

                infoRows.forEach { (sectionIdx, rowTitle, rowSub) ->
                    SettingsClothSubTile(
                        id = "settings_appinfo_csat_row_$sectionIdx",
                        onClick = { onOpenCsatInfoSection(sectionIdx) },
                        shape = RoundedCornerShape(22.dp),
                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                        lift = 0.56f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("settings_appinfo_csat_row_$sectionIdx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rowTitle,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = rowSub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = rowTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // 7.02 애플리케이션 정보 및 Play 스토어 업데이트 카드
        SettingsClothCard(
            id = "settings_appinfo_summary_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_appinfo_summary_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = tr("수능타임", "CSAT Time"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = tr(
                        "• 버전: $displayVersion\n" +
                        "• 언어: 시스템 설정 따름 (한국어 · ko-KR)\n" +
                        "• 디자인 시스템: Material Design 3 Expressive System\n" +
                        "• 오디오 엔진: Android AudioAttributes USAGE_MEDIA Stream\n" +
                        "• 데이터베이스: Room Local Database & KSP",
                        "• Version: $displayVersion\n" +
                        "• Language: System Default (English · en-US)\n" +
                        "• Design System: Material Design 3 Expressive System\n" +
                        "• Audio Engine: Android AudioAttributes USAGE_MEDIA Stream\n" +
                        "• Database: Room Local Database & KSP"
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                val availableVerSuffixKo = playUpdateUiState.availableVersionCode?.let { " (빌드 $it)" }.orEmpty()
                val availableVerSuffixEn = playUpdateUiState.availableVersionCode?.let { " (build $it)" }.orEmpty()
                val progressPct = playUpdateUiState.downloadProgress?.let { (it * 100f).roundToInt() }

                val updateStatusText = when (playUpdateUiState.status) {
                    PlayUpdateStatus.IDLE -> tr(
                        "Google Play 스토어에서 최신 업데이트 여부를 확인할 수 있습니다.",
                        "Check Google Play Store for the latest update."
                    )
                    PlayUpdateStatus.CHECKING -> tr(
                        "Google Play 스토어에서 업데이트를 확인하는 중입니다…",
                        "Checking Google Play Store for updates…"
                    )
                    PlayUpdateStatus.UP_TO_DATE -> tr(
                        "현재 최신 버전($displayVersion)을 사용 중입니다.",
                        "You are using the latest version ($displayVersion)."
                    )
                    PlayUpdateStatus.UPDATE_AVAILABLE -> tr(
                        "새 업데이트가 있습니다$availableVerSuffixKo. 지금 설치할 수 있습니다.",
                        "A new update is available$availableVerSuffixEn."
                    )
                    PlayUpdateStatus.DOWNLOADING -> if (progressPct != null) {
                        tr("업데이트를 다운로드하는 중입니다… ($progressPct%)", "Downloading update… ($progressPct%)")
                    } else {
                        tr("업데이트를 다운로드하는 중입니다…", "Downloading update…")
                    }
                    PlayUpdateStatus.DOWNLOADED -> tr(
                        "업데이트 다운로드가 완료되었습니다. 앱을 재시작하여 설치하세요.",
                        "Update downloaded. Restart the app to finish installing."
                    )
                    PlayUpdateStatus.INSTALLING -> tr(
                        "업데이트를 설치하는 중입니다…",
                        "Installing update…"
                    )
                    PlayUpdateStatus.UNAVAILABLE -> tr(
                        "현재 환경에서는 인앱 업데이트 확인을 지원하지 않습니다. Play 스토어에서 직접 확인하세요.",
                        "In-app updates are unavailable in this environment. Check Google Play Store directly."
                    )
                    PlayUpdateStatus.ERROR -> tr(
                        "업데이트 확인 중 오류가 발생했습니다. 네트워크 상태를 확인한 후 다시 시도하세요.",
                        "Failed to check for updates. Check your connection and try again."
                    )
                }

                val statusTint = when (playUpdateUiState.status) {
                    PlayUpdateStatus.UPDATE_AVAILABLE,
                    PlayUpdateStatus.DOWNLOADED -> MaterialTheme.colorScheme.primary
                    PlayUpdateStatus.ERROR -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                Text(
                    text = updateStatusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = statusTint,
                    modifier = Modifier.testTag("settings_appinfo_update_status_text")
                )

                if (playUpdateUiState.status == PlayUpdateStatus.DOWNLOADING) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val progress = playUpdateUiState.downloadProgress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val isTransferringUpdate = playUpdateUiState.status == PlayUpdateStatus.DOWNLOADING ||
                    playUpdateUiState.status == PlayUpdateStatus.INSTALLING

                val actionTitle = when (playUpdateUiState.status) {
                    PlayUpdateStatus.DOWNLOADING -> tr("업데이트 다운로드 중…", "Downloading update…")
                    PlayUpdateStatus.INSTALLING -> tr("업데이트 설치 중…", "Installing update…")
                    PlayUpdateStatus.UPDATE_AVAILABLE -> tr("Play 스토어 업데이트 설치", "Install Play Store update")
                    PlayUpdateStatus.DOWNLOADED -> tr("재시작하여 업데이트 설치", "Restart to install update")
                    else -> tr("Play 스토어 업데이트 확인", "Check Play Store updates")
                }

                val actionSubtitle = when (playUpdateUiState.status) {
                    PlayUpdateStatus.UPDATE_AVAILABLE -> tr(
                        "새로운 버전이 준비되었습니다. 탭하여 업데이트를 시작하세요.",
                        "A new release is ready. Tap to begin updating."
                    )
                    PlayUpdateStatus.DOWNLOADED -> tr(
                        "다운로드가 완료되었습니다. 탭하면 앱이 재시작되며 적용됩니다.",
                        "Download complete. Tap to restart and apply."
                    )
                    else -> tr(
                        "Google Play 스토어에 배포된 최신 버전이 있는지 확인합니다.",
                        "Verify if a newer version is available on Google Play Store."
                    )
                }

                SettingsClothSubTile(
                    id = "settings_appinfo_check_update_btn",
                    onClick = if (playUpdateUiState.isBusy) null else {
                        when (playUpdateUiState.status) {
                            PlayUpdateStatus.UPDATE_AVAILABLE -> onStartPlayUpdate
                            PlayUpdateStatus.DOWNLOADED -> onCompletePlayUpdate
                            else -> onCheckForPlayUpdate
                        }
                    },
                    shape = RoundedCornerShape(22.dp),
                    clothShape = ClothLiftShape.RoundedRect(22.dp),
                    lift = 0.58f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("settings_appinfo_check_update_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = actionTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = actionSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        if (isTransferringUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            val trailingIcon = when (playUpdateUiState.status) {
                                PlayUpdateStatus.UPDATE_AVAILABLE,
                                PlayUpdateStatus.DOWNLOADED -> Icons.Default.Download
                                else -> Icons.Default.Refresh
                            }
                            Icon(
                                imageVector = trailingIcon,
                                contentDescription = actionTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (playUpdateUiState.status == PlayUpdateStatus.UNAVAILABLE ||
                    playUpdateUiState.status == PlayUpdateStatus.ERROR
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val storeTitle = tr("Google Play 스토어에서 열기", "Open in Google Play Store")
                    SettingsClothSubTile(
                        id = "settings_appinfo_open_play_store_btn",
                        onClick = onOpenPlayStoreListing,
                        shape = RoundedCornerShape(22.dp),
                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                        lift = 0.52f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("settings_appinfo_open_play_store_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = storeTitle,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tr(
                                        "Play 스토어 앱 페이지로 직접 이동하여 업데이트를 확인합니다.",
                                        "Go directly to the Play Store listing to check for updates."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = storeTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. 개발자 이메일 알약형 카드
        SettingsClothCard(
            id = "settings_appinfo_email_card",
            onClick = {
                try {
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:bgkim961@gmail.com")
                    }
                    localContext.startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(
                        localContext,
                        localContext.tr("이메일 앱을 열 수 없습니다.", "Unable to open email app."),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp),
            shape = CircleShape,
            clothShape = ClothLiftShape.Pill,
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = tr("이메일", "Email"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("개발자 이메일", "Developer Email"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "bgkim961@gmail.com",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = tr("이동", "Open"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // 3. Instagram 알약형 카드
        SettingsClothCard(
            id = "settings_appinfo_insta_card",
            onClick = {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/mins.822"))
                    localContext.startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(
                        localContext,
                        localContext.tr("인스타그램 앱 또는 브라우저를 열 수 없습니다.", "Unable to open Instagram or browser."),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp),
            shape = CircleShape,
            clothShape = ClothLiftShape.Pill,
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = "Instagram",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Instagram",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "mins.822",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = tr("이동", "Open"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun resolveDroppedFileName(localContext: Context, uri: Uri): String? {
    var result: String? = null
    if (uri.scheme == "content") {
        localContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1) {
                    result = cursor.getString(nameIndex)
                }
            }
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun DragAndDropUploadZone(
    onFileSelected: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val localContext = LocalContext.current
    var isDraggingOver by remember { mutableStateOf(false) }

    val dndTarget = remember {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {}
            override fun onEntered(event: DragAndDropEvent) {
                isDraggingOver = true
            }
            override fun onMoved(event: DragAndDropEvent) {}
            override fun onExited(event: DragAndDropEvent) {
                isDraggingOver = false
            }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDraggingOver = false
                try {
                    val androidEvent = event.toAndroidDragEvent()
                    val clipData = androidEvent.clipData
                    if (clipData != null && clipData.itemCount > 0) {
                        val uri = clipData.getItemAt(0).uri
                        if (uri != null) {
                            if (uri.scheme == "content") {
                                try {
                                    val activity = localContext.findActivity() as? ComponentActivity
                                    val dragPermissions = activity?.requestDragAndDropPermissions(androidEvent)
                                    val inputStream = localContext.contentResolver.openInputStream(uri)
                                    if (inputStream != null) {
                                        val originalName = resolveDroppedFileName(localContext, uri) ?: "backup"
                                        val extension = if (originalName.contains(".")) "." + originalName.substringAfterLast(".") else ""
                                        val tempFile = File(localContext.cacheDir, "dropped_backup_${System.currentTimeMillis()}$extension")
                                        tempFile.outputStream().use { outputStream ->
                                            inputStream.copyTo(outputStream)
                                        }
                                        inputStream.close()
                                        onFileSelected(Uri.fromFile(tempFile))
                                        dragPermissions?.release()
                                        return true
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            onFileSelected(uri)
                            return true
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return false
            }
            override fun onEnded(event: DragAndDropEvent) {
                isDraggingOver = false
            }
        }
    }

    val activeColor = MaterialTheme.colorScheme.onSurface
    val idleColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
    val borderColor = if (isDraggingOver) activeColor.copy(alpha = 0.65f) else idleColor

    val activeBgColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    val idleBgColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
    val bgColor = if (isDraggingOver) activeBgColor else idleBgColor

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .settingsClothRounded(
                id = "settings_backup_dnd_inner_zone",
                cornerRadius = 28.dp,
                lift = if (isDraggingOver) 0.72f else 0.56f
            )
            .clip(RoundedCornerShape(28.dp))
            .background(bgColor)
            .clickable { onFileSelected(Uri.EMPTY) }
            .drawBehind {
                val stroke = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                )
                drawRoundRect(
                    color = borderColor,
                    style = stroke,
                    cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx())
                )
            }
            .dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = dndTarget
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(16.dp)
        ) {
            Icon(
                imageVector = if (isDraggingOver) Icons.Default.CheckCircle else Icons.Default.Upload,
                contentDescription = tr("백업 파일 업로드", "Upload backup file"),
                tint = if (isDraggingOver) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isDraggingOver) tr("여기에 놓아서 복원하기", "Drop here to restore") else tr("이곳에 백업 파일을 끌어다 놓으세요", "Drag and drop a backup file here"),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = if (isDraggingOver) activeColor else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr("또는 클릭하여 파일 선택 (.json, .zip)", "Or tap to browse (.json, .zip)"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
