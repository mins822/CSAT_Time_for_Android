package com.example.ui.components

import android.os.Build
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import android.media.AudioManager
import android.media.AudioDeviceInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.ExperimentalFoundationApi
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun BulkEditSchedulesDialog(
    targetGroup: SoundGroup,
    schedules: List<SoundSchedule>,
    customSounds: List<CustomSound>,
    onSave: (List<SoundSchedule>) -> Unit,
    onDismiss: () -> Unit,
    defaultVibrate: Boolean = true
) {
    var selectedScheduleIds by remember { mutableStateOf(schedules.map { it.id }.toSet()) }
    var isAccordionExpanded by remember { mutableStateOf(true) }

    var overrideSound by remember { mutableStateOf(false) }
    var selectedSoundUri by remember { mutableStateOf("builtin_chime") }
    var selectedSoundTitle by remember { mutableStateOf("Chime Alert") }

    var soundSearchQuery by remember { mutableStateOf("") }
    var isSoundListExpanded by remember { mutableStateOf(false) }
    var temporarilyPinnedSoundUri by remember { mutableStateOf<String?>(null) }
    var previousSelectedSoundUri by remember { mutableStateOf(selectedSoundUri) }

    LaunchedEffect(selectedSoundUri) {
        if (selectedSoundUri != previousSelectedSoundUri) {
            val oldUri = previousSelectedSoundUri
            if (oldUri.isNotBlank() && oldUri != selectedSoundUri) {
                temporarilyPinnedSoundUri = oldUri
                kotlinx.coroutines.delay(7000L)
                if (temporarilyPinnedSoundUri == oldUri) {
                    temporarilyPinnedSoundUri = null
                }
            } else if (selectedSoundUri.isNotBlank()) {
                if (temporarilyPinnedSoundUri == selectedSoundUri) {
                    temporarilyPinnedSoundUri = null
                }
            }
            previousSelectedSoundUri = selectedSoundUri
        }
    }

    var overrideVolume by remember { mutableStateOf(false) }
    var volume by remember { mutableStateOf(0.8f) }

    var overrideVibrate by remember { mutableStateOf(false) }
    var vibrate by remember { mutableStateOf(defaultVibrate) }

    var overrideAudioDevice by remember { mutableStateOf(false) }
    var audioOutputDevice by remember { mutableStateOf("DEFAULT") }

    val context = LocalContext.current
    var deviceTrigger by remember { mutableStateOf(0) }

    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        deviceTrigger++
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        deviceTrigger++
                    }
                }
            }
        } else {
            null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioManager != null && callback != null) {
            audioManager.registerAudioDeviceCallback(callback, null)
        }

        val filter = android.content.IntentFilter().apply {
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
        }

        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: android.content.Intent?) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    deviceTrigger++
                }
            }
        }

        try {
            context.registerReceiver(receiver, filter)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioManager != null && callback != null) {
                audioManager.unregisterAudioDeviceCallback(callback)
            }
            try {
                context.unregisterReceiver(receiver)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val availableOutputDevices = remember(context, deviceTrigger, audioOutputDevice) {
        com.example.alarm.AudioDeviceResolver.getSelectableOutputDevices(
            context = context,
            savedDeviceKey = audioOutputDevice,
            showBtMac = false
        ).map { it.key to "${it.label} (${it.status})" }
    }

    var overrideRepeat by remember { mutableStateOf(false) }
    var repeatCount by remember { mutableStateOf(1) }

    var overrideDisplayMode by remember { mutableStateOf(false) }
    var selectedDisplayMode by remember { mutableStateOf("COUNTDOWN") }

    val isKo = isKoreanLocale()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("전체 예약 편집 (${targetGroup.name})", "Bulk Edit (${localizeCsat(targetGroup.name)})"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Target Schedules Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                    ) {
                        // Accordion Header Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isAccordionExpanded = !isAccordionExpanded }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = tr("적용할 예약 선택", "Select Target Schedules"),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = tr("선택됨: ${selectedScheduleIds.size}/${schedules.size}개", "Selected: ${selectedScheduleIds.size}/${schedules.size}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                            }
                            Icon(
                                imageVector = if (isAccordionExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isAccordionExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Collapsible content
                        AnimatedVisibility(visible = isAccordionExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable {
                                            if (selectedScheduleIds.size == schedules.size) selectedScheduleIds = emptySet()
                                            else selectedScheduleIds = schedules.map { it.id }.toSet()
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Checkbox(checked = selectedScheduleIds.size == schedules.size, onCheckedChange = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(tr("전체 선택", "Select All"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                
                                schedules.forEach { schedule ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val newSet = selectedScheduleIds.toMutableSet()
                                                if (newSet.contains(schedule.id)) newSet.remove(schedule.id)
                                                else newSet.add(schedule.id)
                                                selectedScheduleIds = newSet
                                            }
                                            .padding(vertical = 4.dp, horizontal = 12.dp)
                                    ) {
                                        Checkbox(checked = selectedScheduleIds.contains(schedule.id), onCheckedChange = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        val formatAmPm = AppLocale.formatAmPm(schedule.hour >= 12, isKo)
                                        val displayHour12 = when (val h = schedule.hour % 12) { 0 -> 12 else -> h }
                                        val timeStr = if (isKo) {
                                            "$formatAmPm $displayHour12:${String.format("%02d", schedule.minute)}"
                                        } else {
                                            "$displayHour12:${String.format("%02d", schedule.minute)} $formatAmPm"
                                        }
                                        val titleStr = if (schedule.title.isNotBlank()) localizeCsat(schedule.title) else tr("이름 없는 예약", "Untitled Schedule")
                                        Text(
                                            text = "$timeStr - $titleStr",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Sound Override Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = overrideSound, onCheckedChange = { overrideSound = it })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("음원 변경", "Change Sound"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (overrideSound) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 40.dp, top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val hasCustomSounds = customSounds.isNotEmpty()
                                val filteredSounds = remember(customSounds, soundSearchQuery) {
                                    if (soundSearchQuery.isBlank()) customSounds
                                    else customSounds.filter { it.name.contains(soundSearchQuery.trim(), ignoreCase = true) }
                                }
                                val orderedSounds = remember(filteredSounds, selectedSoundUri, temporarilyPinnedSoundUri) {
                                    filteredSounds.sortedWith(Comparator { a, b ->
                                        when {
                                            a.uriPath == selectedSoundUri -> -1
                                            b.uriPath == selectedSoundUri -> 1
                                            a.uriPath == temporarilyPinnedSoundUri -> -1
                                            b.uriPath == temporarilyPinnedSoundUri -> 1
                                            else -> 0
                                        }
                                    })
                                }
                                val visibleSounds = if (isSoundListExpanded || soundSearchQuery.isNotBlank()) orderedSounds else orderedSounds.take(6)

                                if (!hasCustomSounds) {
                                    Text(
                                        text = tr(
                                            "미디어 라이브러리에 음원이 없습니다. 소리 업로드 후 음원을 지정하세요.",
                                            "No audio files in your library. Upload a sound file first."
                                        ),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    // Sound Search Field
                                    OutlinedTextField(
                                        value = soundSearchQuery,
                                        onValueChange = { soundSearchQuery = it },
                                        placeholder = { Text(tr("음원 검색...", "Search audio..."), fontSize = 12.sp) },
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        trailingIcon = {
                                            if (soundSearchQuery.isNotEmpty()) {
                                                IconButton(onClick = { soundSearchQuery = "" }) {
                                                    Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                        )
                                    )

                                    if (filteredSounds.isEmpty()) {
                                        Text(
                                            text = tr("'$soundSearchQuery' 검색 결과가 없습니다.", "No results for '$soundSearchQuery'."),
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
                                    } else {
                                        // FlowRow Grid with reordering animations
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateContentSize()
                                        ) {
                                            visibleSounds.forEach { sound ->
                                                val isSelected = selectedSoundUri == sound.uriPath
                                                Box(
                                                    modifier = Modifier
                                                        .widthIn(min = 100.dp)
                                                ) {
                                                    FilterChip(
                                                        selected = isSelected,
                                                        onClick = {
                                                            selectedSoundUri = sound.uriPath
                                                            selectedSoundTitle = sound.name
                                                        },
                                                        label = {
                                                            Text(
                                                                text = sound.name,
                                                                fontSize = 12.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }

                                        if (filteredSounds.size > 6 && soundSearchQuery.isBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            TextButton(
                                                onClick = { isSoundListExpanded = !isSoundListExpanded },
                                                modifier = Modifier.align(Alignment.End)
                                            ) {
                                                Text(
                                                    text = if (isSoundListExpanded) {
                                                        tr("접기 ▲", "Collapse ▲")
                                                    } else {
                                                        tr("더보기 (${filteredSounds.size - 6}개 더보기) ▼", "Show ${filteredSounds.size - 6} more ▼")
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Output Device Override Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = overrideAudioDevice, onCheckedChange = { overrideAudioDevice = it })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("출력 기기 변경", "Change Output Device"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (overrideAudioDevice) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                modifier = Modifier.padding(start = 40.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableOutputDevices.forEach { (devKey, devLabel) ->
                                    val isSelected = com.example.alarm.AudioDeviceResolver.isDeviceKeySelected(audioOutputDevice, devKey)
                                    Surface(
                                        onClick = { audioOutputDevice = devKey },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { audioOutputDevice = devKey },
                                                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = devLabel,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp
                                                ),
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Volume & Vibration Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = overrideVolume, onCheckedChange = { overrideVolume = it })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("음량 변경", "Change Volume"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (overrideVolume) {
                            Slider(
                                value = volume,
                                onValueChange = { volume = it },
                                valueRange = 0.1f..1.0f,
                                modifier = Modifier.padding(start = 40.dp)
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = overrideVibrate, onCheckedChange = { overrideVibrate = it })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("진동 활성화", "Vibration"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (overrideVibrate) {
                            Row(modifier = Modifier.padding(start = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = vibrate, onCheckedChange = { vibrate = it })
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (vibrate) tr("진동 켜짐", "Vibration On") else tr("진동 꺼짐", "Vibration Off"))
                            }
                        }
                    }
                }

                // 5. Repeat Count Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = overrideRepeat, onCheckedChange = { overrideRepeat = it })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("반복 횟수 변경", "Change Repeat Count"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (overrideRepeat) {
                            Row(modifier = Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 3, 5, -1).forEach { cnt ->
                                    FilterChip(
                                        selected = repeatCount == cnt,
                                        onClick = { repeatCount = cnt },
                                        label = { Text(if (cnt == -1) tr("무한", "Loop") else tr("${cnt}회", "${cnt}x")) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Group Image Sync Card
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { overrideDisplayMode = !overrideDisplayMode },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("예약 카드 표시 옵션 일괄 적용", "Apply Card Display Style"),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("선택된 예약들의 카드 좌측 표시 형태를 통일합니다.", "Unify the left badge display across selected schedule cards."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = overrideDisplayMode,
                                onCheckedChange = { overrideDisplayMode = it },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }

                        if (overrideDisplayMode) {
                            val options = listOf(
                                "COUNTDOWN" to tr("남은 시간", "Countdown"),
                                "SOUND_VISUAL" to tr("사운드 비주얼", "Sound Visual"),
                                "STATUS_BADGE" to tr("순번 뱃지", "Order Badge"),
                                "DAY_CHIPS" to tr("요일 칩", "Day Chips")
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                items(options) { (modeKey, modeLabel) ->
                                    val isSelected = selectedDisplayMode == modeKey
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedDisplayMode = modeKey },
                                        label = { Text(modeLabel, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    )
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
                    val updatedSchedules = schedules.filter { it.id in selectedScheduleIds }.map { schedule ->
                        var updated = schedule
                        if (overrideSound) {
                            updated = updated.copy(soundUri = selectedSoundUri, soundTitle = selectedSoundTitle)
                        }
                        if (overrideAudioDevice) updated = updated.copy(audioOutputDevice = audioOutputDevice)
                        if (overrideVolume) updated = updated.copy(volume = volume)
                        if (overrideVibrate) updated = updated.copy(vibrate = vibrate)
                        if (overrideRepeat) updated = updated.copy(repeatCount = repeatCount)
                        if (overrideDisplayMode) {
                            updated = updated.copy(cardDisplayMode = selectedDisplayMode)
                        }
                        updated
                    }
                    onSave(updatedSchedules)
                },
                enabled = selectedScheduleIds.isNotEmpty() && (overrideSound || overrideAudioDevice || overrideVolume || overrideVibrate || overrideRepeat || overrideDisplayMode),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(tr("적용하기", "Apply"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp)
    )
}
