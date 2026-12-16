package com.example.ui.components

import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

import androidx.compose.ui.platform.testTag

@Composable
fun ExportDataDialog(
    allSchedules: List<SoundSchedule>,
    allGroups: List<SoundGroup>,
    allCustomSounds: List<CustomSound>,
    developerModeEnabled: Boolean = false,
    onConfirm: (
        selectedAlarms: List<SoundSchedule>,
        selectedGroups: List<SoundGroup>,
        selectedSounds: List<CustomSound>,
        exportSettings: Boolean,
        includeDeveloperSettings: Boolean,
        includeLearningData: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val isKorean = isKoreanLocale()
    val selectedAlarms = remember(allSchedules) {
        mutableStateMapOf<Long, Boolean>().apply {
            allSchedules.forEach { this[it.id] = true }
        }
    }
    val selectedGroups = remember(allGroups) {
        mutableStateMapOf<Long, Boolean>().apply {
            allGroups.forEach { this[it.id] = true }
        }
    }
    val selectedSounds = remember(allCustomSounds) {
        mutableStateMapOf<Long, Boolean>().apply {
            allCustomSounds.forEach { this[it.id] = true }
        }
    }
    var settingsChecked by remember { mutableStateOf(true) }
    var includeDevChecked by remember { mutableStateOf(false) }
    var learningChecked by remember { mutableStateOf(true) }

    // Accordion expanded states
    var alarmsExpanded by remember { mutableStateOf(false) }
    var groupsExpanded by remember { mutableStateOf(false) }
    var soundsExpanded by remember { mutableStateOf(false) }
    var settingsExpanded by remember { mutableStateOf(false) }
    var learningExpanded by remember { mutableStateOf(false) }

    // Check states for categories
    val isAlarmsAllChecked = allSchedules.isNotEmpty() && allSchedules.all { selectedAlarms[it.id] == true }
    val isGroupsAllChecked = allGroups.isNotEmpty() && allGroups.all { selectedGroups[it.id] == true }
    val isSoundsAllChecked = allCustomSounds.isNotEmpty() && allCustomSounds.all { selectedSounds[it.id] == true }

    val isMasterChecked = (allSchedules.isEmpty() || isAlarmsAllChecked) &&
            (allGroups.isEmpty() || isGroupsAllChecked) &&
            (allCustomSounds.isEmpty() || isSoundsAllChecked) &&
            settingsChecked &&
            learningChecked

    fun toggleMaster(checked: Boolean) {
        allSchedules.forEach { selectedAlarms[it.id] = checked }
        allGroups.forEach { selectedGroups[it.id] = checked }
        allCustomSounds.forEach { selectedSounds[it.id] = checked }
        settingsChecked = checked
        learningChecked = checked
        if (!checked) {
            includeDevChecked = false
        }
    }

    val selectedAlarmsCount = allSchedules.count { selectedAlarms[it.id] == true }
    val selectedGroupsCount = allGroups.count { selectedGroups[it.id] == true }
    val selectedSoundsCount = allCustomSounds.count { selectedSounds[it.id] == true }

    val hasAnySelection = selectedAlarmsCount > 0 || selectedGroupsCount > 0 || selectedSoundsCount > 0 || settingsChecked || learningChecked

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Upload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = tr("백업 데이터 선택 내보내기", "Export Selected Backup Data"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Box(modifier = Modifier.heightIn(max = 480.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = tr(
                            "내보낼 데이터를 선택하세요. 알람 데이터와 앱 설정을 독립적으로 선택 및 내보낼 수 있습니다.",
                            "Select data to export. You can choose schedules and app settings independently."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )

                    // Quick Filter Chips Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = isMasterChecked,
                            onClick = { toggleMaster(!isMasterChecked) },
                            label = { Text(tr("전체 선택", "Select All"), style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        FilterChip(
                            selected = (selectedAlarmsCount > 0 || selectedGroupsCount > 0 || selectedSoundsCount > 0) && !settingsChecked,
                            onClick = {
                                allSchedules.forEach { selectedAlarms[it.id] = true }
                                allGroups.forEach { selectedGroups[it.id] = true }
                                allCustomSounds.forEach { selectedSounds[it.id] = true }
                                settingsChecked = false
                                learningChecked = false
                                includeDevChecked = false
                            },
                            label = { Text(tr("예약 데이터만", "Schedules Only"), style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        FilterChip(
                            selected = settingsChecked && selectedAlarmsCount == 0 && selectedGroupsCount == 0 && selectedSoundsCount == 0 && !learningChecked,
                            onClick = {
                                allSchedules.forEach { selectedAlarms[it.id] = false }
                                allGroups.forEach { selectedGroups[it.id] = false }
                                allCustomSounds.forEach { selectedSounds[it.id] = false }
                                settingsChecked = true
                                learningChecked = false
                            },
                            label = { Text(tr("설정만", "Settings Only"), style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }

                    // Section Header 1: 알람 데이터
                    Text(
                        text = tr("예약 및 오디오 데이터", "Schedule & Audio Data"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )

                    // 2. Unified Container Card containing Alarm, Group, Sounds with horizontal dividers
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp)),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Row 1: 일정(알람)
                            DialogCategoryHeaderRow(
                                title = tr("일정(예약)", "Schedules"),
                                icon = Icons.Default.Alarm,
                                selectedCount = selectedAlarmsCount,
                                totalCount = allSchedules.size,
                                isExpanded = alarmsExpanded,
                                onExpandToggle = { alarmsExpanded = !alarmsExpanded },
                                onClickRow = {
                                    val checked = !isAlarmsAllChecked
                                    allSchedules.forEach { selectedAlarms[it.id] = checked }
                                }
                            )

                            ViscoelasticAnimatedVisibility(visible = alarmsExpanded, expandHeight = true) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (allSchedules.isEmpty()) {
                                        Text(
                                            text = tr("등록된 일정이 없습니다.", "No schedules available."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        allSchedules.forEach { schedule ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        selectedAlarms[schedule.id] = !(selectedAlarms[schedule.id] ?: false)
                                                    }
                                                    .padding(vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = selectedAlarms[schedule.id] ?: false,
                                                    onCheckedChange = { selectedAlarms[schedule.id] = it }
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = schedule.title.ifEmpty { tr("제목 없음", "Untitled") }.let { localizeCsat(it) },
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            text = formatTime(schedule.hour, schedule.minute, isKorean),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "• ${formatActiveDays(schedule.activeDays, isKorean)}",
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

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            // Row 2: 그룹
                            DialogCategoryHeaderRow(
                                title = tr("그룹", "Groups"),
                                icon = Icons.Default.Folder,
                                selectedCount = selectedGroupsCount,
                                totalCount = allGroups.size,
                                isExpanded = groupsExpanded,
                                onExpandToggle = { groupsExpanded = !groupsExpanded },
                                onClickRow = {
                                    val checked = !isGroupsAllChecked
                                    allGroups.forEach { selectedGroups[it.id] = checked }
                                }
                            )

                            ViscoelasticAnimatedVisibility(visible = groupsExpanded, expandHeight = true) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (allGroups.isEmpty()) {
                                        Text(
                                            text = tr("등록된 그룹이 없습니다.", "No groups available."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        allGroups.forEach { group ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        selectedGroups[group.id] = !(selectedGroups[group.id] ?: false)
                                                    }
                                                    .padding(vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = selectedGroups[group.id] ?: false,
                                                    onCheckedChange = { selectedGroups[group.id] = it }
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                val isDarkExport = MaterialTheme.colorScheme.background.red < 0.5f
                                                val defaultPrimary = MaterialTheme.colorScheme.primary
                                                val color = remember(group.colorHex, isDarkExport, defaultPrimary) {
                                                    com.example.ui.theme.resolveAchromaticGroupColor(
                                                        colorHex = group.colorHex,
                                                        isDark = isDarkExport,
                                                        defaultColor = defaultPrimary
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .clip(CircleShape)
                                                        .background(color)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = localizeCsat(group.name),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                            // Row 3: 음원 목록
                            DialogCategoryHeaderRow(
                                title = tr("음원 목록", "Sound Library"),
                                icon = Icons.Default.MusicNote,
                                selectedCount = selectedSoundsCount,
                                totalCount = allCustomSounds.size,
                                isExpanded = soundsExpanded,
                                onExpandToggle = { soundsExpanded = !soundsExpanded },
                                onClickRow = {
                                    val checked = !isSoundsAllChecked
                                    allCustomSounds.forEach { selectedSounds[it.id] = checked }
                                }
                            )

                            ViscoelasticAnimatedVisibility(visible = soundsExpanded, expandHeight = true) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (allCustomSounds.isEmpty()) {
                                        Text(
                                            text = tr("사용자 등록 음원이 없습니다.", "No custom sounds available."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        allCustomSounds.forEach { sound ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        selectedSounds[sound.id] = !(selectedSounds[sound.id] ?: false)
                                                    }
                                                    .padding(vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = selectedSounds[sound.id] ?: false,
                                                    onCheckedChange = { selectedSounds[sound.id] = it }
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Icon(
                                                    imageVector = Icons.Default.MusicNote,
                                                    contentDescription = null,
                                                    tint = if (sound.isBuiltIn) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = localizeCsat(sound.name),
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = if (sound.isBuiltIn) {
                                                            tr("내장 음원", "Built-in sound")
                                                        } else {
                                                            tr("사용자 음원 (실제 오디오 파일 복사본 포함)", "Custom sound (includes audio file copy)")
                                                        },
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

                    // Section Header 2: 앱 환경설정 데이터
                    Text(
                        text = tr("앱 환경설정 데이터", "App Settings Data"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )

                    // 3. 설정 (Settings) Standalone Capsule Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp)),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            DialogCategoryHeaderRow(
                                title = tr("설정", "Settings"),
                                icon = Icons.Default.Settings, // Fixed incorrect icon (CloudUpload) from the picture to correct Gear icon!
                                selectedCount = if (settingsChecked) 1 else 0,
                                totalCount = 1,
                                isExpanded = settingsExpanded,
                                onExpandToggle = { settingsExpanded = !settingsExpanded },
                                onClickRow = { settingsChecked = !settingsChecked }
                            )

                            ViscoelasticAnimatedVisibility(visible = settingsExpanded, expandHeight = true) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { settingsChecked = !settingsChecked }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = settingsChecked,
                                            onCheckedChange = { settingsChecked = it }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = tr("앱 환경설정 포함", "Include App Settings"),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = tr(
                                                    "진동, 볼륨, 테마, 검색 옵션 등 사용자 커스텀 설정 보존",
                                                    "Preserve custom settings such as vibration, volume, theme, and search options"
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (settingsChecked && developerModeEnabled) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 24.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { includeDevChecked = !includeDevChecked }
                                                .padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = includeDevChecked,
                                                onCheckedChange = { includeDevChecked = it }
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = tr("개발자 모드 & 로깅 디버그 옵션 포함", "Include Developer & Logging Options"),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tr("성능 디버깅 로그 카테고리 옵션 일체 포함", "Include all performance & debug logging category options"),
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

                    // Section Header 3: 학습 관리 데이터 (과목 · 진도 · 계획 · 기록)
                    Text(
                        text = tr("학습 관리 데이터 (JSON + CSV)", "Learning Management Data (JSON + CSV)"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .testTag("export_learning_data_card"),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            DialogCategoryHeaderRow(
                                title = tr("학습 관리 (과목·진도·계획·기록)", "Learning (Subjects, Progress, Plans, Records)"),
                                icon = Icons.Default.School,
                                selectedCount = if (learningChecked) 1 else 0,
                                totalCount = 1,
                                isExpanded = learningExpanded,
                                onExpandToggle = { learningExpanded = !learningExpanded },
                                onClickRow = { learningChecked = !learningChecked }
                            )

                            ViscoelasticAnimatedVisibility(visible = learningExpanded, expandHeight = true) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { learningChecked = !learningChecked }
                                            .padding(vertical = 6.dp)
                                            .testTag("export_learning_data_row"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = learningChecked,
                                            onCheckedChange = { learningChecked = it }
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = tr("학습 관리 전체 데이터 포함", "Include All Learning Data"),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = tr(
                                                    "과목·단원, 강좌/교재/자율 진도, 학습 계획 및 기록을 복원용 JSON과 열람용 CSV로 함께 저장합니다.",
                                                    "Saves subjects, progress materials, plans, and records as JSON (restore) + CSV (viewing)."
                                                ),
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
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hasAnySelection) {
                        val alarmsToExport = allSchedules.filter { selectedAlarms[it.id] == true }
                        val groupsToExport = allGroups.filter { selectedGroups[it.id] == true }
                        val soundsToExport = allCustomSounds.filter { selectedSounds[it.id] == true }
                        onConfirm(
                            alarmsToExport,
                            groupsToExport,
                            soundsToExport,
                            settingsChecked,
                            includeDevChecked,
                            learningChecked
                        )
                    }
                },
                enabled = hasAnySelection,
                shape = CircleShape,
                modifier = Modifier.testTag("export_backup_confirm_button")
            ) {
                Text(tr("백업 내보내기", "Export Backup"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text(tr("취소", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(36.dp) // Curvature matching the cards, searchbar and navbar!
    )
}

@Composable
fun DialogCategoryHeaderRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selectedCount: Int,
    totalCount: Int,
    isExpanded: Boolean,
    onExpandToggle: () -> Unit,
    onClickRow: () -> Unit
) {
    val rotationState by rememberViscoelasticFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        label = "rotation"
    )
    val isAnySelected = selectedCount > 0
    val alpha = if (isAnySelected) 1f else 0.4f
    val iconTint = if (isAnySelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClickRow() }
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "(${selectedCount}/${totalCount})",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            modifier = Modifier.padding(end = 8.dp)
        )
        IconButton(
            onClick = onExpandToggle,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotationState)
            )
        }
    }
}

private fun formatActiveDays(days: List<Int>, isKorean: Boolean = AppLocale.isSystemKorean()): String {
    if (days.isEmpty()) return if (isKorean) "반복 없음" else "No repeat"
    if (days.size == 7) return if (isKorean) "매일" else "Every day"
    return days.sorted().map { AppLocale.dayCalendarLabel(it, isKorean) }.joinToString(", ")
}

private fun formatTime(hour: Int, minute: Int, isKorean: Boolean = AppLocale.isSystemKorean()): String {
    val ampm = AppLocale.formatAmPm(hour >= 12, isKorean)
    val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
    return if (isKorean) {
        String.format("%s %02d:%02d", ampm, h, minute)
    } else {
        String.format("%02d:%02d %s", h, minute, ampm)
    }
}
