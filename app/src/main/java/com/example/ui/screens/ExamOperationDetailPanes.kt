package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.ClothLiftShape
import com.example.ui.screens.timer.CsatBookmark
import com.example.ui.screens.timer.CsatTimetableMode
import com.example.ui.screens.timer.CsatTimerUiState
import com.example.utils.tr
import kotlin.math.roundToInt

/**
 * 시험 운영 > 1. 타종 관리:
 * - 타종 구성 빌더 / JSON 가져오기·내보내기
 * - 저장된 타종 구성 (폴더·북마크 관리)
 * - 화면 켜짐 유지
 */
@Composable
internal fun ExamOperationBellManagementPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    autoExpandJson: Boolean,
    autoExpandPresets: Boolean,
    onOpenBuilder: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onSelectBookmarkFolder: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onSaveCurrentBookmark: (String, String?) -> Unit,
    onApplyBookmark: (CsatBookmark) -> Unit,
    onRenameBookmark: (String, String) -> Unit,
    onOverwriteBookmark: (String) -> Unit,
    onDuplicateBookmark: (CsatBookmark) -> Unit,
    onDeleteBookmark: (CsatBookmark) -> Unit,
    onUndoDeleteBookmark: () -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BellConfigurationDetailPane(
            cardShape = cardShape,
            csatState = csatState,
            autoExpandJson = autoExpandJson,
            onOpenBuilder = onOpenBuilder,
            onExportJson = onExportJson,
            onImportJson = onImportJson
        )
        SavedBellConfigurationsDetailPane(
            cardShape = cardShape,
            csatState = csatState,
            autoExpandPresets = autoExpandPresets,
            onSelectBookmarkFolder = onSelectBookmarkFolder,
            onCreateFolder = onCreateFolder,
            onDeleteFolder = onDeleteFolder,
            onSaveCurrentBookmark = onSaveCurrentBookmark,
            onApplyBookmark = onApplyBookmark,
            onRenameBookmark = onRenameBookmark,
            onOverwriteBookmark = onOverwriteBookmark,
            onDuplicateBookmark = onDuplicateBookmark,
            onDeleteBookmark = onDeleteBookmark,
            onUndoDeleteBookmark = onUndoDeleteBookmark
        )
        BellKeepScreenOnCard(
            keepScreenOn = csatState.keepScreenOn,
            onToggleKeepScreenOn = onToggleKeepScreenOn
        )
    }
}

/**
 * 시험 운영 > 2. 시험장 모드:
 * - 시험장 소음 연동 활성화 및 미리듣기
 * - 응시 자리 선택(4×7 좌석 배치), 음량, 응시 인원, 환기음 설정
 */
@Composable
internal fun ExamHallModeDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    onToggleExamHallEnabled: (Boolean) -> Unit,
    onToggleStandalonePreview: () -> Unit,
    onTestExamHallSound: () -> Unit,
    onReseedSchedule: () -> Unit,
    onSelectSeat: (Int, Int) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onStudentCountChange: (Int) -> Unit,
    onToggleAmbientAir: (Boolean) -> Unit
) {
    val eh = csatState.examHallSettings
    val rt = csatState.examHallRuntime
    val switchColors = SwitchDefaults.colors(
        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
        checkedThumbColor = MaterialTheme.colorScheme.primary,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        checkedBorderColor = Color.Transparent,
        uncheckedBorderColor = Color.Transparent
    )

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 시험장 모드 활성화 및 미리듣기 카드
        SettingsClothCard(
            id = "exam_hall_mode_main_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exam_hall_mode_main_card"),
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
                                    id = "exam_hall_mode_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("시험장 모드 연동", "Exam Hall Ambiance Sync"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "실제 시험장 좌석·시험지 넘김·주변 소음을 타종과 함께 재현합니다.",
                                    "Simulate realistic exam hall seating and page ambiance alongside bells."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = eh.enabled,
                        onCheckedChange = onToggleExamHallEnabled,
                        colors = switchColors,
                        modifier = Modifier.testTag("exam_hall_mode_switch")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsClothSubTile(
                        id = "exam_hall_preview_btn",
                        onClick = onToggleStandalonePreview,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.58f,
                        isSelected = rt.standaloneRunning,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("exam_hall_preview_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (rt.standaloneRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (rt.standaloneRunning) {
                                    tr("미리듣기 중지", "Stop Preview")
                                } else {
                                    tr("시험장 미리듣기", "Preview Hall")
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    SettingsClothSubTile(
                        id = "exam_hall_test_sound_btn",
                        onClick = onTestExamHallSound,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.56f,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("exam_hall_test_sound_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("효과음 테스트", "Test Sound"),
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

        // 좌석 위치 (4열 × 7행) 선택 카드
        SettingsClothCard(
            id = "exam_hall_seat_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exam_hall_seat_card"),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("내 응시 좌석 위치", "My Seat Position"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "현재 ${eh.mySeatCol + 1}분단 ${eh.mySeatRow + 1}번 자리 기준 공간감 적용",
                                "Spatial audio centered at Col ${eh.mySeatCol + 1}, Row ${eh.mySeatRow + 1}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SettingsClothSubTile(
                        id = "exam_hall_reseed_btn",
                        onClick = onReseedSchedule,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.54f,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("exam_hall_reseed_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tr("배치 새로고침", "Reseed"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in 0..6) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (col in 0..3) {
                                val isMine = (col == eh.mySeatCol && row == eh.mySeatRow)
                                SettingsClothSubTile(
                                    id = "exam_seat_${col}_${row}",
                                    onClick = { onSelectSeat(col, row) },
                                    shape = RoundedCornerShape(12.dp),
                                    clothShape = ClothLiftShape.RoundedRect(12.dp),
                                    lift = if (isMine) 0.64f else 0.48f,
                                    isSelected = isMine,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 38.dp)
                                        .testTag("exam_seat_${col}_${row}")
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${col + 1}-${row + 1}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isMine) FontWeight.ExtraBold else FontWeight.Medium
                                            ),
                                            color = if (isMine) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 음량, 응시 인원 및 공기 순환음 설정 카드
        SettingsClothCard(
            id = "exam_hall_params_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exam_hall_params_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("시험장 소음 음량", "Exam Hall Sound Volume"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${eh.volume}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsClothSlider(
                        value = eh.volume / 100f,
                        onValueChange = { onVolumeChange((it * 100f).roundToInt()) },
                        valueRange = 0f..1f,
                        showPercentageScale = true,
                        modifier = Modifier.testTag("exam_hall_volume_slider")
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("응시 인원 규모", "Simulated Examinees"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr("${eh.studentCount}명", "${eh.studentCount} students"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsClothSlider(
                        value = (eh.studentCount - 1) / 27f,
                        onValueChange = { frac ->
                            val count = (1 + (frac.coerceIn(0f, 1f) * 27f).roundToInt()).coerceIn(1, 28)
                            onStudentCountChange(count)
                        },
                        valueRange = 0f..1f,
                        showPercentageScale = false,
                        modifier = Modifier.testTag("exam_hall_student_count_slider")
                    )
                }

                SettingsClothSubTile(
                    id = "exam_hall_ambient_air_tile",
                    onClick = { onToggleAmbientAir(!eh.ambientAir) },
                    shape = RoundedCornerShape(24.dp),
                    clothShape = ClothLiftShape.RoundedRect(24.dp),
                    lift = 0.56f,
                    isSelected = eh.ambientAir,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exam_hall_ambient_air_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Air,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = tr("시험장 실내 공기음", "Hall Ambient Air"),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "은은한 고사실 배경 정숙음 유지",
                                        "Maintain subtle exam classroom background air"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = eh.ambientAir,
                            onCheckedChange = onToggleAmbientAir,
                            colors = switchColors
                        )
                    }
                }
            }
        }
    }
}

/**
 * 시험 운영 > 3. 타종 음원 관리:
 * - 타종 음량
 * - 일반 알람 오디오 (출력 스트림, 기본 음량, 미리듣기)
 * - 3교시 영어 듣기 평가 음원 선택·해제 및 음량
 * - 사운드 보관함 바로가기
 */
@Composable
internal fun BellSoundManagementDetailPane(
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
    onPickEnglishAudio: () -> Unit,
    onClearEnglishAudio: () -> Unit,
    onEnglishVolumeChange: (Float) -> Unit,
    onOpenSoundLibrary: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BellVolumeCard(
            cardShape = cardShape,
            bellVolume = csatState.bellVolume,
            onBellVolumeChange = onBellVolumeChange
        )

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

        EnglishListeningDetailPane(
            cardShape = cardShape,
            csatState = csatState,
            onPickEnglishAudio = onPickEnglishAudio,
            onClearEnglishAudio = onClearEnglishAudio,
            onEnglishVolumeChange = onEnglishVolumeChange
        )

        SettingsClothCard(
            id = "bell_sound_library_shortcut_card",
            onClick = onOpenSoundLibrary,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bell_sound_library_shortcut_card"),
            shape = RoundedCornerShape(28.dp),
            clothShape = ClothLiftShape.RoundedRect(28.dp),
            lift = 0.96f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("사운드 보관함 열기", "Open Sound Library"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "사용자 지정 타종·알람 음원 파일을 추가하거나 관리합니다.",
                            "Manage custom bell and alarm audio files."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * 시험 운영 > 4. 시험 진행 시간표:
 * - 시간표 표시 기준 (모든 시간표 vs 선택된 영역 시간표)
 * - 시작 예약 (지정 시각 자동 타종)
 * - 전체 수능 시간표 및 타종 기준 보기 / 타종 구성 빌더 연결
 */
@Composable
internal fun ExamTimetableDetailPane(
    cardShape: Shape,
    csatState: CsatTimerUiState,
    onSelectTimetableMode: (CsatTimetableMode) -> Unit,
    onScheduleTimeChange: (String) -> Unit,
    onToggleScheduleActive: (Boolean) -> Unit,
    onOpenTimetableInfo: () -> Unit,
    onOpenBuilder: () -> Unit
) {
    val activeStepCount = csatState.activePreset.steps.size
    val selectedAreaCount = csatState.customConfig.selectedIds.size

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 시간표 표시 기준 카드
        SettingsClothCard(
            id = "exam_timetable_mode_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exam_timetable_mode_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = tr("시간표 타종 기준", "Timetable Display & Scope"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "현재 선택된 영역 ${selectedAreaCount}개 · 총 ${activeStepCount}개 타종 단계로 구성되어 있습니다.",
                        "$selectedAreaCount selected cues · $activeStepCount active bell steps configured."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CsatTimetableMode.entries.forEach { mode ->
                        val isSelected = csatState.timetableMode == mode
                        val label = when (mode) {
                            CsatTimetableMode.ALL -> tr("전체 시간표", "All Slots")
                            CsatTimetableMode.SELECTED -> tr("선택 영역 시간표", "Selected Only")
                        }
                        SettingsClothSubTile(
                            id = "exam_timetable_mode_${mode.name}",
                            onClick = { onSelectTimetableMode(mode) },
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = if (isSelected) 0.64f else 0.52f,
                            isSelected = isSelected,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("exam_timetable_mode_${mode.name}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsClothSubTile(
                        id = "exam_timetable_open_info_btn",
                        onClick = onOpenTimetableInfo,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.58f,
                        isSelected = true,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("exam_timetable_open_info_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("전체 시간표 보기", "View Timetable"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    SettingsClothSubTile(
                        id = "exam_timetable_open_builder_btn",
                        onClick = onOpenBuilder,
                        shape = CircleShape,
                        clothShape = ClothLiftShape.Pill,
                        lift = 0.56f,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("exam_timetable_open_builder_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("시간표·구성 편집", "Edit Sequence"),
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

        // 시작 예약 카드
        BellScheduleStartCard(
            cardShape = cardShape,
            scheduledStartHm = csatState.scheduledStartHm,
            scheduledStartActive = csatState.scheduledStartActive,
            onScheduleTimeChange = onScheduleTimeChange,
            onToggleScheduleActive = onToggleScheduleActive
        )
    }
}
