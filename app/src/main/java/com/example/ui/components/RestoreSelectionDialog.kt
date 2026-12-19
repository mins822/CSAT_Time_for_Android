package com.example.ui.components

import android.net.Uri
import com.example.ui.utils.ViscoelasticAnimatedVisibility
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BackupData
import com.example.data.local.BackupHelper
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

import androidx.compose.ui.platform.testTag

@Composable
fun RestoreSelectionDialog(
    uri: Uri,
    developerModeEnabled: Boolean = false,
    onConfirm: (
        selectedAlarms: List<SoundSchedule>,
        selectedGroups: List<SoundGroup>,
        selectedSounds: List<CustomSound>,
        importSettings: Boolean,
        importLearningData: Boolean,
        learningRestoreMode: com.example.data.local.LearningRestoreMode,
        allowManifestMismatch: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isKorean = isKoreanLocale()
    var backupData by remember { mutableStateOf<BackupData?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uri) {
        isLoading = true
        errorText = null
        try {
            var data = BackupHelper.peekBackupData(context, uri, allowManifestMismatch = false)
            if (data == null) {
                data = BackupHelper.peekBackupData(context, uri, allowManifestMismatch = true)
            }
            if (data != null) {
                backupData = data
            } else {
                errorText = context.tr(
                    "백업 데이터를 파싱할 수 없습니다. 올바른 백업 파일인지 확인해주세요.",
                    "Unable to parse backup data. Please verify this is a valid backup file."
                )
            }
        } catch (e: Exception) {
            errorText = context.tr(
                "백업 파일 로드 중 오류 발생: ${e.localizedMessage}",
                "Failed to load backup file: ${e.localizedMessage}"
            )
        } finally {
            isLoading = false
        }
    }

    if (isLoading) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(tr("취소", "Cancel"))
                }
            },
            title = {
                Text(
                    text = tr("백업 분석 중", "Analyzing Backup"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = tr("백업 파일에서 데이터를 읽어오는 중입니다...", "Reading data from the backup file..."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(36.dp)
        )
    } else if (errorText != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                Button(onClick = onDismiss) {
                    Text(tr("확인", "OK"))
                }
            },
            title = {
                Text(
                    text = tr("불러오기 오류", "Import Error"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Text(
                    text = errorText ?: tr("알 수 없는 오류가 발생했습니다.", "An unknown error occurred."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(36.dp)
        )
    } else {
        val data = backupData ?: return

        val schedules = remember(data) { data.schedules }
        val groups = remember(data) { data.groups }
        val customSounds = remember(data) { data.customSounds }

        val selectedAlarms = remember(schedules) {
            mutableStateMapOf<Long, Boolean>().apply {
                schedules.forEach { this[it.id] = true }
            }
        }
        val selectedGroups = remember(groups) {
            mutableStateMapOf<Long, Boolean>().apply {
                groups.forEach { this[it.id] = true }
            }
        }
        val selectedSounds = remember(customSounds) {
            mutableStateMapOf<Long, Boolean>().apply {
                customSounds.forEach { this[it.id] = true }
            }
        }
        var settingsChecked by remember { mutableStateOf(data.settings != null) }
        val hasLearningData = data.learningData != null
        var learningChecked by remember { mutableStateOf(hasLearningData) }
        var learningRestoreMode by remember { mutableStateOf(com.example.data.local.LearningRestoreMode.REPLACE) }

        // Accordion expanded states
        var alarmsExpanded by remember { mutableStateOf(false) }
        var groupsExpanded by remember { mutableStateOf(false) }
        var soundsExpanded by remember { mutableStateOf(false) }
        var settingsExpanded by remember { mutableStateOf(false) }
        var learningExpanded by remember { mutableStateOf(false) }

        // Category check states
        val isAlarmsAllChecked = schedules.isNotEmpty() && schedules.all { selectedAlarms[it.id] == true }
        val isGroupsAllChecked = groups.isNotEmpty() && groups.all { selectedGroups[it.id] == true }
        val isSoundsAllChecked = customSounds.isNotEmpty() && customSounds.all { selectedSounds[it.id] == true }

        val isMasterChecked = (schedules.isEmpty() || isAlarmsAllChecked) &&
                (groups.isEmpty() || isGroupsAllChecked) &&
                (customSounds.isEmpty() || isSoundsAllChecked) &&
                (data.settings == null || settingsChecked) &&
                (!hasLearningData || learningChecked)

        fun toggleMaster(checked: Boolean) {
            schedules.forEach { selectedAlarms[it.id] = checked }
            groups.forEach { selectedGroups[it.id] = checked }
            customSounds.forEach { selectedSounds[it.id] = checked }
            if (data.settings != null) {
                settingsChecked = checked
            }
            if (hasLearningData) {
                learningChecked = checked
            }
        }

        val selectedAlarmsCount = schedules.count { selectedAlarms[it.id] == true }
        val selectedGroupsCount = groups.count { selectedGroups[it.id] == true }
        val selectedSoundsCount = customSounds.count { selectedSounds[it.id] == true }

        val hasAnySelection = selectedAlarmsCount > 0 || selectedGroupsCount > 0 || selectedSoundsCount > 0 || settingsChecked || (hasLearningData && learningChecked)

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = tr("백업 복원 항목 선택", "Select Backup Items to Restore"),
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
                                "복원하고 싶은 항목을 선택하세요. 알람 데이터와 앱 설정을 분리하여 복원할 수 있습니다.",
                                "Select items to restore. You can restore schedules and app settings separately."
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
                                selected = (selectedAlarmsCount > 0 || selectedGroupsCount > 0 || selectedSoundsCount > 0) && !settingsChecked && !learningChecked,
                                onClick = {
                                    schedules.forEach { selectedAlarms[it.id] = true }
                                    groups.forEach { selectedGroups[it.id] = true }
                                    customSounds.forEach { selectedSounds[it.id] = true }
                                    if (data.settings != null) {
                                        settingsChecked = false
                                    }
                                    if (hasLearningData) {
                                        learningChecked = false
                                    }
                                },
                                label = { Text(tr("예약 데이터만", "Schedules Only"), style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = {
                                    Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                            FilterChip(
                                selected = settingsChecked && selectedAlarmsCount == 0 && selectedGroupsCount == 0 && selectedSoundsCount == 0 && !learningChecked,
                                onClick = {
                                    schedules.forEach { selectedAlarms[it.id] = false }
                                    groups.forEach { selectedGroups[it.id] = false }
                                    customSounds.forEach { selectedSounds[it.id] = false }
                                    if (data.settings != null) {
                                        settingsChecked = true
                                    }
                                    if (hasLearningData) {
                                        learningChecked = false
                                    }
                                },
                                enabled = data.settings != null,
                                label = { Text(tr("설정만", "Settings Only"), style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = {
                                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }

                        if (data.integrityStatus == com.example.data.local.BackupIntegrityStatus.HASH_MISMATCH_WARNING) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = tr(
                                            "일부 파일의 체크섬 불일치가 감지되었습니다. 복원 시 안전한 항목만 선택 복원됩니다.",
                                            "Checksum mismatch detected for some items. Only valid items will be restored."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        // Section Header 1: 알람 및 오디오 데이터
                        Text(
                            text = tr("예약 및 오디오 데이터 복원", "Restore Schedule & Audio Data"),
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
                                    totalCount = schedules.size,
                                    isExpanded = alarmsExpanded,
                                    onExpandToggle = { alarmsExpanded = !alarmsExpanded },
                                    onClickRow = {
                                        val checked = !isAlarmsAllChecked
                                        schedules.forEach { selectedAlarms[it.id] = checked }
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
                                        if (schedules.isEmpty()) {
                                            Text(
                                                text = tr("백업에 일정이 포함되어 있지 않습니다.", "No schedules in this backup."),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        } else {
                                            schedules.forEach { schedule ->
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
                                    totalCount = groups.size,
                                    isExpanded = groupsExpanded,
                                    onExpandToggle = { groupsExpanded = !groupsExpanded },
                                    onClickRow = {
                                        val checked = !isGroupsAllChecked
                                        groups.forEach { selectedGroups[it.id] = checked }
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
                                        if (groups.isEmpty()) {
                                            Text(
                                                text = tr("백업에 그룹이 포함되어 있지 않습니다.", "No groups in this backup."),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        } else {
                                            groups.forEach { group ->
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
                                                    val isDarkRestore = MaterialTheme.colorScheme.background.red < 0.5f
                                                    val defaultPrimary = MaterialTheme.colorScheme.primary
                                                    val color = remember(group.colorHex, isDarkRestore, defaultPrimary) {
                                                        com.example.ui.theme.resolveAchromaticGroupColor(
                                                            colorHex = group.colorHex,
                                                            isDark = isDarkRestore,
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
                                    totalCount = customSounds.size,
                                    isExpanded = soundsExpanded,
                                    onExpandToggle = { soundsExpanded = !soundsExpanded },
                                    onClickRow = {
                                        val checked = !isSoundsAllChecked
                                        customSounds.forEach { selectedSounds[it.id] = checked }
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
                                        if (customSounds.isEmpty()) {
                                            Text(
                                                text = tr("백업에 사용자 등록 음원이 포함되어 있지 않습니다.", "No custom sounds in this backup."),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        } else {
                                            customSounds.forEach { sound ->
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
                                                                tr("사용자 음원 (오디오 파일)", "Custom sound (audio file)")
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

                        // Section Header 2: 앱 환경설정 데이터 복원
                        Text(
                            text = tr("앱 환경설정 데이터 복원", "Restore App Settings Data"),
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
                                val hasSettings = data.settings != null
                                DialogCategoryHeaderRow(
                                    title = tr("설정", "Settings"),
                                    icon = Icons.Default.Settings, // Fixed incorrect icon to Gear
                                    selectedCount = if (settingsChecked && hasSettings) 1 else 0,
                                    totalCount = if (hasSettings) 1 else 0,
                                    isExpanded = settingsExpanded,
                                    onExpandToggle = { settingsExpanded = !settingsExpanded },
                                    onClickRow = { if (hasSettings) settingsChecked = !settingsChecked }
                                )

                                ViscoelasticAnimatedVisibility(visible = settingsExpanded, expandHeight = true) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                            .padding(horizontal = 24.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (!hasSettings) {
                                            Text(
                                                text = tr("백업에 설정 데이터가 포함되어 있지 않습니다.", "No settings data in this backup."),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(vertical = 8.dp)
                                            )
                                        } else {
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
                                                        text = if (developerModeEnabled) {
                                                            tr("앱 환경설정 및 로깅 옵션 전체 복원", "Restore All App & Logging Settings")
                                                        } else {
                                                            tr("앱 환경설정 복원", "Restore App Settings")
                                                        },
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = if (developerModeEnabled) {
                                                            tr("백업 시점의 진동, 볼륨, 테마, 디버그 세팅값 적용", "Apply backed-up vibration, volume, theme, and debug settings")
                                                        } else {
                                                            tr("백업 시점의 진동, 볼륨, 테마 세팅값 적용 (개발자/로깅 설정 제외)", "Apply backed-up vibration, volume, and theme settings (excludes developer/logging)")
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

                        if (hasLearningData) {
                            val learningBundle = data.learningData!!
                            Text(
                                text = tr("학습 관리 데이터 복원", "Restore Learning Management Data"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                            )

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(28.dp))
                                    .testTag("restore_learning_data_card"),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(28.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    DialogCategoryHeaderRow(
                                        title = tr("학습 관리 데이터", "Learning Data"),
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
                                                    .testTag("restore_learning_data_row"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = learningChecked,
                                                    onCheckedChange = { learningChecked = it }
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(
                                                        text = tr("과목·진도·계획·기록 일괄 복원", "Restore Subjects, Progress, Plans & Records"),
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = tr(
                                                            "과목 ${learningBundle.subjects.size} · 자료 ${learningBundle.materials.size} · 기록 ${learningBundle.records.size} · 계획 ${learningBundle.studyPlans.size} · 플래너 ${learningBundle.plannerItems.size} · 루틴 ${learningBundle.weeklyRoutines.size}",
                                                            "${learningBundle.subjects.size} subjects · ${learningBundle.materials.size} items · ${learningBundle.records.size} logs · ${learningBundle.studyPlans.size} plans · ${learningBundle.plannerItems.size} planner · ${learningBundle.weeklyRoutines.size} routines"
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            if (learningChecked) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 36.dp, top = 2.dp, bottom = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    FilterChip(
                                                        selected = learningRestoreMode == com.example.data.local.LearningRestoreMode.REPLACE,
                                                        onClick = { learningRestoreMode = com.example.data.local.LearningRestoreMode.REPLACE },
                                                        label = { Text(tr("전체 교체", "Replace All"), style = MaterialTheme.typography.labelSmall) }
                                                    )
                                                    FilterChip(
                                                        selected = learningRestoreMode == com.example.data.local.LearningRestoreMode.MERGE,
                                                        onClick = { learningRestoreMode = com.example.data.local.LearningRestoreMode.MERGE },
                                                        label = { Text(tr("기존 데이터에 병합", "Merge"), style = MaterialTheme.typography.labelSmall) }
                                                    )
                                                }
                                                if (
                                                    learningRestoreMode == com.example.data.local.LearningRestoreMode.REPLACE &&
                                                    (!learningBundle.hasPlannerItemsSection || !learningBundle.hasWeeklyRoutinesSection)
                                                ) {
                                                    Text(
                                                        text = tr(
                                                            "구버전 백업으로 플래너·루틴 파일이 없으므로, 기존 연간 플래너·주간 루틴은 삭제하지 않고 유지합니다.",
                                                            "This legacy backup omits planner/routine files, so existing year planner and weekly routine data will be preserved."
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(start = 36.dp, end = 8.dp, bottom = 6.dp)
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
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (hasAnySelection) {
                            val alarmsToImport = schedules.filter { selectedAlarms[it.id] == true }
                            val groupsToImport = groups.filter { selectedGroups[it.id] == true }
                            val soundsToImport = customSounds.filter { selectedSounds[it.id] == true }
                            onConfirm(
                                alarmsToImport,
                                groupsToImport,
                                soundsToImport,
                                settingsChecked,
                                hasLearningData && learningChecked,
                                learningRestoreMode,
                                data.integrityStatus == com.example.data.local.BackupIntegrityStatus.HASH_MISMATCH_WARNING
                            )
                        }
                    },
                    enabled = hasAnySelection,
                    shape = CircleShape,
                    modifier = Modifier.testTag("restore_backup_confirm_button")
                ) {
                    Text(tr("복원 시작", "Start Restore"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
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

