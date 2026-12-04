package com.example.ui.components

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlin.math.roundToInt

import androidx.compose.runtime.saveable.rememberSaveable
import com.example.billing.PremiumBillingManager
import com.example.billing.PremiumFeatureArea
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

private fun TextFieldValue.selectAll(): TextFieldValue =
    copy(selection = TextRange(0, text.length))

private fun digitsOnly(text: String, maxLen: Int): String {
    return text.filter(Char::isDigit).take(maxLen)
}

private fun hour24To12(hour24: Int): Int {
    val h = hour24 % 12
    return if (h == 0) 12 else h
}

private fun hour12To24(hour12: Int, pm: Boolean): Int {
    return when (hour12) {
        12 -> if (pm) 12 else 0
        else -> if (pm) hour12 + 12 else hour12
    }
}

private fun normalizeHourInput(hourInput: Int, currentPm: Boolean): Pair<Int, Int> {
    return when (hourInput) {
        0, 24 -> 12 to 0          // 0시/24시 -> 오전 12시
        12 -> 12 to 12            // 12시 -> 오후 12시
        in 13..23 -> (hourInput - 12) to hourInput  // 13~23 -> 1~11 PM
        in 1..11 -> hourInput to hour12To24(hourInput, currentPm) // 1~11 -> 현재 AM/PM 유지
        else -> hour24To12(hourInput.coerceIn(0, 23)) to hourInput.coerceIn(0, 23)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmTimeSection(
    initialHour24: Int,
    initialMinute: Int,
    logCategoryAlarmEdit: Boolean,
    onLogEvent: (String) -> Unit,
    onTimeChanged: (hour24: Int, minute: Int) -> Unit
) {
    val logIfEnabled = { msg: String -> if (logCategoryAlarmEdit) onLogEvent(msg) }
    val cs = MaterialTheme.colorScheme
    val achromaticTimePickerColors = TimePickerDefaults.colors(
        clockDialColor = cs.surfaceContainer,
        clockDialSelectedContentColor = cs.onPrimary,
        clockDialUnselectedContentColor = cs.onSurface,
        selectorColor = cs.primary,
        containerColor = cs.surfaceContainerHighest,
        periodSelectorBorderColor = cs.outlineVariant,
        periodSelectorSelectedContainerColor = cs.primary,
        periodSelectorUnselectedContainerColor = cs.surfaceContainer,
        periodSelectorSelectedContentColor = cs.onPrimary,
        periodSelectorUnselectedContentColor = cs.onSurfaceVariant,
        timeSelectorSelectedContainerColor = cs.primary,
        timeSelectorUnselectedContainerColor = cs.surfaceContainer,
        timeSelectorSelectedContentColor = cs.onPrimary,
        timeSelectorUnselectedContentColor = cs.onSurface
    )
    val pickerState = rememberTimePickerState(
        initialHour = initialHour24,
        initialMinute = initialMinute,
        is24Hour = false
    )

    var showDialPicker by rememberSaveable { mutableStateOf(false) }

    var applying by remember { mutableStateOf(false) }
    var isPmActive by rememberSaveable { mutableStateOf(initialHour24 >= 12) }
    var lastHour by remember { mutableStateOf(initialHour24) }

    // 1. pickerState.hour가 변경될 때 스마트 보정 수행 및 자동 분(Minute) 필드 이동
    LaunchedEffect(pickerState.hour) {
        if (applying) return@LaunchedEffect
        applying = true
        try {
            val currentHour = pickerState.hour
            var finalAppliedHour = currentHour
            // 0시 또는 24시 입력 감지 -> 오전 12시 (hour = 0)
            if (currentHour == 0 || currentHour == 24) {
                pickerState.hour = 0
                isPmActive = false
                finalAppliedHour = 0
                onTimeChanged(0, pickerState.minute)
            }
            // 12시 입력 감지 -> 오후 12시 (hour = 12)
            else if (currentHour == 12) {
                pickerState.hour = 12
                isPmActive = true
                finalAppliedHour = 12
                onTimeChanged(12, pickerState.minute)
            }
            // 13시 ~ 23시 입력 -> 자동으로 PM 변환 및 12시간제로 조정 (pickerState.hour는 이미 13~23이므로 덮어쓰지 않음)
            else if (currentHour in 13..23) {
                isPmActive = true
                finalAppliedHour = currentHour
                onTimeChanged(currentHour, pickerState.minute)
            }
            // 3시 ~ 11시 입력 -> 기존에 선택해 둔 AM/PM 상태 유지하면서 보정
            else if (currentHour in 3..11) {
                val resolvedHour = if (isPmActive) currentHour + 12 else currentHour
                if (pickerState.hour != resolvedHour) {
                    pickerState.hour = resolvedHour
                }
                finalAppliedHour = resolvedHour
                onTimeChanged(resolvedHour, pickerState.minute)
            }
            // 1시 ~ 2시 입력 -> 타이핑 흐름 방해를 완전히 방지하기 위해 pickerState.hour는 건드리지 않고, 콜백만 호출
            else if (currentHour in 1..2) {
                val resolvedHour = if (isPmActive) currentHour + 12 else currentHour
                finalAppliedHour = resolvedHour
                onTimeChanged(resolvedHour, pickerState.minute)
            }

            if (currentHour != lastHour) {
                logIfEnabled("시간(Hour) 입력: 사용자 원본 입력=[$currentHour], 최종 적용 시각=[$finalAppliedHour], AM/PM=${if (isPmActive) "오후" else "오전"}")
            }

            // Hour 입력 완료 후 자동으로 Minute로 포커스 이동하는 스마트 조건:
            val displayHour = hour24To12(currentHour)
            if (currentHour != lastHour) {
                // 포커스 이동 기준: 두 자리 숫자 입력 완료(10, 11, 12, 13~23) 또는 한 자리 숫자 중 추가 입력 불가능한 3~9 입력 시
                // 즉, 1과 2는 뒤에 다른 숫자가 붙어 10~12 또는 13~23이 될 수 있으므로 포커스를 이동시키지 않고 입력 흐름을 완벽히 유지합니다!
                if (currentHour >= 10 || currentHour in 13..23 || displayHour in 3..9) {
                    if (pickerState.selection == TimePickerSelectionMode.Hour) {
                        pickerState.selection = TimePickerSelectionMode.Minute
                    }
                }
                lastHour = currentHour
            }
        } finally {
            applying = false
        }
    }

    // 2. pickerState.minute 변경 시 콜백 연동
    var lastMinute by remember { mutableStateOf(initialMinute) }
    LaunchedEffect(pickerState.minute) {
        if (pickerState.minute != lastMinute) {
            logIfEnabled("분(Minute) 입력: 사용자 원본 입력=[${pickerState.minute}], 최종 적용 분=[${pickerState.minute}]")
            lastMinute = pickerState.minute
        }
        onTimeChanged(pickerState.hour, pickerState.minute)
    }


    // 3. 외부 초기값 변경 대응
    LaunchedEffect(initialHour24, initialMinute) {
        applying = true
        try {
            pickerState.hour = initialHour24
            pickerState.minute = initialMinute
            isPmActive = initialHour24 >= 12
            lastHour = initialHour24
            onTimeChanged(initialHour24, initialMinute)
        } finally {
            applying = false
        }
    }

    // 4. selection 변경 시, 분(Minute) 필드로 넘어가는 시점에 1 또는 2시 보정되지 않은 값을 최종 동기화
    LaunchedEffect(pickerState.selection) {
        if (pickerState.selection == TimePickerSelectionMode.Minute) {
            if (!applying) {
                val currentHour = pickerState.hour
                if (currentHour in 1..2) {
                    applying = true
                    try {
                        val resolvedHour = if (isPmActive) currentHour + 12 else currentHour
                        if (pickerState.hour != resolvedHour) {
                            pickerState.hour = resolvedHour
                        }
                    } finally {
                        applying = false
                    }
                }
            }
        }
    }

    // 5. 숫자입력 모드로 진입하거나 복귀할 때 강제로 Hour 선택 상태로 전환하여 전체선택 및 즉시 덮어쓰기 활성화
    LaunchedEffect(showDialPicker) {
        if (!showDialPicker) {
            pickerState.selection = TimePickerSelectionMode.Hour
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                })
            },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .animateContentSize(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("시간선택", "Select Time"),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    )
                )

                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        showDialPicker = !showDialPicker
                    }
                ) {
                    Icon(
                        imageVector = if (showDialPicker) Icons.Default.Keyboard else Icons.Default.AccessTime,
                        contentDescription = if (showDialPicker) tr("숫자입력", "Keypad") else tr("다이얼", "Dial"),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (showDialPicker) tr("숫자입력", "Keypad") else tr("다이얼", "Dial"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 1. 공식 TimeInput은 언제나 고정되어 상단에 위치
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                pickerState.selection = TimePickerSelectionMode.Hour
                            }
                        )
                    }
            ) {
                TimeInput(
                    state = pickerState,
                    colors = achromaticTimePickerColors,
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                                val key = keyEvent.key
                                val char = when (key) {
                                    androidx.compose.ui.input.key.Key.Zero, androidx.compose.ui.input.key.Key.NumPad0 -> '0'
                                    androidx.compose.ui.input.key.Key.One, androidx.compose.ui.input.key.Key.NumPad1 -> '1'
                                    androidx.compose.ui.input.key.Key.Two, androidx.compose.ui.input.key.Key.NumPad2 -> '2'
                                    androidx.compose.ui.input.key.Key.Three, androidx.compose.ui.input.key.Key.NumPad3 -> '3'
                                    androidx.compose.ui.input.key.Key.Four, androidx.compose.ui.input.key.Key.NumPad4 -> '4'
                                    androidx.compose.ui.input.key.Key.Five, androidx.compose.ui.input.key.Key.NumPad5 -> '5'
                                    androidx.compose.ui.input.key.Key.Six, androidx.compose.ui.input.key.Key.NumPad6 -> '6'
                                    androidx.compose.ui.input.key.Key.Seven, androidx.compose.ui.input.key.Key.NumPad7 -> '7'
                                    androidx.compose.ui.input.key.Key.Eight, androidx.compose.ui.input.key.Key.NumPad8 -> '8'
                                    androidx.compose.ui.input.key.Key.Nine, androidx.compose.ui.input.key.Key.NumPad9 -> '9'
                                    else -> null
                                }
                                if (char != null) {
                                    val currentHour = pickerState.hour
                                    val currentMinute = pickerState.minute
                                    val displayHour = if (pickerState.is24hour) currentHour else (if (currentHour % 12 == 0) 12 else currentHour % 12)
                                    val selection = pickerState.selection
                                    
                                    logIfEnabled("키보드 숫자 '$char' 입력 시도 (대상 필드: ${if (selection == TimePickerSelectionMode.Hour) "Hour" else "Minute"}, 현재 필드값: ${if (selection == TimePickerSelectionMode.Hour) displayHour else currentMinute})")
                                    
                                    if (selection == TimePickerSelectionMode.Hour && !pickerState.is24hour) {
                                        if (displayHour == 1 && char in '3'..'9') {
                                            val targetHour = 10 + char.digitToInt()
                                            logIfEnabled("13~19시 입력 감지: 오후 ${targetHour - 12}시로 자동 변환합니다.")
                                            pickerState.hour = targetHour
                                            return@onPreviewKeyEvent true
                                        } else if (displayHour == 2 && char in '0'..'3') {
                                            val targetHour = 20 + char.digitToInt()
                                            logIfEnabled("20~23시 입력 감지: 오후 ${targetHour - 12}시로 자동 변환합니다.")
                                            pickerState.hour = targetHour
                                            return@onPreviewKeyEvent true
                                        } else if (displayHour == 2 && char == '4') {
                                            logIfEnabled("24시 입력 감지: 오전 12시(0시)로 자동 변환합니다.")
                                            pickerState.hour = 0
                                            return@onPreviewKeyEvent true
                                        } else if (displayHour == 12 && char == '0') {
                                            logIfEnabled("0시 입력 감지: 오전 12시(0시)로 자동 변환합니다.")
                                            pickerState.hour = 0
                                            return@onPreviewKeyEvent true
                                        }
                                        
                                        if (displayHour >= 2 && displayHour <= 9) {
                                            logIfEnabled("한 자리 수($displayHour) 입력 상태에서 추가 입력('$char')은 시스템에서 무시될 수 있습니다.")
                                        } else if (displayHour >= 10) {
                                            logIfEnabled("두 자리 수($displayHour) 입력 상태에서 추가 입력('$char')은 시스템에서 무시될 수 있습니다.")
                                        }
                                    } else if (selection == TimePickerSelectionMode.Hour && pickerState.is24hour) {
                                        if (displayHour >= 3 && displayHour <= 9) {
                                            logIfEnabled("한 자리 수($displayHour) 입력 상태에서 추가 입력('$char')은 시스템에서 무시될 수 있습니다. (최대 23)")
                                        } else if (displayHour >= 10) {
                                            logIfEnabled("두 자리 수($displayHour) 입력 상태에서 추가 입력('$char')은 시스템에서 무시될 수 있습니다.")
                                        }
                                    } else if (selection == TimePickerSelectionMode.Minute) {
                                        // Compose TimePicker restricts Minute input intuitively
                                        if (currentMinute > 5) {
                                            logIfEnabled("⚠️ 안드로이드 시스템 시간 입력 거부: 분(Minute) 필드가 이미 두 자리 수이거나 추가 숫자를 이어붙일 수 없는 상태입니다.")
                                        }
                                    }
                                }
                            }
                            false // let the event pass to TimeInput
                        }
                )
            }

            // 2. 다이얼 버튼을 누르면 그 아래에서 오직 다이얼 부분만 위아래로 숨겨졌다 나왔다 함
            AnimatedVisibility(
                visible = showDialPicker,
                enter = expandVertically(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                ) + fadeIn(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                ),
                exit = shrinkVertically(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                ) + fadeOut(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                )
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clipToBounds()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                })
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        TimePicker(
                            state = pickerState,
                            colors = achromaticTimePickerColors,
                            modifier = Modifier.offset(y = (-118).dp) // 상단 시간 표시부를 위로 숨겨 시계판 부분만 노출
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScheduleDialog(
    schedule: SoundSchedule?,
    groups: List<SoundGroup>,
    customSounds: List<CustomSound>,
    isTestingSound: Boolean,
    onTestPlaySound: (String, Float, String) -> Unit,
    onStopTestSound: () -> Unit,
    onSelectCustomFile: () -> Unit,
    onSave: (SoundSchedule) -> Unit,
    onDelete: (SoundSchedule) -> Unit,
    onDismiss: () -> Unit,
    templateSchedule: SoundSchedule? = null,
    defaultVibrate: Boolean = true,
    defaultVolume: Float = 0.8f,
    autoSelectAmPmInEditor: Boolean = false,
    showBtMacInEditor: Boolean = true,
    logCategoryAlarmEdit: Boolean = false,
    onLogEvent: (String) -> Unit = {},
    initialGroupId: Long? = null,
    initialCategory: String = "SOUND"
) {
    val logIfEnabled = { msg: String -> if (logCategoryAlarmEdit) onLogEvent(msg) }
    val appContext = LocalContext.current
    var category by remember { mutableStateOf("SOUND") }
    var reservationType by remember {
        val initialType = when {
            schedule != null -> schedule.normalizedReservationType()
            templateSchedule != null -> templateSchedule.normalizedReservationType().takeIf { it != "NONE" } ?: "SOUND"
            else -> "SOUND"
        }
        mutableStateOf(initialType)
    }
    // 타종 예약 2단계 설정 흐름: 1 = 타종 설정 창(앱 설정 색상 모드 동기화 + 시작 시점 선택), 2 = 예약 시각/옵션 설정 창
    var bellSetupPhase by remember {
        mutableIntStateOf(1)
    }
    var bellSequenceConfig by remember {
        val rawJson = schedule?.bellSequenceConfigJson ?: templateSchedule?.bellSequenceConfigJson
        val parsed = if (!rawJson.isNullOrBlank()) {
            try {
                val cfg = com.google.gson.Gson().fromJson(rawJson, com.example.ui.screens.timer.CsatSequenceConfig::class.java)
                if (cfg != null) com.example.ui.screens.timer.CsatSequenceEngine.validateConfig(cfg) else null
            } catch (_: Exception) {
                null
            }
        } else null
        mutableStateOf(parsed ?: com.example.ui.screens.timer.CsatPrefsStorage.loadCustomConfig(appContext))
    }
    var bellStartNodeId by remember {
        val analysis = com.example.ui.screens.timer.CsatSequenceEngine.analyzeSequenceConfig(bellSequenceConfig)
        val savedNodeId = schedule?.bellStartNodeId ?: templateSchedule?.bellStartNodeId
        val validSaved = savedNodeId?.takeIf { id -> analysis.rows.any { it.node.id == id } }
        mutableStateOf(validSaved ?: analysis.rows.firstOrNull()?.node?.id)
    }
    var previewBellCode by remember { mutableStateOf<String?>(null) }
    val bellPreviewState = remember(isTestingSound, previewBellCode) {
        com.example.ui.screens.timer.CsatPreviewState(
            code = if (isTestingSound) previewBellCode else null,
            progress = if (isTestingSound && previewBellCode != null) 0.5f else 0f,
            isPlaying = isTestingSound && previewBellCode != null
        )
    }
    var selectedBellPeriodFilter by remember { mutableStateOf("전체") }
    var expandedTrackSoundPickerIndex by remember { mutableStateOf<Int?>(null) }
    var title by remember { mutableStateOf(schedule?.title ?: templateSchedule?.title ?: "") }
    val initialCal = remember { java.util.Calendar.getInstance() }
    var hour by remember {
        mutableStateOf(
            schedule?.hour ?: templateSchedule?.hour ?: if (autoSelectAmPmInEditor) {
                initialCal.get(java.util.Calendar.HOUR_OF_DAY)
            } else 8
        )
    }
    var minute by remember {
        mutableStateOf(
            schedule?.minute ?: templateSchedule?.minute ?: if (autoSelectAmPmInEditor) {
                initialCal.get(java.util.Calendar.MINUTE)
            } else 0
        )
    }
    var selectedGroupId by remember { mutableStateOf<Long?>(schedule?.groupId ?: templateSchedule?.groupId ?: initialGroupId) }
    var activeDays by remember { mutableStateOf(schedule?.activeDays ?: templateSchedule?.activeDays ?: listOf(2, 3, 4, 5, 6)) }
    
    val initialTracks = schedule?.getEffectiveSoundTracks() ?: templateSchedule?.getEffectiveSoundTracks() ?: emptyList()
    val soundTracksState = remember { 
        androidx.compose.runtime.mutableStateListOf<com.example.data.model.SoundTrack>().apply { 
            if (initialTracks.isEmpty()) add(com.example.data.model.SoundTrack("", "", 0.8f, "COUNT", 1)) 
            else addAll(initialTracks) 
        } 
    }
    
    // We keep legacy vars around to not break bindings that are unused or will be removed.
    var selectedSoundUri by remember { mutableStateOf(schedule?.soundUri ?: templateSchedule?.soundUri ?: "") }
    var selectedSoundTitle by remember { mutableStateOf(schedule?.soundTitle ?: templateSchedule?.soundTitle ?: "") }
    var soundSearchQuery by remember { mutableStateOf("") }
    var isSoundListExpanded by remember { mutableStateOf(false) }
    var cardDisplayMode by remember { mutableStateOf(schedule?.cardDisplayMode ?: templateSchedule?.cardDisplayMode ?: "COUNTDOWN") }
    var badgeText by remember { mutableStateOf(schedule?.badgeText ?: templateSchedule?.badgeText ?: "") }
    var isEnabled by remember { mutableStateOf(schedule?.isEnabled ?: templateSchedule?.isEnabled ?: true) }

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

    var previousCustomSoundsSize by remember { mutableStateOf(customSounds.size) }
    LaunchedEffect(customSounds.size) {
        if (customSounds.size > previousCustomSoundsSize) {
            val newestSound = customSounds.lastOrNull()
            if (newestSound != null) {
                selectedSoundUri = newestSound.uriPath
                selectedSoundTitle = newestSound.name
            }
        }
        previousCustomSoundsSize = customSounds.size
    }

    var volume by remember { mutableStateOf(schedule?.volume ?: templateSchedule?.volume ?: defaultVolume) }
    var vibrate by remember { mutableStateOf(schedule?.vibrate ?: templateSchedule?.vibrate ?: defaultVibrate) }
    var memo by remember { mutableStateOf(schedule?.memo ?: templateSchedule?.memo ?: "") }
    var audioOutputDevice by remember { mutableStateOf(schedule?.audioOutputDevice ?: templateSchedule?.audioOutputDevice ?: "DEFAULT") }
    var repeatCount by remember { mutableStateOf(schedule?.repeatCount ?: templateSchedule?.repeatCount ?: 1) }

    var showCustomRepeatDialog by remember { mutableStateOf(false) }
    var customRepeatInputText by remember { mutableStateOf("") }

    var showCustomVolumeDialog by remember { mutableStateOf(false) }
    var customVolumeInputText by remember { mutableStateOf("") }

    var showAddGroupDialog by remember { mutableStateOf(false) }
    var newGroupNameText by remember { mutableStateOf("") }

    LaunchedEffect(audioOutputDevice, volume, selectedSoundUri) {
        if (isTestingSound) {
            onTestPlaySound(selectedSoundUri, volume, audioOutputDevice)
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val volumeFocusRequester = remember { FocusRequester() }

    var volumeTextFieldValue by remember {
        val t = (volume * 100).roundToInt().toString()
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }

    fun focusVolume() {
        volumeTextFieldValue = volumeTextFieldValue.selectAll()
        volumeFocusRequester.requestFocus()
    }

    LaunchedEffect(volume) {
        val pct = (volume * 100).roundToInt()
        if (volumeTextFieldValue.text.toIntOrNull() != pct) {
            val t = pct.toString()
            volumeTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
        }
    }

    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600

    LaunchedEffect(isWideScreen) {
        if (isWideScreen) {
            isSoundListExpanded = true
        }
    }

    val context = LocalContext.current
    var deviceTrigger by remember { mutableStateOf(0) }

    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        deviceTrigger++
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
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

    val availableOutputDevices = remember(context, deviceTrigger, audioOutputDevice, showBtMacInEditor) {
        com.example.alarm.AudioDeviceResolver.getSelectableOutputDevices(
            context = context,
            savedDeviceKey = audioOutputDevice,
            showBtMac = showBtMacInEditor
        ).map { it.key to (it.label to it.status) }
    }

    val isKo = isKoreanLocale()
    val daysOfWeekMap = remember(isKo) {
        listOf(2, 3, 4, 5, 6, 7, 1).map { day -> day to AppLocale.dayCalendarLabel(day, isKo) }
    }

    val baseColorScheme = MaterialTheme.colorScheme
    val colorScheme = remember(baseColorScheme) {
        val lum = (0.2126f * baseColorScheme.surface.red) +
            (0.7152f * baseColorScheme.surface.green) +
            (0.0722f * baseColorScheme.surface.blue)
        val isDark = lum < 0.5f
        if (isDark) {
            baseColorScheme.copy(
                primary = Color(0xFFE6E6E6),
                onPrimary = Color(0xFF141414),
                primaryContainer = Color(0xFFDADADA),
                onPrimaryContainer = Color(0xFF141414),
                inversePrimary = Color(0xFF2B2B2B),
                secondary = Color(0xFFBDBDBD),
                onSecondary = Color(0xFF1A1A1A),
                secondaryContainer = Color(0xFF333333),
                onSecondaryContainer = Color(0xFFE2E2E2),
                tertiary = Color(0xFFCCCCCC),
                onTertiary = Color(0xFF1A1A1A),
                tertiaryContainer = Color(0xFF3A3A3A),
                onTertiaryContainer = Color(0xFFF0F0F0),
                background = Color(0xFF121212),
                onBackground = Color(0xFFF0F0F0),
                surface = Color(0xFF181818),
                onSurface = Color(0xFFF0F0F0),
                surfaceVariant = Color(0xFF2C2C2C),
                onSurfaceVariant = Color(0xFFA8A8A8),
                surfaceTint = Color.Transparent,
                inverseSurface = Color(0xFFEAEAEA),
                inverseOnSurface = Color(0xFF181818),
                error = Color(0xFFBDBDBD),
                onError = Color(0xFF141414),
                errorContainer = Color(0xFF383838),
                onErrorContainer = Color(0xFFEAEAEA),
                outline = Color(0xFF787878),
                outlineVariant = Color(0xFF424242),
                scrim = Color(0x99000000),
                surfaceBright = Color(0xFF363636),
                surfaceDim = Color(0xFF121212),
                surfaceContainer = Color(0xFF1E1E1E),
                surfaceContainerHigh = Color(0xFF242424),
                surfaceContainerHighest = Color(0xFF2E2E2E),
                surfaceContainerLow = Color(0xFF171717),
                surfaceContainerLowest = Color(0xFF0F0F0F)
            )
        } else {
            baseColorScheme.copy(
                primary = Color(0xFF1F1F1F),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFF2B2B2B),
                onPrimaryContainer = Color(0xFFFFFFFF),
                inversePrimary = Color(0xFFDADADA),
                secondary = Color(0xFF4A4A4A),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFE0E0E0),
                onSecondaryContainer = Color(0xFF202020),
                tertiary = Color(0xFF333333),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFD6D6D6),
                onTertiaryContainer = Color(0xFF181818),
                background = Color(0xFFF5F5F5),
                onBackground = Color(0xFF181818),
                surface = Color(0xFFF7F7F7),
                onSurface = Color(0xFF181818),
                surfaceVariant = Color(0xFFE4E4E4),
                onSurfaceVariant = Color(0xFF666666),
                surfaceTint = Color.Transparent,
                inverseSurface = Color(0xFF222222),
                inverseOnSurface = Color(0xFFF5F5F5),
                error = Color(0xFF4A4A4A),
                onError = Color(0xFFFFFFFF),
                errorContainer = Color(0xFFE0E0E0),
                onErrorContainer = Color(0xFF1C1C1C),
                outline = Color(0xFF8A8A8A),
                outlineVariant = Color(0xFFCCCCCC),
                scrim = Color(0x66000000),
                surfaceBright = Color(0xFFFFFFFF),
                surfaceDim = Color(0xFFDCDCDC),
                surfaceContainer = Color(0xFFEFEFEF),
                surfaceContainerHigh = Color(0xFFF5F5F5),
                surfaceContainerHighest = Color(0xFFE6E6E6),
                surfaceContainerLow = Color(0xFFF9F9F9),
                surfaceContainerLowest = Color(0xFFFFFFFF)
            )
        }
    }
    val achromaticSelectionColors = remember(colorScheme) {
        TextSelectionColors(
            handleColor = colorScheme.primary,
            backgroundColor = colorScheme.primary.copy(alpha = 0.25f)
        )
    }
    val appSettingsCsatPalette = remember(colorScheme) {
        com.example.ui.screens.timer.CsatPalettes.fromAppSettingsColorScheme(colorScheme)
    }

    val switchReservationType: (String) -> Unit = { newType ->
        reservationType = newType
        logIfEnabled("예약 구분 변경: $newType")
        if (newType == "BELL") {
            bellSetupPhase = 1
            val analysis = com.example.ui.screens.timer.CsatSequenceEngine.analyzeSequenceConfig(bellSequenceConfig)
            val startRow = analysis.rows.find { it.node.id == bellStartNodeId } ?: analysis.rows.firstOrNull()
            val bellMeta = startRow?.node?.bellCode?.let { com.example.ui.screens.timer.CsatEmbeddedData.BELL_BY_CODE[it] }
                ?: com.example.ui.screens.timer.CsatEmbeddedData.BELLS.firstOrNull()
            if (bellMeta != null) {
                val bellUri = "asset:///csat_bells/${bellMeta.file}"
                val label = startRow?.let { "${it.node.groupLabel} · ${it.node.stageLabel}" } ?: bellMeta.label
                if (soundTracksState.isEmpty()) {
                    soundTracksState.add(
                        com.example.data.model.SoundTrack(
                            soundUri = bellUri,
                            soundTitle = label,
                            volume = volume,
                            repeatMode = "COUNT",
                            repeatValue = 1
                        )
                    )
                } else {
                    soundTracksState[0] = soundTracksState[0].copy(
                        soundUri = bellUri,
                        soundTitle = label
                    )
                }
                selectedSoundUri = bellUri
                selectedSoundTitle = label
            }
        } else if (newType == "SOUND") {
            val firstTrack = soundTracksState.firstOrNull()
            if (firstTrack != null && firstTrack.soundUri.startsWith("asset:///csat_bells/")) {
                val defaultCustom = customSounds.firstOrNull { !it.uriPath.startsWith("asset:///csat_bells/") }
                val fallbackUri = defaultCustom?.uriPath ?: "builtin_chime"
                val fallbackName = defaultCustom?.name ?: if (isKo) "디지털 챠임 (Chime)" else "Digital Chime"
                soundTracksState[0] = firstTrack.copy(
                    soundUri = fallbackUri,
                    soundTitle = fallbackName
                )
                selectedSoundUri = fallbackUri
                selectedSoundTitle = fallbackName
            }
        }
    }

    val headerTypeAndSwitchControls: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlarmTypeSegmentedButtonBlock(
                selectedType = reservationType,
                onSelectType = switchReservationType
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isEnabled) tr("켜짐", "On") else tr("꺼짐", "Off"),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (isEnabled) colorScheme.primary else colorScheme.onSurfaceVariant
                )
                Switch(
                    checked = isEnabled,
                    onCheckedChange = {
                        isEnabled = it
                        logIfEnabled("예약 활성화 상태 변경: $it")
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colorScheme.primary,
                        checkedThumbColor = colorScheme.onPrimary,
                        uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                        uncheckedThumbColor = colorScheme.outline
                    )
                )
            }
        }
    }

    // 타종 설정 창(1단계)과 예약 옵션 설정 창(2단계)의 크기를 100% 동일하게 고정 + 전체 무채색 테마 적용
    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(LocalTextSelectionColors provides achromaticSelectionColors) {
            Dialog(
                onDismissRequest = {
                    onStopTestSound()
                    onDismiss()
                },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colorScheme.surfaceContainerHigh,
                    tonalElevation = 0.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .heightIn(max = 780.dp)
                        .fillMaxWidth(0.95f)
                        .fillMaxHeight(0.88f)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val modalMetrics = remember(maxWidth, maxHeight) {
                    com.example.ui.screens.timer.CsatAdaptiveMetrics.from(maxWidth, maxHeight)
                }

                if (reservationType == "BELL" && bellSetupPhase == 1) {
                    // [1단계] 타종 설정 창 (설정에서 지정한 색상 모드 + 하단 울림 시작 시점 설정)
                    com.example.ui.screens.timer.CsatReservationBuilderContent(
                        headerTitle = if (schedule == null) tr("예약 추가 · 타종 설정", "New Schedule · Bell Setup") else tr("예약 수정 · 타종 설정", "Edit Schedule · Bell Setup"),
                        headerRightControls = headerTypeAndSwitchControls,
                        initialConfig = bellSequenceConfig,
                        selectedStartNodeId = bellStartNodeId,
                        onSelectStartNodeId = { nodeId ->
                            bellStartNodeId = nodeId
                        },
                        palette = appSettingsCsatPalette,
                        metrics = modalMetrics,
                        previewState = bellPreviewState,
                        onTogglePreviewBell = { bellCode ->
                            if (isTestingSound && previewBellCode == bellCode) {
                                previewBellCode = null
                                onStopTestSound()
                            } else {
                                val bell = com.example.ui.screens.timer.CsatEmbeddedData.BELL_BY_CODE[bellCode]
                                if (bell != null) {
                                    previewBellCode = bellCode
                                    val uri = "asset:///csat_bells/${bell.file}"
                                    selectedSoundUri = uri
                                    onTestPlaySound(uri, volume, audioOutputDevice)
                                }
                            }
                        },
                        onCancel = {
                            onStopTestSound()
                            onDismiss()
                        },
                        onProceedToOptions = { updatedConfig, chosenStartNodeId ->
                            onStopTestSound()
                            bellSequenceConfig = updatedConfig
                            val analysis = com.example.ui.screens.timer.CsatSequenceEngine.analyzeSequenceConfig(updatedConfig)
                            val validStartId = chosenStartNodeId?.takeIf { id -> analysis.rows.any { it.node.id == id } }
                                ?: analysis.rows.firstOrNull()?.node?.id
                            bellStartNodeId = validStartId
                            val startRow = analysis.rows.find { it.node.id == validStartId } ?: analysis.rows.firstOrNull()
                            val bellMeta = startRow?.node?.bellCode?.let { com.example.ui.screens.timer.CsatEmbeddedData.BELL_BY_CODE[it] }
                                ?: com.example.ui.screens.timer.CsatEmbeddedData.BELLS.firstOrNull()
                            if (bellMeta != null) {
                                val bellUri = "asset:///csat_bells/${bellMeta.file}"
                                val startLabel = startRow?.let { "${it.node.groupLabel} · ${it.node.stageLabel}" } ?: bellMeta.label
                                if (soundTracksState.isEmpty()) {
                                    soundTracksState.add(
                                        com.example.data.model.SoundTrack(
                                            soundUri = bellUri,
                                            soundTitle = startLabel,
                                            volume = volume,
                                            repeatMode = "COUNT",
                                            repeatValue = 1
                                        )
                                    )
                                } else {
                                    soundTracksState[0] = soundTracksState[0].copy(
                                        soundUri = bellUri,
                                        soundTitle = startLabel
                                    )
                                }
                                selectedSoundUri = bellUri
                                selectedSoundTitle = startLabel
                            }
                            bellSetupPhase = 2
                        }
                    )
                } else {
                    // [2단계] 예약 시각 및 세부 옵션 설정 창 (타종 설정 창과 완전히 동일한 크기)
                    Column(modifier = Modifier.fillMaxSize()) {
                        // 상단 헤더
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (schedule == null) tr("예약 추가", "Add Schedule") else tr("예약 수정", "Edit Schedule"),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 19.sp
                                    ),
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (reservationType == "BELL") {
                                    Text(
                                        text = tr("2단계: 예약 시각 및 세부 옵션 설정", "Step 2: Schedule Time & Options"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.primary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            headerTypeAndSwitchControls()
                        }

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // 본문 영역
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                        ) {
            val settingsPart1 = @Composable {
                // Time Selection Card ("시간선택")
                AlarmTimeSection(
                    initialHour24 = hour,
                    initialMinute = minute,
                    logCategoryAlarmEdit = logCategoryAlarmEdit,
                    onLogEvent = onLogEvent,
                    onTimeChanged = { h, m ->
                        hour = h
                        minute = m
                    }
                )

                // Reservation Title Input Field ("타종 예약 이름" / "사운드 예약 이름")
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (reservationType) {
                                "BELL" -> tr("타종 예약 이름", "Bell Schedule Name")
                                "SOUND" -> tr("사운드 예약 이름", "Sound Schedule Name")
                                else -> tr("예약 이름 (구분: 없음)", "Schedule Name (Type: None)")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        if (reservationType == "NONE") {
                            Text(
                                text = tr("상단에서 타종/사운드를 선택하세요", "Select Bell or Sound above"),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colorScheme.surfaceContainerHighest,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = title,
                                onValueChange = { 
                                    title = it
                                    logIfEnabled("알람 제목 입력: $it")
                                },
                                textStyle = TextStyle(
                                    fontSize = 15.sp,
                                    color = colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }),
                                modifier = Modifier.weight(1f),
                                cursorBrush = SolidColor(colorScheme.primary),
                                decorationBox = { innerTextField ->
                                    if (title.isEmpty()) {
                                        Text(
                                            text = tr("제목을 입력하세요.", "Enter a title."),
                                            fontSize = 15.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    innerTextField()
                                }
                            )

                            if (title.isNotEmpty()) {
                                IconButton(
                                    onClick = { title = "" },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Custom Repeat Count Dialog
                if (showCustomRepeatDialog) {
                    AlertDialog(
                        onDismissRequest = { showCustomRepeatDialog = false },
                        title = { Text(tr("재생 횟수 직접 입력", "Custom Repeat Count"), style = MaterialTheme.typography.titleMedium, color = colorScheme.onSurface) },
                        text = {
                            Column {
                                Text(tr("원하는 재생 횟수(자연수)를 입력하세요.", "Enter the desired repeat count (positive number)."), fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = customRepeatInputText,
                                    onValueChange = { input ->
                                        customRepeatInputText = input.filter { it.isDigit() }
                                    },
                                    label = { Text(tr("재생 횟수 (예: 10)", "Repeat count (e.g., 10)")) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary)
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val parsed = customRepeatInputText.toIntOrNull()
                                    if (parsed != null && parsed > 0) {
                                        repeatCount = parsed
                                    }
                                    showCustomRepeatDialog = false
                                }
                            ) {
                                Text(tr("확인", "OK"), color = colorScheme.primary)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCustomRepeatDialog = false }) {
                                Text(tr("취소", "Cancel"), color = colorScheme.onSurfaceVariant)
                            }
                        },
                        containerColor = colorScheme.surfaceContainerHigh
                    )
                }

                // Custom Volume Input Dialog
                if (showCustomVolumeDialog) {
                    AlertDialog(
                        onDismissRequest = { showCustomVolumeDialog = false },
                        title = { Text(tr("미디어 음량 직접 입력", "Custom Media Volume"), style = MaterialTheme.typography.titleMedium, color = colorScheme.onSurface) },
                        text = {
                            Column {
                                Text(tr("0부터 100까지의 음량 수치를 입력하세요.", "Enter a volume level from 0 to 100."), fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = customVolumeInputText,
                                    onValueChange = { input ->
                                        val digits = input.filter { it.isDigit() }.take(3)
                                        val valInt = digits.toIntOrNull()
                                        if (valInt != null) {
                                            customVolumeInputText = valInt.coerceIn(0, 100).toString()
                                        } else {
                                            customVolumeInputText = digits
                                        }
                                    },
                                    label = { Text(tr("음량 % (0 ~ 100)", "Volume % (0 ~ 100)")) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary)
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val parsed = customVolumeInputText.toIntOrNull()
                                    if (parsed != null) {
                                        volume = (parsed.coerceIn(0, 100) / 100f)
                                    }
                                    showCustomVolumeDialog = false
                                }
                            ) {
                                Text(tr("확인", "OK"), color = colorScheme.primary)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCustomVolumeDialog = false }) {
                                Text(tr("취소", "Cancel"), color = colorScheme.onSurfaceVariant)
                            }
                        },
                        containerColor = colorScheme.surfaceContainerHigh
                    )
                }

                // Group Management Selection ("그룹 관리 설정")
                Column {
                    Text(
                        text = tr("그룹 관리 설정", "Group Assignment"),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            PillChip(
                                selected = selectedGroupId == null,
                                onClick = { selectedGroupId = null },
                                text = tr("그룹 없음", "No Group")
                            )
                        }
                        items(groups) { group ->
                            val isSelected = selectedGroupId == group.id
                            PillChip(
                                selected = isSelected,
                                onClick = { 
                                    selectedGroupId = if (isSelected) null else group.id 
                                },
                                text = group.name
                            )
                        }
                        item {
                            PillChip(
                                selected = false,
                                onClick = { showAddGroupDialog = true },
                                text = tr("+ 직접 추가", "+ Add Custom")
                            )
                        }
                    }
                }

                // Dialog for quick group creation
                if (showAddGroupDialog) {
                    AlertDialog(
                        onDismissRequest = { showAddGroupDialog = false },
                        title = { Text(tr("새 그룹 추가", "Add New Group"), style = MaterialTheme.typography.titleMedium, color = colorScheme.onSurface) },
                        text = {
                            OutlinedTextField(
                                value = newGroupNameText,
                                onValueChange = { newGroupNameText = it },
                                label = { Text(tr("그룹 이름", "Group Name")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }),
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary)
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (newGroupNameText.isNotBlank()) {
                                        val groupPrefix = if (isKo) "그룹" else "Group"
                                        memo = if (memo.isBlank()) "$groupPrefix: ${newGroupNameText.trim()}" else "$memo / $groupPrefix: ${newGroupNameText.trim()}"
                                    }
                                    showAddGroupDialog = false
                                }
                            ) {
                                Text(tr("확인", "OK"), color = colorScheme.primary)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showAddGroupDialog = false }) {
                                Text(tr("취소", "Cancel"), color = colorScheme.onSurfaceVariant)
                            }
                        },
                        containerColor = colorScheme.surfaceContainerHigh
                    )
                }

                // Repeat Days Selection ("반복 요일 설정")
                Column {
                    Text(
                        text = tr("반복 요일 설정", "Repeat Days"),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        daysOfWeekMap.forEach { (dayCode, dayText) ->
                            val isSelected = activeDays.contains(dayCode)
                            Surface(
                                onClick = {
                                    activeDays = if (isSelected) {
                                        activeDays.filter { it != dayCode }
                                    } else {
                                        activeDays + dayCode
                                    }
                                },
                                shape = CircleShape,
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Text(
                                        text = dayText,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Card Options Selection ("카드 옵션")
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerHighest),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("카드 옵션", "Card Display Option"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface
                        )

                        val alarmDisplayOptions = listOf(
                            "COUNTDOWN" to tr("남은 시간", "Countdown"),
                            "SOUND_VISUAL" to tr("사운드 비주얼", "Sound Visual"),
                            "STATUS_BADGE" to tr("순번/단계 뱃지", "Step Badge"),
                            "DAY_CHIPS" to tr("요일 칩", "Day Chips")
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(alarmDisplayOptions) { (modeKey, modeLabel) ->
                                val isSelected = cardDisplayMode == modeKey
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (modeKey == "COUNTDOWN") {
                                            cardDisplayMode = modeKey
                                        } else {
                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                cardDisplayMode = modeKey
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = modeLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colorScheme.primaryContainer,
                                        selectedLabelColor = colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }

                        // Detailed sub-configuration based on display mode
                        when (cardDisplayMode) {
                            "STATUS_BADGE" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = badgeText,
                                        onValueChange = { badgeText = it },
                                        label = { Text(tr("뱃지 텍스트 (예: 01, 예비령, 본령, 입실)", "Badge text (e.g., 01, Prep, Main, Entry)")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary)
                                    )
                                    val badgePresets = if (isKo) {
                                        listOf("01", "예비령", "본령", "입실", "기상", "취침", "퇴실", "1차", "2차")
                                    } else {
                                        listOf("01", "Prep", "Main", "Entry", "Wake", "Sleep", "Exit", "P1", "P2")
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(badgePresets) { preset ->
                                            SuggestionChip(
                                                onClick = { badgeText = preset },
                                                label = { Text(preset, fontSize = 12.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                            "SOUND_VISUAL" -> {
                                Text(
                                    text = tr("소리/진동 아이콘과 음파 웨이브폼 그래픽, 설정된 음원 이름을 시각화합니다.", "Displays sound/vibration icons, waveform graphic, and track name."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            "DAY_CHIPS" -> {
                                Text(
                                    text = tr("월~일 7개 요일의 반복 활성화 상태를 한눈에 볼 수 있는 칩으로 시각화합니다.", "Displays active repeat days from Mon to Sun as compact chips."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            else -> {
                                // COUNTDOWN
                                Text(
                                    text = tr("현재 시각 기준으로 이 예약이 울릴 때까지 남은 시간(예: 7시간 15분 후)을 실시간으로 표시합니다.", "Shows the live remaining time until this schedule triggers (e.g., 7h 15m left)."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            val soundCardSection = @Composable {
                if (reservationType == "BELL") {
                    // 타종 예약 전용: 1단계 타종 설정 창에서 구성한 시퀀스 요약 + 시작 시점 선택 + 타종 설정 창 다시 열기
                    val analysis = remember(bellSequenceConfig) {
                        com.example.ui.screens.timer.CsatSequenceEngine.analyzeSequenceConfig(bellSequenceConfig)
                    }
                    val effectiveStartId = remember(analysis.rows, bellStartNodeId) {
                        bellStartNodeId?.takeIf { id -> analysis.rows.any { it.node.id == id } }
                            ?: analysis.rows.firstOrNull()?.node?.id
                    }
                    val startIdx = analysis.rows.indexOfFirst { it.node.id == effectiveStartId }.let { if (it >= 0) it else 0 }
                    val startRow = analysis.rows.getOrNull(startIdx)
                    val durationStr = AppLocale.formatDuration(analysis.totalSec, isKo)

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("타종 예약 구성 및 시작 시점", "Bell Sequence & Start Point"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                            Text(
                                text = if (isKo) "선택 타종 ${analysis.rows.size}개 · 총 $durationStr" else "${analysis.rows.size} bells · Total $durationStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary
                            )
                        }

                        ElevatedCard(
                            colors = CardDefaults.elevatedCardColors(
                                containerColor = colorScheme.surfaceContainerHighest,
                                contentColor = colorScheme.onSurface
                            ),
                            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tr("예약 시각 도달 시 자동 Start 시점", "Auto-Start Stage at Scheduled Time"),
                                            fontSize = 12.sp,
                                            color = colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (startRow != null) {
                                                "#${startIdx + 1} ${localizeCsat(startRow.node.groupLabel)} · ${localizeCsat(startRow.node.stageLabel)}"
                                            } else {
                                                tr("선택된 타종 단계 없음", "No bell stage selected")
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            onStopTestSound()
                                            bellSetupPhase = 1
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = colorScheme.primaryContainer,
                                            contentColor = colorScheme.onPrimaryContainer
                                        )
                                    ) {
                                        Text(tr("타종 설정 변경", "Edit Bell Setup"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                // 어떤 시점부터 울릴 것인지 하단 선택 영역
                                Text(
                                    text = tr("어떤 시점부터 울릴 것인지 선택", "Select starting stage"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )

                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 210.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        analysis.rows.forEachIndexed { idx, row ->
                                            val isSelectedStart = row.node.id == effectiveStartId
                                            val bellMeta = row.node.bellCode?.let { com.example.ui.screens.timer.CsatEmbeddedData.BELL_BY_CODE[it] }
                                            Surface(
                                                onClick = {
                                                    val applyStartStage = {
                                                        bellStartNodeId = row.node.id
                                                        if (bellMeta != null) {
                                                            val bellUri = "asset:///csat_bells/${bellMeta.file}"
                                                            val label = "${row.node.groupLabel} · ${row.node.stageLabel}"
                                                            if (soundTracksState.isEmpty()) {
                                                                soundTracksState.add(
                                                                    com.example.data.model.SoundTrack(
                                                                        soundUri = bellUri,
                                                                        soundTitle = label,
                                                                        volume = volume,
                                                                        repeatMode = "COUNT",
                                                                        repeatValue = 1
                                                                    )
                                                                )
                                                            } else {
                                                                soundTracksState[0] = soundTracksState[0].copy(
                                                                    soundUri = bellUri,
                                                                    soundTitle = label
                                                                )
                                                            }
                                                            selectedSoundUri = bellUri
                                                            selectedSoundTitle = label
                                                        }
                                                    }
                                                    if (idx == 0) {
                                                        applyStartStage()
                                                    } else {
                                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.BELL_EDITING) {
                                                            applyStartStage()
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (isSelectedStart) colorScheme.primaryContainer else Color.Transparent,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "#${idx + 1} ${localizeCsat(row.node.groupLabel)} · ${localizeCsat(row.node.stageLabel)}",
                                                            fontSize = 13.sp,
                                                            fontWeight = if (isSelectedStart) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isSelectedStart) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = if (isKo) {
                                                                "예정 시각 ${row.plannedTimeStr} · ${if (row.muted) "무음 구간" else (bellMeta?.label ?: "영어 듣기 구간")}"
                                                            } else {
                                                                "Planned ${row.plannedTimeStr} · ${if (row.muted) "Muted" else localizeCsat(bellMeta?.label ?: "영어 듣기 구간")}"
                                                            },
                                                            fontSize = 11.sp,
                                                            color = if (isSelectedStart) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (isSelectedStart) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // 음량 슬라이더
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.VolumeUp, contentDescription = tr("음량", "Volume"), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Slider(
                                        value = volume,
                                        onValueChange = { newVol ->
                                            volume = newVol
                                            if (soundTracksState.isNotEmpty()) {
                                                soundTracksState[0] = soundTracksState[0].copy(volume = newVol)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${(volume * 100).toInt()}%", fontSize = 12.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                                }
                            }
                        }
                    }
                } else {
                    // 사운드 예약 (또는 구분 없음) 전용: 사용자 지정/내장 사운드 트랙 목록
                    val selectableMediaSounds = remember(customSounds) {
                        val nonBell = customSounds.filter { !it.uriPath.startsWith("asset:///csat_bells/") }
                        nonBell.ifEmpty { customSounds }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("재생할 미디어 소리 목록 (동시 재생)", "Media Audio Tracks (Simultaneous)"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                            )
                            TextButton(
                                onClick = { onSelectCustomFile() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("음원 파일 추가", "Add Audio File"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        soundTracksState.forEachIndexed { index, track ->
                            val isPickerOpen = expandedTrackSoundPickerIndex == index
                            ElevatedCard(
                                colors = CardDefaults.elevatedCardColors(
                                    containerColor = colorScheme.surfaceContainerHighest,
                                    contentColor = colorScheme.onSurface
                                ),
                                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(if (isKo) "트랙 ${index + 1}" else "Track ${index + 1}", fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                        if (soundTracksState.size > 1) {
                                            IconButton(
                                                onClick = { soundTracksState.removeAt(index) },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = tr("삭제", "Delete"), tint = colorScheme.error)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))

                                    // Sound Selector
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("음원", "Audio"), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                            Text(
                                                text = track.soundTitle.ifEmpty { tr("선택된 음원 없음", "No audio selected") },
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (track.soundUri.isNotBlank()) {
                                                FilledTonalIconButton(
                                                    onClick = {
                                                        if (isTestingSound) {
                                                            onStopTestSound()
                                                        } else {
                                                            selectedSoundUri = track.soundUri
                                                            volume = track.volume
                                                            onTestPlaySound(track.soundUri, track.volume, audioOutputDevice)
                                                        }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isTestingSound && selectedSoundUri == track.soundUri) Icons.Default.Stop else Icons.Default.PlayArrow,
                                                        contentDescription = tr("미리듣기", "Preview"),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Button(
                                                onClick = {
                                                    if (selectableMediaSounds.isEmpty()) {
                                                        onSelectCustomFile()
                                                    } else {
                                                        expandedTrackSoundPickerIndex = if (isPickerOpen) null else index
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = colorScheme.primaryContainer,
                                                    contentColor = colorScheme.onPrimaryContainer
                                                )
                                            ) {
                                                Text(
                                                    if (selectableMediaSounds.isEmpty()) tr("추가", "Add")
                                                    else if (isPickerOpen) tr("닫기", "Close")
                                                    else tr("변경", "Change")
                                                )
                                            }
                                        }
                                    }

                                    if (isPickerOpen && selectableMediaSounds.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = colorScheme.surfaceContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 180.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                selectableMediaSounds.forEach { soundItem ->
                                                    val isSoundSelected = track.soundUri == soundItem.uriPath
                                                    Surface(
                                                        onClick = {
                                                            soundTracksState[index] = track.copy(
                                                                soundUri = soundItem.uriPath,
                                                                soundTitle = soundItem.name
                                                            )
                                                            selectedSoundUri = soundItem.uriPath
                                                            selectedSoundTitle = soundItem.name
                                                            expandedTrackSoundPickerIndex = null
                                                        },
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = if (isSoundSelected) colorScheme.primaryContainer else Color.Transparent,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = soundItem.name,
                                                                fontSize = 13.sp,
                                                                fontWeight = if (isSoundSelected) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (isSoundSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (isSoundSelected) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = colorScheme.onPrimaryContainer,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    // Volume Slider (Area 2: 트랙별 개별 음량 설정)
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Icon(Icons.Default.VolumeUp, contentDescription = tr("음량", "Volume"), tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Slider(
                                            value = track.volume,
                                            onValueChange = { newVol ->
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SOUND) {
                                                    soundTracksState[index] = track.copy(volume = newVol)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("${(track.volume * 100).toInt()}%", fontSize = 12.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // Repeat settings (Area 2: 트랙별 반복 횟수/시간/무한 반복 설정)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(tr("반복 재생", "Repeat"), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                        val repeatLabels = listOf(
                                            "COUNT" to tr("횟수", "Count"),
                                            "DURATION" to tr("시간(초)", "Sec"),
                                            "INFINITE" to tr("무한", "Loop")
                                        )
                                        Row {
                                            repeatLabels.forEach { (mode, label) ->
                                                PillChip(
                                                    selected = track.repeatMode == mode,
                                                    onClick = {
                                                        if (mode == "COUNT" && track.repeatValue <= 1) {
                                                            soundTracksState[index] = track.copy(repeatMode = mode)
                                                        } else {
                                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SOUND) {
                                                                soundTracksState[index] = track.copy(repeatMode = mode)
                                                            }
                                                        }
                                                    },
                                                    text = label
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                        }
                                    }

                                    if (track.repeatMode != "INFINITE") {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (track.repeatMode == "COUNT") tr("횟수:", "Count:") else tr("시간(초):", "Sec:"), fontSize = 12.sp)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Slider(
                                                value = track.repeatValue.toFloat(),
                                                onValueChange = { newVal ->
                                                    val targetVal = newVal.toInt().coerceAtLeast(1)
                                                    if (targetVal <= 1 && track.repeatMode == "COUNT") {
                                                        soundTracksState[index] = track.copy(repeatValue = 1)
                                                    } else {
                                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SOUND) {
                                                            soundTracksState[index] = track.copy(repeatValue = targetVal)
                                                        }
                                                    }
                                                },
                                                valueRange = 1f..60f,
                                                steps = 59,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text("${track.repeatValue}", fontSize = 12.sp, modifier = Modifier.width(30.dp), textAlign = TextAlign.End)
                                        }
                                    }
                                }
                            }
                        }

                        if (soundTracksState.size < 5) {
                            OutlinedButton(
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SOUND) {
                                        soundTracksState.add(com.example.data.model.SoundTrack("", "", 0.8f, "COUNT", 1))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outlineVariant)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = tr("추가", "Add"))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(tr("동시 재생 음원 추가", "Add Simultaneous Audio Track"))
                            }
                        }
                    }
                }
            }

            val soundSettingsPart = @Composable {
                // Audio Output Device Selection ("재생 기기 선택")
                Column {
                    Text(
                        text = tr("출력 및 기타 설정", "Output & Other Settings"),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colorScheme.surfaceContainerHighest,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            // Vibrate Toggle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Vibration,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(tr("소리 재생 시 진동", "Vibrate during playback"), color = colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                                Switch(
                                    checked = vibrate,
                                    onCheckedChange = { vibrate = it },
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = colorScheme.primary,
                                        checkedThumbColor = colorScheme.onPrimary
                                    )
                                )
                            }
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                            
                            // Audio Output
                            availableOutputDevices.forEachIndexed { idx, (devKey, devPair) ->
                                val (devLabel, devStatus) = devPair
                                val isSelected = com.example.alarm.AudioDeviceResolver.isDeviceKeySelected(audioOutputDevice, devKey)
                                if (idx > 0) {
                                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                Surface(
                                    onClick = { audioOutputDevice = devKey },
                                    color = if (isSelected) colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { audioOutputDevice = devKey },
                                                colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = devLabel,
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = devStatus,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(end = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
            val memoSection = @Composable {
                // Memo / Note Input
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colorScheme.surfaceContainerHighest,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextField(
                        value = memo,
                        onValueChange = { 
                            memo = it 
                            logIfEnabled("알람 메모 입력: $it")
                        },
                        placeholder = { Text(tr("메모 (선택 항목)", "Memo (optional)"), color = colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }),
                        modifier = Modifier.fillMaxWidth(),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        )
                    )
                }
            }

            if (isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    // Left Pane: Sound/Bell configuration & output settings
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                })
                            },
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        soundCardSection()
                        soundSettingsPart()
                        Spacer(modifier = Modifier.height(32.dp))
                    }
                    // Right Pane: Time, Title, Group, Days, Card Options, Memo
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                })
                            },
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        settingsPart1()
                        memoSection()
                        Spacer(modifier = Modifier.height(36.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            })
                        },
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    settingsPart1()
                    memoSection()
                    Spacer(modifier = Modifier.height(8.dp))
                    soundCardSection()
                    Spacer(modifier = Modifier.height(8.dp))
                    soundSettingsPart()
                    Spacer(modifier = Modifier.height(40.dp))
                }
            }
                        } // End of body Box

                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // 하단 버튼 바
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (schedule != null) {
                                    IconButton(onClick = {
                                        onStopTestSound()
                                        onDelete(schedule)
                                        onDismiss()
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = tr("삭제", "Delete"), tint = colorScheme.error)
                                    }
                                }
                                if (reservationType == "BELL") {
                                    OutlinedButton(
                                        onClick = {
                                            onStopTestSound()
                                            bellSetupPhase = 1
                                        },
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Text(tr("이전 (타종 설정)", "Back (Bell Setup)"))
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(onClick = {
                                    onStopTestSound()
                                    onDismiss()
                                }) {
                                    Text(tr("취소", "Cancel"), color = colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = {
                                        onStopTestSound()
                                        val finalHour = hour
                                        val finalMinute = minute

                                        val analysis = com.example.ui.screens.timer.CsatSequenceEngine.analyzeSequenceConfig(bellSequenceConfig)
                                        val resolvedStartNodeId = bellStartNodeId?.takeIf { id -> analysis.rows.any { it.node.id == id } }
                                            ?: analysis.rows.firstOrNull()?.node?.id
                                        val startRow = analysis.rows.find { it.node.id == resolvedStartNodeId } ?: analysis.rows.firstOrNull()
                                        val startBellMeta = startRow?.node?.bellCode?.let { com.example.ui.screens.timer.CsatEmbeddedData.BELL_BY_CODE[it] }
                                            ?: com.example.ui.screens.timer.CsatEmbeddedData.BELLS.firstOrNull()
                                        val startRowSummary = startRow?.let {
                                            "${AppLocale.localizeCsatText(it.node.groupLabel, isKo)} · ${AppLocale.localizeCsatText(it.node.stageLabel, isKo)}"
                                        }

                                        val defaultFallbackTitle = if (reservationType == "BELL") {
                                            startRowSummary ?: if (isKo) "타종 예약" else "Bell Schedule"
                                        } else {
                                            if (isKo) "사운드 예약" else "Sound Schedule"
                                        }

                                        val finalTracks = if (reservationType == "BELL") {
                                            val bellUri = "asset:///csat_bells/${startBellMeta?.file ?: com.example.ui.screens.timer.CsatEmbeddedData.BELLS.first().file}"
                                            val bellLabel = startRowSummary ?: startBellMeta?.label?.let { AppLocale.localizeCsatText(it, isKo) } ?: if (isKo) "타종 예약" else "Bell Schedule"
                                            listOf(
                                                com.example.data.model.SoundTrack(
                                                    soundUri = bellUri,
                                                    soundTitle = bellLabel,
                                                    volume = volume,
                                                    repeatMode = "COUNT",
                                                    repeatValue = 1
                                                )
                                            )
                                        } else {
                                            soundTracksState.toList().map {
                                                val matchingBell = com.example.ui.screens.timer.CsatEmbeddedData.BELLS.find { b ->
                                                    "asset:///csat_bells/${b.file}" == it.soundUri
                                                }
                                                val matchingCustom = customSounds.find { cs -> cs.uriPath == it.soundUri }
                                                val realTitle = matchingBell?.label ?: matchingCustom?.name ?: it.soundTitle
                                                it.copy(soundTitle = realTitle.ifBlank { defaultFallbackTitle })
                                            }
                                        }

                                        val serializedBellConfig = if (reservationType == "BELL") {
                                            try {
                                                com.google.gson.Gson().toJson(bellSequenceConfig)
                                            } catch (_: Exception) {
                                                null
                                            }
                                        } else null

                                        val newSchedule = SoundSchedule(
                                            id = schedule?.id ?: 0L,
                                            groupId = selectedGroupId,
                                            title = title.ifBlank { finalTracks.firstOrNull()?.soundTitle ?: defaultFallbackTitle },
                                            hour = finalHour,
                                            minute = finalMinute,
                                            absoluteHour = finalHour,
                                            absoluteMinute = finalMinute,
                                            activeDays = activeDays,
                                            isEnabled = isEnabled,
                                            soundUri = finalTracks.firstOrNull()?.soundUri ?: if (reservationType == "BELL") {
                                                "asset:///csat_bells/${com.example.ui.screens.timer.CsatEmbeddedData.BELLS.first().file}"
                                            } else {
                                                "builtin_chime"
                                            },
                                            soundTitle = finalTracks.firstOrNull()?.soundTitle ?: defaultFallbackTitle,
                                            volume = finalTracks.firstOrNull()?.volume ?: volume,
                                            vibrate = vibrate,
                                            memo = memo,
                                            audioOutputDevice = audioOutputDevice,
                                            repeatCount = when (finalTracks.firstOrNull()?.repeatMode) {
                                                "INFINITE" -> -1
                                                "COUNT" -> finalTracks.firstOrNull()?.repeatValue ?: 1
                                                else -> 1
                                            },
                                            imageUri = null,
                                            category = "SOUND",
                                            soundTracks = finalTracks,
                                            cardDisplayMode = cardDisplayMode,
                                            badgeText = badgeText.trim(),
                                            oneTimeDate = schedule?.oneTimeDate,
                                            reservationType = reservationType,
                                            bellSequenceConfigJson = serializedBellConfig,
                                            bellStartNodeId = if (reservationType == "BELL") resolvedStartNodeId else null
                                        )
                                        onSave(newSchedule)
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(tr("저장", "Save"), fontWeight = FontWeight.Bold, color = colorScheme.onPrimary)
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

@Composable
fun AlarmTypeSegmentedButtonBlock(
    selectedType: String,
    onSelectType: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isBellSelected = selectedType == "BELL"
    val isSoundSelected = selectedType == "SOUND"

    // M3 Expressive Segmented Button Block (타종 | 사운드) - 사용자 테마 색상과 동기화
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 좌측 세그먼트: 타종
        val leftShape = if (isBellSelected) {
            RoundedCornerShape(50)
        } else {
            RoundedCornerShape(
                topStartPercent = 50,
                bottomStartPercent = 50,
                topEndPercent = 22,
                bottomEndPercent = 22
            )
        }
        Surface(
            onClick = { onSelectType("BELL") },
            shape = leftShape,
            color = if (isBellSelected) colorScheme.primary else colorScheme.secondaryContainer,
            contentColor = if (isBellSelected) colorScheme.onPrimary else colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxHeight()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isBellSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                    text = tr("타종", "Bell"),
                    fontSize = 12.sp,
                    fontWeight = if (isBellSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isBellSelected) colorScheme.onPrimary else colorScheme.onSecondaryContainer
                )
            }
        }

        // 우측 세그먼트: 사운드
        val rightShape = if (isSoundSelected) {
            RoundedCornerShape(50)
        } else {
            RoundedCornerShape(
                topStartPercent = 22,
                bottomStartPercent = 22,
                topEndPercent = 50,
                bottomEndPercent = 50
            )
        }
        Surface(
            onClick = { onSelectType("SOUND") },
            shape = rightShape,
            color = if (isSoundSelected) colorScheme.primary else colorScheme.secondaryContainer,
            contentColor = if (isSoundSelected) colorScheme.onPrimary else colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxHeight()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isSoundSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                    text = tr("사운드", "Sound"),
                    fontSize = 12.sp,
                    fontWeight = if (isSoundSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSoundSelected) colorScheme.onPrimary else colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
fun PillChip(
    selected: Boolean,
    onClick: () -> Unit,
    text: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
        border = null,
        shadowElevation = 4.dp,
        modifier = Modifier.height(36.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
            )
        }
    }
}


@Composable
fun CustomVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            contentAlignment = Alignment.Center
        ) {
            val primaryColor = colorScheme.primary
            val trackBgColor = colorScheme.surfaceContainerHighest
            val outlineColor = colorScheme.outlineVariant.copy(alpha = 0.4f)
            val tickColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)

            var layoutWidthPx by remember { mutableStateOf(1f) }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .onGloballyPositioned { coordinates ->
                        layoutWidthPx = coordinates.size.width.toFloat().coerceAtLeast(1f)
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(trackBgColor)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val newRatio = (offset.x / layoutWidthPx).coerceIn(0f, 1f)
                            onValueChange((newRatio * 100).roundToInt() / 100f)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val newRatio = (change.position.x / layoutWidthPx).coerceIn(0f, 1f)
                            onValueChange((newRatio * 100).roundToInt() / 100f)
                        }
                    }
            ) {
                val trackWidth = size.width
                val trackHeight = size.height
                val activeWidth = trackWidth * value

                // Active Filled Bar
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = primaryColor,
                        size = Size(activeWidth, trackHeight),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )
                }

                // Ticks / Dots across the track (0%, 20%, 40%, 60%, 80%, 100%)
                val ticks = 5
                for (i in 0..ticks) {
                    val x = trackWidth * (i.toFloat() / ticks)
                    val isCovered = x <= activeWidth
                    val dotColor = if (isCovered) colorScheme.onPrimary else tickColor
                    drawCircle(
                        color = dotColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(x.coerceIn(5.dp.toPx(), trackWidth - 5.dp.toPx()), trackHeight / 2)
                    )
                }

                // Thumb Handle Indicator Line/Cap
                if (activeWidth > 0f && activeWidth < trackWidth) {
                    drawRoundRect(
                        color = colorScheme.onPrimary.copy(alpha = 0.9f),
                        topLeft = Offset(activeWidth - 2.5.dp.toPx(), 2.dp.toPx()),
                        size = Size(5.dp.toPx(), trackHeight - 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                    )
                }
            }

            // Overlay invisible Slider for smooth system gesture touch handling
            Slider(
                value = value,
                onValueChange = { newVal ->
                    onValueChange((newVal * 100).roundToInt() / 100f)
                },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.Transparent,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Tick Mark Percentage Labels below slider
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val tickLabels = listOf("0%", "20%", "40%", "60%", "80%", "100%")
            tickLabels.forEachIndexed { index, label ->
                val targetVal = index * 0.2f
                val isCurrentValue = (value - targetVal).let { kotlin.math.abs(it) < 0.05f }
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = if (isCurrentValue) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrentValue) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = when (index) {
                        0 -> TextAlign.Start
                        tickLabels.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    }
                )
            }
        }
    }
}
