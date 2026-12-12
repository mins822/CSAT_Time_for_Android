package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClothLiftShape
import com.example.ui.screens.timer.CsatBookmark
import com.example.ui.screens.timer.CsatTimerUiState
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlin.math.roundToInt

/**
 * 타종 관리 > 1. 타종 설정 세부 패널:
 * - 타종 음량
 * - 일반 알람 오디오 (출력 스트림, 기본 음량, 미리듣기)
 * - 시작 예약
 * - 실행 중 동작 (화면 켜짐 유지)
 */
@Composable
internal fun BellSettingsDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    onBellVolumeChange: (Float) -> Unit,
    audioStreamUsageMode: String,
    onAudioStreamUsageModeChange: (String) -> Unit,
    defaultVolume: Float,
    onDefaultVolumeChange: (Float) -> Unit,
    isTestingSound: Boolean,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit,
    onScheduleTimeChange: (String) -> Unit,
    onToggleScheduleActive: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BellVolumeCard(
            cardShape = cardShape,
            bellVolume = csatState.bellVolume,
            onBellVolumeChange = onBellVolumeChange
        )

        // 일반 알람 오디오 (출력 스트림 + 기본 음량 + 미리듣기)
        AudioSettingsDetailPane(
            cardShape = cardShape,
            audioStreamUsageMode = audioStreamUsageMode,
            onAudioStreamUsageModeChange = onAudioStreamUsageModeChange,
            defaultVolume = defaultVolume,
            onDefaultVolumeChange = onDefaultVolumeChange,
            isTestingSound = isTestingSound,
            onTestPlaySound = onTestPlaySound,
            onStopTestSound = onStopTestSound
        )

        BellScheduleStartCard(
            cardShape = cardShape,
            scheduledStartHm = csatState.scheduledStartHm,
            scheduledStartActive = csatState.scheduledStartActive,
            onScheduleTimeChange = onScheduleTimeChange,
            onToggleScheduleActive = onToggleScheduleActive
        )

        BellKeepScreenOnCard(
            keepScreenOn = csatState.keepScreenOn,
            onToggleKeepScreenOn = onToggleKeepScreenOn
        )
    }
}

@Composable
internal fun BellVolumeCard(
    cardShape: Shape,
    bellVolume: Float,
    onBellVolumeChange: (Float) -> Unit
) {
    SettingsClothCard(
        id = "settings_bell_volume_card",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_bell_volume_card"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f,
        verticalArrangement = Arrangement.Top
    ) {
        val bellPct = (bellVolume * 100f).roundToInt()
        Column(modifier = Modifier.padding(22.dp)) {
            BellSectionHeader(
                icon = Icons.Default.GraphicEq,
                iconId = "settings_bell_volume_icon",
                title = tr("타종 음량", "Bell Volume"),
                subtitle = tr(
                    "수능 타종 소리의 출력 음량을 조절합니다.",
                    "Adjust the playback volume level for CSAT bells."
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            VolumeSliderLabelRow(
                title = tr("타종 음량", "Bell Volume"),
                percent = bellPct,
                badgeId = "settings_bell_vol_badge"
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingsClothSlider(
                value = bellVolume,
                onValueChange = onBellVolumeChange,
                valueRange = 0f..1f,
                showPercentageScale = true,
                modifier = Modifier.testTag("settings_bell_vol_slider")
            )
        }
    }
}

@Composable
internal fun BellScheduleStartCard(
    cardShape: Shape,
    scheduledStartHm: String,
    scheduledStartActive: Boolean,
    onScheduleTimeChange: (String) -> Unit,
    onToggleScheduleActive: (Boolean) -> Unit
) {
    val isKo = isKoreanLocale()
    var showScheduleTimeDialog by remember { mutableStateOf(false) }

    val switchColors = SwitchDefaults.colors(
        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
        checkedThumbColor = MaterialTheme.colorScheme.primary,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        checkedBorderColor = Color.Transparent,
        uncheckedBorderColor = Color.Transparent
    )

    SettingsClothCard(
        id = "settings_bell_schedule_card",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_bell_schedule_card"),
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
                BellSectionHeader(
                    icon = Icons.Default.Schedule,
                    iconId = "settings_bell_schedule_icon",
                    title = tr("시작 예약", "Scheduled Start"),
                    subtitle = tr(
                        "지정한 실제 시각이 되면 타종을 자동으로 시작합니다.",
                        "Automatically starts the bell sequence at the chosen real-clock time."
                    ),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Switch(
                    checked = scheduledStartActive,
                    onCheckedChange = onToggleScheduleActive,
                    colors = switchColors,
                    modifier = Modifier.testTag("settings_bell_schedule_switch")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsClothSubTile(
                id = "settings_bell_schedule_time_tile",
                onClick = { showScheduleTimeDialog = true },
                shape = CircleShape,
                clothShape = ClothLiftShape.Pill,
                lift = 0.58f,
                isSelected = scheduledStartActive,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("settings_bell_schedule_time_tile")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = tr("예약 시작 시각", "Scheduled Time"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = formatClockTimeForSettings(scheduledStartHm, isKo),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }

    if (showScheduleTimeDialog) {
        SettingsScheduleTimePickerDialog(
            initialTimeStr = scheduledStartHm,
            onDismiss = { showScheduleTimeDialog = false },
            onConfirm = { formatted ->
                onScheduleTimeChange(formatted)
                showScheduleTimeDialog = false
            }
        )
    }
}

@Composable
internal fun BellKeepScreenOnCard(
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: (Boolean) -> Unit
) {
    val switchColors = SwitchDefaults.colors(
        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
        checkedThumbColor = MaterialTheme.colorScheme.primary,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        checkedBorderColor = Color.Transparent,
        uncheckedBorderColor = Color.Transparent
    )

    SettingsClothCard(
        id = "settings_bell_keep_screen_on_card",
        onClick = { onToggleKeepScreenOn(!keepScreenOn) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_bell_keep_screen_on_card"),
        shape = RoundedCornerShape(30.dp),
        clothShape = ClothLiftShape.RoundedRect(30.dp),
        lift = 0.98f,
        isSelected = keepScreenOn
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
                            id = "settings_keep_screen_icon",
                            lift = 0.50f,
                            shape = ClothLiftShape.Circle
                        )
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = tr("화면 켜짐 유지", "Keep Screen On"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tr(
                            "타종 및 대기 중 기기 화면 자동 꺼짐을 방지합니다.",
                            "Prevent screen sleep while bell timer is active or waiting."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = keepScreenOn,
                onCheckedChange = onToggleKeepScreenOn,
                colors = switchColors,
                modifier = Modifier.testTag("settings_bell_keep_screen_on_switch")
            )
        }
    }
}

/**
 * 타종 관리 > 2. 타종 구성 세부 패널:
 * - 타종 구성 빌더 / 편집
 * - 타종 설정 파일 (JSON 가져오기·내보내기)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BellConfigurationDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    autoExpandJson: Boolean = false,
    onOpenBuilder: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit
) {
    var jsonSectionExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(autoExpandJson) {
        if (autoExpandJson) jsonSectionExpanded = true
    }

    val selectedBellCount = csatState.customConfig.selectedIds.size
    val mutedBellCount = csatState.customConfig.mutedIds.size
    val allBellsActive = mutedBellCount == 0

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsClothCard(
            id = "settings_bell_config_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_bell_config_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                BellSectionHeader(
                    icon = Icons.Default.Alarm,
                    iconId = "settings_bell_config_icon",
                    title = tr("타종 구성", "Bell Sequence"),
                    subtitle = tr(
                        "시험 영역과 개별 타종 및 음소거 구성을 관리합니다.",
                        "Configure exam subjects, individual bells, and muted cues."
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricChip(
                        id = "settings_bell_count_chip",
                        label = tr("선택 타종 ${selectedBellCount}개", "$selectedBellCount bells selected"),
                        emphasized = true
                    )
                    SummaryMetricChip(
                        id = "settings_bell_mute_chip",
                        label = if (allBellsActive) {
                            tr("전체 활성", "All Active")
                        } else {
                            tr("${mutedBellCount}개 음소거", "$mutedBellCount muted")
                        },
                        emphasized = !allBellsActive
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                SettingsClothSubTile(
                    id = "settings_open_bell_builder_btn",
                    onClick = onOpenBuilder,
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.64f,
                    isSelected = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_open_bell_builder_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = tr("타종 선택", "Bell Selection"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // 타종 설정 파일 (JSON 가져오기·내보내기)
        SettingsClothCard(
            id = "settings_bell_json_card",
            onClick = { jsonSectionExpanded = !jsonSectionExpanded },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .testTag("settings_bell_json_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalSplitStretch = true,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BellSectionHeader(
                        icon = Icons.Default.Description,
                        iconId = "settings_bell_json_icon",
                        title = tr("타종 설정 파일", "Bell Settings File"),
                        subtitle = tr(
                            "타종 구성, 프리셋, 음량, 시험장 설정을 JSON으로 저장·복원합니다.",
                            "Export or import bell sequences, presets, and audio settings as JSON."
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = if (jsonSectionExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (jsonSectionExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                ViscoelasticAnimatedVisibility(
                    visible = jsonSectionExpanded,
                    expandHeight = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsClothSubTile(
                            id = "settings_export_bell_json_btn",
                            onClick = onExportJson,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_export_bell_json_btn")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("설정 JSON 저장", "Export JSON"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        SettingsClothSubTile(
                            id = "settings_import_bell_json_btn",
                            onClick = onImportJson,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_import_bell_json_btn")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Upload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("설정 JSON 불러오기", "Import JSON"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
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

/**
 * 타종 관리 > 4. 영어 듣기 평가 관리 세부 패널:
 * - 영어 듣기 음원 선택·해제
 * - 듣기 음량 설정
 */
@Composable
internal fun EnglishListeningDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    onPickEnglishAudio: () -> Unit,
    onClearEnglishAudio: () -> Unit,
    onEnglishVolumeChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsClothCard(
            id = "settings_english_audio_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_english_audio_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                BellSectionHeader(
                    icon = Icons.Default.Headphones,
                    iconId = "settings_english_audio_icon",
                    title = tr("영어 듣기 음원", "English Listening Audio"),
                    subtitle = tr(
                        "3교시 13:07 듣기 시점에 자동 재생할 음원을 지정합니다.",
                        "Select the audio track played automatically at 13:07 in Period 3."
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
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
                                text = tr("현재 등록된 음원", "Current Audio File"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = csatState.englishAudioName ?: tr("등록된 음원 없음", "No audio selected"),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (csatState.englishAudioName != null) {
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

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsClothSubTile(
                        id = "settings_pick_english_audio_btn",
                        onClick = onPickEnglishAudio,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.60f,
                        isSelected = true,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_pick_english_audio_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("듣기 음원 선택", "Select Audio"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (csatState.englishAudioName != null) {
                        SettingsClothSubTile(
                            id = "settings_clear_english_audio_btn",
                            onClick = onClearEnglishAudio,
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.54f,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_clear_english_audio_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("선택한 음원 해제", "Clear"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsClothCard(
            id = "settings_eng_volume_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_eng_volume_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            val engPct = (csatState.englishVolume * 100f).roundToInt()
            Column(modifier = Modifier.padding(22.dp)) {
                BellSectionHeader(
                    icon = Icons.Default.GraphicEq,
                    iconId = "settings_eng_volume_icon",
                    title = tr("영어 듣기 음량", "Listening Volume"),
                    subtitle = tr(
                        "3교시 영어 듣기 평가 음원의 출력 음량을 조절합니다.",
                        "Adjust playback volume for the Period 3 listening audio track."
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                VolumeSliderLabelRow(
                    title = tr("듣기 음량", "Listening Volume"),
                    percent = engPct,
                    badgeId = "settings_eng_vol_badge"
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsClothSlider(
                    value = csatState.englishVolume,
                    onValueChange = onEnglishVolumeChange,
                    valueRange = 0f..1f,
                    showPercentageScale = true,
                    modifier = Modifier.testTag("settings_eng_vol_slider")
                )
            }
        }
    }
}

/**
 * 타종 관리 > 5. 저장된 타종 구성 세부 패널:
 * - 저장된 구성 목록, 빠른 적용, 현재 구성 저장
 * - 이름 변경, 덮어쓰기, 복제, 삭제, 폴더 관리
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedBellConfigurationsDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    autoExpandPresets: Boolean = false,
    onSelectBookmarkFolder: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onSaveCurrentBookmark: (String, String?) -> Unit,
    onApplyBookmark: (CsatBookmark) -> Unit,
    onRenameBookmark: (String, String) -> Unit,
    onOverwriteBookmark: (String) -> Unit,
    onDuplicateBookmark: (CsatBookmark) -> Unit,
    onDeleteBookmark: (CsatBookmark) -> Unit,
    onUndoDeleteBookmark: () -> Unit
) {
    var presetManageExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(autoExpandPresets) {
        if (autoExpandPresets) presetManageExpanded = true
    }

    var showSaveBookmarkDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTargetBookmark by remember { mutableStateOf<CsatBookmark?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsClothCard(
            id = "settings_bell_presets_card",
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .testTag("settings_bell_presets_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalSplitStretch = true,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BellSectionHeader(
                        icon = Icons.Default.Bookmarks,
                        iconId = "settings_bell_presets_icon",
                        title = tr("저장된 타종 구성", "Saved Bell Presets"),
                        subtitle = tr(
                            "자주 쓰는 타종 구성을 빠르게 적용하고 저장합니다.",
                            "Quickly apply or save your favorite bell configurations."
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_bell_presets_count_badge",
                            lift = 0.50f
                        )
                    ) {
                        Text(
                            text = "${csatState.bookmarks.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 빠른 적용 목록
                if (csatState.bookmarks.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        csatState.bookmarks.forEach { bm ->
                            SettingsClothSubTile(
                                id = "settings_quick_bm_${bm.id}",
                                onClick = { onApplyBookmark(bm) },
                                shape = CircleShape,
                                clothShape = ClothLiftShape.Pill,
                                lift = 0.54f,
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("settings_quick_bm_${bm.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = bm.name,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bm.config.selectedIds.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                } else {
                    Text(
                        text = tr("아직 저장된 구성이 없습니다.", "No saved configurations yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                // 삭제 직후 실행 취소 배너
                csatState.deletedBookmarkUndo?.let { undo ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("'${undo.bookmark.name}' 삭제됨", "'${undo.bookmark.name}' deleted"),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onUndoDeleteBookmark,
                                modifier = Modifier.testTag("settings_bm_undo_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("실행 취소", "Undo"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 현재 구성 저장 + 관리 펼침 버튼 행
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsClothSubTile(
                        id = "settings_save_current_preset_btn",
                        onClick = { showSaveBookmarkDialog = true },
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.60f,
                        isSelected = true,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_save_current_preset_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("현재 구성 저장", "Save Current"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    SettingsClothSubTile(
                        id = "settings_toggle_preset_manage_btn",
                        onClick = { presetManageExpanded = !presetManageExpanded },
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.56f,
                        isSelected = presetManageExpanded,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_toggle_preset_manage_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("폴더 · 구성 관리", "Manage Presets"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (presetManageExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (presetManageExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 접힘 영역: 폴더 관리 + 저장된 구성 관리
                ViscoelasticAnimatedVisibility(
                    visible = presetManageExpanded,
                    expandHeight = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // 폴더 관리 헤더
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("폴더 관리", "Folder Management"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { showCreateFolderDialog = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("settings_create_folder_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CreateNewFolder,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tr("새 폴더", "New Folder"), style = MaterialTheme.typography.labelSmall)
                                }
                                val activeFolderId = csatState.activeBookmarkFolderId
                                if (activeFolderId != "ALL" && activeFolderId != "UNFILED") {
                                    OutlinedButton(
                                        onClick = { onDeleteFolder(activeFolderId) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .testTag("settings_delete_folder_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(tr("폴더 삭제", "Delete"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        // 폴더 필터 칩
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val folderChoices = listOf(
                                "ALL" to tr("전체", "All"),
                                "UNFILED" to tr("미분류", "Unfiled")
                            ) + csatState.bookmarkFolders.map { it.id to it.name }

                            folderChoices.forEach { (fid, fname) ->
                                val isSel = csatState.activeBookmarkFolderId == fid
                                FilterChip(
                                    selected = isSel,
                                    onClick = { onSelectBookmarkFolder(fid) },
                                    label = {
                                        Text(
                                            text = fname,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    shape = CircleShape
                                )
                            }
                        }

                        // 필터링된 저장된 구성 관리 목록
                        Text(
                            text = tr("저장된 구성 관리", "Saved Preset Items"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        val filteredBookmarks = remember(csatState.bookmarks, csatState.activeBookmarkFolderId) {
                            csatState.bookmarks.filter { bm ->
                                when (csatState.activeBookmarkFolderId) {
                                    "ALL" -> true
                                    "UNFILED" -> bm.folderId == null
                                    else -> bm.folderId == csatState.activeBookmarkFolderId
                                }
                            }
                        }

                        if (filteredBookmarks.isEmpty()) {
                            Text(
                                text = tr("이 폴더에 저장된 타종 구성이 없습니다.", "No saved bell presets in this folder."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                filteredBookmarks.forEach { bm ->
                                    SettingsClothSubTile(
                                        id = "settings_manage_bm_${bm.id}",
                                        shape = RoundedCornerShape(22.dp),
                                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                                        lift = 0.56f,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = bm.name,
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val bmMuted = bm.config.mutedIds.size
                                                    Text(
                                                        text = if (bmMuted > 0) {
                                                            tr("${bm.config.selectedIds.size}단계 · ${bmMuted}개 음소거", "${bm.config.selectedIds.size} steps · $bmMuted muted")
                                                        } else {
                                                            tr("${bm.config.selectedIds.size}단계 · 전체 활성", "${bm.config.selectedIds.size} steps · All active")
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                FilledTonalButton(
                                                    onClick = { onApplyBookmark(bm) },
                                                    shape = CircleShape,
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                    modifier = Modifier.heightIn(min = 38.dp)
                                                ) {
                                                    Text(tr("적용", "Apply"), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                                                }
                                            }

                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                PresetActionChip(
                                                    icon = Icons.Default.Edit,
                                                    label = tr("이름 변경", "Rename"),
                                                    onClick = { renameTargetBookmark = bm }
                                                )
                                                PresetActionChip(
                                                    icon = Icons.Default.Save,
                                                    label = tr("덮어쓰기", "Overwrite"),
                                                    onClick = { onOverwriteBookmark(bm.id) }
                                                )
                                                PresetActionChip(
                                                    icon = Icons.Default.ContentCopy,
                                                    label = tr("복제", "Duplicate"),
                                                    onClick = { onDuplicateBookmark(bm) }
                                                )
                                                PresetActionChip(
                                                    icon = Icons.Default.Delete,
                                                    label = tr("삭제", "Delete"),
                                                    isDanger = true,
                                                    onClick = { onDeleteBookmark(bm) }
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
        }
    }

    // Dialog 1: 현재 구성 저장
    if (showSaveBookmarkDialog) {
        var nameInput by remember { mutableStateOf("") }
        var selectedFolderId by remember {
            mutableStateOf(
                csatState.activeBookmarkFolderId.takeIf { it != "ALL" && it != "UNFILED" }
            )
        }
        AlertDialog(
            onDismissRequest = { showSaveBookmarkDialog = false },
            title = { Text(tr("현재 타종 구성 저장", "Save Current Bell Preset"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text(tr("구성 이름", "Preset Name")) },
                        placeholder = { Text(tr("예: 국어+수학 실전", "e.g. Korean + Math")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (csatState.bookmarkFolders.isNotEmpty()) {
                        Text(
                            text = tr("저장 폴더", "Folder"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedFolderId == null,
                                onClick = { selectedFolderId = null },
                                label = { Text(tr("미분류", "Unfiled")) }
                            )
                            csatState.bookmarkFolders.forEach { fld ->
                                FilterChip(
                                    selected = selectedFolderId == fld.id,
                                    onClick = { selectedFolderId = fld.id },
                                    label = { Text(fld.name) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCurrentBookmark(nameInput, selectedFolderId)
                        showSaveBookmarkDialog = false
                    }
                ) {
                    Text(tr("저장", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveBookmarkDialog = false }) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    // Dialog 2: 새 폴더 생성
    if (showCreateFolderDialog) {
        var folderInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text(tr("새 폴더 만들기", "Create New Folder"), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    singleLine = true,
                    label = { Text(tr("폴더 이름", "Folder Name")) },
                    placeholder = { Text(tr("예: 실전 모의고사", "e.g. Mock Exams")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = folderInput.isNotBlank(),
                    onClick = {
                        onCreateFolder(folderInput)
                        showCreateFolderDialog = false
                    }
                ) {
                    Text(tr("생성", "Create"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    // Dialog 3: 프리셋 이름 변경
    renameTargetBookmark?.let { target ->
        var renameInput by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTargetBookmark = null },
            title = { Text(tr("저장된 구성 이름 변경", "Rename Preset"), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text(tr("새 이름", "New Name")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameInput.isNotBlank(),
                    onClick = {
                        onRenameBookmark(target.id, renameInput)
                        renameTargetBookmark = null
                    }
                ) {
                    Text(tr("변경", "Rename"))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetBookmark = null }) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun BellSectionHeader(
    icon: ImageVector,
    iconId: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .settingsClothPill(
                    id = iconId,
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
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryMetricChip(
    id: String,
    label: String,
    emphasized: Boolean
) {
    Surface(
        shape = CircleShape,
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier.settingsClothPill(id = id, lift = 0.48f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun VolumeSliderLabelRow(
    title: String,
    percent: Int,
    badgeId: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.settingsClothPill(id = badgeId, lift = 0.50f)
        ) {
            Text(
                text = "${percent}%",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun PresetActionChip(
    icon: ImageVector,
    label: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val contentTint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isDanger) MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentTint
            )
        }
    }
}

@Composable
private fun SettingsScheduleTimePickerDialog(
    initialTimeStr: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val parts = remember(initialTimeStr) { initialTimeStr.split(":") }
    var hour by remember { mutableIntStateOf((parts.getOrNull(0)?.toIntOrNull() ?: 8).coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf((parts.getOrNull(1)?.toIntOrNull() ?: 35).coerceIn(0, 59)) }
    var second by remember { mutableIntStateOf((parts.getOrNull(2)?.toIntOrNull() ?: 0).coerceIn(0, 59)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("예약 시작 시각 설정", "Set Scheduled Start Time"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = String.format("%02d:%02d:%02d", hour, minute, second),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TimeStepperColumn(
                        label = tr("시", "Hr"),
                        value = hour,
                        onDecrement = { hour = (hour + 23) % 24 },
                        onIncrement = { hour = (hour + 1) % 24 },
                        modifier = Modifier.weight(1f)
                    )
                    TimeStepperColumn(
                        label = tr("분", "Min"),
                        value = minute,
                        onDecrement = { minute = (minute + 59) % 60 },
                        onIncrement = { minute = (minute + 1) % 60 },
                        modifier = Modifier.weight(1f)
                    )
                    TimeStepperColumn(
                        label = tr("초", "Sec"),
                        value = second,
                        onDecrement = { second = (second + 59) % 60 },
                        onIncrement = { second = (second + 1) % 60 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(String.format("%02d:%02d:%02d", hour, minute, second))
                }
            ) {
                Text(tr("적용", "Apply"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}

@Composable
private fun TimeStepperColumn(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(
            onClick = onIncrement,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(40.dp)
        ) {
            Text("+", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Text(
            text = String.format("%02d", value),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FilledTonalButton(
            onClick = onDecrement,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(40.dp)
        ) {
            Text("−", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

private fun formatClockTimeForSettings(hm: String, isKo: Boolean): String {
    val parts = hm.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return hm
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
    val amPm = if (h < 12) {
        if (isKo) "오전" else "AM"
    } else {
        if (isKo) "오후" else "PM"
    }
    val h12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return if (isKo) {
        String.format("%s %d:%02d:%02d", amPm, h12, m, s)
    } else {
        String.format("%d:%02d:%02d %s", h12, m, s, amPm)
    }
}
