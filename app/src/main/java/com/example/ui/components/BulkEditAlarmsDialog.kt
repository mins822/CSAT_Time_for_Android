package com.example.ui.components

import com.example.ui.utils.ViscoelasticAnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.ui.viewmodel.BulkEditParams
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkEditAlarmsDialog(
    selectedCount: Int,
    groups: List<SoundGroup>,
    customSounds: List<CustomSound>,
    onDismiss: () -> Unit,
    onConfirm: (BulkEditParams) -> Unit
) {
    // Enable state: null = keep, true = on, false = off
    var enableState by remember { mutableStateOf<Boolean?>(null) }
    
    // Time
    var changeTime by remember { mutableStateOf(false) }
    var hour by remember { mutableIntStateOf(8) }
    var minute by remember { mutableIntStateOf(0) }
    var showTimePicker by remember { mutableStateOf(false) }

    val isKo = isKoreanLocale()
    val defaultSoundLabel = tr("기본 예약음", "Default Alert")
    // Sound
    var changeSound by remember { mutableStateOf(false) }
    var selectedSoundTitle by remember(defaultSoundLabel) { mutableStateOf(defaultSoundLabel) }
    var selectedSoundUri by remember { mutableStateOf<String?>(null) }
    var showSoundPickerSheet by remember { mutableStateOf(false) }

    // Volume
    var changeVolume by remember { mutableStateOf(false) }
    var volumeValue by remember { mutableFloatStateOf(80f) }

    // Repeat Days
    var changeRepeatDays by remember { mutableStateOf(false) }
    var selectedDays by remember { mutableStateOf(setOf(2, 3, 4, 5, 6)) } // Mon-Fri default

    // Group
    var changeGroup by remember { mutableStateOf(false) }
    var selectedTargetGroupId by remember { mutableStateOf<Long?>(null) }

    val daysOfWeek = listOf(
        1 to AppLocale.dayShortLabel(0, isKo),
        2 to AppLocale.dayShortLabel(1, isKo),
        3 to AppLocale.dayShortLabel(2, isKo),
        4 to AppLocale.dayShortLabel(3, isKo),
        5 to AppLocale.dayShortLabel(4, isKo),
        6 to AppLocale.dayShortLabel(5, isKo),
        7 to AppLocale.dayShortLabel(6, isKo)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = tr("예약 일괄 수정 (${selectedCount}개)", "Bulk Edit ($selectedCount)"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = tr(
                        "수정할 항목을 체크한 후 적용하세요. 체크하지 않은 항목은 기존 상태가 유지됩니다.",
                        "Check items to modify. Unchecked settings will stay unchanged."
                    ),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Divider()

                // 1. 예약 켜기 / 끄기 일괄 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = tr("예약 동작 상태", "Schedule State"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = enableState == null,
                            onClick = { enableState = null },
                            label = { Text(tr("기존 유지", "Keep")) }
                        )
                        FilterChip(
                            selected = enableState == true,
                            onClick = { enableState = true },
                            label = { Text(tr("일괄 켜기", "Turn On")) },
                            leadingIcon = { Icon(Icons.Default.AlarmOn, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = enableState == false,
                            onClick = { enableState = false },
                            label = { Text(tr("일괄 끄기", "Turn Off")) },
                            leadingIcon = { Icon(Icons.Default.AlarmOff, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }

                Divider()

                // 2. 알람 시간 일괄 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = changeTime,
                            onCheckedChange = { changeTime = it }
                        )
                        Text(
                            text = tr("예약 시각 변경", "Change Time"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    ViscoelasticAnimatedVisibility(visible = changeTime, expandHeight = true) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showTimePicker = true },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val ampm = AppLocale.formatAmPm(hour >= 12, isKo)
                                val displayH = if (hour % 12 == 0) 12 else hour % 12
                                val formattedTime = if (isKo) {
                                    String.format("%s %02d:%02d", ampm, displayH, minute)
                                } else {
                                    String.format("%02d:%02d %s", displayH, minute, ampm)
                                }

                                Text(
                                    text = formattedTime,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = tr("시간 변경 >", "Change >"),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Divider()

                // 3. 음원 일괄 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = changeSound,
                            onCheckedChange = { changeSound = it }
                        )
                        Text(
                            text = tr("예약 음원 변경", "Change Sound"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    ViscoelasticAnimatedVisibility(visible = changeSound, expandHeight = true) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showSoundPickerSheet = true },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = selectedSoundTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                    )
                                }
                                Text(
                                    text = tr("선택 >", "Select >"),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Divider()

                // 4. 음량 일괄 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = changeVolume,
                            onCheckedChange = { changeVolume = it }
                        )
                        Text(
                            text = tr("예약 음량 변경", "Change Volume"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    ViscoelasticAnimatedVisibility(visible = changeVolume, expandHeight = true) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = tr("음량", "Volume"), fontSize = 13.sp)
                                Text(
                                    text = "${volumeValue.toInt()}%",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = volumeValue,
                                onValueChange = { volumeValue = it },
                                valueRange = 0f..100f,
                                steps = 100
                            )
                        }
                    }
                }

                Divider()

                // 5. 반복 요일 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = changeRepeatDays,
                            onCheckedChange = { changeRepeatDays = it }
                        )
                        Text(
                            text = tr("반복 요일 변경", "Change Repeat Days"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    ViscoelasticAnimatedVisibility(visible = changeRepeatDays, expandHeight = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            daysOfWeek.forEach { (dayCode, dayLabel) ->
                                val isSelected = selectedDays.contains(dayCode)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        val newSet = selectedDays.toMutableSet()
                                        if (isSelected) newSet.remove(dayCode) else newSet.add(dayCode)
                                        selectedDays = newSet
                                    },
                                    label = { Text(dayLabel, fontSize = 12.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Divider()

                // 6. 소속 그룹 변경
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = changeGroup,
                            onCheckedChange = { changeGroup = it }
                        )
                        Text(
                            text = tr("소속 그룹 변경", "Change Group"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    ViscoelasticAnimatedVisibility(visible = changeGroup, expandHeight = true) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = selectedTargetGroupId == null,
                                onClick = { selectedTargetGroupId = null },
                                label = { Text(tr("그룹 미소속 (개별 예약)", "No Group (Individual)")) },
                                leadingIcon = { Icon(Icons.Default.FolderOff, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                            groups.forEach { group ->
                                FilterChip(
                                    selected = selectedTargetGroupId == group.id,
                                    onClick = { selectedTargetGroupId = group.id },
                                    label = { Text(localizeCsat(group.name)) },
                                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val params = BulkEditParams(
                        enableState = enableState,
                        changeTime = changeTime,
                        hour = hour,
                        minute = minute,
                        changeSound = changeSound,
                        soundTitle = selectedSoundTitle,
                        soundUri = selectedSoundUri,
                        soundVolume = if (changeVolume) volumeValue.toInt() else null,
                        changeRepeatDays = changeRepeatDays,
                        repeatDays = if (changeRepeatDays) selectedDays else emptySet(),
                        changeGroup = changeGroup,
                        targetGroupId = if (changeGroup) selectedTargetGroupId else null
                    )
                    onConfirm(params)
                }
            ) {
                Text(tr("일괄 적용", "Apply All"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"))
            }
        }
    )

    // Time Picker Modal Dialog
    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = hour,
            initialMinute = minute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    hour = timePickerState.hour
                    minute = timePickerState.minute
                    showTimePicker = false
                }) { Text(tr("확인", "OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(tr("취소", "Cancel")) }
            },
            text = {
                TimePicker(state = timePickerState)
            }
        )
    }

    // Sound Picker Simple Dialog
    if (showSoundPickerSheet) {
        AlertDialog(
            onDismissRequest = { showSoundPickerSheet = false },
            title = { Text(tr("음원 선택", "Select Sound"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val defaultSounds = listOf(
                        "builtin_chime" to tr("디지털 챠임 (Chime)", "Digital Chime"),
                        "builtin_bell" to tr("클래식 벨 (Bell)", "Classic Bell"),
                        "builtin_piano" to tr("부드러운 피아노 (Piano)", "Soft Piano"),
                        "builtin_birds" to tr("새소리 (Nature Birds)", "Nature Birds"),
                        "builtin_guitar" to tr("어쿠스틱 기타 (Guitar)", "Acoustic Guitar")
                    )
                    defaultSounds.forEach { (uri, name) ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedSoundTitle = name
                                    selectedSoundUri = uri
                                    showSoundPickerSheet = false
                                },
                            color = if (selectedSoundUri == uri) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = name,
                                modifier = Modifier.padding(12.dp),
                                fontWeight = if (selectedSoundUri == uri) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }

                    if (customSounds.isNotEmpty()) {
                        Text(
                            text = tr("사용자 추가 음원", "Custom Audio"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        customSounds.forEach { sound ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedSoundTitle = sound.name
                                        selectedSoundUri = sound.uriPath
                                        showSoundPickerSheet = false
                                    },
                                color = if (selectedSoundUri == sound.uriPath) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = sound.name,
                                    modifier = Modifier.padding(12.dp),
                                    fontWeight = if (selectedSoundUri == sound.uriPath) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }
}
